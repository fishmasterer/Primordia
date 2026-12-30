package link

import (
	"context"
	_ "embed"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/pion/webrtc/v4"
	"github.com/pion/webrtc/v4/pkg/media"
	"github.com/pion/webrtc/v4/pkg/media/ivfreader"
	"github.com/pion/webrtc/v4/pkg/media/oggreader"
	"tailscale.com/envknob"
	"tailscale.com/net/netns"
	"tailscale.com/tailcfg"
	"tailscale.com/tsnet"
	"tailscale.com/tstest/integration"
	"tailscale.com/tstest/integration/testcontrol"
	"tailscale.com/types/logger"
)

//go:embed testdata/page.html
var standInPage string

const inviteKey = "tskey-auth-test"

// network is a pretend Tailscale network on this computer: nothing here touches a real one.
func network(t *testing.T) (string, *testcontrol.Server) {
	netns.SetEnabled(false)
	control := &testcontrol.Server{
		DERPMap:        integration.RunDERPAndSTUN(t, logger.Discard, "127.0.0.1"),
		DNSConfig:      &tailcfg.DNSConfig{Proxied: true},
		MagicDNSDomain: "tail-scale.ts.net",
		RequireAuthKey: inviteKey,
		Logf:           logger.Discard,
	}
	control.HTTPTestServer = httptest.NewUnstartedServer(control)
	control.HTTPTestServer.Start()
	t.Cleanup(control.HTTPTestServer.Close)
	return control.HTTPTestServer.URL, control
}

// standInMac serves the page and a 720p60 picture with sound the way Primordia Link does, and returns its address.
func standInMac(t *testing.T, control string) string {
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	mac := &tsnet.Server{Dir: t.TempDir(), Hostname: "mac", ControlURL: control, AuthKey: inviteKey, Logf: logger.Discard, UserLogf: logger.Discard}
	t.Cleanup(func() { mac.Close() })
	st, err := mac.Up(ctx)
	if err != nil {
		t.Fatal(err)
	}
	ip := st.TailscaleIPs[0].String()
	udp, err := mac.ListenPacket("udp4", ip+":0")
	if err != nil {
		t.Fatal(err)
	}
	var settings webrtc.SettingEngine
	settings.SetICEUDPMux(webrtc.NewICEUDPMux(nil, udp))
	media := &webrtc.MediaEngine{}
	if err := media.RegisterDefaultCodecs(); err != nil {
		t.Fatal(err)
	}
	api := webrtc.NewAPI(webrtc.WithSettingEngine(settings), webrtc.WithMediaEngine(media))
	video, sound := testMedia(t)

	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if strings.Contains(r.Header.Get("Cookie"), cookie) {
			t.Error("the app's secret reached the computer")
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		io.WriteString(w, standInPage)
	})
	var mu sync.Mutex
	open := map[string]*webrtc.PeerConnection{}
	mux.HandleFunc("/api/offer", func(w http.ResponseWriter, r *http.Request) {
		if o := r.Header.Get("Origin"); o != "http://"+ip+":8081" { // Primordia Link checks it too
			t.Errorf("origin %q", o)
		}
		pc, err := offer(t, api, video, sound)
		if err != nil {
			t.Error(err)
			http.Error(w, err.Error(), 500)
			return
		}
		mu.Lock()
		defer mu.Unlock()
		id := strconv.Itoa(len(open))
		open[id] = pc
		json.NewEncoder(w).Encode(map[string]string{"id": id, "sdp": pc.LocalDescription().SDP})
	})
	mux.HandleFunc("/api/answer", func(w http.ResponseWriter, r *http.Request) {
		var a struct{ ID, SDP string }
		json.NewDecoder(r.Body).Decode(&a)
		mu.Lock()
		defer mu.Unlock()
		if err := open[a.ID].SetRemoteDescription(webrtc.SessionDescription{Type: webrtc.SDPTypeAnswer, SDP: a.SDP}); err != nil {
			t.Error(err)
		}
		io.WriteString(w, "{}")
	})
	ln, err := mac.Listen("tcp", ":8081")
	if err != nil {
		t.Fatal(err)
	}
	go http.Serve(ln, mux)
	return ip + ":8081"
}

