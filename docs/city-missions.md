# What cities ask of a town

Spore's cities send missions, and an unhappy city opens one by itself. Here a rival city's governor has something to ask, and
a town's own citizens ask when they are unhappy. Players read "Hear its ask" and "Asked of you", never "mission".

Rules: `core/civ/rival/CityMissions` (pure). World side: `neoforge/civ/rival/CityAsks`, and `TraderEscort` for the trader
on the road. Saved in world data `primordia_missions`. Server setting `cityMissions`. Numbers: the `missions` section of
`data/primordia/civ_tuning.json`, all of them ours: Spore's own pay for these was not read.

## What a governor asks

Time is cut into windows of 3 online days of the town. In each, a city that nobody holds, that the town's relation with
is 0 or more, asks with a chance of 6 in 10. What it asks is drawn from the two ids and the window, so everyone hears the
same and nothing is saved until someone answers.

| Ask | Done when | Days | Pay |
|---|---|---|---|
| Delivery | 16 of a wanted good are handed to the governor, by any member | 3 | 500 |
| Escort | The city's trader reaches 10 blocks from the Hall | 2 | 1,000 |
| Festival | A festival with at least one star ends with the city as guest of honour. Asked only of a town with a Temple | 5 | 500 |
| War | The town takes a third city by force. Asked from relation 25, of a city it could be set against | 8 | 2,000 |

- Pay goes to the town's fund, times the difficulty's share. Done is relation +5, late or a lost trader is -10 (Spore's one step), turned down -1.
- Any member takes an ask on or does it. Turning one down costs relation, so it is for those who may spend the fund. The news names who.
- At most 3 at a time for a town, one from each city.
- No city at war with the town, hostile to it, under siege or held by another town asks anything. If that happens while one
  is open, or its target is won some other way, it ends with no cost.
- Days are the town's online days, so nothing runs out while nobody is on. No ask is ever against a player's town.

**The trader** walks after the nearest member within 24 blocks and waits where it is left; the place is saved. Players can't
hurt it. Past halfway, if a city hostile to the town would raid it, two or more of that city's robbers come once. If the
world has no hostile events, none do.

## Unhappy cities

- **A held city** whose mood is below 35 asks for 16 of what would help its lowest mood line: bread, bricks, pumpkin pie or
  arrows. That gives loyalty +3, as a citizen's request does, and no money.
- **The town itself**: when a day dawns with its mood below 35, its citizens ask for what they miss most. When that line of
  the mood rises, the mood goes up to the next band at once and a protest over it ends. One in each window.
