# Orders for a crew

What a guard crew can be told to do with its vehicle. Rules: `core/civ/vehicle/Errand` and `ErrandRules`, tested by
`./gradlew vehicleTests`. World side: `neoforge/civ/vehicle/Errands`. Game tests: `VehicleGameTests` (`aCrew...`,
`aTrader...`) and `SiegeGameTests.aCrewToldToGoForFoes...`.

The whistle on an empty vehicle calls guards aboard, and they follow. On a crewed one it opens the crew's screen (the
same screen a chief talks on, `CityTalkPayload`), with what this vehicle can do. The orders are Spore's; the numbers are ours.

| Order | For | What it does |
| --- | --- | --- |
| Follow me; Park and work it; Climb down | any | as before |
| I'll show you where | any | the next use of the whistle within 64 blocks sends it to that place, or at that foe if it has a bolt thrower |
| Go home | any | to its Workshop's pad, or beside that where it is taken, or for a boat the water it left from; the crew climbs down |
| Attack a city | Military | one the town besieges; a ram goes to the nearest gate |
| Defend a city | Military | one the town holds |
| Preach at a city | Missionary | until the city is won or stops listening, then home (`docs/preaching.md`) |
| Trade with a city | Trader | sells the crates in its hold, up to the route's day, then home |
| Open a trade route | Trader | from the stockpile, as at the market keeper, then home |
| Take a gift to a city | Trader | `docs/city-dealings.md`; paid as it sets out, and paid into the town's fund if it never arrives |
| Work a wellspring | Harvester | goes back and forth between the town's nearest wellspring and home (`docs/wellsprings.md`); with none to work, parks by the nearest Claim Post with no rig |
| Preach at a wellspring | Missionary | one a city holds, until the town has it, then home |
| Buy a wellspring; Bribe its guards | Trader | one a city holds. The money is taken as it sets out, and what isn't spent goes to the town's fund |

**Two stances**, for a bolt thrower: *Hold your place* (defensive, the usual) shoots only what comes in range. *Go for foes*
(aggressive) drives at foes within 40 blocks of its post, up to 48 from it, stops 14 short of them and comes back.
Who is a foe is `Sieges.boltFoe`, so neither starts a fight that isn't on.

## Getting there

- It parks 8 blocks out from the city's edge, on the side it came from; vehicles going together park apart.
- **It drives while a player is within 64 blocks.** Unseen, it waits where it was last seen for as long as the way takes at its
  speed (a quarter more than the straight line; at road speed if the town's road there is paved), and is then there. One that
  is stuck for 20 seconds does the same, unless a player rides along.
- Crews never fly: one that can is driven on the ground, and takes no orders in the air. A land vehicle can't cross more than 128 blocks of open sea. A boat goes only to a city the sea comes near.
- **Nothing moves while no member of the town is on.**
- On the way, preaching, or at a wellspring, a vehicle keeps its own chunk loaded with a ticket. `VehicleSavedData` keeps
  where such vehicles are (`Out`), so they are loaded and go on after a restart. The most there can be is the town's limit.
- The order itself is saved on the vehicle (`Trip`, `Aggressive`).

The server setting `vehicleOrders` turns it off; the whistle then goes through follow, work and climb down.
