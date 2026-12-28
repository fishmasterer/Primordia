# How troops move in a fight

Every troop fights with the parts its line grows. A part has a **way of fighting** (`FightStyle`), and a troop's parts together give
it a **kit** (`FightStyle.Kit`): how it stands and guards, its blows, its shots, and how big it does all of it.

| Part | Stands ready | Strikes | On its guard |
| --- | --- | --- | --- |
| Shield | low, the shield spread | rams it forward and up | low, the shield tipped over its face |
| Horn | head down, horn level | draws back, thrusts, tosses up | turns the horn across |
| Tusk | scrapes the ground | dips to one side and rips up | lowers its head |
| Jaws | mouth ajar, looking about | gapes as it rears, snaps and wrenches | half open, turned aside |
| Tail club | side-on, tail swaying | whirls right round and brings the club over | turns its flank |
| Pincers | opening and shutting | opens wide, clamps and drags back | shut before it |
| Hackles | stalks low, back bristling | crouches and leaps | arches up |
| Hump | scrapes the ground | puts its shoulder in | shoulder first |
| Crest | tall, crest up | pecks and is off to the side | leans away |

| Part | Shoots |
| --- | --- |
| Quills | turns its flank, rattles them and flicks its hips |
| Throat sac | fills it as the head goes back, spits it empty |
| Trunk | holds it out, very still, and is thrown back |
| Vents | bows until they point at the foe, and shakes |

The tables give the plainest move of each part. Each has three to eight (`FightBlow`), such as a horn's thrust, sweep, hook, stab
down and lance, or a club's whirl, low sweep, slam, overhead, uppercut and backward thrust. The great ones are known from tier 4, and to
the rare lines. One with no such part fights by its role.

Each is one of five kinds, which is what the blow does ([battle-ai.md](battle-ai.md)): `quick`, `sweep`, `heavy`, `shove` or `hold` in `FightStyle`. The fight says
which kind it makes, and `FightMoves` picks an animation of that kind. So a new blow must do what it looks like.

Whatever its part, every troop can also stomp with its front feet, kick with its hind legs and barge with its shoulder
(`FightStyle.BODILY`), about half as often as each blow of its own part. A part that has its own stamp or barge keeps that one.

## Every troop its own way

Two of the same troop side by side seldom do the same thing. `FightMoves` picks, from each one's own seed:

- the blow of the kind it makes, another than last time if there is one, its side, its force, and how much of the warning goes to drawing back;
- how it stands, guards, fidgets, takes a hit, cheers and falls (`FightGestures`).

Short-legged bodies strike from below more often and long-legged ones rear up more often. The land a troop comes from lends it a
bearing, a tempo and a favourite cheer (`FightAccent`). Each tier moves a little bigger, and the rare lines with a mantle bigger again.

## Sides

A blow is drawn back to the side it comes from, over the head, to either flank or low, and lands from there; a guard is held to the same side
(`Side`, `FightMoves.aimed`). A blade is swung from the arm. `BoutPreview sides out.png species@troop` draws all four.

## Timing

The fight has the timing, never the animation. `FieldBattle` tells how long a blow is warned of (`Phase.TELL`); 50 to 72% of that is
drawing back, the rest is the blow, and the pose of the hit is reached in the tick it lands. Nothing here changes when a blow can be dodged.
A shot is drawn back for 10 ticks before it flies, taken from the wait since the last one. `Phase.GUARD` is shown while a troop is on
its guard, and is sent again as `FightMoves.JOLT` or `JOLT_AGAIN` when it takes a blow.

## A blow that lands

What a blow does to the bodies is drawn by each client from one small message (`BlowPayload`, sent to players within 64 blocks). It moves
nobody on the server, so it can't change who wins. `core/battle/Impact` says how hard it is, `client/BlowsClient` shows it.

| Moment | What is seen and heard |
| --- | --- |
| A blow lands | The struck body is thrown back 0.06 to 0.5 blocks, further by a bigger striker or a harder blow, and walks back into its place (`Shove`). Both hold still for two ticks, three when it takes 15% of the health or more. One that is winding up is never held, so its own blow still lands when it is seen to |
| What flies off | Chips of the struck body in its own colours, and dust under a hard blow. No troop turns red on a battlefield, hurt or dead |
| What is heard | The part that struck (`Thud`), or a glance off a shell; bone when it was open. Deeper for bigger bodies. No cry of pain. Beyond 8 blocks at most three blows a tick are heard |
| A guard | The parry sound and a few sparks. The guard is pushed half as far, the striker reels |
| A charge | The target is thrown half a block and lies there, up to four beside it are pushed, a ring of dust, and a thud heard 48 blocks off. A charge that runs onto spikes or shields throws the charger instead |
| A blow broken off, or a guard broken | The one it lands on reels, with the sound of a stagger |
| A blow that is stepped away from | Only the swish of it, close by |
| A fall | Thrown the way the blow went, this one for real. The dead lie as they fell until the battle ends ([knock-outs.md](knock-outs.md)) |

## Where it is

- `FightPose`: a pose, as numbers that are shares of the body's size, so that every species does the same thing.
- `FightStyle`: the poses. **To add a part**, add a style with how it stands, guards and charges and its blows, and name the part
  in `marks`. **To add a blow**, add it to its style. No two blows of one troop may look alike.
- `FightMoves`: plays them, on each client, from the synced phase. `CreatureRig` moves body and legs, `CreatureLook` head and tail,
  `TroopMotion` the bones of the parts, and the renderer turns the whole body (`CreatureRig.spin`, `keel`).
- Far off, one shared drawing for each key (`MeshLod.fightframe`) stands for everyone who looks alike.

`./gradlew troopMoveTests` checks the timing, and that on every kind of body no part covers an eye, sinks into the ground or comes
loose, and that neighbours differ. `./gradlew troopMovesPreview --args="sheet out.png 60 3:2:1 wallwarden great_maul"` draws the moves,
and `"blows out.png 60 3:2:1 great_maul"` each attack of one troop.
