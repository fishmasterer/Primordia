# The body is the first tool

With no tool in hand, a player's body does a tool's work by its parts: claws dig, jaws gnaw, blades cut, horns and clubs break stone. Before
this a bare body had only strong jaws and digging claws to be faster with, and got nothing from stone.

## Which part does what

A part file names it in an optional list, `"work": ["earth", "stone"]`. It reaches the client with the rest of the file, and every tier
of a part does what its first does. An unknown word is reported on loading and left out.

| Work | Blocks | Parts |
| --- | --- | --- |
| `earth` | `minecraft:mineable/shovel` | `arm_claw`, `arm_raptor`, `leg_talon`, `leg_raptor`, `aerial_talons`, `lithic_maw`, `scoria_grinder` |
| `wood` | `minecraft:mineable/axe` | Every mouth that bites: `mouth_crusher`, `mouth_fangs`, `mouth_gape`, `mouth_grin`, `mouth_mandibles`, `mouth_petals`, `mouth_ring`, `mouth_river_jaws`, `mouth_stag_jaws`, `mouth_tendrils`. And `abyssal_jaws`, `mycel_snare` |
| `plants` | `minecraft:mineable/hoe`, `leaves`, `crops`, `sword_efficient`, `wool`, vines, glow lichen and cobweb | `arm_scythe`, `arm_edge`, `tail_blade` |
| `stone` | `minecraft:mineable/pickaxe` | `arm_breaker`, `golem_fists`, `detail_tail_club`, `horns_ram`, `horns_goat`, `ravager_horns`, `horn_single`, `detail_horns`, `mouth_tusks`, `mammoth_tusks`, `mammoth_horn`, `lithic_maw`, `scoria_grinder` |

`BodyWorkTests` fails if a part that digs has no `earth`, or a mouth that bites no `wood`.

## The rules

| Rule | Where | Balance guard |
| --- | --- | --- |
| A body is as fast as Minecraft's tool of its part's tier: I wood (2), II stone (4), III and IV iron (6). The best part for the work counts | `core/work/BodyWork.of`, `speed` | More parts are no faster, and nothing passes iron, so diamond tools and Efficiency are worth making |
| The older bonuses stay: up to twice as fast with strong jaws, four times on earth with the dig ability | `BodyWork.mineSpeed` | The better of the two counts, never both. Nobody is slower than before. Parts that dig start at stone on earth, as they always did |
| A body gets what a stone pickaxe would from stone, at any tier, and what needs a shovel or shears from the rest (snowballs, string) | `BodyWork.harvests`, `neoforge/form/BareWork.harvest` | Nothing in `minecraft:incorrect_for_stone_tool`: gold, redstone, diamond and obsidian need a crafted pickaxe. No Silk Touch, no Fortune |
| A tool in hand does the work itself, at 70% without arms. Anything that is no tool (food, a block) counts as an empty hand | `BareWork.holdsTool` | The same as before |
| Each block costs 0.02 exhaustion on top of Minecraft's 0.005 | `BodyWork.EXHAUSTION`, `BareWork.broke` | Not in Creative, not for what breaks at a touch, and not if a claim or anything else stopped the break |

Only a player on land with a creature's body has any of it: not before hatching, and not a Spawnling. Companions and kin work by their jobs.

Moves that take many blocks at once (burrowing, a boring wagon) ask `BlockEvent.BreakEvent` for each. That costs no hunger, because `BareWork`
only counts the block the player last began to break by hand. That block is kept in memory and never saved.

## What a player sees

- **The editor's panel** has a line for each work the body does ("Earth: stone shovel"), and the whole sentence when pointed at. They come from
  `core/editor/BodyReading.work`, written by `client/editor/Plays`. Pointing at a part shows what it would change.
- **The Journal**: the page Working without tools (`body_work`, Creature, Nest and tools).
- **The body moves** as with a pickaxe, axe or shovel (`client/UsesHands.bare`, [holding.md](holding.md)): with its arms if the part is an arm,
  with its head if it is a mouth or horns. A tail or a foot has no movement for it yet, and blades keep their own cut.

## Trying it

Test menu, Your creature, **Working without tools**. `/primordia test blocks` sets out more blocks.

Tests: `./gradlew bodyWorkTests`, and `./gradlew runGameTestServer -PgameTests=<names of the tests in BodyWorkGameTests>`.
