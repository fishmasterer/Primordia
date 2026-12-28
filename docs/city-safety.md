# How safe a city is

What happens on the roads round a rival city, to its tribes and at its gates is felt in it. Players read "Security" on its sheet, never "safety".
Rules: `core/civ/rival/CitySafety`, tested by `./gradlew civTests`. World side: `neoforge/civ/rival/Safety`, tested by
`RoamGameTests.aRobberyIsFeltInTheCity`. It is for rival cities, held or not. A player's own town has its guards' Security (`docs/town-sheet.md`),
and a castle has no people to be afraid.

## What makes it

| | 0 to 100 |
| --- | --- |
| Its walls and people | 40 |
| Its guards | up to 20, for one to every 6 citizens (`Security.needed`); up to 10 more for a garrison past the half it fills by itself |
| A robbery | -8, all of them together 20 at most |
| Robbers beaten | +5, 20 at most |
| Its raided tribes | what `VillageRules.unsafe` says until they have mended |
| Enemies at its gates | -15 while nothing gets in |

A quiet city stands at 60, and there nothing is other than it was before there was such a number. Robbers alone bring a guarded city to 40 at worst, where
no loyalty is lost: that takes a second thing, such as too few guards, a raided tribe or a siege.

- **A robbery** is a trader or caravan that robbers beat, or that a player stops. It counts for the nearest city within 1,000 blocks of the spot, whosever cart it was.
- **Robbers are beaten** by a lord who scatters them or by a caravan's guards, if too few are left to rob anyone.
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
- **A city taken by force** loses no loyalty to this in its first 3 days, while its new town finds guards for it. The sheet says how many it lacks.
- **Trade agreements** weigh it: an unsafe land is a worse partner (`CitySafety.asTown`).
- **Its people say so** when you talk to them, and its sheet has a line for each cause.

## Saving

World data `primordia_city_safety` keeps only what the roads did to each city and the day it was so. A city that isn't in it has quiet roads, so an older world
begins with every city at what its guards make. What has faded is dropped.

**From Bannerlord:** robberies near a town lower its security and robbers beaten there raise it, raided villages 2 a day, all of it drifting back; its people,
its taxes and its rulers' standing follow. **Ours:** the sizes, as our days are 20 minutes, and that nobody moves to a lawless city.

**A 30-day run of the full map** (`docs/realm-bench.md`, December 2026, before tribes' carts were on the roads): 15 robberies near its 53 cities, Security 59 on average, 93 of 1,740 city days
under 50, 58 under 40 and 5 under 25. Robbers alone can't bring a guarded city under 40, so
those were short of guards, besieged, or had raided tribes. One robbery weighed 5 in that run, with the same most.
