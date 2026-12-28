# Roads

Rules in `core/civ/road`, the game side in `neoforge/civ/road`. World data `primordia_roads`. Server setting `roads`.
Tests: `CivTests`, and in `TownGameTests` `earthworksPaveTheRouteLineAndDeckAStream`,
`roadCrewsLeaveClaimsAloneAndMendHoles` and `waystationsGrowAndCaravansWalkTheRoad`.

- **The line.** The first ride from a town's land to a city with an open route is kept as the road's line, a point every
  16 blocks, with the ground surveyed on the way. A ride
  over twice the straight way draws none, and a shorter ride replaces the line until paving starts. `Waystations` and `Robbery` measure along it through `Roads.line`; a
  route without one (and every route to another team's town) is a straight line, as before.
- **The crew.** Citizens with the Earthworks job (a shovel on a job board, 4 at most) pave 24 columns each at dawn,
  1 material for 4 columns. The books move at dawn; the blocks go down when that land is loaded (`RoadLayer`). A
  finished road counts as a Road grade without a ride (`TradeRoutes.grade`).
- **Stops.** Water or a ravine wider than 24, a rise of 4 to 10, or a hill stops the crew at a Road Marker, which any
  member can pay at. A Survey Flag moves a stretch of the line. A hill
  needs a tunnel, which a town with a Shaper's Hall (`docs/landshaping.md`) can pay for: 20 materials and 4 a column, 48 long at most. Tunnels get a
  timber frame every 4 columns and a lantern on every other one.
- **Only natural ground changes**, on wild land or the town's own, never on another owner's claim: every block
  goes through `RoadLayer.set`, which asks `mayWork`. A city's crew never changes a player town's land.
- **Holes** are filled once a day, each stretch of 16 columns on its own when it is loaded, for a material per 4 columns.
- **Offline towns** pave nothing and spend nothing: a dawn counts only with a member on.
- **Shown, never saved.** The crew at the road head, the day's caravan and outpost guards are made when a player is near
  and dropped if they are ever saved with a chunk (`Roads.register`).
- **Rival roads** (`RivalRoads`) run gate to gate between Merchant partners, and a partner city paves a town's line from
  its own end. The rest of a civilization's roads are below.
- **Bridges** run level where the far side of a dip is within 64 blocks. Over wider low land they come down to the ground, a block
  every second column, with slabs for wheels, and never lower than just above water (0.39.1). The crew waits until it has seen the far
  side or the landing. The deck is 7 wide between its railings (the widest vehicle is 2.8 where it touches things), and the road widens to
  it over 6 columns; cuttings and tunnels are 5 wide. Timber on braced legs for a village or town, stone arches for a city. Over a drop deeper than 8 and up to 40 wide the supports spring from
  its two walls and nothing goes down to the bottom; a wider valley is crossed on legs up to 40 tall. They come with lanterns at
  every pier (`BridgeShape`; `./gradlew bridgePreview` and `tools/town-preview/render.py` draw it). Bridges and tunnels laid before 0.39.1
  are taken down where they are loaded and laid again this way, free, and one that ended in the air comes down to the ground.
- **Griefing.** In the wild anyone may break a road or a bridge, but a crew's block never drops anything, however it goes (`CrewWork`,
  kept with each chunk; emptied in the loot table, `crew_work.json`). A block a player places there is theirs and drops. Once a day the
  crew puts back what is gone, railings, lanterns, supports and slabs too, for a material per 4 blocks of road (free on a city's road).
- **Waystations** count crates: a rest stop at 20, and at 60 a road outpost for 40 materials, with two guards who join
  an ambush within 64 blocks and a stall that sells the route city's goods (`KeeperMarket`).

## The roads of a civilization

Each rival civilization builds its own roads, a job a side at dawn (`RealmRoads`; the choice is `core/civ/road/RoadNet`, the line `RoadLine`).
It asks nothing of a player and costs a player nothing. The server setting `roads` turns it off.

- **Order.** First its cities and castles, each joined to the nearest already joined to the capital, up to 1200 blocks. Then dirt paths from a city to its
  tribes, up to 448. Then one road to each neighbour it is on good terms with, up to 768, and paths to free tribes and to tribes allied to a town that is
  its friend. Within a step the busiest goes first: the most people for the least road, and trade counts double. Reaches grow with the world's spacing setting.
- **Good terms** means peace, and no grudge or nemesis between the two. A Trade Agreement is always enough. A civilization's opinion of another is
  never above -30, so it can't be the measure.
- **Pace.** 1 to 4 crews by its number of cities, 48 columns a day for a road and 96 for a path. At most one new line is drawn a side a day.
  War between the two ends, or a siege at either, stops the work; what is built stays.
- **The line** is straight where it can be, else it goes round other owners' claims, other cities, camps, Totems, Nests and wide water, and joins
  roads it comes near. If there is no way it looks again after 20 days.
- **What players built** is never touched, on wild land either: a stretch with placed blocks on or beside it is left out for good (`Road.left`),
  and the road goes on behind it.
- **Never under your feet.** Books advance each dawn everywhere, blocks are laid only where land is loaded, and nothing within 24 blocks of a player.
  A world from before starts at its next dawn.
- **Paths** are two wide, of dirt, with no lantern posts, and widen only for a bridge. Lords use one only when a trip starts or ends by it.
- Sea-floor and cave cities (`LowCities`) build no roads and get none.
- Tests: `RoadNetTests`, `RoadGameTests`.
