# Building levels 2 and 3

A town's building can be raised twice where it stands: to level 2 with iron, to level 3 with diamonds. This is our own
extra. Spore never raises a single building; its cities grow by adding more, and ours still do (`CitySize`).

Rules are in `core/civ/BuildingLevels`, `LevelTuning` and `TownEffects`; the world side is `neoforge/civ/TownRefits`.
The server setting `buildingLevels` turns raising off; what was raised keeps its level.

## What each level gives

Each level adds half of what the building does at level 1.

| Building | 1 | 2 | 3 |
| --- | --- | --- | --- |
| House | 4 citizens | 6 | 8 |
| Playhouse, Temple | Entertains 10 | 15 | 20 |
| Works | 5 jobs, 1 wealth beside a House | 7 jobs, 1.5 | 10 jobs, 2 |
| Barracks | 4 guard posts | 6 | 8 |
| Granary (the best one counts) | Food store x2 | x2.5 | x3 |
| Watchtower | Shoots 24 blocks, raids seen a day earlier | 32 blocks | 40 blocks, raids seen 2 days earlier |
| Market, Workshop | As before | 1 wealth a day more | 2 more |

The town's wealth is added up first and then rounded down, so two Works at level 2 earn 3. Fountains, Statues, Gardens and
what a town has only one of (the Shaper's Hall, the Unity Spire) have one level.

## Raising one

Use the Town Blueprint, set to the same kind, on the building. The first use says the price and what it gives; a second
within 5 seconds pays. The leader and stewards may, as with every building.

| | Level 2 | Level 3 |
| --- | --- | --- |
| Town level needed | 3 (iron) | 5 (diamond) |
| From the player's pack | 8 iron ingots | 4 diamonds |
| From the stockpile | The building's own price | One and a half times it |

So prices keep Spore's order: Playhouse, Works, House, Watchtower. In a city a House of two storeys is offered its third
storey first (`docs/city-look.md`); the two are separate, and it keeps both.

The citizens do the work as a new work order. **The building goes on counting at its old level until they finish.** They
change only blocks of the old form: a player's block stays. A building packed up is carried at its level; placed in a town
that couldn't raise it so far, it goes up at the highest level that town may hold. A new palette keeps the level, and a wrecked one does nothing until repaired, then is what it was.

## How it looks

Made from the level 1 blueprint, whatever its kind, look or storeys (`BuildingLevels.dress`): the lowest course of the
outer wall is polished andesite from level 2, and the course over it prismarine bricks at level 3. No block is added or taken
away, and none is worth mining. The level is the end of the blueprint id: `primordia:town_watchtower/l2`.

## What is kept

`primordia_towns` version 3: `Level` on each building, 1 for all that stood before. The level changes only when the
work order is done. A Town Blueprint carrying a building keeps its level in `town_blueprint_packed_level`.

## Numbers

Section `levels` in `data/primordia/civ_tuning.json`, all ours: `more` 0.5, `price_2` 1, `price_3` 1.5, `iron` 8,
`diamonds` 4, `sight` 8 (blocks a level), `earns` 1 (a Market's or Workshop's wealth a level).
