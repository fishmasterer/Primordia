# The apexes' arenas

An apex you challenge is fought in an arena of its own: a private copy, about 100 blocks across, in a world made for it.
Drawings of each are in the project files under `arenas/`.

## The ground

`core/arena` works an arena out block by block with no world running.

- `ArenaPlan.of(land, seed)` is the whole of it. It takes 30 to 130 ms, and never changes once made, so chunks can be made
  from it on any thread. The same land and seed always give the same arena.
- The middle is at 0, 0. A height of 0 is where feet are on the arena's floor. Whoever builds it moves it to its place.
- It covers 88 blocks each way from the middle. The fight may use 50 (`RADIUS`); the rest is scenery that hides the edge.
- `palette()` and `number(x, y, z)` are the quick way to fill a chunk. Blocks are written as a command writes them,
  such as `jungle_log[axis=x]`.
- `ArenaLand.biome()` names the biome that gives an arena its sky, fog and leaf colours, in `worldgen/biome/arena_*.json`.
- `starts()`, `pack(i)` and `apex()` say where everyone stands. Players start side by side and look to -z.

| Land | Apex | What is in it |
| --- | --- | --- |
| `GROVE` | Vinefang Stalker | Spiked logs on ropes, snapjaws, vines up to a road of boughs |
| `LAKE` | Frostmane Colossus | Cracked ice, a snow shelf, ice pillars, hot pools |
| `CAVE` | Nightbellow | Stone teeth, light crystals, warm wind |
| `SHIP` | Wreckback | The tide, cannons, powder barrels, a mast |
| `MESA` | Redcrag Ravager | Rock stacks, boulders on the ledge, a mine cart round it |
| `TEMPLE` | Dunesting Tyrant | Stone floors, gongs, quicksand |
| `WOOD` | Rootcrown Hart | Root walls, hives, mushrooms to bounce on, the heart root |
| `FIELD` | Goldenreap | Wheat to hide in, scarecrows, a windmill, hay bales |
| `HOLLOW` | Miremother | Lily pads, gas vents, an old dam |
| `SAVANNA` | Sunmane | Dry grass, waterholes, shade under the high rock |
| `SLOPE` | Screeback | Stone fins, loose stone, boulder pens, a rope bridge |
| `CITY` | Tidecrown Elder | Currents, air columns, clams, columns. All of it is under water |

The windmill's sails are not blocks, because they turn: whoever runs the arena draws them round the thing's place.

The colosseums' fights have grounds made the same way, in a second world of the same kind (`docs/championships.md`). `ArenaLevel.is` is the apexes'
world alone, where a body and its weapons are held to the Creature stage. `ArenaLevel.borrowed` is either: nothing lives, follows or stays there. `ColosseumTests` lists who may ask for the first.

## Blows through plants

A small body's eyes are down in the wheat, so the attack button strikes through plants to whoever is behind, everywhere and not only in arenas
(`ThroughPlants`, `PlantBlows`). Through grass, ferns and the like it strikes anybody but friends and villagers. Through crops, flowers, saplings and sugar
cane outside an arena it strikes only who fights, so harvesting beside a herd hurts nobody. Walls still stop a blow, and the use button still goes to the plant.

## The things in it

`ArenaThing` is something the apex, the players and their companions can all use: what it is, where, how far it reaches,
which way it swings, and from how many players it is ready (`from`). Everything is there for a small group too, but spent
or shut. One player alone always has at least one of each kind.

### How they work

`ThingRule.of(kind)` is what a kind does: what sets it off, how long it warns, whom it takes, what it costs them, and when it can be used again.
No rule takes more than a tenth of the health the apex has for one player. The numbers have not been played with yet.

`ArenaWorks` runs the things of one arena with no world running. Whoever runs the arena tells it every tick who is where (`tick`), passes on
blows, shots and hands (`touch`) and roars, stamps and fire (`over`), and does what `Out` asks for: change a thing's blocks, strike somebody,
or do to somebody what a place does (`ThingRule.Zone`). The cap on what an apex can lose to things belongs to the arena, and so does sparing it
while it is being befriended.

In the world, `neoforge/arena/ArenaThings` does that: it is the `ArenaHandler` of every arena.

- `ThingBody` says which blocks of the plan a thing is made of. A blow or a click on one of them is a touch of the thing.
- What moves (`ThingBody.motion`) is taken out of the ground and drawn by a `ThingMover` as block displays: it swings, falls, topples or rolls
  while the thing warns, so it lands as it strikes. What comes back is put back as the plan has it, once nobody stands there.
- Red dust on the ground shows where something is about to strike. What can be used glints when a player is near.
- Companions use a thing by themselves when it would take the apex and none of their own side, and the apex when it would take one of them
  and not itself. They walk up to one that is up to 12 blocks off. Running into a thing is worth three blows.
- `dug` and `floored` are for an apex that goes under the ground; `slammed`, `roared` and `burned` are what the apex does to things.
  Every blow in `ApexMoves.shakes` is a slam, so an apex without a stomp still brings loose stone and snow down.
- What a thing takes from the apex has somebody to thank for it but no side it comes from, so armour and angles don't change it (`Arena.hurtApex`).

`ArenaThingGameTests` sets off everything in each of the twelve arenas and looks whether it is back as it was, and that the arena's apex dies its own death to the end. It then does it again
with each arena's own apex in the way, and looks at what each thing takes from it, whether it is dazed, and that all together stop at their share.

## Before the fight

`GateScreen` is the screen at the lair: everyone who goes in stands round a fire with the creatures they bring, before a gate of tusks with
the apex behind it. Players' names and the rings they stand in have their own colours; a creature's ring is dotted, in its owner's.

- It shows a `Gathering`, which the server fills for each player, and hands back `Answer`s. It decides nothing itself. `refresh` takes a newer one.
- `LairGround` says where everybody stands and where the view is. The fire, the tusks, the torches and the rings are drawn by the screen.
- `LairStage` is the ground they stand on, in the manner of the apex's own arena. It is made up for the picture and drawn far above the world
  (`LairStageView`), so what grows or slopes at the real lair doesn't matter. Everybody keeps their place while the screen is open.
- A reason why something can't be done is a key under `primordia.ui.gate.stop`.
- *What you know* lists `ArenaLand.kinds`, with `primordia.arena.thing.<kind>` and its `.tip`. What a tip says is what the thing must do.
- Closing the screen sends `LEAVE`. When everyone is ready the server closes it with no answer.
- `./gradlew runClient -Pshots=gate` takes its pictures; the release run has two of them.

## Adding one

1. Write its `lay` beside the others, with the brushes in `ArenaCanvas`, and add it to `ArenaLand`.
2. `./gradlew arenaTests` checks that everyone can stand, walk to each other and to the apex, and that the apex has room.

## The victory tune

Once an arena is won everyone has 30 seconds (`ArenaRules.WON`) before they are taken home, and a tune of the mod's own plays for them in the Music channel.
It starts when the apex's scene is over or skipped, or as soon as the apex has fallen or bowed if there is no scene. `VictoryTune.pick` takes the longest
of its three lengths (13, 17 and 23 seconds) that ends before they go. The server only says that it is won and how long is left (`ArenaWonPayload`);
`client/VictoryMusic` does the rest. Leaving early stops it. To change the tune, edit `tools/sounds/victory.py`. After a change to `WON`, a death's length or the scene's, `arenaTests` says if none fits any more.
