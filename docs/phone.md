# Playing from a phone

Primordia Link, a small app on the owner's Mac, streams the game's picture and sound to a phone and brings the phone's touches
back. The picture is the app's business. The touches are the game's: `client/PhoneBridge` takes them as the game's own doings, so
a button on the phone is a key binding by name and not a pretend keyboard, and the game tells the phone which screen is up so that
the phone can show the buttons that fit.

Nothing here exists unless the game is started for it:

```
-Dprimordia.phone=47810                 the port to listen on, on this computer only (127.0.0.1)
-Dprimordia.phone.token=<secret>        optional: the first line must then be a hello with this token
```

With the property set the game also stops pausing when its window is not in front.

## The line

Plain TCP, UTF-8, one JSON object a line, both ways. One app at a time: a new connection takes the place of the old one. A line
over 8 KB is dropped, and so is one that makes no sense; a `t` that is not known is ignored, so either side may be newer.
`core/phone/PhoneWire` reads the phone's lines and clamps every number (`./gradlew phoneTests`).

### Phone to game

| Line | What it does |
| --- | --- |
| `{"t":"hello","v":1,"token":"…"}` | Says who is there. The game answers with its own hello and the state. |
| `{"t":"move","x":0.4,"y":1,"run":true}` | The left thumb: `x` to the right, `y` ahead, each -1 to 1. Sent about 20 times a second while held, and once with zeros on letting go. A stick not heard from for a second is let go. |
| `{"t":"look","dx":3.5,"dy":-1}` | Turns the view by that many degrees; `dy` above zero looks down. Only in the world. |
| `{"t":"key","id":"key.primordia.heavy","down":true}` | Presses or lets go a key binding, by the name Minecraft gives it. While a screen is up the press goes to the screen as that binding's key, so the inventory's button also shuts the inventory. |
| `{"t":"ptr","p":"down","x":0.5,"y":0.5,"b":0}` | A finger on a screen as the pointer: `p` is `down`, `move`, `up` or `cancel`, `x` and `y` are fractions of the picture, `b` is 0 for the left button and 1 for the right. |
| `{"t":"scroll","x":0.5,"y":0.5,"dx":0,"dy":1}` | The wheel, where the fingers are. In the world it changes the slot in hand. |
| `{"t":"text","s":"Rex"}` | Types into whatever has the caret. |
| `{"t":"press","code":257,"mods":0}` | A key that is no letter, by its GLFW code: Enter 257, Escape 256, Backspace 259, Tab 258, the arrows 262 to 265. Escape in the world opens the pause menu. Function keys are refused. |
| `{"t":"view","gui":3}` | The GUI scale the phone would like. |

### Game to phone

| Line | When |
| --- | --- |
| `{"t":"hello","v":1,"mod":"0.45.0","keys":[{"id":"key.jump","name":"Jump","cat":"Movement"},…]}` | After the phone's hello. `name` is in the game's own words, for the phone's buttons. |
| `{"t":"state","world":true,"screen":null,"kind":"world","ctx":"afoot","typing":false,"slot":0,"gui":{"w":427,"h":240}}` | After the hello and whenever any of it changes. |

`kind` is `world`, `title`, `pause`, `chat`, `wheel`, `editor`, `map`, `container` or `menu`, for the phone to pick its gestures
by. `ctx` says what the player is doing, as the controller's bindings tell it apart (`PrimordiaControlify`): `afoot`, `crew`,
`helm`, `power`, `walk` or `downed`. `typing` asks for the phone's keyboard.

## What is not done yet

- Holding the attack button to break a block needs the game's window to hold the mouse, as it does when it is in front.
- A binding with a modifier key counts as down only while that modifier is.
- The wheels open while their key is held: the app keeps the key down until the next touch.
- Hints still name keyboard keys. `PhoneBridge.connected()` is there for them to ask.
