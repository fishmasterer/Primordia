# The space stage's big moments

As a town's are ([city-moments.md](city-moments.md)), one size up. The design is `space-remaster/screens/moments/moments.md` in the project files.

The server decides who sees what and sends it. The player's game waits up to 20 seconds for a quiet moment, then plays the kind's scene. A kind
with no scene yet, or a player with staged moments off, gets its ring, its card and its sound over play.

- `core/moment/VoyageBeats` has each kind's times: how long the whole and the short version are, when the card comes, when the ring sets out and how far.
- `neoforge/voyage/VoyageMoments` sends one `VoyageMomentPayload` to each player who is there, after what it is of is saved.
- A scene that takes the view is offered through `CityMoments.offer`, so nothing hurts who watches it, for its length and only once.

| Kind | Sent from | Who | Whole version |
| --- | --- | --- | --- |
| `LANDING` | `Jumps.firstLanding` | Each player aboard who never landed on a planet | Always |
| `COLONY` | `Outposts.found` | Its founder, and members within 96 blocks | The founder, for the town's first |
| `LIFE` | `Climates.settle`, when the level rises | Members of each town with a colony there who are on the planet | The town's first Living planet. Below Living the view is left alone |
| `STAR` | `EmpireHails.gain`, `StarWars.peopleJoin` | Every member who is on. It takes the view only of who is in space, or where it was decided: on a world of that star, or of a star of whoever sold it. Others get the card | Where it was decided, on level ground, the first time for each way |
| `CEDED` | `EmpireHails.cede`, `StarWars.won` | Every member who is on. Only a card, one for all the stars given up at once | Never |
| `GREET` | `EmpireHails.meet`, at a town's first contact with an empire | Whoever spoke to it, and members near them. Over play, with no card | Never |
| `KILN` | `PlanetLife.rekindle` and `useWaymark`, once a town lights it, before the forge speaks | Whoever lit it, and members within 96 blocks. The town's others, and the first time ever everyone who is on, get a gold star in their sky (`KilnFlare`) | Always |
| `WOKEN` | `Kiln.use`, when the Kindling wakes one more of the Gloam's worlds, and `Kiln.finish` for whoever of the town wasn't there for the fifth | Members within 96 blocks of the ship. At the fifth the others get its card, whenever they are next on | The fifth. One to four play its last 3 seconds |
| `CROSSING` | `Warps`, as a drive starts to charge for a hop out of open space into the Gloam's, and as a ship comes out at one of their stars; `GloamPeace.struck` | Everyone in the ship's seats. Over play, with no card | Never |
| `HOME` | `HqFights.won` and `Homes.sign`, once it is saved | Every member who is on. All of it at that headquarters: within 96 blocks of the leader, or aboard a ship there. Elsewhere in space from second 4.5. Others get the card | Always |
| `RAID` | `ColonyThreats`, each second of a Gloam raid | Whoever is there for the fight: when they come, when a thief begins on the store, and when it is over. Over play, with a card the first time | Never |

## A star is won

`core/moment/StarBeats` has where everything is, for each way. For four seconds it shows where it was decided: a table, a banner on a square or
a circle round a fire (`StarFx`). Then `client/StarWonView` draws the star from above with the galaxy map's tools, over the whole screen: the ring
crosses it, each world it goes over raises a light in the town's colour, and ships come in the way that won it. In space, or after the first time,
only the last three seconds play. The payload's `extra` has the star's system, one ship of each side and the bodies; worlds the player's team hasn't
charted are sent without what they look like. Pictures: `-Pshots=star` from above, and with the city's own set where it was decided.

## An empire is won at its headquarters

`core/moment/HomeBeats` and `client/moment/HomeScene`. Up to 4.5 seconds it is in the leader's hall: over a table for a Partnership, from the leader's
own place for a Conquest, side by side for a Union. Then the star's own view and ring (`StarWonView`) with no card, and from 7.5 the headquarters from
outside, where a ring runs over it once more. Every place comes from the plan's spots (`LEADER`, `BERTH`, `GUN` and the `SEAT` box), so it plays at all
eight, stand-ins too. Who has no floor to stand on in a hall is left out. Where the land that far off isn't loaded the view outside comes closer, and with none
of it there the star stays. It looks as it did until the ring has passed (`StationView.hold`, `BannerTurn`).
Its home star passes through `EmpireHails.gain` too, which sends no `STAR` then (`HqFights.winning`). One destroyed under its white flag has no scene.

## An empire meets you, and has heard

