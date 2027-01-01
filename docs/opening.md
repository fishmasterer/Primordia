# The ship's opening

What a player sees between picking **Begin in the Sea** at their Nest and their first swim: a ship comes out of the night,
takes them up, is shaken three times as it makes them over, and drops them into the pool in a clump of blocks with sea lanterns in it. **Begin on Land** has a scene of its own: `docs/land-opening.md`.

The ship is the Gloam's raider, three times as large and unarmed. In the story the Gloam didn't build these ships: they
took them with the Kiln, and this one is the Kiln's, older than that. The scene names nobody.

## Who does what

| Part | Where |
| --- | --- |
| The whole scene on one 70 second clock: ship, light, stone, views | `core/moment/Opening` |
| Which stretches are shown | `core/moment/Cut`: full 70 s, 59 s when the ship hangs over the Nest already (`docs/start-valley.md`, "The day it watches"), short 12 s, and 21 s in the player's own eyes for a Nest under a roof |
| Where the outside views stand, so no hill or tree is in the way | `core/moment/Spots` |
| The result, the clock, and keeping the player and Nest safe | `neoforge/moment/Openings` |
| What they carried | `neoforge/moment/LeftThings` (player attachment `primordia:left_things`) |
| The stone from outside, as whole blocks | `core/moment/FallenStone`, drawn by `OpeningArt` with the game's own block pictures |
| Playing any staged moment: view, bars, fades, held controls, skipping | `neoforge/client/moment/MomentPlayer` |
| Drawing and sounds | `OpeningArt`, `OpeningClient`, `OpeningMoment`, `ShipVoice` beside it |
| Pictures | `tools/art/make_opening.py` |

## The shots

| Second | What |
| --- | --- |
| 0 | By the Nest. The mouse still turns the view, and the ship is a star |
| 4.6 | The view goes up as the ship slides over |
| 14.7 | Its lights are on and the beam comes down; from outside, then close, the player rises |
| 19.1 | Their own eyes, looking down; what they carried falls back to the Nest; the door shuts |
| 25.5 | The ship moves off over the pool |
| 31.6, 34.9, 38.4 | It shudders, harder each time, and its lights go from amber to sea green |
| 42 | Inside: their hands go, the walls rush off, a port opens below. **The server makes them a Spawnling here** |
| 52 | The stone drops |
| 54.6 | The fall, from inside the stone |
| 60 | The splash; at 64 the stone cracks, and at 66.4 they swim |
| 66.5 | The PRIMORDIA logo puts itself together (`core/moment/Logo`), and goes at 70 |

## Rules

- The sea start itself is unchanged (`docs/tide-pool.md`). The server does it at second 42 whatever the client shows, so a
  scene that goes wrong can't lose anything. A client without the scene, or with it off, gets the sea start at once, and its things wait in the Nest just the same.
- Until second 66.4 nothing can hurt, target or use the player, and their Nest can't be broken.
- Everything but the Journal is put aside for the player. The first Nest they use with a land body gives it back; what
  doesn't fit drops beside them. It is kept with the player, so nobody else can take it and a broken Nest loses nothing.
- Holding Jump for a second skips to the splash. The hint shows after a key is pressed the first time, and from the start
  after that.
- Leaving in the middle finishes it, and so does stopping the server: they come back in the water. A crash before second 42
  has changed nothing, and the Nest offers the choice again. So does moving more than 6 blocks off before then, or leaving
  the dimension.
- Everyone within 256 blocks sees the ship. A friend who picks the sea at the same Nest, for the same length, before
  the player leaves the ground goes up with them and lands in the same pool. Nobody is taken who didn't choose it.
- If the pool is gone at second 42 they hatch on land at the Nest, with their things.

## Settings (client)

- The choice screen has a line under its two cards for how much is shown: full, short or off (`stagedMoments`). It goes for
  every staged moment.
- `screenShake` and vanilla's Damage Tilt calm the shaking; vanilla's Hide Lightning Flashes halves the white fades.

## Adding another moment

Implement `client/moment/Moment` and call `MomentPlayer.play`. `view` is asked for every frame, so it can follow an entity.
One that doesn't `holds()` leaves the controls and the HUD alone: give it a high `View.own` to only pull at the view. It
ends by itself when the player is hurt or opens a screen, or when `alive()` says that what it shows is gone.

Look at the scene with `xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClient -Pshots=opening`.
