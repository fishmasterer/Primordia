// Package link is the part of the Android app that carries the phone page. It joins the owner's private Tailscale network from
// inside the app, with no phone-wide VPN, and offers the page of one computer on that network to the app's own web view:
//
//   - pages, scripts and web sockets through a small web proxy on this phone (127.0.0.1);
//   - picture, sound and touches (WebRTC, which is UDP) through a TURN relay on this phone, whose far side is a socket on the
//     Tailscale network. A script put in front of the page tells its RTCPeerConnection to use that relay and nothing else.
//
// The page itself needs no change. Both doors ask for a secret made anew at every start, so that no other app on the phone can use
// them, and the relay only talks to the one computer.
//
// The exported names keep to the types gomobile can carry over to Java.
package link

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net"
	"net/http"
	"net/netip"
	"os"
	"sync"
	"time"

	"github.com/pion/turn/v5"
	"tailscale.com/envknob"
	_ "tailscale.com/feature/androidbin" // names and interfaces under Android's app sandbox
	"tailscale.com/ipn"
	"tailscale.com/ipn/ipnstate"
	"tailscale.com/net/netmon"
	"tailscale.com/tsnet"
)

// What State says about the connection.
const (
	StateStarting = "starting" // joining the network
	StateReady    = "ready"    // joined; the page can be opened
	StateRefused  = "refused"  // the network does not know this phone: the invite is used up or has run out, or the owner removed it
	StateFailed   = "failed"   // something else, in the detail
)

// Phone is what the app knows and Go may not ask Android for.
type Phone interface {
	// Interfaces lists the phone's network interfaces as JSON: [{"name","index","mtu","up","loopback","addrs":["192.168.1.5/24"]}].
	Interfaces() string
	Log(line string)
}

// Connection is one connection to one computer.
type Connection struct {
	target netip.AddrPort
	secret string

	ts   *tsnet.Server
	http *http.Server
	turn *turn.Server
	page net.Listener

	turnUDP, turnTCP string

	ctx     context.Context
	stop    context.CancelFunc
	started chan struct{} // closed when the node has started or failed to: it must not be closed before

	mu     sync.Mutex
	state  string
	detail string
}

// Open starts joining the network and returns at once; State tells how it goes.
//
// dir keeps this phone's identity between starts. key is the invite's one-time key and is only used while dir holds no identity.
// target is the computer and port that serve the page, as an address on the network ("100.64.0.1:8081"). control is empty except
// in tests.
func Open(dir, name, key, target, control string, phone Phone) (*Connection, error) {
	at, err := netip.ParseAddrPort(target)
	if err != nil {
		return nil, errors.New("the invite does not name a computer")
	}
	if phone != nil {
		netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) { return interfaces(phone.Interfaces()) })
	}
	envknob.SetNoLogsNoSupport() // a friend's phone sends no logs to Tailscale
	// It still wants a folder for them, and stops the whole app if it finds none, as inside Android's sandbox.
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	os.Setenv("TS_LOGS_DIR", dir)

	l := &Connection{target: at, secret: random(), state: StateStarting, started: make(chan struct{})}
	l.ctx, l.stop = context.WithCancel(context.Background())
	logf := func(format string, args ...any) {}
	if phone != nil {
		logf = logTo(phone)
	}
	l.ts = &tsnet.Server{Dir: dir, Hostname: name, AuthKey: key, ControlURL: control, Logf: logf, UserLogf: logf}
	if err := l.listen(); err != nil {
		close(l.started)
		l.Close()
		return nil, err
	}
	go l.join()
	return l, nil
}

// URL is the page's address for the app's web view. It holds the secret: it is not to be shown or logged.
func (l *Connection) URL() string {
	return "http://" + l.page.Addr().String() + enterPath + "?k=" + l.secret
}

// State is one of the State constants.
func (l *Connection) State() string {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.state
}

// Detail says more about a failure, in the network's words.
func (l *Connection) Detail() string {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.detail
}

// NetworkChanged is to be called when the phone moves between Wi-Fi and mobile data, or goes offline: Android tells the app and not
// Go. name is the interface in use now ("wlan0"), empty for none.
func (l *Connection) NetworkChanged(name string) {
	defaultInterface(name)
	select {
	case <-l.started:
		l.lookAgain()
	default: // join does it once it has started
	}
}

func (l *Connection) lookAgain() {
	if sys := l.ts.Sys(); sys != nil {
		if m, ok := sys.NetMon.GetOK(); ok {
			m.InjectEvent()
		}
	}
}

