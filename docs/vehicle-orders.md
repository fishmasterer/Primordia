# Orders for a crew

What a guard crew can be told to do with its vehicle. Rules: `core/civ/vehicle/Errand` and `ErrandRules`, tested by
`./gradlew vehicleTests`. World side: `neoforge/civ/vehicle/Errands`. Game tests: `VehicleGameTests` (`aCrew...`,
`aTrader...`) and `SiegeGameTests.aCrewToldToGoForFoes...`.

The whistle on an empty vehicle asks who drives (below), and they follow. On a crewed one it opens the crew's screen (the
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
| Run between two loading posts | any with a hold | back and forth, see below |
| Work a wellspring | Harvester | goes back and forth between the town's nearest wellspring and home (`docs/wellsprings.md`); with none to work, parks by the nearest Claim Post with no rig |
| Preach at a wellspring | Missionary | one a city holds, until the town has it, then home |
| (none gives it) A colony's own work | any built at a colony | to its vent and back, or out at a raid, only while somebody is near to see (`ColonyVehicles`, `docs/colonies.md`) |
| Buy a wellspring; Bribe its guards | Trader | one a city holds. The money is taken as it sets out, and what isn't spent goes to the town's fund |

## Who drives

`Drivers`. Any hero, companion, guard or citizen of the player's within 32 blocks, grown and on their feet. The screen names them, whoever is picked
answers in person, and then walks over and climbs in (put aboard after 8 seconds if something is in the way). *My guards* fills the free seats with
the nearest guards. On a crewed vehicle *The crew* changes the driver, and the order goes on.

- A heavy vehicle with no engine still needs a big driver; one too small is greyed. Who drives makes no other difference.
- A tribe's or town's member who drives leaves their job for as long as they do, so the counts stay true and another may take it. They eat as before,
  and the next look at the jobs after they climb down gives them one again. A guard stays a guard.
- `Drivers.send` is the one way to put somebody at the helm.
- With `vehicleOrders` off, the whistle calls guards as it used to.

**Two stances**, for a bolt thrower: *Hold your place* (defensive, the usual) shoots only what comes in range. *Go for foes*
(aggressive) drives at foes within 40 blocks of its post, up to 48 from it, stops 14 short of them and comes back.
Who is a foe is `Sieges.boltFoe`, so neither starts a fight that isn't on.

## Between two posts

The crew asks where to load and then where to unload: of the town's posts (`LoadingPosts.of`) the nearest 9 that fill holds, then the nearest 9 that empty them. The two
have to be 18 blocks apart, or both would serve it at one spot, and each needs room for the vehicle within 5 blocks (`LoadingPosts.berth`), on water for a boat.

- With something aboard it starts at the post that unloads.
- **Loading** it stays until the hold has no free slot, or nothing has come for 30 seconds. With nothing aboard it waits for as long as it takes.
- **Unloading** it stays until nothing is left that a post there takes. After a minute of waiting the town is told that the chests are full.
- If a post is broken or turned round, it goes home. If there is no room by the next post it waits and looks again every 20 seconds.
- Out of sight it takes the time it would take on the ground it was seen driving on (`Trip.paved` of `Trip.driven`), so a road between the posts counts once somebody has watched a run.

## Getting there

- It parks 8 blocks out from the city's edge, on the side it came from; vehicles going together park apart.
- **It drives while a player is within 64 blocks.** Unseen, it waits where it was last seen for as long as the way takes at its
  speed (a quarter more than the straight line; at road speed if the town's road there is paved), and is then there. One that
  is stuck for 20 seconds does the same, unless a player rides along.
- **It plans its way** (`WayFinder`): straight where the ground is open, else round cliffs, walls and water with the way-planning that parties on
  foot use (`WayPlan`, 64 blocks at a time), and by the town's roads on a long way. A gate or a bridge over its own height is no wall. A boat plans the same way
  over the water it floats on. So does a crew that follows you. With no way known it drives straight, backs off and tries beside what it met (`Detour`),
  and it stops before a drop. The finder knows only the vehicle and where that is to go, so rival nations' vehicles can use it too.
- **A crew flies what can fly** (`Flier`, with the pure rules in `AirPilot`). It takes off for a place 24 blocks away or more in a balloon and 64 in
  a plane, and drives to a nearer one. It keeps 6 blocks (a balloon) or 14 (a plane) over the highest ground ahead: a balloon climbs before a cliff, and a
  plane circles up until it is over. It goes round shut skies the short way. For a place under one, as every walled city is, it lands just outside and
  drives in. It obeys the same rules as a player (`AirRules`): a plane needs a road or water to take off from, and nothing takes off in a storm. A crew
  that follows you flies when you do, and when you are far ahead. One whose order ends in the air comes down where it is. It takes orders in the air, but
  nobody climbs down there. Seas are no bar to it, and unseen it takes as long as the way takes at its speed in the air. It counts as there only once it has landed.
- A land vehicle can't cross more than 128 blocks of open sea. A boat goes only to a city the sea comes near.
- **Nothing moves while no member of the town is on.**
- On the way, preaching, or at a wellspring, a vehicle keeps its own chunk loaded with a ticket. `VehicleSavedData` keeps
  where such vehicles are (`Out`), so they are loaded and go on after a restart. The most there can be is the town's limit.
- The order itself is saved on the vehicle (`Trip`, `Aggressive`).

The server setting `vehicleOrders` turns it off; the whistle then goes through follow, work and climb down.

## What a driver adds

A town's own creature drives a little better for its body and its bond, each up to a tenth [ours; Sky chose it]:

| What | From nothing at | To all of it at | Does |
| --- | --- | --- | --- |
| Speed | 0.20 | 0.32 | the vehicle's top speed |
| Height | 1 block | 2.4 blocks | what its ram does to a gate |
| Sight | 8 blocks | 18 blocks | how far off it finds foes, for its own shots and when it goes for them |
| Bond | 20 | 100 | how fast it turns |

`DriverSkill` holds the rules, and the `drivers` section of `civ_tuning.json` the most each adds. The page that asks who drives shows what each
would add to that vehicle. A player at the helm and rival crews add nothing. It never changes what a vehicle counts for in an army, what a load
pays, or how long a trip takes that nobody watches.

## How they look at it

Whoever is the first aboard steers. A bar stands before them, where their own limbs reach: arms if they have them, else the front legs;
one with neither leans its chest on it. The bar goes round as the vehicle turns, everybody aboard leans into the turn, ducks when the
vehicle is hit or rams something, and throws up their hands for two seconds when it gets where it was sent (not on a patrol's rounds or at home).

All of it is worked out on the client from what the vehicle does (`VehicleFeel.ride`), so only the cheer is sent. The pose is
`core/anim/Seated.sit` with a `Seated.Ride`; `SeatedPreview` draws every body shape in it without the game (`-Dride=turn,brace,cheer`).

## In a siege

The leader orders the machines of an assault with the wheel of a battlefield: Machines go, Unload, Pull back (`docs/sieges.md`, "Machines and people").
