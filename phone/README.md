# Primordia on your phone

A Mac menu bar app, **Primordia Link**, streams the game window to a web page on your phone, inside your own Tailscale network.

- `mac/`: the Mac app (Swift)
- `web/`: the page the phone opens (plain HTML and JavaScript)
- `test/`: checks that run on the Mac with Google Chrome

## Build and run

Needs an Apple silicon Mac with macOS 14 or later, the Xcode command line tools, `cmake`, and Tailscale running.

Once per Mac, make the signing key that lets macOS keep the app's permissions across rebuilds:

```bash
phone/mac/signing-key.sh
```

```bash
phone/mac/build.sh
```

```bash
open "$HOME/Applications/Primordia Link.app"
```

The first build fetches and compiles two libraries into `mac/.deps/` (about 2 minutes). Nothing is installed on the Mac.

macOS asks for two permissions, both under System Settings > Privacy & Security:

- **Screen & System Audio Recording**: to capture the game's picture and sound
- **Accessibility**: to turn taps into mouse clicks

To work on everything except window capture and clicks without any permission, use an unsigned build with a built-in test picture:

```bash
phone/mac/build.sh --unsigned
```

```bash
open -n "phone/mac/.build/Primordia Link.app" --args --synthetic --web "$PWD/phone/web"
```

`--web` serves the page from the source folder, so page changes need no rebuild.

## On the phone

1. Install Tailscale and sign in to the same account as the Mac.
2. Open the address shown in the app's menu, and tap to start.
   If the phone says the server can't be found, use the number address from the menu instead, such as `http://100.x.y.z:8081/`.
3. Add it to the home screen from the browser's share or menu button.

Without HTTPS the address is the short name, such as `http://my-mac/`. Chrome refuses the full `ts.net` name over plain HTTP. If HTTPS certificates are turned on in the Tailscale admin console (DNS page), the app switches to `https://` and the full name by itself.

## How it works

| Part | Choice |
|---|---|
| Window | A Java process whose window title starts with "Minecraft", otherwise a test window |
| Capture | ScreenCaptureKit, up to 60 fps, scaled to fit 1280x720, with that app's sound |
| Encoding | Hardware H.264 (VideoToolbox, low-latency mode), Opus sound |
| Transport | WebRTC through [libdatachannel](https://github.com/paullouisageneau/libdatachannel), behind the `Transport` protocol |
| Reachability | Web server on 127.0.0.1, published with `tailscale serve` while the app runs. Media goes over UDP bound to the Tailscale address. Never `funnel` |

One phone at a time: a second one takes over from the first.

While a phone is connected, the app keeps the display awake and sets the built-in brightness to zero. The display must stay awake: macOS stops drawing windows when it sleeps. A small guard process restores the brightness and stops publishing if the app crashes.

### Messages

JSON over a WebRTC data channel, each with `"v": 1` and a type `"t"`. Unknown types are ignored.

| From the phone | Meaning |
|---|---|
| `tap` `x` `y` | Click there. 0 to 1 across the picture |
| `move` `dx` `dy` | Move the mouse by that share of the picture |
| `ping` `c` | Answered with `pong`. No message for 6 seconds ends the session |
| `report` | Phone-side numbers, written to the Mac's log |
| `bye` | The page is closing |

| From the Mac | Meaning |
|---|---|
| `source` `name` `test` | What is being streamed |
| `mac` | Capture and encoding numbers, once a second |
| `clicked` `x` `y` | Where a click landed in the test window |
| `tapFailed` `why` | `no-permission` or `covered` |
| `problem` `text` | Something to show the player |
| `replaced` | Another phone took over |

The log is `~/Library/Logs/Primordia Link.log`.

## Checks

Both open a small Chrome window with an empty profile. The app must be running for the first one; the second starts it itself and turns the screen dark three times.

```bash
node --experimental-websocket phone/test/check.mjs http://my-mac/ 15
```

```bash
phone/test/dark.sh http://my-mac/
```
