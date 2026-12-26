# Crowds

How a rival city shows 80 citizens living their day without slowing the game, and how to give any other town the same.
Playtest 26 Dec: "the other rival cities could have more citizens too, since they only load when the player is near [...]
they all should not just be standing around in the square, they should be spread out in the city living their lives".

## What a player sees

| Size | People before | People now |
| --- | --- | --- |
| Village | 6 | 24 |
| Town | 12 | 48 |
| City | 20 | 80 |

- **Everybody is out by day and home by night**, but for the watch (one in twelve), who walk the streets and gates with a spear.
- **Each has a life** (`core/civ/CityLife`), set by its number: workers keep to a trade in a ward, with an errand now and then,
  midday at the market and an evening out; shoppers go from market to shop; strollers are always on the way somewhere;
  neighbours stay about their own street; children run about in twos and threes.
- **Each place has a use**: a smithy is hammered in, a garden tended, a shrine sat before, a drill yard drilled in. Those who
  share a spot turn to each other and talk. About one in six is on the square at a time.
- They come out by the door of the house they live in, a few at a time, and go in by it. Rain sends all but the watch home, a siege's
  assault sends everybody to the nearest door, and a preacher's listeners stand in a ring round the vehicle.

**The record is as it was.** `RivalCity.citizens` (12, 24, 40 and up) is what strength, food, income, preaching and city size
reckon by. There are two people to each of them (`CityRoutine.PEOPLE`), its hands and their families: that is the number players
read and see.

## How it stays cheap

Approaches others use for crowds, written fresh here; none of their code is used.

| What | Where it comes from | Here |
| --- | --- | --- |
| One way to each place, shared by all who go there | Flow fields, as Planet Coaster's guests follow | `core/crowd/FlowField`, over a `WalkGrid` read from the world once a minute |
| Walkers keep to their right | Lanes in real crowds | `FlowField.path(x, z, lane)` |
| Many simple minds, few full ones | Assassin's Creed Unity: 40 full minds in a crowd of thousands | `neoforge/crowd/CrowdMind`: four goals instead of about forty |
| Less thought far from players | The entity activation range of Spigot and Paper servers | Past 32 blocks one who stands still runs one tick in four; walkers always run |
| Detail for the nearest only | The same talk's limit on full models | `core/anim/DetailBudget`: 14 in full, 40 redrawn once a tick, the rest from the species' shared poses |
| Nobody pops up in front of you | Pooled, staggered spawning | 16 arrive a pass; near a player they come out by a door |

Sources: [Massive Crowd on Assassin's Creed Unity (GDC 2015)](https://www.gdcvault.com/play/1022141/Massive-Crowd-on-Assassin-s),
[Creating believable crowds in Planet Coaster](https://gamedeveloper.com/audio/game-design-deep-dive-creating-believable-crowds-in-i-planet-coaster-i-),
[Paper's configuration guide](https://docs.papermc.io/paper/vanilla/).

Measured on a build machine, a Merchant city with 80 citizens out and a player on the square; a server tick has 50 ms:

| | Mean tick | 99 in 100 ticks under |
| --- | --- | --- |
| The city empty | 0.7 ms | 1.4 ms |
| 80 citizens | 2.0 ms | 3.8 ms |
| 80 citizens, each with a creature's whole mind | 2.6 ms | 4.4 ms |

- **80 walks across the city**: 2 ms off the shared ways. Searched for one by one they took 28 ms, and only one of the 80 found its
  way: a creature's own search gives up long before the far side of a city.
- **Drawing 80 of one species within 22 blocks** (`./gradlew scaleBench -Pcreatures=80`): 1.6 ms a frame with the budget, 4.1 ms
  without. That is the processor's share, not the graphics card's.

## Using it for another town

1. `CrowdGround.of(level, middle, half)` reads the ground. `walk(mob, place, own, lane, speed)` sends somebody along the shared way.
   It works on hills, and `doors()` finds the doors that open onto the streets.
2. `CityLife.places(size, ward)` lists what is done where on the shared city plan; `new Town(places).at(number, time, home)` says where a citizen is.
3. `CreatureEntity.joinCrowd()` swaps a creature's goals for a crowd member's, and `leaveCrowd()` gives them back. Only for those
   who are there to be seen: a player's own citizens with a job, an order or a fight need their whole mind.

`./gradlew runClient -Pshots=crowd` takes six pictures of a full city.
