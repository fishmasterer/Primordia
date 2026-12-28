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
| Works | 5 jobs, 400 credits a day for each House beside it | 7 jobs, 600 | 10 jobs, 800 |
| Barracks | 4 guard posts | 6, and a Jail for 16 captives | 8 |
| Granary (the best one counts) | Food store x2 | x2.5 | x3 |
| Watchtower | Shoots 24 blocks, raids seen a day earlier | 32 blocks | 40 blocks, raids seen 2 days earlier |
| Market, Workshop | As before | 50 credits a day more | 100 more |

Fountains, Statues, Gardens and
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

The town's own forms are built grander (`core/civ/GrandForms`), under an id that ends in the level and a coat, `/g2a` to `/g3h`:

| | Level 2 | Level 3 |
| --- | --- | --- |
| House | A storey more, and one of eight coats of plaster and tile by its plot | A bay window over the street, lanterns under it, a dormer or a banner |
| Ward building | A lantern turret on the roof (a lit tip on a Temple's dome), cut stone round the foot | A taller one with a spire, and a course of sea green |

A House that was raised by a storey as well has four. A shopfront's awning and the bay window hang one block over the street, 3 blocks up or more;
the citizens who lay streets look past them (`Overhangs`). A town in its land's style keeps the land's walls and has no other coats.

Everything else (a Watchtower, a plan the town drew itself) is made from its level 1 blueprint by `BuildingLevels.dress`: the lowest
course of the outer wall is polished andesite from level 2, and the course over it prismarine bricks at level 3. Its id ends in `/l2` or `/l3`.

**Towns raised before this** hold forms whose ids end in `/l2` and `/l3` too. Those still mean what they meant, block for block. The
citizens rebuild them in the new look, for nothing, two at a time, as they do for a new palette (`TownRefits.regrow`). A player's
blocks and a chest with something in it stay.

## What is kept

`primordia_towns` version 3: `Level` on each building, 1 for all that stood before. The level changes only when the
work order is done. A Town Blueprint carrying a building keeps its level in `town_blueprint_packed_level`.

## Numbers

Section `levels` in `data/primordia/civ_tuning.json`, all ours: `more` 0.5, `price_2` 1, `price_3` 1.5, `iron` 8,
`diamonds` 4, `sight` 8 (blocks a level), `earns` 50 (a Market's or Workshop's credits a day a level).