func testMedia(t *testing.T) (video, sound string) {
	dir := t.TempDir()
	video, sound = filepath.Join(dir, "v.ivf"), filepath.Join(dir, "a.ogg")
	picture := "testsrc2=size=1280x720:rate=60"
	if own := os.Getenv("LINK_PICTURE"); own != "" && own != "none" { // an emulator without hardware help cannot take that much
		picture = "testsrc2=" + own
	}
	out, err := exec.Command("ffmpeg", "-loglevel", "error",
		"-f", "lavfi", "-i", picture, "-f", "lavfi", "-i", "sine=frequency=440",
		"-map", "0:v", "-t", "4", "-c:v", "libvpx", "-deadline", "realtime", "-cpu-used", "8", "-b:v", "6M", "-g", "60", video,
		"-map", "1:a", "-t", "4", "-c:a", "libopus", "-page_duration", "20000", sound).CombinedOutput()
	if err != nil {
		t.Skipf("no ffmpeg to make the test picture: %v %s", err, out)
	}
	return video, sound
}

func offer(t *testing.T, api *webrtc.API, video, sound string) (*webrtc.PeerConnection, error) {
	pc, err := api.NewPeerConnection(webrtc.Configuration{})
	if err != nil {
		return nil, err
	}
	t.Cleanup(func() { pc.Close() })
	v, _ := webrtc.NewTrackLocalStaticSample(webrtc.RTPCodecCapability{MimeType: webrtc.MimeTypeVP8}, "video", "game")
	a, _ := webrtc.NewTrackLocalStaticSample(webrtc.RTPCodecCapability{MimeType: webrtc.MimeTypeOpus}, "audio", "game")
	for _, track := range []webrtc.TrackLocal{v, a} {
		if _, err := pc.AddTrack(track); err != nil {
			return nil, err
		}
	}
	c, err := pc.CreateDataChannel("touch", nil)
	if err != nil {
		return nil, err
	}
	c.OnMessage(func(m webrtc.DataChannelMessage) { c.SendText(string(m.Data)) })
	connected, done := make(chan struct{}), make(chan struct{})
	var first, last sync.Once // it may lose the phone for a moment and connect again
	pc.OnConnectionStateChange(func(s webrtc.PeerConnectionState) {
		switch s {
		case webrtc.PeerConnectionStateConnected:
			first.Do(func() { close(connected) })
		case webrtc.PeerConnectionStateClosed, webrtc.PeerConnectionStateFailed:
			last.Do(func() { close(done) })
		}
	})
	sdp, err := pc.CreateOffer(nil)
	if err != nil {
		return nil, err
	}
	gathered := webrtc.GatheringCompletePromise(pc)
	if err := pc.SetLocalDescription(sdp); err != nil {
		return nil, err
	}
	<-gathered
	go func() {
		<-connected
		if os.Getenv("LINK_PICTURE") == "none" { // touches alone
			return
		}
		go loop(done, 0, sound, v, a, true)
		loop(done, frameTime(video), video, v, a, false)
	}()
	return pc, nil
}

func frameTime(ivf string) time.Duration {
	f, err := os.Open(ivf)
	if err != nil {
		return time.Second
	}
	defer f.Close()
	_, h, err := ivfreader.NewWith(f)
	if err != nil {
		return time.Second
	}
	return time.Second * time.Duration(h.TimebaseNumerator) / time.Duration(h.TimebaseDenominator)
}

func loop(done chan struct{}, frame time.Duration, path string, v, a *webrtc.TrackLocalStaticSample, isSound bool) {
	if isSound {
		frame = 20 * time.Millisecond
	}
	tick := time.NewTicker(frame)
	defer tick.Stop()
	for {
		f, err := os.Open(path)
		if err != nil {
			return
		}
		var next func() ([]byte, error)
		if isSound {
			r, _, err := oggreader.NewWith(f)
			if err != nil {
				return
			}
			next = func() ([]byte, error) { b, _, err := r.ParseNextPage(); return b, err }
		} else {
			r, _, err := ivfreader.NewWith(f)
			if err != nil {
				return
			}
			next = func() ([]byte, error) { b, _, err := r.ParseNextFrame(); return b, err }
		}
		for {
			data, err := next()
			if err != nil {
				break
			}
			select {
			case <-done:
				f.Close()
				return
			case <-tick.C:
			}
			if isSound {
				a.WriteSample(media.Sample{Data: data, Duration: frame})
			} else {
				v.WriteSample(media.Sample{Data: data, Duration: frame})
			}
		}
		f.Close()
	}
}

