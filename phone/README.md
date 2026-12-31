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

`--dev` builds a separate signed test app that can run beside the installed one, on other ports. Each signing may ask for the keychain: choose Always Allow.

```bash
phone/mac/build.sh --dev
```

`--blind` builds an unsigned test copy that opens real games but streams a test picture, so it needs no permissions either. Start it with `PRIMORDIA_BLIND=1` and `--dev`.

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
| Window | The game from the "Primordia Phone" Prism instance, otherwise a Java window titled "Minecraft…". A test window with `--test-window` |
| Capture | ScreenCaptureKit, up to 60 fps, as many lines as the phone's screen has (960 to 1088, or 1200 to 1330; otherwise 1200) in the phone's own shape, because the least stretching on the phone makes every edge soft. With that game's sound. 720 or 540 lines on a weak link, or by choice on the phone |
| Encoding | Hardware H.264 (VideoToolbox, low-latency mode), Opus sound |
| Transport | WebRTC through [libdatachannel](https://github.com/paullouisageneau/libdatachannel), behind the `Transport` protocol |
| Reachability | Web server on 127.0.0.1, published by name with `tailscale serve` while the app runs, and on the Mac's Tailscale address (port 8081), where only Tailscale addresses get an answer. `serve` would hide which phone calls there. Media goes over UDP bound to the same address. Never `funnel` |

### Solo and the shared world

The start screen offers two ways to play:

- **Solo** opens that phone's own save, with its own worlds. The first phone to play alone gets the "Primordia Phone" instance; every other phone gets a folder in `~/Library/Application Support/Primordia Link/Solo Games/`.
- **Shared world** joins a world everybody shares. The first time it asks for a name (3 to 16 letters, digits or underscores). After that the name belongs to that phone and no other phone can use it. A phone that changes its name keeps the old one too.

The Mac knows a phone by its device in the Tailscale network, which stays the same until Tailscale is reinstalled or signed out there. The list is in `players.json` in the app's folder. **Players** in the Mac's menu can move a name and save to another phone, for a new or reinstalled one, or forget a name. Neither deletes a save. A phone that comes back within the 5 minutes finds its game still open.

Each shared player gets a game of their own on the Mac, with its own window, sound and line to the phone (`47810` + 1, 2, …), started with Java directly because Prism opens an instance only once. Each runs as a small app of its own (`Primordia.app` in its folder, made from `mac/launcher/java.c`), because macOS takes sound by app and every plain `java` counts as the same one. Their folders are in `~/Library/Application Support/Primordia Link/Shared Games/`. They take the mod from the Primordia Phone copy.

The world runs on a server that only this Mac can reach (`127.0.0.1:47700`), started by [`shared-world.sh`](../tools/shared-world/shared-world.sh) when somebody joins. It is backed up at each start, and saves and stops by itself after 5 minutes with nobody in. Set it up once, which means accepting Minecraft's EULA:

```bash
PRIMORDIA_SHARED_DIR="$HOME/Library/Application Support/Primordia Link/Shared World" tools/shared-world/shared-world.sh setup --mod <the mod's jar> --accept-eula
```

- A player stays in the world they picked. A solo game opens straight into its world: the one played last, or a new one, which `make-world.sh` makes with the shared world's server the first time. On the way out of a world (Save and Quit, Disconnect, a kick) the game closes and the phone is back at the start screen. The phone cannot reach the title screen, other worlds or servers. A game that somebody opened by hand on the Mac is left alone.
- Three can play at once, solo included. With three, every picture steps down to 720 lines. A fourth is told that the Mac is full.
- For two or more, Stage Manager has to be off: it shrinks every window but the one in front.

While a phone is connected, the app keeps the display awake and sets the built-in brightness to zero. The display must stay awake: macOS stops drawing windows when it sleeps. A small guard process restores the brightness and stops publishing if the app crashes.

### The game

The app plays a Prism Launcher instance named exactly **Primordia Phone**, so the phone has its own worlds. Make it by copying a working instance in Prism, without its saves.

- The game starts when a phone connects and closes a few minutes after the last one leaves (5 by default, in the menu). **Keep Game Running** turns that off. The shared world cannot pause, so the character stays in it until then, never longer than 5 minutes. The game is told at once when the phone goes quiet or is put away (`away` in `docs/phone.md`), and a game that knows the message keeps the player safe for as long as that. A page that plays sound can stay alive behind other apps for as long as it likes. So 6 seconds after it says that it is hidden the Mac ends the session, and a page whose picture has stopped for 8 seconds ends it itself.
- It is asked to quit normally, so Minecraft saves. Only a hung game is forced: a stronger request after 60 seconds, a kill after 150, both logged.
- A game you started yourself is never closed.

### Left running

- **Keep Screen Dark While Waiting** (on unless switched off) keeps the display on at brightness zero between sessions, on mains power, so the Mac neither sleeps nor locks itself. Using the Mac's own keyboard or trackpad brings the light back for two minutes. A locked Mac still plays, but at about 30 pictures a second, and the phone says so.
- **Start at Login** brings the app back after a restart, once someone has logged in.
- The Mac is kept awake on mains power. On battery it may sleep, and the menu and the phone say so.
- If Tailscale drops, the address is published again when it returns.

### Messages

JSON over a WebRTC data channel, each with `"v": 1` and a type `"t"`. Unknown types are ignored.

| From the phone | Meaning |
|---|---|
| `tap` `x` `y` | Click there. 0 to 1 across the picture |
| `move` `dx` `dy` | Move the mouse by that share of the picture |
| `ping` `c` | Answered with `pong`. No message for 6 seconds ends the session |
| `report` | Phone-side numbers, written to the Mac's log |
| `bye` | The page is closing |
| `stop` | Stop playing and close the game |
| `retry` | Try starting the game again |

| From the Mac | Meaning |
|---|---|
| `state` `state` `battery` | `starting`, `playing`, `closing`, `closed` or `failed` |
| `source` `name` `test` | What is being streamed |
| `mac` | Capture and encoding numbers, once a second |
| `clicked` `x` `y` | Where a click landed in the test window |
| `tapFailed` `why` | `no-permission` or `covered` |
| `problem` `text` | Something to show the player |
| `replaced` | Another phone took over |
| `bridge` `up` | Whether the game itself is listening (see Touch controls) |
| `game` `m` | A message from the game, passed on as it is |

From the phone, `game` `m` goes to the game the same way, and `quality` `max` caps the bitrate in bits a second.

### Bad connections

- **Buttons on the game's screens.** Back, Type and the crest stand in the black strips beside the picture. Without strips (under 32 points) they are small see-through chips on the picture that can be dragged; the place is kept with the control layout. A game that lists its own buttons (`busy` in the state) has the chips move clear of them, except those the player placed.
- **Picking a part.** While the state carries `card` (and the game's hello names it), a finger inside one of its rectangles is a tap there, in every layout.
- **Falling behind** (`Backlog.swift`). Twenty times a second the Mac sends a beat on a data channel of its own, `beat`, and the page sends it straight back. When one is 200 ms late the Mac makes no new pictures until the phone has caught up, so nothing piles up on the way. How the beats came back says whether the link got slower (the bitrate and the picture follow at once), was only gone for a moment, or simply got longer. The page asks for the channel with `beats` in its offer; an older page gets none.
- **Bitrate and size** (`Session.adapt`, `chooseLevel`). Strain takes the bitrate down once a second, calm brings it back. Auto and Sharp both go to a smaller picture when there is too little for the one they have, Sharp a little later, and go back up.
- **The sign.** "Weak connection" shows after two bad seconds and goes after four good ones (`judgeLink` in `app.js`).

The log is `~/Library/Logs/Primordia Link.log`.

### iPhones

Safari may refuse to start even a silent video without a tap (Low Power Mode does this), and then shows one still frame while everything else looks healthy. The page therefore starts picture and sound inside the first tap, and asks for another tap if that is refused.

### Touch controls

The mod listens on 127.0.0.1 port 47810 when it is started with `-Dprimordia.phone`, and takes walking, turning, buttons, touches and typing as JSON lines (`docs/phone.md`). The app adds that setting, and a random token kept in `~/Library/Application Support/Primordia Link/game-token`, to the "Primordia Phone" copy's own Java arguments just before Prism opens. `Bridge.swift` passes messages along and lets go of everything when the phone leaves or goes quiet for 2.5 seconds.

`web/controls.js` draws the controls in the manner of Minecraft's touch version (aim by crosshair or by tap, walk by stick or by arrows, movable keys; all art is our own) and picks them by what the game says is going on. Button places are in `PLACES`. With an older mod there is no bridge: the buttons stay hidden, a tap clicks and a drag moves the mouse.

### Art

`art.py` makes the page's pictures and fonts out of the mod's own. The app icons (`web/icon-*.png` and `mac/art/AppIcon.icns`) are finished pictures that it leaves alone. Run it again when those change. Everything is drawn at whole multiples of its pixels.

## Checks

Both open a small Chrome window with an empty profile. The app must be running for the first one; the second starts it itself and turns the screen dark three times.

```bash
node --experimental-websocket phone/test/check.mjs http://my-mac/ 15
```

```bash
phone/test/dark.sh http://my-mac/
```

**Who's playing** (`PlayLog.swift`, `PlayLogPage.swift`, `web/owner/players.html`). `/players` on the number address shows who is in now, each player's visits and time, what the world has counted about them (stage, level, generation, DNA, companions, apexes, their tribe and town once there are any), the world itself, and the latest deaths and goals from the server's log. While somebody has the page open, the app reads the saves it needs from copies, each at most once a minute; it never writes to the world. A line whose file or key isn't there is left out. It opens on this Mac and on devices ticked under **Devices That Can See It** in the menu; none are at first, and to all others it answers 404. Visits come from the shared server's own logs. It keeps only 7 old logs for a day, so three times a minute the app copies the visits that are over to `Shared Visits.jsonl` in its support folder, a line each (`{"from":…,"player":"…","to":…}`, in ms since 1970); solo games go to `Solo Visits.jsonl`. The font is Lexend, under the licence beside the page. The rules are tried by `test/playlog`, also on Linux:

```
swiftc phone/mac/Sources/PlayLog.swift phone/test/playlog/main.swift -o "$TMPDIR/playlog" && "$TMPDIR/playlog"
```

A Solo save is copied each time its game closes, to `~/Library/Application Support/Primordia Link/Solo Backups/<main, or the phone's folder>/solo-<date>.tar.gz`. The last five are kept (`SoloBackup.swift`, tried by `test/backup`). To put one back, close the game, move its `saves` folder aside and unpack the copy in its place.

While somebody plays Minecraft at the Mac itself, with a controller too, the screen stays on (`Screen.swift`, tried by `test/screen`).

These two need no app. The first plays on the touch controls with several fingers and checks every message; the second photographs every screen at phone sizes.

```bash
node --experimental-websocket phone/test/touch.mjs
node --experimental-websocket phone/test/aside.mjs
```

```bash
node --experimental-websocket phone/test/shots.mjs design picture-of-the-game.png
```

`players.sh` checks who gets which name and save, without opening a game. It needs `build.sh --blind` first, and takes a real phone's Tailscale address to check that one too.

```bash
phone/test/players.sh
```

`badlink.sh` shows the picture on a bad connection: suddenly slow, gone for four seconds, losing packets, far away, and over a relay to the other side of the world (`relay`, as measured to Australia). No game and no permissions are needed, only `build.sh --blind` first. It will not run while somebody is playing, and stops when somebody begins. `badlink.mjs` is the bad connection by itself.

```bash
phone/test/badlink.sh sharp slow stall lossy far
```

`test/backlog` checks the rule for holding the picture back:

```bash
swiftc phone/mac/Sources/Backlog.swift phone/test/backlog/main.swift -o "$TMPDIR/backlog" && "$TMPDIR/backlog"
swiftc phone/mac/Sources/Pace.swift phone/test/pace/main.swift -o "$TMPDIR/pace" && "$TMPDIR/pace"
```

`test/fence` checks when a player counts as having left the world:

```bash
swiftc phone/mac/Sources/Fence.swift phone/test/fence/main.swift -o "$TMPDIR/fence" && "$TMPDIR/fence"
```

`test/fake-game.py` stands in for the mod's side of the touch controls.
