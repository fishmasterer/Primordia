# Playing with a creature in the editor

Spore's test drive: what the editor has besides walking the draft about and its six moves (`TestPen`, `EditorMood`). Nothing here costs DNA,
and only a postcard tells the server anything.

- **Dance** (Test, V): to one of four tunes, written as town anthems are (`core/anim/Dance`, `docs/anthem.md`), as loud as `anthemVolume` says. A step
  lasts 8 beats. Every body sways, hops and turns about; legs, arms, wings and details each add a step. One of it dances, or three side by side.
  Walking off ends the dance.
- **Young** (Test, Y): the draft at the size it hatches at (`BreedingRules.HATCHLING_SIZE`).
- **Picture** (P): the poses, dancing among them.
  - **Clip**: a GIF of it turning about once, 3 seconds and 480 wide, in the screenshots folder (`core/editor/Clip`). No sound.
  - **Postcard**: the middle of the picture on a map, 128 by 128 in the colours maps have (`core/editor/Postcard`), for one paper
    (`neoforge/goods/Postcards`). It is a locked vanilla map, so it is held, traded and hung in a frame as any other, and nothing of ours is saved.
    It says whose picture it is, past the server's text filter, and who it is from. One a minute for each player, because each is a map file in the
    world. The server checks the size and the colours. Server setting `postcards`.

Tested by `./gradlew coreTests` and `aPostcardTakesAPaper`.
