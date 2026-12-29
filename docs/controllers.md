# Controllers and splitscreen

Controllers work through [Controlify](https://modrinth.com/mod/controlify) (3.0 or later for 1.21.1), which is optional. The
buttons are in `docs/glossary.md`; the code is `compat/controlify`.

## Splitscreen: each window its own controller

Splitscreen is a game for each player, side by side on one computer. Controlify alone lets every window follow whichever
controller was pressed last, and none that isn't in front. Primordia changes that while two or more of its windows are open:

1. Start every window with Primordia and Controlify in it.
2. Click a window and press a button on the controller that is to play there. A message says the window has it.
3. Do the same in the next window. All of them now listen at once, whichever is in front.

- **Wrong window?** Click the right one, then hold both sticks in for two seconds.
- **Unplugged?** The window waits for the same controller and takes it back, or takes a free one you press.
- **One window left?** It goes back to following any controller.
- **Off:** `ownController = false` in `config/primordia-client.toml`.

How it works: every window locks a small file for itself and one for its controller in the system's temporary folder
(`core/pad/PadSeats`), so no two can hold the same one, and a crash leaves nothing behind. `core/pad/PadShare` has the rules,
`SplitPads` applies them, and `ControlifyMixin` asks before Controlify changes controller. Controllers are told apart by
where they are plugged in, or by Controlify's id if the system doesn't say.

## Rules for new screens

- A screen of plain widgets works by itself. One that handles clicks or the wheel itself needs a line in `PrimordiaControlify`:
  `pointer(X.class)`, or a processor of its own. `PadTests` fails without it.
- Nothing may need a letter key: put it on a button or on the action wheel (`ActionWheelScreen`).
- Typing: Controlify brings its keys up for a focused `EditBox`, and `PadTyping` for one clicked with the pointer. A screen that
  reads `charTyped` itself has to ask for them, as `JournalScreenProcessor` does.
- Details behind Shift: `PadKeys.details()` in the world, where sneaking shows them. On a screen `Screen.hasShiftDown()` is
  enough: Controlify answers it for the left stick, held in.
- A key that does another job in some mode gets a binding of its own for it, with its own context, as Walk mode's do.
- Name keys with `KeyMapping.getTranslatedKeyMessage()` or `Component.keybind`, never as text; in a slot's corner use `PadKeys.cap`.
- It has to fit 320 by 240, the smallest a window's GUI gets.
- A finger on a phone plays it too: what is dragged with the mouse says so through `Slides`, and a hint that names a key or the mouse needs words for
  touch when the rules don't give any ([phone.md](phone.md), "A finger on a screen").
