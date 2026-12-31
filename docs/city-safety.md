# How safe a city is

What happens on the roads round a rival city, to its tribes and at its gates is felt in it. Its sheet no longer shows it: that has Mood and Defenders
(`docs/town-sheet.md`), and what safety does shows in a city's Mood, income and loyalty.
Rules: `core/civ/rival/CitySafety`, tested by `./gradlew civTests`. World side: `neoforge/civ/rival/Safety`, tested by
`RoamGameTests.aRobberyIsFeltInTheCity`. It is for rival cities, held or not. A player's own town has its guards' Security (`docs/town-sheet.md`),
and a castle has no people to be afraid.

## What makes it

| | 0 to 100 |
| --- | --- |
| Its walls and people | 40 |
| Its guards | up to 20, for one to every 6 citizens (`Security.needed`), less 5 at most when half its usual garrison is gone; up to 10 more for a garrison past the half it fills by itself |
| A robbery | -8, all of them together 20 at most, with what a hideout by a road takes (8 at most) |
| Robbers beaten | +5, 20 at most |
| Its raided tribes | what `VillageRules.unsafe` says until they have mended, 30 at most |
| Enemies at its gates | -15 while nothing gets in |
| Too little food at its market | -5 at most. This and what a hideout and thin guards add each day are troubles its people ask help with (`docs/city-troubles.md`) |

A quiet city stands at 60, and there nothing is other than it was before there was such a number. Robbers alone bring a guarded city to 40 at worst, where
no loyalty is lost: that takes a second thing, such as too few guards, a raided tribe or a siege.

- **A robbery** is a trader, a caravan or a tribe's cart that robbers beat, or that a player stops, or a tribe's cart that an enemy lord takes. It counts for the nearest city within 1,000 blocks of the spot, whosever cart it was.
- **Robbers are beaten** by a player who fights them on the road or makes them give up, by a lord who scatters them, or by a caravan's guards, if too few are left to rob anyone.
- **A hideout that falls** (`docs/roaming-parties.md`) gives both cities of its road 10, whoever took it.
- An eighth of what is left of either fades each day, so half is forgotten in five days.
- Nothing is counted for a city whose town has nobody on.

## What it does

| Its Security | |
| --- | --- |
| 75 and over | mood +3, income 5% more |
| 50 to 75 | nothing |
| under 50 | mood falls, by 10 at 0; income falls, by 10% at 0 (materials and wealth, or the money it pays the town that holds it) |
| under 40 | a held city loses 1 loyalty a day, and its town is told when it comes to that |
| under 30 | nobody moves in |
| under 25 | a held city loses 2 loyalty a day |

- **Mood** goes on from there: an unhappy city is easier to preach to, its scenes are gloomier, its people may leave with you, and a held one asks for arrows.
- **A city ruled from another** goes by that mood too, and may rise against its ruler (`docs/unrest.md`).
- **A city taken by force** loses no loyalty to this in its first 3 days, while its new town finds guards for it. The sheet says how many it lacks.
- **Trade agreements** weigh it: an unsafe land is a worse partner (`CitySafety.asTown`).
- **Its people say so** when you talk to them, and its sheet has a line for each cause.

## Saving

World data `primordia_city_safety` keeps only what the roads did to each city and the day it was so. A city that isn't in it has quiet roads, so an older world
begins with every city at what its guards make. What has faded is dropped.

**From Bannerlord:** robberies near a town lower its security and robbers beaten there raise it, raided villages 2 a day, all of it drifting back; its people,
its taxes and its rulers' standing follow. **Ours:** the sizes, as our days are 20 minutes, and that nobody moves to a lawless city.

**Two 30-day runs of the full map** (`docs/realm-bench.md`, December 2026, before tribes' carts were on the roads), with no town holding a city, so they say nothing of
loyalty and rebellions. Security was 59 and 58 on average. In the first there were 15 robberies near 53 cities, and 63 of 1,740 city days were under 40. In the second there were
no robberies, and 111 of 1,798 city days were under 40, every one with raided tribes: up to 16 for each took some cities to 0. That is why they take 30 at most now, which was not in either run.
Run it again once robbers are out more, and with a town that holds a city.
