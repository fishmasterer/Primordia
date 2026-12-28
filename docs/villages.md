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
| Goods | One good of its land. A cart brings 2 crates to its city's market every 2 days ("On the road" below). None comes in while the city is besieged, by a town or by lords |
| Recruits | Its chief's three places (`docs/squads.md`). The garrison takes one a day at most and leaves the first place for others |

What a city's people eat they partly buy: with too little food on its market's shelves up to 0.35 of what it eats doesn't come in (`docs/city-prices.md`). A castle has no market and
isn't touched by it.

A town of 24 with one of two tribes giving goes short in 13 days, and with neither in 6. The city sheet shows both halves of its food. The food of a tribe whose last cart was taken doesn't come in until its next one gets through.

Bannerlord's land and villages come to about the same shares: 15 a day from the land, and 6, 12 or 18 from each village.

## On the road

A tribe's goods go to its city by cart, as Bannerlord's villagers walk to town. World side: `neoforge/civ/war/TribeCarts`, moved with the lords by `Roamers`, tested by `RoamGameTests`.

- It sets out by day, each tribe's at an hour of its own (`VillageRules.leaves`), goes by the road or straight where there is none, and is in the city in about a minute.
- It turns for the nearest city that isn't beyond them when robbers come for it or an enemy lord is near, as its crew would lose, and goes on once they are gone.
- Near a player it is a trade cart with two people aboard, whose names say which tribe's it is and where it goes. Far from everybody it is only a note.
- **A player** who stops it finds its crates on the road. The city thinks 10 less of their town, and twice as much for each further one within 3 days of the last, up to 40.
- **Robbers** who hide near its way take it if no lord is within 48 blocks, and **a lord at war** with its city who comes within 12 blocks takes it for their own. Only parties that are really there: none is lost by a throw of the dice.
- Taken, its goods are lost to the city and that tribe's food stays away until another cart gets through, two days later. A town that holds the city hears of it.
- While its city is besieged none sets out, and one on the way waits. After a day it goes home.
- A city a town holds while nobody of that town is on gets its goods without a cart, as it did before there were any, and one on the way waits unseen. The same goes for all cities with `roamingParties` or `rivalRoads` off.

## Whose they are

- Always their city's. A town that holds the city, unless as Occupied, is a friend there and hires at half price.
- They stand with a town as their city does. Their chief says whom they answer to, and doesn't deal by itself.
- When a city leaves the record, those that stand are free tribes on their own, and those that were never built are gone.
- The Atlas shows them in their city's colour once the town has met the city.

## Nobody on a roof

Whoever is put down in a camp, a city or on a road stands on the ground: beside a hut or house, never on it (`Rivals.stand`, `Grounds.ground`). One of a camp's or a city's people who
ends up on a roof all the same is back in the street within about 5 seconds (`entity/OffRoofs`), unless they stand guard, perform or fight there, or are out to raid or steal.

## Raids

A player whose town isn't the city's friend may raid one (`neoforge/tribe/VillageRaids`), as a lord raids a village in Bannerlord.

- **Starting:** "Raid them" with its chief, or sneak and use its Totem with an empty hand. It takes the town's right to plant a War Banner. The city holds it
  against the town: 15 off its relation, and any treaty is broken, which needs the right to break the town's word.
- **Its people fight first.** They turn on every raider there. Nothing is taken while one of them stands.
- **Your troops** (`neoforge/tribe/CampFight`) join in if your party is within 64 blocks: 8 step out at its banner, and the next when one falls. It is the same at any tribe's camp
  once you strike one of its people, but not at an ally's. At most 3 of them go for a chief who fights as a champion. In a camp they have a wild creature's health, as its people do, and strike twice as hard: 24 of the lowest troops win and lose about 5. Who falls is hurt or dead as after any fight, and the
  others learn a little. When half have fallen (all, of 8 or fewer) the party is beaten and goes home. They go back to the banner when you leave, or after 30 seconds without a blow.
- **Then it takes 45 / (square root of the raiders + 5) minutes** beside the Totem (32 blocks): 7.5 alone, 5 for 16, 3.5 for 64. Raiders are the players there and
  those of their parties who can fight. A message says when it starts and the bar how long is left. It waits while nobody is there, which the bar
  tells whoever is within 128 blocks, and is off after a minute. Up to 8 of the party carry things to the Totem meanwhile. Whoever beats the camp without a raid is told how to begin one. A server that stops ends it too.
- **What they get:** 2 crates of its good and one of bread, by the Totem.
- **For 8 days** it gives no food, goods or recruits and can't be raided again; smoke stands over the camp. Its people come back one a dusk, as after any fight.
  Its city loses 2 security for each of those days, all of it back at the end, and its people feel it (`docs/city-safety.md`).
- **Not allowed:** a tribe of the town's own city; one of a city that paid to be left alone; one of another town's city, unless the two have been at war since
  yesterday or longer and somebody of that town is online.

**From Bannerlord:** the shape of the sum, the people fighting first, nothing given until it has mended (8 to 17 days there), 2 security a day. **Ours:** how fast it is, as our
days are 20 minutes; a raid that is broken off starts from nothing again; no war is declared by it, since a town and a city have none.

**Lords raid them too** in a war between rivals, and lords of the other side come to help: `docs/wars.md`.

Not here yet: lords who come to help against a player's raid.

## Try it

"The tribes of a city" on the Test menu, or:

`/primordia early citytribe` puts a tribe of the nearest rival city 40 blocks ahead. `/primordia early list` says where all of them are.
The server setting `villages` turns it off: no more are placed, and cities feed themselves.
