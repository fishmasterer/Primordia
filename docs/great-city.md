# Great City

The size after City, for a player's own town only. Rival cities and the cities of other planets stop at City
(`CitySize.of`). Rules: `core/civ/CitySize`, `CityPlan`, `TownWall`; the world side is `neoforge/civ/GreatCities`.

## Growing into one

A City grows by itself when it has **town level 5, 80 citizens, 4 districts and 2 landmarks** (finished Temples), its leader
is online, and the land 67 blocks each way from the Hall is loaded. The Town Hall lists what is missing, as for the other sizes.

It happens once and is saved with the town (`Great` in `primordia_towns`). A Great City never shrinks back, so its outer
buildings can't fall outside the plan. Every town in an older world can grow into one: nothing about a City changes until then.

## What it adds

| | City | Great City |
| --- | --- | --- |
| Across, wall included | 81 | 115 |
| Wards (2 x 2 plots) | 12 | 32 |
| Plots | 58 | 138 |
| Wall, from the Hall | 38 | 55 |
| Hall | 3 storeys | 4 storeys |
| Land | 7 x 7 chunks round the Totem | and 9 x 9 round the Hall |

- **Land:** the free chunks are taken before anything is built. Chunks someone else holds, or with a stranger's home, are
  skipped, and the citizens build nothing there.
- **Outer wards** start where the old wall stood: bands 38-44 and 45-51, with the old wall street as a middle street and the
  new wall street at 52-54. Citizens lay the streets and lamps, and plant the empty wards, as they do in a City.
- **The wall:** the new one goes up first while the old one still stands and counts. Then the old one comes down in one go:
  paving off the avenues turns to grass and a Martial city's ditch is filled. The survey of the old wall is dropped, so
  nothing built there later is taken for it. Your own blocks are never touched.
- **Raids** gather as far outside the new wall as they did outside the old one (`TownWall.beyond`).

## Capital

The size after a Great City (`CitySize.CAPITAL`), by the same rules: it happens once, by itself, with the leader online and
the land about 95 blocks each way loaded. It takes **level 5, 120 citizens, 4 districts and 4 finished Temples**, and is saved with the
town (`Capital` in `primordia_towns`).

| | Great City | Capital |
| --- | --- | --- |
| Across, wall included | 115 | 183 |
| Wards | 32 | 84 |
| Plots | 138 | 346 |
| Wall, from the Hall | 55 | 89 |
| Land | 9 x 9 chunks | 13 x 13 chunks |

- **Places** (`core/civ/CapitalPlaces`, `neoforge/civ/TownPlaceLayer`): the Great Market in the south-west corner, a park with a pond
  in the south-east and Temple Square in the north-west, 31 blocks square each, in the ground of four wards. They are the big
  rival cities' own (`BigCityBuilder.place`). The north-east corner has wards like the rest.
- The citizens raise them for free, 48 blocks every 5 seconds and one place after the other. Each stands level at the height
  most of its land has (kept in `primordia_town_places`), over a stone base in dips of up to 12 and cut into rises of up to 10.
- They start on a place only on the town's own land, not too steep, with nothing built on it. The leader is told what is in the way.
- Wards past the Great City's have names of their own (`WardPlan.OUTER_WORDS`), so the older wards keep theirs.
- `CAPITAL` comes after `CASTLE` in `CitySize`, because rival cities are saved by a size's place there. Use `CitySize.TOWNS` for the order.

Code that asks "is this a city" of an own town should use `size.atLeast(CitySize.CITY)`.
