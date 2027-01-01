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

With the property set the game also stops pausing when its window is not in front. When the phone goes away in the world, the pause menu comes up.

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
| `{"t":"ptr","p":"down","x":0.5,"y":0.5,"b":0}` | A finger, on a screen or in the world: `p` is `down`, `move`, `up` or `cancel`, `x` and `y` are fractions of the picture, `b` is 0 for one finger and 1 for the right button. See "A finger on a screen" and "A finger in the world". |
| `{"t":"scroll","x":0.5,"y":0.5,"dx":0,"dy":1}` | The wheel, where the fingers are. In the world it changes the slot in hand, or what the ship's belt tool or a battle's shape is set to. |
| `{"t":"text","s":"Rex"}` | Types into whatever has the caret. |
| `{"t":"press","code":257,"mods":0}` | A key that is no letter, by its GLFW code: Enter 257, Escape 256, Backspace 259, Tab 258, the arrows 262 to 265. Escape in the world opens the pause menu. Function keys are refused. |
| `{"t":"view","gui":3,"scheme":"tap","card":true}` | The GUI scale the phone would like (0 or left out: as it is), and how the world is played: `crosshair` (left out: this), `tap` or `dpad`. The scheme only picks the words of the hints: "press Use" for the crosshair, "tap it" for the other two. `card` says that the phone does what "The card" below asks; it holds until the phone's next hello. |
| `{"t":"away","on":true}` | The phone has dropped out though the app is still there; `false` when it is back. Send it as soon as the phone goes quiet: the game lets go of everything held and opens the pause menu, and the shared world keeps the player safe ([shared-world.md](shared-world.md)). The app's own line closing says the same. Only with `away` among the `caps`. |

### Game to phone

| Line | When |
| --- | --- |
| `{"t":"hello","v":1,"mod":"0.45.0","caps":["world_ptr","scheme","buttons","busy","card","dig","hold_use","away"],"keys":[{"id":"key.jump","name":"Jump","cat":"Movement"},…]}` | After the phone's hello. `caps` is what this game can do that an older one could not: `world_ptr`, a `ptr` in the world is a tap or a hold there; `scheme`, the `view` line's `scheme`; `buttons`, the state's `buttons`; `busy`, its `busy`; `card`, its `card`; `dig`, a `ptr`'s `held` and the `dig` line; `hold_use`, a tap hits a creature and a hold uses it (without it, the other way round). `name` is a short name for the phone's button, and the one the hints use. |
| `{"t":"state","world":true,"screen":null,"kind":"world","ctx":"afoot","typing":false,"slot":0,"gui":{"w":427,"h":240},"buttons":{"key.primordia.ability1":{"name":"Dance","on":true,"lit":true,"wait":3},…}}` | After the hello and whenever any of it changes. |

`kind` is `world`, `title`, `pause`, `chat`, `wheel`, `editor`, `map`, `container` or `menu`, for the phone to pick its gestures
by. `ctx` says what the player is doing, as the controller's bindings tell it apart (`PrimordiaControlify`): `afoot`, `crew`,
`helm`, `power`, `walk` or `downed`. `typing` asks for the phone's keyboard.

### Busy

`busy`, while a screen is up, is where it has something to tap: `[[x,y,w,h],…]` as fractions of the picture, at most 100, for the phone to keep its own buttons
off. It is sent again when the layout changes, four times a second at most. Widgets, a list's rows and a container's panel are found by themselves; a screen that
draws other places to tap says where through `client/Busy`. A widget that fills more than 0.6 of the picture is left out, and so is what stands in a scene, such
as a creature or a star.

### The card

`card`, in the world, is what lies over it to be touched: a Spawnling's two new parts to choose from, or Swap and Send to box when a new friend finds the
party full, `[[x,y,w,h],[x,y,w,h]]` as fractions of the picture, left out when there is no choice. The phone sends a finger that comes down in one as `ptr`, in every scheme, and keeps its own buttons, stick and look area off it.
A phone that does so says `"card":true` in its `view`; until then a Spawnling's choice is on two of its buttons as well.

### The buttons

`buttons`, while there is a player, has the keys whose job changes (`client/PhoneButtons`): the four abilities, Heavy, Style, Stance and Rear up (`key.primordia.lookout`, held: `on` while the body can, `lit` while it is up). `name` is what the button
says now; without it, its name from the hello. `on` is false while it does nothing, so it may be hidden or dim. `lit` marks the one that is asked for, or a mode
that is on, and is left out when false. `wait` is the seconds until it works again, left out at none. The HUD's own dials right of the hotbar are not drawn while
a phone is connected, so its buttons are the only place these show.

## A finger on a screen

The phone sends one finger as it is (`b` 0, at once), and the game tells what it means (`core/phone/Finger`, `client/Touch`):

