# Moving on foot, on ladders and in the water

Gliding, and skidding on water at the end of one, has its own page (`gliding.md`). None of this changes how fast or how high a body goes: it is look and feel, on each player's own game.

- **Leaning** (`core/anim/Carriage`): a running body leans into turns, dips its nose as it sets off and sits back as it stops. `CreatureRig.lean` is
  turned about the ground by the renderer, and `CreatureRig.pose` puts the feet where they then stay on it. Companions and wild creatures do it too;
  apexes and anyone in the middle of a blow don't, so that tells read as before.
- **Backing up:** the legs step backwards (`RigAnimator.Move.ahead`).
- **Climbing:** on a ladder or a vine a player's body turns to it, tips up and walks up it (`CreatureRig.hang`), steps down coming down, and holds still when it
  does. A body that stands upright tips less. Players only: creatures keep what they did.
- **At the surface** a swimmer that bobs out of the water for up to 8 ticks swims on. A real leap (0.25 blocks a tick) is still a leap.
- **Steps:** the view eases up a step with the body (`client/StepView`), up to a whole block for long legs. `smoothSteps` in `primordia-client.toml` turns it off.
- **Jump** (`core/companion/JumpGrace`): pressed up to 4 ticks after walking off an edge or before landing, it still jumps. With wings or a Jump Pack only the
  first 2 ticks off an edge count, and a press before landing stays a wingbeat or the pack's. Not in creative, where a second press is for flying.

`./gradlew moveTests` tests the rules; `./gradlew movePreview -Pout=/tmp/move.png` draws before and now side by side, and a folder makes a film.
