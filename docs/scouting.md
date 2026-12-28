# Scouting: sight, tracks and hideouts

Bannerlord's rules, with one unit of its map as 8 blocks and one hour as 1,000 ticks. `core/skill/ScoutRules` has the numbers,
`neoforge/skill/Tracks` does it and `client/TracksClient` draws it. The best of the player and the heroes with them counts. The skill opens in Civilization, with the parties there are to see. Not playtested.

## Sight

A party sees 96 blocks by day and 48 by night, 0.48 more a point of Scouting and what talents add, 480 at most. Others are seen inside that times
1.1 less half of e^(-their number / 200), so few are seen later than many, and 0.7 times that in woods. It decides when a leader is warned of an enemy
(`Meetings`) and which lords, armies, robbers and caravans the players and their parties put on the [Atlas](atlas.md). The Hall and the cities and
castles a town holds see 200 blocks, whoever it is. Points add no pace: only talents do.

## Tracks

- Lords, robbers and caravans on the move leave one each hour, with odds of 0.5 and 0.01 more for each of them. Players' parties never do, nor lords in an
  army or before a city.
- One lasts up to 28 hours: longer after many, half as long in snow. They are kept in memory only, so a restart is a rain.
- Four times an hour each player's best scout looks as far as 0.8 blocks a point. They find one when their skill is over
  -75 + 100 x its age / 28 hours + 100 x how far / their reach + what the party has under 100, that last ten times at night.
- Only the finder sees it: footprints on the ground, more abreast where more went, a mark on the Atlas, and what it tells while they stand by it.

Each 25 points tell one thing more: how many (25), how long ago (50), how fast (75), how well trained (100), lord, robbers or traders (125), a lord's food (150),
laden or not (175), enemies or not (200), whose people (225) and who it was (250). Bannerlord tells of horses and captives where ours tells of the
troops' tier and the name. Numbers are given from and to, ten wide at first and exact at 300. The colour of the prints tells friend from enemy from 200.

## Hideouts

Each hour a player may spot a robbers' hideout inside 1.2 times their sight, with odds of 1 - (how far / that)^2. Anybody of a town who comes within 40 blocks sees it too.
It stays on their Atlas until it is cleared or left ([roaming parties](roaming-parties.md#hideouts)).

## What teaches

| What | Experience |
| --- | --- |
| A track found | 4, more for an old one and for a small party, times 10 for an enemy lord, 4 for robbers and 3 for an enemy's caravan |
| A hideout spotted | 500 |
| An hour at the head of a party | By its pace and size, more in woods, deserts and snow |
| A city met | 400, for the town's leader |
| Land nobody has been near for a minute, a chunk | 10 |
| A structure on such land | 100 |
| An empty map used | 50 |
