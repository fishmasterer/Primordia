# The Android app for friends

`android/` is a small app that opens the phone page of the owner's Mac ([phone.md](phone.md)) on a friend's phone, from anywhere.
The friend installs one file and taps an invite. There is no Tailscale account, no second app and no phone-wide VPN.

## How it works

`link/` (Go) joins the owner's Tailscale network from inside the app, through Tailscale's own `tsnet` library, and opens two doors
on the phone itself (127.0.0.1):

- a web proxy, which carries the page, its scripts and web sockets;
- a TURN relay, which carries the picture, the sound and the touches. They are WebRTC, which is UDP and does not go through a web
  proxy. A script that the proxy puts in front of the page makes every `RTCPeerConnection` use this relay and nothing else.

The page needs no change. Both doors ask for a secret made anew at each start, and the relay only talks to the one computer.
`app/` (Java) is one web view: its own start page (`assets/start`) until the phone is connected, the phone page after that.

What the page may rely on: the browser's name ends in `PrimordiaApp/1`, sound may start without a tap, and the phone's Back button
arrives as a `primordia-back` event on `window`, which leaves the app unless the page calls `preventDefault()`.

What the computer has to do: offer its Tailscale address (100.x) among its WebRTC candidates, on the UDP ports 47820 to 47839, which the rule below lets through.

## Invites

`primordia://join?c=<address>:8081&k=<key>&n=<friend's name>`, or a web address with the same fields after a `#`. The key is a
Tailscale auth key: **not ephemeral**, pre-approved, with the tag `tag:primordia-friend`. After the first start the phone has an
identity of its own and no longer needs the key. A key is either for one friend (not reusable), or shared by a few (reusable, with a
short expiry): then anyone the link reaches can join until the key expires or is revoked.

`join/index.html` is the page an invite link opens: it offers the app, asks for the friend's name and hands both to the app. The
invite stays after the `#`, which browsers do not send, so the page's server never sees the key. The same page with
`#make&c=<address>:8081` turns a key into such a link. `build-join.sh <signed apk> <folder>` puts the page and the app together for
any static web host.

The network's rules decide what a friend's phone reaches. Tailscale's starting rules let every device reach every other, so the
rule for `*` has to become one for the owner's own devices first:

```
"tagOwners": {"tag:primordia-friend": ["autogroup:admin"]},
"grants": [
  {"src": ["autogroup:member"], "dst": ["*"], "ip": ["*"]},
  {"src": ["tag:primordia-friend"], "dst": ["<the Mac's 100.x address>"], "ip": ["tcp:8081", "udp:47820-47839"]},
],
```

To take a phone out, remove it (`primordia-<name>`) from the list of machines. If its key is shared, revoke the key first, or the
phone can join again. Revoking a key does not remove phones that have joined.

## Building and testing

```
cd android
./build-link.sh                          # Go half; needs Go, a JDK, ANDROID_HOME and ANDROID_NDK_HOME
../gradlew -p . assembleDebug            # the app, with the address of a test network settable
../gradlew -p . testDebugUnitTest        # reading invites
cd link && go test ./...                 # a pretend Tailscale network, a stand-in Mac and a real browser (ffmpeg, node, playwright)
```

`LINK_SERVE=10m go test -run TestServe -v -timeout 0` keeps the pretend network up and prints how to join it from an emulator.

A release is `assembleRelease` with `PRIMORDIA_KEYSTORE` and `PRIMORDIA_KEYSTORE_PASSWORD` set. Every update has to be signed with the
same key, or phones refuse it.

An emulator without hardware help is too slow to judge the picture by; `LINK_PICTURE=none` tries the touches alone. Android 11's own
first web view (83) finds no network from an app built for Android 11 or later. The app asks for an update below version 90.

The start page is loaded from a file, so web views newer than that emulator's refuse it what they refuse any file page, such as reading
a canvas's pixels. Open `app/src/main/assets/start/index.html` in a current Chromium and call `show("welcome", "")` after changing it.
