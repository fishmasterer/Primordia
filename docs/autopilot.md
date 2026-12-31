# The autopilot

A ship flies itself to its course while its pilot walks about inside. It is No Man's Sky's corvette autopilot, by our rules.

## How it plays

- **Turn it on** with Z, a controller's action wheel or the phone's action wheel, from the helm or from the rooms. Anyone who may
  fly the ship can; with somebody else at the helm only they can. The same button turns it off.
- **Where it goes.** To the course on the galaxy map: a planet of this star, or an empire's station here (*Course to station*).
  Without a course it flies straight on, until something is in the way or the system ends. Picking something else on the map while
  it flies sends it there.
- **From a planet.** In the air, with a course to another planet, it climbs out of the sky first and then goes on. It doesn't take off.
- **It stops beside what it was sent to.** Landing, docking and warps to other stars stay the pilot's.
- **On its way** it goes round suns, giants, black holes, planets and stations, and over belts of asteroids.
- **At the helm** the pilot stays seated until they get up, and can look round freely. Any key that flies the ship takes it back.
- **A line on the screen** says where it goes and for how long yet, at the helm and in the rooms.

It flies as fast as a pilot does and never boosts. Flying round one star takes no energy by hand, so neither does this, and a Fuel
scoop still needs a pilot at the helm.

## When it won't, and when it stops

| Case | What happens |
|---|---|
| An enemy within 96 blocks, or any hit | It stops, and everyone aboard gets a title and a bell. It won't start within 10 seconds of a hit |
| A star held by an empire at war with your town | Somebody must be at the helm: its ships go for whoever flies, so nobody slips past them from the rooms. 2.5 seconds to change seats |
| The one who turned it on logs off or gets out | It goes on for anyone else aboard who may fly. With nobody for 5 seconds it stops, and the ship waits where it is |
| The ship is crippled, docked, in a dry dock or warping | It stops, or won't start |
| Something it can't get past | It stops after 8 seconds of getting nowhere |
| The Kiln's star, at the galaxy's centre | It doesn't work there |
| The server restarts | It is off, as with any ship left in space |

## Next to No Man's Sky

There it also goes to stations, discovered planets and mission places, or straight on, and doesn't jump between stars. It gets the
pilot out of the seat at once; here they stay until they get up, so turning it on for a moment costs nothing. Stopping for enemies
and the rule for hostile stars are ours.

## How it is built

| Piece | Where | What it does |
|---|---|---|
| `AutoRoute` | `core/galaxy` | The way round things, worked out afresh each tick, and a tick of flying it. Pure |
| `Autopilot` | `neoforge/voyage` | On and off, who may, what ends it, keeping the way loaded, telling everyone aboard |
| `ShipEntity.auto()` | `neoforge/voyage` | While it is on the server moves the ship, also for its pilot |
| `HelmClient`, `DeepClient` | `neoforge/client` | The key and taking the ship back; the line on the screen |

Nobody may be near the ship to keep its chunks loaded, so it holds a ticket for the way ahead (`primordia_autopilot`) and slows down
when that isn't ready. Once a second its place is written down for the pad.

`DeepTests.autopilot` flies a light and a heavy ship to every planet of 300 stars. `DeepGameTests` flies one from the home sky with
nobody at the helm. It hasn't been seen in the real client yet.
