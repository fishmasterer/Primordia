# The tribes of a city

Every rival city has two or three tribes of its own round it. They do what villages do for a town in Bannerlord: they feed it, send it
goods, give it recruits, and go with it when it changes hands. Plan: https://claude.ai/artifact/LVeCDxdprDmoE9aBMrMFc5. Rules:
`core/civ/rival/VillageRules`, tested by `VillageTests` in `./gradlew civTests`; world side: `neoforge/tribe/Villages`, saved in
`primordia_villages`, tested by `VillageGameTests`. None of the numbers is playtested.

In code a tribe of a city is a **village**. Players never read that word for it: for them a village is a small city (`docs/glossary.md`).

## Where

| Cities of the ring | Tribes each | Members at first |
| --- | --- | --- |
| 320 to 560 blocks | 2 | 4 or 5 |
| 560 to 860 | 2 | 5 to 7 |
| 860 to 1,200 | 3 | 6 to 8 |

So the 7 cities round a first town have 16. The two early villages of a world have 2 each, asleep like them.

- 120 to 220 blocks from its city and nearer to it than to any other city, 120 from any other camp, 256 from a Hall or Nest, 400 from a
  player's Totem. A city that is placed later keeps 120 blocks from them.
- Never over a chunk that was ever made, nor where a Minecraft village could start. Only the record is made: the camp is built when
  somebody first comes near.
- Looked for once for each city, one city every 10 seconds, old worlds too. **Where there was no room, the city's own fields make up for the tribe
  for good**, so a world that was explored before plays as it did.
- One that can't stand where it was put moves within the same ring round its city.
- Free and Charter cities: a free city has tribes like any other, a Charter city has none.

## What they are

Ordinary free tribes (`docs/early-peoples.md`): the owner is `RivalTribe.NOBODY`, so everything that skips free tribes skips them. Which city they belong
to is kept apart, in `primordia_villages`. Nobody takes them on as one of a new tribe's five rivals, and robbers don't come from them: ask
`Villages.onTheirOwn` for the tribes that belong to nobody. One more member joins every 3 days, up to 12, while nobody is missing.

## What they give

A tribe gives while its Totem stands, at least half its people are there, and it has mended from its last raid.

| | How much |
| --- | --- |
| Food | A city's own land gives 0.4 of what it eats, and its tribes share out 0.7. With all of them that is 1.1, as every city had before |
| Goods | One good of its land. A cart brings 2 crates to its city's market every 2 days. None comes in while the city is besieged, by a town or by lords |
| Recruits | Its chief's three places (`docs/squads.md`). The garrison takes one a day at most and leaves the first place for others |

A town of 24 with one of two tribes giving goes short in 13 days, and with neither in 6. The city sheet shows both halves of its food.

Bannerlord's land and villages come to about the same shares: 15 a day from the land, and 6, 12 or 18 from each village.

## Whose they are

- Always their city's. A town that holds the city, unless as Occupied, is a friend there and hires at half price.
- They stand with a town as their city does. Their chief says whom they answer to, and doesn't deal by itself.
- When a city leaves the record, those that stand are free tribes on their own, and those that were never built are gone.
- The Atlas shows them in their city's colour once the town has met the city.

## Raids

A player whose town isn't the city's friend may raid one (`neoforge/tribe/VillageRaids`), as a lord raids a village in Bannerlord.

- **Starting:** "Raid them" with its chief, or sneak and use its Totem with an empty hand. It takes the town's right to plant a War Banner. The city holds it
  against the town: 15 off its relation, and any treaty is broken, which needs the right to break the town's word.
- **Its people fight first.** They turn on every raider there. Nothing is taken while one of them stands.
- **Then it takes 45 / (square root of the raiders + 5) minutes** beside the Totem (32 blocks): 7.5 alone, 5 for 16, 3.5 for 64. Raiders are the players there and
  those of their parties who can fight. It waits while nobody is there and is off after a minute. A server that stops ends it too.
- **What they get:** 2 crates of its good and one of bread, by the Totem.
- **For 8 days** it gives no food, goods or recruits and can't be raided again; smoke stands over the camp. Its people come back one a dusk, as after any fight.
  Its city loses 2 security for each of those days, all of it back at the end, and its people feel it (`docs/city-safety.md`).
- **Not allowed:** a tribe of the town's own city; one of a city that paid to be left alone; one of another town's city, unless the two have been at war since
  yesterday or longer and somebody of that town is online.

**From Bannerlord:** the shape of the sum, the people fighting first, nothing given until it has mended (8 to 17 days there), 2 security a day. **Ours:** how fast it is, as our
days are 20 minutes; a raid that is broken off starts from nothing again; no war is declared by it, since a town and a city have none.

**Lords raid them too** in a war between rivals, and lords of the other side come to help: `docs/wars.md`.

Not here yet: lords who come to help against a player's raid; carts that can be seen on the road.

## Try it

"The tribes of a city" on the Test menu, or:

`/primordia early citytribe` puts a tribe of the nearest rival city 40 blocks ahead. `/primordia early list` says where all of them are.
The server setting `villages` turns it off: no more are placed, and cities feed themselves.
