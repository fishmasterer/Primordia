# Big rival cities

Six plans for rival cities, as large as the towns of large-battle games: 200 by 274 blocks to 428 by 275, against 81 by 81
for today's. **The plans are in the code, and a city can save which one it has, but no city in a world is built
on one yet.** Players' own towns don't change.

| Plan (`CityShape`) | Width by depth | Gate to keep | What sets it apart |
| --- | --- | --- | --- |
| `HILL` | 200 by 274 | 256 | The keep is high in a far corner, the ground falls away behind it |
| `HARBOUR_FORT` | 274 by 201 | 149 | The keep stands at the water, halfway in |
| `RIVER` | 281 by 225 | 195 | One side is a quay with jetties and no wall |
| `CROSSROADS` | 345 by 225 | 198 | Wide, walled all round, on two streets that cross |
| `LONG` | 191 by 401 | 372 | One bent street from the gate to a far keep |
| `GREAT` | 428 by 275 | 249 | Two markets, temples and greens. One a world at most |

The proportions (outline, one attacked gate with a second behind it, a weak stretch of wall on each side, a keep at the far
side) follow measurements of what many towns have in common. No town of another game is copied, and none of its data is here.

## How a plan is built

- **`CityShape`** holds a plan: the outline as a union of rectangles, the gate (always south, whoever places the city turns
  the finished plan), the keep, streets, side gates and open places. `outside(x, z)` says how far off the city a spot is.
  Nothing may work from a half-width: no plan is a square.
- **`BigCityBuilder.build(shape, kit, seed)`** gives the blocks, in every look and land but swamp, whose deck and canals
  need drawing at this size. The same three always give the same blocks.
- **The old town** in the middle is today's city inside its wall street, with its square, Hall and twelve wards.
- **The colosseum's ground** (`Place.ARENA`) is 72 by 60 in every plan, its front on a street and clear of the wall street.
  It is open sand until the colosseum itself is built.
- **The rest** is cut by the seed into uneven blocks of houses, trades, gardens and yards. What stands near each open place
  goes with it: warehouses by the market, cloisters by the temple, barracks by the parade ground.
- **The edge** is a wall 9 high with towers, a quay, or a parapet over a drop (`CityShape.Edge`).

## Growing

`BigCityBuilder.build(ground, kit, seed, size)` is a city at a size, turned to the world. A village is the old town inside
a fence, 81 across. A town is the middle 141 of the same plan inside a palisade, with a gate on each side. A city is all of
it. Whatever the edge would cut in two is left out until the city grows over it, so growing adds houses and moves none.
A plan whose water or cliff wasn't there (`CityGround.Open.WALLED`) has its wall all the way round instead.

## The ground a city stands on

Each `RivalCity` has a `CityGround`: its plan, how many quarter turns it has, and what became of its open edge (a quay with
no water by it becomes a wall). It is chosen when the city is founded and never again. A city without a plan stands on
`CityGround.SQUARE`, the ground every city had before.

- Ask the city, not `RivalCityLayout`, whose sizes are only the square city's and the planets': `city.beyond(x, z)` for how
  far off its edge a spot is, `city.reach()` for the farthest it goes, `ground().wayOut` for where the way out of it ends,
  `ground().gateTowards` for the gate a road should lead to, and `ground().covers(size)` for the ground itself.
- As a village a planned city covers 81 blocks of its plan, as a town 141, and as a city all of it.
- It is saved in `primordia_rival_cities` v8 as `Ground` (`Shape`, `Turn`, `Open`). A square city has none.

`CitySites.choose(land, x, z, seed, may)` picks the plan and its turn from the world's noise, before any ground loads:
quays go to the water, the hill town to where the land falls away, wide plans come more often than deep ones, and water,
steep land or an island too small give none. The same spot and seed always give the same.

Still reckoned as a square until their own step: laying, claiming and the crowd (`RivalCityWorld`, `Townsfolk`), choosing a
site (`RivalCities.fits`), sieges and the wall (`Sieges`, `SiegeLock.side`), and where errands park.

The square city's blocks are frozen by a sum in `BigCityTests`: cities in people's worlds are half built from them. Whoever
changes them on purpose raises `RivalCityLayout.PLAN_VERSION` and puts in the new sum.

## Checks

`./gradlew bigCityTests` builds 36 cities and walks each on foot from the great gate. Every door, the square, the keep and
every side gate must be reachable, no ground may lie bare, and nothing may stand outside but the tops of towers. It does the
same for 72 villages and towns, which must also keep every house they have in the whole city.

To look at them: `java -cp <test classpath> dev.primordia.core.BigCityPreview merchant::river martial:taiga:hill:town:1` writes
blocks for `tools/town-preview/render.py`.

## Still to come

Placing, building piece by piece, sieges at this size, and measuring the server.
Cities that already stand in a world keep their size for good.
