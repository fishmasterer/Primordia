# Moving on foot, on ladders and in the water

Gliding, and skidding on water at the end of one, has its own page (`gliding.md`). A gallop, a slide and a pounce change how fast a body goes; the rest is look and feel, on each player's own game.

- **Leaning** (`core/anim/Carriage`): a running body leans into turns, dips its nose as it sets off and sits back as it stops. `CreatureRig.lean` is
  turned about the ground by the renderer, and `CreatureRig.pose` puts the feet where they then stay on it. Companions and wild creatures do it too;
  apexes and anyone in the middle of a blow don't, so that tells read as before.
- **Running** (`core/anim/Flow`): how fast a leg's own length lets it go decides between a walk, a run and, on four legs, a gallop, so a tall body strolls at a
  speed at which a small one sprints. A running foot is down for about a third of the step, the back bends and stretches, and the shoulders rise as the hips push.
- **Walking:** on four legs each foot comes down by itself (hind, then front, side by side), hips and shoulders sink in turn, the body rolls over the leg it stands
  on, and head and tail nod and sway after. A walk is a few long steps rather than many short ones.
- **Follow-through** (`Flow.Moves`): the neck turns first, then the shoulders, the root of the tail and its tip, each on a slower spring than the one before, and
  they swing past the middle before they settle. A landing presses the body down and throws it back up; folded wings and ears hang loose on the same springs.
  Apexes are sculpted and keep their own way of moving (`free` 0).
- **Feet hold the body up evenly** (`CreatureRig.walkingCrouch`): it sinks the same all through a step, and a foot at the end of a long stride comes up on its
  toes. It must never sink for each foot as it lands: that made the back twitch.
- **Feet keep clear of one another** (`core/anim/FootLanes`; Sky, 31 Dec 2026): feet that would swing past one another on one side go in two lanes, one nearer the
  middle and one further out, and those that share a lane swing together and stand a foot's length and a bit apart along the body. `CreatureLook.stand` measures the drawn
  feet once, when the look is made, and tells the rig (`CreatureRig.stand`). The shift never changes, so feet on the ground stay put. Where two feet abreast would stand
  too wide they are drawn smaller, down to 0.6, and where feet pass one another their toes are held together (`CreatureLook.TOES_IN`), so the legs go down under the body
  and not out to the sides (Sky, 1 Jan 2027: wide raptor legs look funny). With lanes a drawn knee stands over its foot, and feet follow only a fifth of the body's curve and heading in a turn.
  With more than four legs every other one on a side swings together, as an insect's do (`GaitPlanner`). Ways, hitboxes, speed and reach know nothing of it, and
  apexes keep their sculpted stance.
- `./gradlew footClearTests` walks every kind of leg on many bodies through 18 acts and counts how often a foot is more than half a pixel into another leg: 45% of the time before, 0.8% now, and 0.07% on home bodies with four legs.
  What is left is crowded: four or five pairs of big mixed legs on a short body, or huge webbed feet on a tiny one. `FootClearTests` tells how to list them and how to print one body.
- **Backing up:** the legs step backwards (`RigAnimator.Move.ahead`).
- **Climbing:** on a ladder or a vine a player's body turns to it, tips up and walks up it (`CreatureRig.hang`), steps down coming down, and holds still when it
  does. A body that stands upright tips less. Players only: creatures keep what they did.
- **At the surface** a swimmer that bobs out of the water for up to 8 ticks swims on. A real leap (0.25 blocks a tick) is still a leap.
- **Steps:** the view eases up a step with the body (`client/StepView`), up to a whole block for long legs. `smoothSteps` in `primordia-client.toml` turns it off.
- **Momentum** (`core/companion/Momentum`, `client/MomentumFeel`): a body keeps more of its speed from tick to tick the heavier it is, so a small one starts, turns
  and stops at once and a giant takes half a second, turns wide and runs on for a block. Nobody's top speed changes, but for a gallop: on four legs a straight
  sprint of two seconds becomes 12% faster, for eight seconds at most, and a sharp turn or a blow ends it. For two seconds after a blow given or taken, while sneaking,
  or at an edge once you let go, every body moves as sharply as Minecraft's player. `momentum` in `primordia-client.toml` turns it off. Each game moves its own
  player, so nothing is sent.
- **Ledges** (`core/companion/Scramble`, `client/ScrambleFeel`): sprint or jump at a ledge up to two blocks high (less for a small body) and the body goes up its face
  and on, as fast as it came. In a sprint, facing it squarely, it rears up its own length before the wall, so that its head never goes into it. Many legs are the quickest. Fences, walls, gates and bars still keep it in or out, sneaking or letting go stops it, and falling fast
  it can't hold on, so it is no way out of a fall. `scramble` in `primordia-client.toml` turns it off. Others see it from how the body rises, so nothing is sent.
- **Slide and pounce** (`core/companion/Pounce`, `client/PounceFeel`): Sneak while sprinting drops the body into a slide of three or four blocks, about twice as far
  without legs, that steers only a little and never leaves an edge. Jump out of it, or out of a crouch held a third of a second with forward down, pounces five or six blocks along
  the ground; four legs go furthest and heavy bodies least far. It hurts nobody and dodges nothing, and a crouch with a block in hand stays a crouch. `pounce` in
  `primordia-client.toml` turns both off. Others see a slide from a crouched body going faster than any can sneak, so nothing is sent.
  Two techniques of Running ([skills](skills.md), "Techniques") change them: with Long slide at 50 a slide goes half again as far, and with Slide spring at 250 a pounce out of a slide goes 1.3 times as far. One out of a crouch stays as it is.
- **Running leap** (`core/companion/RunningLeap`, `client/LeapFeel`): a technique of Running at 100. A jump after a second of sprinting gets a push along of 0.25 blocks a tick, once, in the first tick off the ground. Not with a pounce,
  in water, on a ladder, riding, gliding or flying. Your own game does it and nothing is sent.
- **Wall catch** (`core/companion/WallCatch`, `client/WallFeel`): a technique of Claws and jaws at 150 ([skills](skills.md), "Techniques"). In the air and on its way down, a body that presses against a wall solid from its feet to its head stops and hangs there, for three
  seconds at most. Jump leaps off, half a block a tick away and a little more up, and Sneak lets go. Once in the air, and again after each leap. It can't catch one in a long fall, falling faster than 0.9 blocks a tick. While it hangs, Jump is neither the wings' nor a
  jump pack's. `wallCatch` in `primordia-client.toml` turns it off. Your game tells the server once (`CaughtWallPayload`), which forgets the fall, once a second at most. Minecraft's kick for flying never comes of it: that asks for air all round the body, and for four seconds of it.
  There is no pose for it yet.
- **The numbers** of momentum, the slide and the pounce are in `data/primordia/movement_tuning.json` (`core/companion/MoveTuning` says what each is), read on
  `/reload` and sent to every player.
- **Jump** (`core/companion/JumpGrace`): pressed up to 4 ticks after walking off an edge or before landing, it still jumps. With wings or a Jump Pack only the
  first 2 ticks off an edge count, and a press before landing stays a wingbeat or the pack's. Not in creative, where a second press is for flying.

`./gradlew moveTests` tests the rules; `./gradlew movePreview -Pout=/tmp/move.png` draws bodies on the move, and a folder makes a film; with `-Dledge=2` for its JVM they go over a ledge instead, and with `-Dpounce=true` they slide and pounce.
