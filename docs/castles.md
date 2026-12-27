# Castles

A castle is a walled place with a garrison, a lord and tribes of its own, and no townspeople and no market. It is held for its walls and
its tribes, as in Bannerlord. Plan: https://claude.ai/artifact/LVeCDxdprDmoE9aBMrMFc5. The layout is ours, in Minecraft blocks and in each
civilization's look: only sizes and counts were taken from Bannerlord. None of the numbers is playtested.

| Part | Where |
| --- | --- |
| Layout | `core/civ/CastlePlan`, built by `CityBuilder` as `CitySize.CASTLE` |
| Numbers | `core/civ/rival/RivalCityRules` (count, places, a day), `core/civ/war/SiegeRules` and `AssaultRules` (a siege) |
| World side | `neoforge/civ/rival/Castles`; the ground and the building are `RivalCityWorld`'s |
| Saved | in `primordia_rival_cities`: `Castles`, `Lords` (whose each is) and `Halves` (how wide each place's ground is) |
| Tests | `civTests` (`castles`, `castleRules`, `castleSiege`), `CastleGameTests` |

In code a castle is a `RivalCity` with `castle` set, kept apart from the cities. `RivalCityData.all()` has no castles and `places()` has both, so
whatever counts cities skips castles by itself.

## The place

- 153 blocks across, close to the middle one of Bannerlord's castles. The wall is no square: a front that is attacked, and sides that fall back from it.
- One gate, to the south. A second gate stands 9 blocks behind it. Its towers and gatehouse look over both.
- Behind the front lies an open yard, then the buildings of the garrison, and the keep at the far end with its court and bell.
- It is built a few rows at a time, within a small part of each tick, once a player comes near its edge.

## Where and how many

- 3 with the 7 cities round a town: one in the middle band of distance and two further out. Bannerlord has 67 with its 53 towns.
- Within 560 blocks of the city whose lord holds it. Never over ground that somebody claimed or built on.
- Each has tribes of its own (`docs/villages.md`), which feed it.
- A town finds a castle by coming near it. From then on the Atlas shows it, with its lord and their side.

## Its garrison and its day

- Half as many guards again as a city of its level, and better ones. Some of them watch from the walls day and night.
- It lays in a little more food than it eats, and begins with half as much again as a city. It never grows.

## Whose it is

- The lord of a city holds it and it is on that city's side in every war.
- When that lord loses their city, the nearest lord of the same side has it by the next dawn. One that nobody holds goes to the nearest lord.
- A town that takes one holds it. It pays 300 a day at most, far less than a city, and brings no unrest, for nobody lives there who could rebel.
- **It is no city.** It counts for nothing that cities count for: the end of the stage, the Union, or how many cities a town may hold.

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

- Lords who besiege castles, and lords' patrols round their castle.
- A town giving a castle to one of its members, and awarding what a side has won among its lords.
- Resting, feeding and leaving captives there.
- Better troops first from a castle's tribes.
- A castle on the bargaining table.
- Its gate on another side than south.
