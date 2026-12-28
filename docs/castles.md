# Castles

A castle is a walled place with a garrison, a lord and tribes of its own, and no townspeople and no market. It is held for its walls and
its tribes, as in Bannerlord. Plan: https://claude.ai/artifact/LVeCDxdprDmoE9aBMrMFc5. The layout is ours, in Minecraft blocks and in each
civilization's look: only sizes and counts were taken from Bannerlord. None of the numbers is playtested.

| Part | Where |
| --- | --- |
| Layout | `core/civ/CastlePlan`, built by `CityBuilder` as `CitySize.CASTLE` |
| Numbers | `core/civ/rival/RivalCityRules` (count, places, a day), `core/civ/war/SiegeRules` and `AssaultRules` (a siege) |
| World side | `neoforge/civ/rival/Castles`; the ground and the building are `RivalCityWorld`'s |
| Whose | `core/civ/rival/FiefRules`, `neoforge/civ/rival/Fiefs` for what a town gives its members |
| Saved | in `primordia_rival_cities`: `Castles`, `Lords` (whose each is) and `Halves` (how wide each place's ground is) |
| Tests | `civTests` (`castles`, `castleRules`, `castleSiege`, `fiefs`), `CastleGameTests`, `RoamGameTests.aLordTakesACastle` |

In code a castle is a `RivalCity` with `castle` set, kept apart from the cities. `RivalCityData.all()` has no castles and `places()` has both, so
whatever counts cities skips castles by itself.

## The place

- 153 blocks across, close to the middle one of Bannerlord's castles. The wall is no square: a front that is attacked, and sides that fall back from it.
- One gate, to the south. A second gate stands 9 blocks behind it. Its towers and gatehouse look over both.
- Behind the front lies an open yard, then the buildings of the garrison, and the keep at the far end with its court and bell.
- It is built a few rows at a time, within a small part of each tick, once a player comes near its edge.

## Where and how many

- 3 with the 7 cities round a town: one in the middle band of distance and two further out. Bannerlord has 67 with its 53 towns.
- Within 560 blocks of the city whose lord holds it. Never over ground that somebody claimed or built on. If there is no room round one lord, the next is asked.
- Each has tribes of its own (`docs/villages.md`), which feed it.
- A town finds a castle by coming near it. From then on the Atlas shows it, with its lord and their side.

## Its garrison and its day

- Room for two thirds of the troops of a city of its level, as in Bannerlord, and better ones. Like a city it begins with half of its room full. Some of them watch from the walls day and night.
- It lays in a little more food than it eats, and begins with half as much again as a city. It never grows.

## Whose it is

- The lord of a city holds it and it is on that city's side in every war.
- When that lord loses their city, or lords take the castle in a war, it goes to the lord of the side that has it now with the best claim. One that
  nobody holds goes to the side of the nearest lord.
- A town that takes one holds it. It pays 300 a day at most, far less than a city, and brings no unrest, for nobody lives there who could rebel.
- **It is no city.** It counts for nothing that cities count for: the end of the stage, the Union, or how many cities a town may hold.

### The best claim

Bannerlord's sum for the clan with the best claim, without the vote (`core/civ/rival/FiefRules.merit`):

(30 for each level of the lord's city + a tenth of the strength they lead + 30 if they hold no castle + 30 if they took it + 60 if they rule) / (what all they
hold is worth + what this is worth), and that times how near it lies to the nearest two places they hold. So holding much counts strongly against a
lord. A castle is worth 250,000 and a city 750,000, each with its prosperity and tribes on top, as in Bannerlord. Two differences: Bannerlord's clans may
have no place at all, while each lord of ours has a city, so "none" means no castle; and being poor counts for nothing here.

### Giving a place to a member

In a town of several players the leader may give a city or castle it holds to a member (`neoforge/civ/rival/Fiefs`, saved in `primordia_fiefs`): on the
place's sheet, click how it is held and pick a name.

- The member gets a quarter of what it pays each dawn, into their own purse. The town keeps the rest, and still holds the place.
- For 5 days it can't be taken back. After that the leader may take it back or give it to someone else.
- It ends by itself when the town loses the place or the member leaves the town.

## Lords and castles

In a war lords besiege castles as they besiege cities (`docs/sieges.md`, "Lords who besiege"), alone or with an army (`docs/lord-armies.md`), raid the tribes of castles, come to defend their own, and leave
troops in one that has few. In peace they also ride to and from the castles they hold, as they walk the roads of their city.
No robbers lie in wait within 300 blocks of a castle that has guards, whoever holds it; that number is ours. A castle is never a side's last place, and taking it makes no side bigger, so neither of those rules holds a lord back.
One that a player's town holds is left alone, as its cities are.

## Buying and selling one

At the last trade rank a ruler's castles lie on the bargaining table beside their cities, and so do the town's own (`docs/city-dealings.md`, "Buying a city
from its ruler"). It is worth 250,000 + 1,000 for each point of prosperity + its tribes, times 1.25, and then as a city is reckoned. One that is sold goes to the lord of that
ruler's with the best claim.

## Its tribes

They feed it as a city's tribes do. Their chief offers recruits of the rare lines only, as the villages of Bannerlord's castles give the
noble line.

## Besieging one

As a city is besieged (`docs/sieges.md`), but:

| | In a castle |
| --- | --- |
| War Banner | Before its one gate. Behind it there is nowhere to plant one |
| Its lord | The city they rule takes it as done to itself: it thinks as badly of the town as the castle does |
| Ways in | The gate and the one behind it, ladders on any plain stretch of wall, towers before the front, and a gap in the front's wall |
| The gap | 26 blocks from the gate, on the camp's side |
| Second gate | It bars the way only. Whoever comes by the gap or a ladder goes round it |
| Garrison | The attacked wall is manned first |
| Sorties, harbour | None |
| Last stand | The castellan with 5 honour guards, where a governor has 2 |

The last stand is for Bannerlord's second fight in the lord's hall, which follows when 20 or more defenders ran from the walls. Ours is always fought, by
the bell before the keep.

## Not built yet

- Keeping enemy caravans off the land round a castle.
- A say for the member who holds a place in how it is run.
- Resting, feeding and leaving captives there.
- Its gate on another side than south.