func waitFor(t *testing.T, l *Connection, want string) {
	t.Helper()
	for end := time.Now().Add(20 * time.Second); time.Now().Before(end); time.Sleep(50 * time.Millisecond) {
		if l.State() == want {
			return
		}
	}
	t.Fatalf("state is %q (%s), not %q", l.State(), l.Detail(), want)
}

type seen struct {
	State, Local, LocalAddress, Remote, Page string
	FPS, Mbps, AudioEnergy                   float64
	Width, AudioPackets, Trips               int
	TripMedian, TripWorst                    float64
	Lost, Packets                            int
}

func watch(t *testing.T, l *Connection, name string) seen {
	t.Helper()
	shot := ""
	if dir := os.Getenv("LINK_SHOTS"); dir != "" {
		shot = filepath.Join(dir, name+".png")
	}
	cmd := exec.Command("node", "testdata/watch.js", l.URL(), "8", shot)
	cmd.Stderr = os.Stderr
	out, err := cmd.Output()
	var missing *exec.Error
	if errors.As(err, &missing) {
		t.Skip("no node to run a browser with")
	}
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("%s: %s", name, out)
	var s seen
	if err := json.Unmarshal(out, &s); err != nil {
		t.Fatal(err)
	}
	if s.State != "connected" || s.Local != "relay" || s.Width != 1280 {
		t.Fatalf("no picture: %+v", s)
	}
	if s.AudioPackets < 200 || s.AudioEnergy == 0 {
		t.Errorf("no sound: %+v", s)
	}
	if s.Trips < 80 {
		t.Errorf("touches did not come back: %+v", s)
	}
	return s
}

