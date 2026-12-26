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
  its own end.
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