What the first memory is worth (`StarMemory.firstMeeting`) says how its ships stand (`core/moment/GreetBeats`): at 12 or more they greet in the way the
town won, with crossed beams, ribbons of its own anthem or a lane of lamps. At 3 one comes forward and dips its nose, at 0 they wait, and from -3
their shields are up. `client/moment/Greeting` only draws them, so they take no part in a fight. It waits up to 90 seconds for the hail to end. Over a
planet one ship crosses the sky. A town that won no way, or had met the empire before, gets none.

## What each shows

- **First landing** (`LandingScene`): the ship settles on four lines of light and dust goes up, then they step out. The ship has landed already and is only
  drawn higher. The dust falls in clean arcs where there is no air (`core/fx/VoyageFx`). On Hush home hangs in the sky (`SkyBall.home`), always in the same place, and
  the card says so. Anywhere else the card says "Nobody from home has stood here."
- **First colony** (`ColonyScene`): the kit, a gold line up from it, and the vent in violet if the colony stands on one. From above, the ring and the first four
  plots in lines, and colonists who run to them. With no vent the card says "No vent here: it will only gather."
- **A living world** (`LifeScene`): the white ring from above, then the ground. The people and creatures in it are really there. Chunks near a colony turn first
  (`TerraChunks.refresh`), but in their own time, so the grass may come after the ring. A planet without air keeps its black sky: its clock stands at
  midnight, so a blue one would need its light and its creatures' day changed too.
- **Dull sound** (`client/ThinAir`): on a planet without air the world's sounds are dull until it is Living. Music, buttons and a scene's own sounds aren't.

Where no way round gives a clear view, or no ship is near, there is no scene: the card and the ring come over play. Nobody who comes to a
world after it came to life is shown it.

## A town lights the Kiln

`core/moment/KilnBeats` has its times and places: a hand on the hearth, the eight fires from 4 seconds, the column at 5.7, and from 8 the galaxy from
above (`client/GalaxyLitView`), where the light lights the pilot's way star by star. The server sets the eight fires at once and for good. The
player's own game shows each as coal until its second and puts it back however the scene ends. For a town that comes after another the fires sink, and leap up in
the town's colour. One of each ally whose ship is still in the fleet stands there, and at peace the Gloam's ships look on. The forge's voice waits for the scene,
or for its card where scenes are off (`VoyageMoment.then`).

## The way to the Kiln

`core/moment/CrossBeats`, drawn by `client/moment/CrossingScene` over play, and only a picture. At war the ally's ships that aren't beside the pilot yet come up
one after another as the drive charges, each on its own note; who has no ally sees and hears nothing. At a stop the real ones (`EmpireShips.guests`) fight. At
peace they turn back one by one, and at every star of the Gloam's their ships stand on both sides, turn their noses after the pilot and stay where they
are. When someone fires on the Gloam every eye there goes bright, and two seconds later they are gone.

## The Gloam's worlds wake

`core/moment/WakeBeats` and `client/WorldWokenView`, all of it over the whole screen: the beam, the white light that runs round the planet with green land behind
it (`MapBodies.changing`, `BallLook.woken`), and those woken before it, lit behind. The green is only the scene's: the galaxy map shows a planet as its recipe has it.

## The Gloam raid a colony

`core/moment/RaidBeats` and `client/moment/RaidScene`. The `GLOAM` ring runs in from 48 blocks, and the lamps go out with it. That is only in the player's own light
map (`RaidScene.dark`, read by `PlanetSkyEffects`): no block changes, 30% of the lamps' light is left and the night's own light is untouched. Raiders have
red eyes. When a thief hangs over the store, crates go up a red beam: eight stand for a quarter of the store. Beaten, it falls past the houses and the lamps
burn again one by one. If it got away with something, a low bell sounds and they stay out until the next dawn there, or 20 minutes at most.

## The shared frame

- **Two lights** beside a town's four, in `LightRing.Light`: `LIFE` is white, and `GLOAM` is dark red and the only one that runs inward. `RingPayload.run`
  takes either, so a ring over play needs nothing else.
- `client/moment/VoyageMoment` waits, draws the ring and the card, hides who is really there, fades and gives everything back. Hold Jump skips it.
- `client/moment/VoyageScene` is what one kind shows: a view, light, things made of blocks, and bodies from `VoyageMoment.body`.
- **Sounds**: 22, made by `tools/sounds/voyage_moments.py`, as `PrimordiaSounds.VOYAGE_*`.

**To add a moment**: a kind, last in `VoyageBeats.Kind`, with its times; a method in `VoyageMoments` that sends it; a case in
`VoyageMomentPayload.takesView` and in `VoyageMoment.card`; and its scene in `VoyageMoment.SCENES`.