// Path says how the picture travels: "direct", "relayed" (through Tailscale's own relays, which is slower) or "" when unknown.
func (l *Connection) Path() string {
	st := l.status()
	if st == nil {
		return ""
	}
	for _, p := range st.Peer {
		for _, ip := range p.TailscaleIPs {
			if ip == l.target.Addr() {
				if p.CurAddr != "" {
					return "direct"
				}
				if p.Relay != "" && p.Active {
					return "relayed"
				}
			}
		}
	}
	return ""
}

// Close ends the connection. This phone stays known to the network.
func (l *Connection) Close() {
	l.stop()
	if l.http != nil {
		l.http.Close()
	}
	if l.turn != nil {
		l.turn.Close()
	}
	<-l.started
	l.ts.Close()
}

func (l *Connection) status() *ipnstate.Status {
	lc, err := l.ts.LocalClient()
	if err != nil {
		return nil
	}
	ctx, cancel := context.WithTimeout(l.ctx, 3*time.Second)
	defer cancel()
	st, err := lc.Status(ctx)
	if err != nil {
		return nil
	}
	return st
}

func (l *Connection) set(state, detail string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.state, l.detail = state, detail
}

// join starts the node and then follows it for as long as the link lives, since the owner may remove this phone while it plays.
func (l *Connection) join() {
	err := l.ts.Start()
	close(l.started)
	if err != nil {
		l.set(StateFailed, err.Error())
		return
	}
	l.lookAgain() // the network may have come up while it started
	lc, err := l.ts.LocalClient()
	if err != nil {
		l.set(StateFailed, err.Error())
		return
	}
	for l.ctx.Err() == nil {
		w, err := lc.WatchIPNBus(l.ctx, ipn.NotifyInitialState)
		if err != nil {
			l.wait()
			continue
		}
		for {
			n, err := w.Next()
			if err != nil {
				break
			}
			if n.ErrMessage != nil {
				// Being offline does not come here: this is the network's own answer, such as a key that is not valid. It may
				// still come right, and Running says so then.
				l.set(StateRefused, *n.ErrMessage)
			}
			if n.State != nil {
				switch *n.State {
				case ipn.Running:
					l.set(StateReady, "")
				case ipn.NeedsLogin, ipn.NeedsMachineAuth:
					l.refusedUnlessJoining()
				}
			}
			// An address to log in at means that the key was not taken: nobody but the owner could use it.
			if n.BrowseToURL != nil && *n.BrowseToURL != "" {
				l.set(StateRefused, l.Detail())
			}
		}
		w.Close()
		l.wait()
	}
}

// refusedUnlessJoining tells the two meanings of "needs a login" apart: every first start passes through it for a moment, while a
// phone that was ready and falls back to it has been removed.
func (l *Connection) refusedUnlessJoining() {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.state == StateReady {
		l.state = StateRefused
	}
}

func (l *Connection) wait() {
	select {
	case <-l.ctx.Done():
	case <-time.After(time.Second):
	}
}

func random() string {
	b := make([]byte, 16)
	rand.Read(b) // never fails
	return hex.EncodeToString(b)
}

// interfaces reads what Phone.Interfaces gives.
func interfaces(text string) ([]netmon.Interface, error) {
	var list []struct {
		Name     string   `json:"name"`
		Index    int      `json:"index"`
		MTU      int      `json:"mtu"`
		Up       bool     `json:"up"`
		Loopback bool     `json:"loopback"`
		Addrs    []string `json:"addrs"`
	}
	if err := json.Unmarshal([]byte(text), &list); err != nil {
		return nil, err
	}
	out := make([]netmon.Interface, 0, len(list))
	for _, i := range list {
		flags := net.FlagMulticast
		if i.Up {
			flags |= net.FlagUp | net.FlagRunning
		}
		if i.Loopback {
			flags |= net.FlagLoopback
		}
		addrs := []net.Addr{} // not nil: nil would make netmon ask the system, which refuses
		for _, a := range i.Addrs {
			if p, err := netip.ParsePrefix(a); err == nil {
				addrs = append(addrs, &net.IPNet{IP: p.Addr().AsSlice(), Mask: net.CIDRMask(p.Bits(), p.Addr().BitLen())})
			}
		}
		out = append(out, netmon.Interface{
			Interface: &net.Interface{Index: i.Index, MTU: i.MTU, Name: i.Name, Flags: flags},
			AltAddrs:  addrs,
		})
	}
	return out, nil
}