func TestPictureSoundAndTouches(t *testing.T) {
	url, control := network(t)
	target := standInMac(t, url)
	l, err := Open(t.TempDir(), "friend", inviteKey, target, url, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	waitFor(t, l, StateReady)
	if s := watch(t, l, "direct"); s.FPS < 50 {
		t.Errorf("only %.0f frames a second", s.FPS)
	}
	if p := l.Path(); p != "direct" {
		t.Errorf("the path is %q", p)
	}
	control.SetExpireAllNodes(true)
	waitFor(t, l, StateRefused)
}

// On some mobile networks two phones cannot reach each other directly and all of it goes by Tailscale's relays.
func TestThroughTailscalesRelays(t *testing.T) {
	envknob.Setenv("TS_DEBUG_ALWAYS_USE_DERP", "true")
	defer envknob.Setenv("TS_DEBUG_ALWAYS_USE_DERP", "")
	url, _ := network(t)
	l, err := Open(t.TempDir(), "friend", inviteKey, standInMac(t, url), url, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	waitFor(t, l, StateReady)
	watch(t, l, "relayed")
	if p := l.Path(); p != "relayed" {
		t.Errorf("the path is %q", p)
	}
}

func TestIdentityIsKept(t *testing.T) {
	url, control := network(t)
	dir := t.TempDir()
	for i, key := range []string{inviteKey, ""} { // the second start has no invite any more
		l, err := Open(dir, "friend", key, "100.64.0.9:8081", url, nil)
		if err != nil {
			t.Fatal(err)
		}
		waitFor(t, l, StateReady)
		l.Close()
		control.RequireAuthKey = "" // the stand-in asks a known phone for its key again, the real network does not
		if n := len(control.AllNodes()); n != 1 {
			t.Errorf("start %d: %d phones on the network", i+1, n)
		}
	}
}

func TestBadInvite(t *testing.T) {
	url, _ := network(t)
	l, err := Open(t.TempDir(), "friend", "tskey-auth-wrong", "100.64.0.9:8081", url, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	waitFor(t, l, StateRefused)
}

func TestDoorsAreShutToOthers(t *testing.T) {
	url, _ := network(t)
	l, err := Open(t.TempDir(), "friend", inviteKey, "100.64.0.9:8081", url, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	base := "http://" + l.page.Addr().String()
	for _, path := range []string{"/", shimPath, enterPath, enterPath + "?k=wrong"} {
		r, err := http.Get(base + path)
		if err != nil {
			t.Fatal(err)
		}
		r.Body.Close()
		if r.StatusCode != http.StatusForbidden {
			t.Errorf("%s answered %d", path, r.StatusCode)
		}
	}
}

func TestSleepingComputerIsTold(t *testing.T) {
	url, _ := network(t)
	mac := &tsnet.Server{Dir: t.TempDir(), Hostname: "mac", ControlURL: url, AuthKey: inviteKey, Logf: logger.Discard, UserLogf: logger.Discard}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	st, err := mac.Up(ctx)
	if err != nil {
		t.Fatal(err)
	}
	mac.Close() // the network still knows it, and it no longer answers
	l, err := Open(t.TempDir(), "friend", inviteKey, st.TailscaleIPs[0].String()+":8081", url, nil)
	if err != nil {
		t.Fatal(err)
	}
	defer l.Close()
	for l.State() != StateReady {
		if ctx.Err() != nil {
			t.Fatal(l.State(), l.Detail())
		}
		time.Sleep(50 * time.Millisecond)
	}
	jar, _ := cookiejar.New(nil)
	start := time.Now()
	r, err := (&http.Client{Jar: jar, Timeout: time.Minute}).Get(l.URL())
	if err != nil {
		t.Fatal(err)
	}
	r.Body.Close()
	if took := time.Since(start); r.StatusCode != http.StatusBadGateway || took > dialLimit+5*time.Second {
		t.Errorf("answered %d after %v", r.StatusCode, took)
	}
}

func TestShimGoesFirst(t *testing.T) {
	tag := `<script src="` + shimPath + `"></script>`
	for page, want := range map[string]string{
		`<!DOCTYPE html><html><HEAD lang="x"><script>1</script>`: `<!DOCTYPE html><html><HEAD lang="x">` + tag + `<script>1</script>`,
		`<!doctype html><script>1</script>`:                      `<!doctype html>` + tag + `<script>1</script>`,
		`<script>1</script>`:                                     tag + `<script>1</script>`,
	} {
		if got := string(withShim([]byte(page))); got != want {
			t.Errorf("got %s", got)
		}
	}
}

func TestInterfaces(t *testing.T) {
	list, err := interfaces(`[{"name":"wlan0","index":3,"mtu":1500,"up":true,"addrs":["192.168.1.5/24","fe80::1/64"]}]`)
	if err != nil || len(list) != 1 {
		t.Fatal(list, err)
	}
	addrs, _ := list[0].Addrs()
	if len(addrs) != 2 || addrs[0].String() != "192.168.1.5/24" || !list[0].IsUp() {
		t.Errorf("%v", addrs)
	}
}

// TestServe is no test: it keeps the pretend network and the stand-in Mac up to try the app against, and says how to get there.
//
//	LINK_SERVE=10m LINK_PICTURE=size=320x180:rate=10 go test -run TestServe -v -timeout 0
func TestServe(t *testing.T) {
	long, err := time.ParseDuration(os.Getenv("LINK_SERVE"))
	if err != nil {
		t.Skip("only by hand")
	}
	url, control := network(t)
	target := standInMac(t, url)
	for _, r := range control.DERPMap.Regions {
		t.Logf("adb reverse tcp:%[1]d tcp:%[1]d", r.Nodes[0].DERPPort)
	}
	port := url[strings.LastIndex(url, ":")+1:]
	t.Logf("adb reverse tcp:%[1]s tcp:%[1]s", port)
	t.Logf("adb shell setprop debug.primordia.control %s", url)
	t.Logf(`adb shell am start -a android.intent.action.VIEW -d "'primordia://join?c=%s&k=%s&n=Mia'"`, target, inviteKey)
	for end := time.Now().Add(long); time.Now().Before(end); time.Sleep(time.Second) {
		if _, err := os.Stat(os.Getenv("LINK_EXPIRE")); err == nil {
			control.SetExpireAllNodes(true)
		}
	}
}
