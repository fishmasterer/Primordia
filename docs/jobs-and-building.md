# Creature jobs and building

Added after 0.11.10 as groundwork for the Tribe stage: creatures take standing jobs, and builders put up
blueprints block by block with their owner's materials.

## Playing it

- **Give a job:** sneak + right-click one of your creatures with the Bone Whistle for a wheel of
  the work its body can do. In the pack, builders, haulers and guards work; gatherers and hunters start once they live
  at a Nest (docs/nest.md, "Roles"). Haulers and guards work around the spot where they stood when you set it.
  The whistle's Stay order pauses any job; Follow or Hunt lets it carry on.
- **Plan a building:** craft **Building Plans** (2 paper, a bone and charcoal). Sneak + right-click the air to pick a
  blueprint, then right-click a block: the building goes there with its front (door) facing you. Green sparkles
  mark its corners. Right-click the air to see your open plans; sneak + right-click a block to cancel the nearest.
- **Materials:** put the blocks in a chest or barrel within 8 blocks of the spot you clicked. Builders take one item
  per block. If the chests run out, the builders wait and you get a message (at most once a minute) saying what's
  missing. If the owner has a group stockpile (off-screen groups) within 128 blocks, its MATERIALS pay for any
  block the chests can't, 1 unit a block. Creative players build for free.
- When a town building is first finished, the wild trees within 5 blocks of its plot come down (`TownClearing`), so a town in a wood
  reads as a town. Only on the town's own land, never on another building's plot, and a tree planted there later stays.
- Builders clear what's in the way (it drops as items), place solid blocks bottom up, and put torches, doors and
  ladders in last. They never break bedrock-like blocks or anything with a block entity (chests, furnaces).
  At the end they check the whole building once more and redo anything broken meanwhile.
- **Haulers** pick up dropped items within 8 to 20 blocks of their post (sharper senses see further) and empty
  their load into chests or barrels within 6 blocks of it. Bigger bodies carry more.
- **Guards** stay within 12 blocks of their post and attack hostile mobs (not creepers) that come close.
- Stronger, faster bodies build faster: from about one block a second for a starter down to 6 ticks a block.

Up to 3 builders work one order, and each owner can have 8 open orders. Builders serve their owner's orders and
those of allies (team, species, settlement), so species- and settlement-owned creatures can build too.

## Damage and moving (tribe huts and town buildings)

- **Damage:** every 10 seconds a finished hut or town building is checked against its real blocks. Any missing block
  reopens its work order and the builders patch it. With a quarter or more gone (`TribeHuts.WRECKED_SHARE`) it stops
  working or counting until it is repaired (`HutPlan.damaged`, `TownBuilding.Placed.damaged`).
- **Moving a hut:** the chief sneak-uses an empty hand on the hut, twice. `TribeHuts.packUp` takes its blocks down,
  drops its effect and hands back a paid Hut Stake (same hut, style and facing) that stakes for no food.
- **Moving a town building:** the leader or a steward sneak-uses the Town Blueprint on it, twice.
  `TownBuildings.packUp` takes it down, frees the plot and sets the blueprint's `PACKED` component: placing that kind
  again is free. The Unity Spire can't be moved.
- A moved building goes up as a repair, so first-build rewards (DNA, the citizens' thanks) aren't paid twice. A settlement's
  finished work orders are never pruned: each is the record of where a standing building is.

## Your own designs (town buildings)

As in Spore, where a player designs a city's buildings, a town can raise its buildings to a design of its own
(`core/civ/OwnPlan`, `neoforge/civ/OwnPlans`).

- **Copy one:** build it by hand on a plot of the town (7 x 7), stand on the plot, open the Town Blueprint's card (right-click
  the air), pick the kind and click *Copy this plot*. Leader or steward only. For a kind that can fill a ward, a building over two or
  more plots of the ward is copied as the ward's (14 x 14). Up to 24 blocks high [ours]; at least 24 blocks, or 3 for a decoration [ours].
- **From then on** every new building of that kind is raised to it, with the ghost, turning, levels, repairs and moving as for any
  other. What already stands stays as it is. *Town's look* on the same card goes back.
- **Price:** the kind's own, whatever it is made of [Spore]. So blocks worth taking apart are left out of the copy: metal and gem
  blocks, ores, machines, and what falls, moves or holds something. Block tags: `primordia:own_plan_fittings` (let through) and
  `primordia:own_plan_never`. One that the kind's own look has is copied as often as it is there: one gold block in a Temple, not walls
  of gold. What was left out is named in a message.
- A House needs a bed. The Unity Spire keeps its shape. The cities a town holds use their own looks. A colony on another planet raises the
  town's own single-plot plans too, and a building on one of its plots can be copied the same way (`docs/colonies.md`, "Built by hand").
