# Big rival cities

Six plans for rival cities, as large as the towns of large-battle games: 200 by 274 blocks to 428 by 275, against 81 by 81
for today's. **Only the plans are in the code so far. No city in a world is built on one yet**, and players' own towns
don't change.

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
- **The rest** is cut by the seed into uneven blocks of houses, trades, gardens and yards. What stands near each open place
  goes with it: warehouses by the market, cloisters by the temple, barracks by the parade ground.
- **The edge** is a wall 9 high with towers, a quay, or a parapet over a drop (`CityShape.Edge`).

## Checks

`./gradlew bigCityTests` builds 36 cities and walks each on foot from the great gate. Every door, the square, the keep and
every side gate must be reachable, no ground may lie bare, and nothing may stand outside but the tops of towers.

To look at them: `java -cp <test classpath> dev.primordia.core.BigCityPreview merchant::river martial:taiga:hill` writes
blocks for `tools/town-preview/render.py`.

## Still to come

Each city saving its plan, placing, building piece by piece, sieges at this size, and measuring the server.
Cities that already stand in a world keep their size for good.
