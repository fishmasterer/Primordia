# The long sleep

What a player sees between picking **Begin on Land** at their Nest and their first steps: they lie down, the land closes over
them, a winter goes by, and they break out of the shell as a creature. The design with its pictures:
https://claude.ai/artifact/EgNNy52dZF47C21HGsKivV. It is the ship's opening's sister (`docs/opening.md`) and uses the same
scene player.

The light that runs in the roots is the amber of the ship and of the stone that falls. The scene names nobody.

## Who does what

| Part | Where |
| --- | --- |
| The whole scene on one 50 second clock: views, sky, snow, giant, hands, pushes | `core/moment/Sleep` |
| Where the outside view stands and the giant walks, by the land there is | `core/moment/SleepStage`; the world's ground: `neoforge/moment/SleepGround` |
| The shell: 0.1 block cubes, when each grows, and the seven leaves it falls open in | `core/moment/SleepShell` |
| The result, the clock, the pushes, and the young one of the herd | `neoforge/moment/Sleeps`; `Openings` keeps the player and Nest safe for both scenes |
| The view, the push key and the skip | `neoforge/client/moment/SleepMoment` |
| Shell, grass, snow, giant and sleeper in the world | `SleepArt`, `SleepLand` beside it |
| The sky: hour, star circles, winter fog | `SleepSky`, `SleepTimeMixin`, `SleepSkyMixin` |
| Inside: wall, shadow, hands | `SleepInside` |
| Sounds | `SleepClient`, `SleepVoice`; files from `tools/sounds/sleep.py` |
| Pictures | `tools/art/make_sleep.py` |

## The shots

| Second | What |
| --- | --- |
| 0 | Their own eyes sink to the Nest's rim |
| 2.8 | From beside; this view doesn't move again until 26. The day runs on into night |
| 7 | Grass climbs, roots close over them, the stars draw circles |
| 17 | Snow. A giant comes by, bends to the shell at 21 and goes on (see The giant's ground). The snow melts from 23.6 |
| 26 | Inside. Its shadow crosses the wall; the right hand changes at 28.4, the left at 31.4. **The server gives them their body at 26.5** |
| 36 | "Press Space to push": three pushes. A young one of the herd looks in after the second |
| 44 | The shell falls open; the young one jumps back and runs to its herd |
| 46.5 | The player has the controls; the PRIMORDIA logo has been putting itself together since 45 and shows until 49.6 |

The short cut (10 s) shows the roots closing, the left hand, one push and the morning. Under a roof the scene stays in the
player's own eyes and leaves out seconds 6 to 26.

## Rules

- The land start itself is unchanged: starter body, 100 DNA, and the player keeps everything they carry. A client without the
  scene, or with it off, gets it at once.
- They wake facing the start valley's great bones if those are within 160 blocks, or else the most open side.
- If nobody pushes for 8 seconds the shell breaks by itself, a crack at a time. Holding Jump for a second skips to that.
- Until second 46.5 nothing can hurt, target or use the player, and their Nest can't be broken.
- The night, the winter and the snow are only on the sleeper's screen. The world's clock, weather and blocks don't change.
- The young one is real: a new young one of the nearest herd of plant-eaters within 64 blocks. With no herd near, or no level
  ground before the Nest, only light comes in.
- When the shell opens, the young one jumps to dry ground (`Sleeps.wayOff`) and jumps no higher than a block for 7 seconds, so it stays
  under the logo. The first neighbours (`FirstNeighbours`) aren't sent until the player is out of the shell.
- While the logo shows, the rest of the screen stays hidden, and a message that comes then waits (`Moment.alone`). The sea opening
  does the same, and its last view turns to the side with the most open water (`Spots.under`).
- Everyone within 96 blocks sees the shell grow and fall open. A friend who picks land at the same Nest, for the same length,
  before second 16 sleeps under the same shell; each wakes when they push.
- Leaving in the middle finishes it: they come back hatched. A crash before second 26.5 has changed nothing, and the Nest
  offers the choice again. So does moving more than 6 blocks off before then, or leaving the dimension.

## The giant's ground

The giant walks on the real ground, with trees left out and water as the ice the scene draws. `SleepStage.find` looks for a way that
is level enough for its own feet at every half block, goes round the shell and passes in the picture. It tries the view the player wakes
to first. Where the land falls away there, the outside view turns as little as it must, or stands on the Nest's other side, or the
giant goes back the way it came. Where there is no room for all of it, a smaller one comes and stops nearer (0.75, 0.55 or 0.4
of its size). Where nothing at all will do, no giant is seen: its steps are heard and its shadow still crosses the wall.
`./gradlew runGameTestServer -PvalleySamples=giants:12` tries the ledges and Nest spots of twelve real seeds.

Look at the scene with `xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pshots=sleep`. Tests: `momentTests`,
`SleepGameTests`.