- **A tap** clicks where the finger came down, when it is lifted. It finds a button up to 4 GUI pixels away, or 10 if nothing else took it.
- **A slide** turns the wheel over a list, and is a drag where a screen says so (`client/Slides`): maps, sliders, what turns, a stack between two slots.
- **A finger held still** shows what a mouse resting there would. The phone then sends `cancel` and a click with `b` 1. That is the right button, or a click
  with Shift on a screen whose `holdIsShift` is true. In the ship and vehicle editors it picks one more part, and takes nothing off.
- **Two fingers** are a drag with `b` 1, and a pinch is `scroll`.
- **Two quick taps on a slot** send the stack across.
- **In the creature editor** a drag takes hold of what the mouse would (`EditorScreen.clicked` decides for both, with more room round a handle for a finger),
  a swipe goes along the shelf, a slide up off it carries the part, and in the test pen one finger walks and a tap jumps.
  No clipping works the same under a finger; what is in the way is named beside it.
- `cancel` never clicks. With no finger down the pointer waits off the screen, so nothing looks pointed at.
- **A wheel** opens while its key is down. Slide to an order and lift, or tap the key and then tap the order.

A new screen needs nothing if it has buttons and lists. If something on it is dragged with the mouse, it implements `Slides`; if something is only on a
key, it needs a button too; what Shift does is also asked of `Touch.shift()`.

## A finger in the world

While `kind` is `world`, with `world_ptr` among the `caps` (`client/WorldTouch`), `down` and `up` is a tap, and a finger that stays is a hold, after 250 ms, or at
once if the phone has waited itself and says `"held":true` on the `down`. When the finger sets off before that, the phone sends `cancel` and then `look`; during a
hold, moves shift the spot. A phone that plays by the crosshair sends no `ptr` in the world. As in Bedrock:

| Under the finger | A tap | A hold |
| --- | --- | --- |
| Your own or your team's creature, a teammate, anybody's pet, tribe and town kin | nothing | what there is to do with it, once; else eats or draws what is in the hand |
| A monster | hits it | the same, else hits it |
| Any other creature, person or player | hits it | the same as your own, and never hits |
| A block, a boat, a stand, a frame, or nothing | uses it, or places on it | eats or draws what is in the hand; else breaks it |

Food counts only while the player can eat it, and a bow only with an arrow. On open air, or a block out of reach, a hold uses any other item that does something.

A tap on grass or a flower goes to a Nest, a chest, a door or the like behind it, if there is one within reach. A hold still breaks the plant.
A foe behind the plant comes first: the tap strikes it (`docs/arenas.md`, "Blows through plants").

The Bone Whistle and the Survey Lens are for pointing, so a tap and a hold both use them on whatever is under the finger, once, up to their own range, and hit
nothing. The server looks along the player's eyes for them: the game sends it the turn towards the finger before each such use and the turn back after it, and
`phone/FingerLook` has the head follow at once.

In Creative the first block goes 500 ms later than that, and a finger lifted before then does nothing. A phone that has sent `held` is told how the
breaking goes: `{"t":"dig","p":0.35}`, from 0 to 1, at most once a tick and only when it changes. 1 is a block broken, and 0 none being broken.

With `scheme` `tap` or `dpad` the crosshair isn't drawn, except where something is still aimed by it: aboard a ship, in a battle, with a creature's shots or
a blow by sides, and with a bow, a trident or a building plan in hand.
It also shows while the button of an ability, Heavy, Style or Attack is down and for a second after, as those go where the player looks.

## The compass

On a phone the compass strip of the planets ([small-finds.md](small-finds.md#the-compass)) is at the top of the screen everywhere but at a ship's helm, in the
Deep and in a battle (`client/CompassHud`). In an apex's arena it fades out while the apex's health bar is up, and comes back when the fight is over. It is drawn one screen pixel larger for each of its pixels. The game tells the server that a phone is there
(`PhoneHerePayload`), and `phone/PhoneCompass` says once a second what is on the strip off the planets:

- **The next goal**: in the Creature stage what the Goal Scent would lead to, in the Tribe stage the nearest rival not yet won, in a town the nearest city met
  and not held. It stays at the strip's end when it is behind you, and its name and distance stand under the strip until you look at another mark.
- **Home**: the town, the Totem and the Nest, one mark for those within 32 blocks of each other.
- **Your ship** and your town's wrecks in this world, your teammates, and the mate a Spawnling called.

The exact way is for phones only: with a mouse and keys the Goal Scent stays rough, as playtests asked. The pause menu on a phone shows the coordinates, and
touching them keeps them under the strip (client setting `phoneCoordinates`). `planetCompass` turns the whole strip off.

## Words

Hints name the phone's buttons and fingers while a phone is there (`core/phone/TouchWords`, `mixin/ClientLanguageMixin`): clicks become taps by rule, and
`assets/primordia/touch_words.json` has the lines that need words of their own, by their key in the lang file (`<key>#tap` for the tap schemes only) and the
buttons' short names (`label:<key binding>`). `./gradlew phoneTests` goes over every line of the lang file and fails on one that still names a key or the mouse.

## What is not done yet

- A binding with a modifier key counts as down only while that modifier is.
