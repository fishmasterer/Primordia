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
| `graze` | None: it is eating, not breaking (below) | `mouth_grazer`, `mouth_muzzle`, `mouth_horn_beak`, `mammoth_tusks` |

Beaks, bills, snouts, filters, the proboscis, the siphon and the Fungal Maw eat plants too, but seeds, roots, water plants, nectar and fungi, not grass.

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

## Moves on blocks

A player's Lunge or Heavy move, made while they look at a block in reach that its own part works on, does that work too. The move, its wait and its
cost are the same. The block is chosen as the key is pressed and worked on as the blow lands. `core/work/WorkMoves` says which blocks go,
`neoforge/form/WorkStrikes` breaks them.

| Work | By | Tier I / II / III and IV | What it leaves alone |
| --- | --- | --- | --- |
| Fell (`wood`) | Lunge with any biting mouth, Gore Sweep with stag jaws, on a log | 4 / 8 / 16 logs: the one that is hit and those of the same wood above it, from the foot up | Anything but a grown tree, where only the one log goes. A tree has leaves that grew there (not `persistent`) at its highest log, and nothing built beside its logs (`Works.built`, as for the Saw). Huge fungi have no leaves, so they go log by log |
| Crack (`stone`) | Charge, Hammer, Gore Sweep or Tail Slam of a part that breaks stone | The block that is hit and 2 / 4 / 6 more that touch it | Any other block: ore beside plain stone stays, and an ore takes only the same ore. Nothing with a block entity (furnaces, spawners, a Town Hall) |
| Sweep (`plants`) | Cleave, Double Swipe or Tail Slam of a part that cuts plants, on a ripe crop | A row of 3 / 5 / 7 across the player's way | Unripe crops and other kinds. Each is planted again from what it gave (`PackSkills.reap`, as the Gatherer does) |

- **Which Heavy move.** A body has one Heavy move at a time, and the first in `HeavyMoves.ORDER` is often not the one for the block: stout legs stomp
  before horns charge. So out of a fight (`ApexPowers.calm`, 5 seconds after a blow), a block is worked on by the first of the body's Heavy moves whose
  part is for it. In a fight, or at any other block, the move is the usual one.
  The HUD names that move over its key while they look at the block (`PlayerHeavy.atBlock`, five times a second, `HeavyOnBlockPayload`): the server
  tells it, so that the name is always the move that comes.
- **A Lunge that fells** ends at the tree and has its whole wait. A miss gives half of it back, and felling is no miss.
- **Every block** is broken as by hand (`BareWork.take`): `BlockEvent.BreakEvent` is asked for each, so claims hold, and it drops what a bare body gets. Each
  costs 0.02 exhaustion on top of Minecraft's 0.005, crops too. If the block that was hit may not go, none do.
- **Not** with a tool in hand, in Creative, as a Spawnling, or with a creature in the way.
- Moves of claws have no work of their own on earth, Crunch is no player's move, and mob powers (stone fists have one) do nothing to blocks.

## A tall body

A body 2 blocks tall or more, as drawn and standing (`BodyFit.height`; the hitbox stops at 1.8), takes one more block when it breaks one by its own work: the one
above, if it is for the same work, no harder, and the body gets what it drops (`BodyWork.takesAbove`). Not for what breaks at a touch, nor anything with a block entity,
and never a third. It goes at the end of the tick, when the first is gone: a door's halves broken at once would drop two doors.

## Grazing

With an empty main hand, a hungry player with a grazing mouth holds right-click on a grass block, short or tall grass, a fern or leaves (`core/work/Grazing`, `neoforge/form/Grazes`).

| Rule | Balance guard |
| --- | --- |
| A mouthful takes 32 ticks, as eating does, and gives 1 food and 0.1 saturation | An empty bar takes 32 seconds, and hardly any of it lasts. Bread is 5 food and 6 saturation in the same time |
| A grass block becomes dirt. Plants and leaves are gone and drop nothing | The land runs out. Sheep do the same |
| No DNA, no instinct and no skill: it never goes through `Forms.finishEating` or `Forms.ate` | It is no way to grow |
| Only when hungry, and where the player may break the block | Claims are asked as for a break |

A held button sends a click every four ticks, and the server counts those. A pause of more than 10 ticks or another block begins again. Nobody's game sends anything new. What is in
the other hand is used as ever, so a raised shield stops it. A body without its fleece has its Shed grass first. Cave gardens and sea plants are meals of their own (`CaveMeals`, `SeaMeals`).

## Moves that only ask

Moves that take many blocks at once (burrowing, a boring wagon) ask `BlockEvent.BreakEvent` for each. That costs no hunger, because `BareWork`
only counts the block the player last began to break by hand. That block is kept in memory and never saved.

## What a player sees

- **The editor's panel** has a line for each work the body does ("Earth: stone shovel"), and the whole sentence when pointed at. They come from
  `core/editor/BodyReading.work`, written by `client/editor/Plays`. Pointing at a part shows what it would change. A body that grazes has a line for it, and how to do it when pointed at.
- **The Journal**: the page Working without tools (`body_work`, Creature, Nest and tools).
- **The body moves** as with a pickaxe, axe or shovel (`client/UsesHands.bare`, [holding.md](holding.md)): with its arms if the part is an arm,
  with its head if it is a mouth or horns. A tail or a foot has no movement for it yet, and blades keep their own cut.
- **Grazing**: the head goes down as in eating, in the player's own game only. Everybody hears it and sees bits fly.

## Trying it

Test menu, Your creature, **Working without tools** and **Work moves and grazing**. `/primordia test blocks` sets out more blocks, and
`/primordia test work <jaws, mower or tall>` gives a body and a tree, stone and wheat for it.

Tests: `./gradlew bodyWorkTests`, and `./gradlew runGameTestServer -PgameTests=<names of the tests in BodyWorkGameTests>`.
