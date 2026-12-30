package link

import (
	"bytes"
	"context"
	"crypto/subtle"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/http/httputil"
	"net/netip"
	"net/url"
	"strconv"
	"strings"
	"time"

	"github.com/pion/turn/v5"
)

const (
	enterPath = "/__link/enter"
	shimPath  = "/__link/shim.js"
	cookie    = "primordia_link"
	turnUser  = "phone"
	turnRealm = "primordia"
	pageLimit = 8 << 20 // the largest page the script is put into

	dialLimit, answerLimit = 15 * time.Second, 30 * time.Second
)

// listen opens the two doors on this phone, the web proxy and the relay.
func (l *Connection) listen() error {
	var err error
	if l.page, err = net.Listen("tcp4", "127.0.0.1:0"); err != nil {
		return err
	}
	relayTCP, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		return err
	}
	relayUDP, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		relayTCP.Close()
		return err
	}
	l.turnTCP, l.turnUDP = relayTCP.Addr().String(), relayUDP.LocalAddr().String()

	key := turn.GenerateAuthKey(turnUser, turnRealm, l.secret)
	onlyTarget := func(_ net.Addr, peer net.IP) bool {
		ip, ok := netip.AddrFromSlice(peer)
		return ok && ip.Unmap() == l.target.Addr()
	}
	far := &farSide{l}
	l.turn, err = turn.NewServer(turn.ServerConfig{
		Realm: turnRealm,
		AuthHandler: func(r *turn.RequestAttributes) (string, []byte, bool) {
			return turnUser, key, r.Username == turnUser
		},
		PacketConnConfigs: []turn.PacketConnConfig{{PacketConn: relayUDP, RelayAddressGenerator: far, PermissionHandler: onlyTarget}},
		ListenerConfigs:   []turn.ListenerConfig{{Listener: relayTCP, RelayAddressGenerator: far, PermissionHandler: onlyTarget}},
	})
	if err != nil {
		relayTCP.Close()
		relayUDP.Close()
		return err
	}
	l.http = &http.Server{Handler: l.handler()}
	go l.http.Serve(l.page)
	return nil
}

// farSide gives the relay its sockets on the Tailscale network.
type farSide struct{ l *Connection }

func (f *farSide) Validate() error { return nil }

func (f *farSide) AllocatePacketConn(turn.AllocateListenerConfig) (net.PacketConn, net.Addr, error) {
	ip, _ := f.l.ts.TailscaleIPs()
	if !ip.IsValid() {
		return nil, nil, errors.New("not on the network yet")
	}
	c, err := f.l.ts.ListenPacket("udp4", netip.AddrPortFrom(ip, 0).String())
	if err != nil {
		return nil, nil, err
	}
	return c, c.LocalAddr(), nil
}

func (f *farSide) AllocateListener(turn.AllocateListenerConfig) (net.Listener, net.Addr, error) {
	return nil, nil, errors.ErrUnsupported
}

func (f *farSide) AllocateConn(turn.AllocateConnConfig) (net.Conn, error) {
	return nil, errors.ErrUnsupported
}

func (l *Connection) handler() http.Handler {
	origin := &url.URL{Scheme: "http", Host: l.target.String()}
	proxy := &httputil.ReverseProxy{
		// Limits, so that a computer that is off is told from a slow one: the web view would show the old screen for as long as it waits.
		Transport: &http.Transport{DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			ctx, cancel := context.WithTimeout(ctx, dialLimit)
			defer cancel()
			return l.ts.Dial(ctx, network, address)
		}, ResponseHeaderTimeout: answerLimit, MaxIdleConns: 8},
		Rewrite: func(r *httputil.ProxyRequest) {
			r.SetURL(origin)
			r.Out.Host = origin.Host
			r.Out.Header.Del("Accept-Encoding") // the page has to be readable to put the script in
			if r.In.Header.Get("Origin") != "" {
				r.Out.Header.Set("Origin", origin.String())
			}
			r.Out.Header.Del("Referer")
			hideCookie(r.Out)
		},
		ModifyResponse: addShim,
		ErrorHandler: func(w http.ResponseWriter, _ *http.Request, err error) {
			http.Error(w, "The computer did not answer: "+err.Error(), http.StatusBadGateway)
		},
	}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// The name check keeps web pages in the phone's own browser from reaching in under a name of theirs.
		if r.Host != l.page.Addr().String() {
			http.Error(w, "not here", http.StatusForbidden)
			return
		}
		if r.URL.Path == enterPath && l.isSecret(r.URL.Query().Get("k")) {
			http.SetCookie(w, &http.Cookie{Name: cookie, Value: l.secret, Path: "/", HttpOnly: true, SameSite: http.SameSiteStrictMode})
			w.Header().Set("Cache-Control", "no-store")
			http.Redirect(w, r, "/", http.StatusSeeOther)
			return
		}
		if c, err := r.Cookie(cookie); err != nil || !l.isSecret(c.Value) {
			http.Error(w, "not here", http.StatusForbidden)
			return
		}
		if r.URL.Path == shimPath {
			w.Header().Set("Content-Type", "text/javascript")
			w.Header().Set("Cache-Control", "no-store")
			io.WriteString(w, l.shim())
			return
		}
		proxy.ServeHTTP(w, r)
	})
}

func (l *Connection) isSecret(s string) bool {
	return subtle.ConstantTimeCompare([]byte(s), []byte(l.secret)) == 1
}

func hideCookie(r *http.Request) {
	all := r.Cookies()
	r.Header.Del("Cookie")
	for _, c := range all {
		if c.Name != cookie {
			r.AddCookie(c)
		}
	}
}

// shim makes every connection the page opens go by the relay on this phone.
func (l *Connection) shim() string {
	return fmt.Sprintf(`(() => {
  const Native = window.RTCPeerConnection;
  const servers = [{urls: ["turn:%s?transport=udp", "turn:%s?transport=tcp"], username: %q, credential: %q}];
  const by = c => ({...c, iceServers: servers, iceTransportPolicy: "relay"});
  window.RTCPeerConnection = class RTCPeerConnection extends Native {
    constructor(config, ...rest) { super(by(config), ...rest); }
    setConfiguration(config) { super.setConfiguration(by(config)); }
  };
})();
`, l.turnUDP, l.turnTCP, turnUser, l.secret)
}

// addShim puts the script in front of everything else in a page.
func addShim(r *http.Response) error {
	if !strings.HasPrefix(r.Header.Get("Content-Type"), "text/html") || r.Request.Method != http.MethodGet ||
		r.Header.Get("Content-Encoding") != "" {
		return nil
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, pageLimit+1))
	if err != nil {
		return err
	}
	if len(body) > pageLimit {
		return errors.New("the page is too large")
	}
	r.Body.Close()
	body = withShim(body)
	r.Body = io.NopCloser(bytes.NewReader(body))
	r.ContentLength = int64(len(body))
	r.Header.Set("Content-Length", strconv.Itoa(len(body)))
	return nil
}

func withShim(page []byte) []byte {
	tag := []byte(`<script src="` + shimPath + `"></script>`)
	at := 0
	low := bytes.ToLower(page)
	// After <head ...>, or else after the doctype, so that the page keeps its rendering mode.
	for _, open := range []string{"<head>", "<head ", "<!doctype"} {
		if i := bytes.Index(low, []byte(open)); i >= 0 {
			if end := bytes.IndexByte(page[i:], '>'); end >= 0 {
				at = i + end + 1
				break
			}
		}
	}
	out := make([]byte, 0, len(page)+len(tag))
	out = append(out, page[:at]...)
	out = append(out, tag...)
	return append(out, page[at:]...)
}