- A plan's front is its plot's street side, so copies face the street wherever they stand. Air is copied only under a block, so rooms
  are cleared and the ground outside is left alone.
- Saved in `primordia_own_plans`. A plan never changes: its blueprint id (`primordia:town_plan/<hash>`) comes from its blocks. Plans no
  town uses and nothing stands in are dropped. Clients are sent every plan when they join, and each new one.

## Built by hand (town buildings)

A building a player builds by hand on a free plot counts as a town building once it has the kind's work block, a door
and a roof: `docs/in-world-actions.md`, "Hand-built buildings count". Unlike *Copy this plot* above, it doesn't change how
citizens build that kind.

## What standing buildings do (`neoforge/tribe/HutLife`)

Only finished buildings are found (a wrecked or packed-up one does nothing). Places are read from the work board and
the world every 10 seconds; nothing is saved.

| Building | In the world |
| --- | --- |
| Den | 4 Straw Beds (`primordia:straw_bed`). Members sleep in them at night and mend 1 health every 5 seconds. |
| Larder | The dawn meal is eaten there and gives 2 health back. |
| Watch Post | Shoots an arrow every 2 seconds at the nearest raider or monster within 16 blocks it can see (3 damage). Guards hold its foot, spread over the posts. |
| Mender's Hut | 2 Straw Beds. A member under half health with nothing to fight lies down there and mends until whole. |
| Drum Circle | The dusk gathering moves there, and drumming gives Strength for 10 minutes. |
| House | Its beds are slept in like a Den's, after the Dens' are taken. |
| Granary | Takes over the dawn meal from the Larder. |
| Watchtower | As a Watch Post: 24 blocks, 5 damage. 32 and 40 blocks at levels 2 and 3 (`docs/building-levels.md`). |
| Playhouse, Works, Fountain, Statue, Garden, Bone Arch, World Garden | Nothing by themselves: they change the town's mood and daily money (`docs/town-mood.md`). |
| Market, Barracks, Workshop, Temple, Unity Spire | Already worked in the world: caravans and traders, guard posts with kits, vehicles, festivals, banners. |

A post's arrows are marked and pass anyone who is not a foe (`HutLife.arrowHit`). Creepers are never shot at.
Dens and Mender's Huts built before Straw Beds get them from the builders through the damage check.

## Blueprints: `data/<ns>/blueprints/<name>.json`

```json
{"name": "Small hut", "anchor": [2, 0, 2],
 "palette": {"P": "minecraft:oak_planks", "L": "minecraft:oak_log[axis=y]", ".": "minecraft:air"},
 "layers": [["LPPPL", "PPPPP", "..."], ["..."]]}
```

Layers go bottom to top; each is a list of rows, front (north when unturned) to back, of one character per block,
left to right. A space leaves the world as it is; map a character to air to clear the spot. Blocks can carry states
in brackets; `facing` and `axis` (and fence sides) turn with the building. Put the upper half of a door in the
palette too: it is skipped and placed with the lower half. `anchor` (default bottom-centre) is the cell that lands
on the block above the one you click.

Blueprints go through the shared content pipeline, so `/reload`, client sync and `/primordia content` work, and a
blueprint naming an unknown block is reported and skipped. Shipped: `primordia:hut`, `primordia:camp` (a wild tribe
camp), `primordia:watchtower`.

## Code

- Core (`core/work`, no Minecraft): `Job`, `JobRules` (numbers), `Blueprint` (parsing, cost, turning, build
  order), `WorkOrder` (cursor, waiting, final check), `WorkBoard` (limits, builder assignment), `MaterialStore`.
  Tests: `./gradlew workTests`.
- Game side (`neoforge/work`): `Blueprints` (content kind), `WorkData` (world data `primordia_work`, versioned as
  `SaveFormats.WORK`), `Building` (placing, materials, messages; `placeAll` for camps), `WorkGoals`, `WorkState`
  (saved on the creature as `Job`, `JobPost`, `Carried`), `BuildingPlansItem`, `Work` (registration, commands).
  Game tests: `WorkGameTests`.
- Job ids: `idle`, `builder`, `hauler` (saved as `gatherer` before the job system redesign) and `guard`. Job data lives in `data/<ns>/jobs` (see `docs/jobs.md`).

## Op commands

`/primordia job <builder|gatherer|guard|idle>` (nearest creature you lead), `/primordia orders`,
`/primordia blueprint list`, `/primordia blueprint plan <id>` (a work order in front of you),
`/primordia blueprint place <id>` (the whole thing at once, free).

## Not yet

- No preview of the building's outline beyond the corner sparkles.
- Wild tribes don't yet choose camp sites and build on their own; `Building.placeAll` and free orders are the hook.
- Land claims aren't checked yet: builders should ask the claims service before breaking or placing once it lands.
