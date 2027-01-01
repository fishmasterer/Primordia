# Rival civilizations

A world's rival cities stand in groups of two or three, each under one ruler. A town deals with the ruler for all of them, and
wins the cities one by one. Rules: `core/civ/rival/CivilizationRules` and `Civilization`, tested by `./gradlew civTests`; world side:
`neoforge/civ/rival/Civilizations`, tested by `CivilizationGameTests`. Design: https://claude.ai/artifact/NMiiTRgFP9WKcqyqTDMwuy.

## Who stands with whom

- The 7 cities round a first town make civilizations of 3, 2 and 2; 9 make 3, 2, 2 and 2. Neighbours stand together: the
  grouping makes the ways between the cities of each as short as it can. Ties go by city id, so one ring always gives one result.
- Cities that are added later, for a player who joins or a second town, make civilizations of their own. A city with
  no other within 1,500 blocks stands alone until one comes.
- **Far cities**: a world that began with them has 7 more cities and 3 castles past the ring of a town, 1,450 to 2,050 blocks out (1,200 to 1,680 in a world of square
  cities). The three most remote found a civilization of their own; each of the rest joins the nearest that has room, so that every side has three or four cities and
  as many lords (`CivilizationRules.join`, `neoforge/civ/rival/FarCities`). They are on the Atlas and can be met, won and lost like any other, but **no stage needs them**: the
  Unity Spire, the last cities that give in by themselves and the number of a second town's own cities leave them out (`RivalCityData.stageAtlas`). Their lords ride from the
  first day, and each is built when somebody first comes near, as in the conquest. They send no raiders or preachers of the older kind, only lords. They are looked for one
  spot every 10 seconds, the land read off the server's thread. A world from before them has none.
- **Capital**: the highest level, then the most citizens; a Hermit city only if there is no other, as its governor
  keeps out of all dealings. Who stands by its bell is the ruler ("Ruler of Aurmark"); the others are "Governor of" their city.
  In a capital with a great hall (`docs/castles.md`) the ruler is there instead, and a governor who deals for them stands by the bell.
  The ruler is also the lord who leads the capital's troops, so while they are out on the roads (`docs/roaming-parties.md`) the bell has a
  "Governor of" the capital instead, who deals for them. Tribes and camps have chiefs; cities don't.
- Each civilization has a name, a colour that no other in its world has while there are colours left, and the look of its capital.
- Free cities between two towns and Charter cities are in none.

## One foreign policy

| Belongs to the ruler, and holds for every city | Stays with each city |
| --- | --- |
| Treaty, pact, tribute, nemesis, a town's named enemy | Relation, gifts, words, trade, favours, paid raids, sieges |

- **Pacts and tribute** are settled at the capital, or by letter to it as before. Another city's governor says where its ruler
  sits. A pact is against a whole civilization and goes on while that has a city left. Tribute is asked once, at the capital's price.
- **Besieging any city** of a civilization under treaty breaks the treaty, and the ruler thinks 50 less of the town. The other cities don't turn on it.
- Its cities never raid, preach in, or feel crowded by each other. What a city makes of the other sides is as before
  (`docs/rivals-act.md`).
- **Standing** is one number from -100 to 100 between a town and a whole civilization, kept by the civilization's id, so that it stays
  when the capital moves. What a town does to one of its cities all of them know, and it counts once. A city in none, or one that a town
  holds, has its own: it starts from what the civilization it left thought. Read and change it only through `neoforge/civ/rival/Opinions`.
  What a single city adds, such as its trait, comes on top (`RivalCities.standing`).
  So does what the town's people and the city's are to each other in the food chain, which is never saved ([peoples.md](peoples.md#the-food-chain)). In a world from before (0.45) a civilization starts
  at the average of what its cities thought, those the town never met left out.
- **Union**: a treaty with the ruler covers all its cities, but each must also be Friendly (relation 30) to count as an ally.

## When cities change hands

- A city that a town wins leaves its civilization. If it was the capital, the largest city left rules, one that another
  city took in only if there is no other. Treaties, pacts, tribute and the nemesis go on under the new ruler.
- A city that is free again goes back to its civilization while that stands. Otherwise it stands alone.
- A city that another rival city takes in changes to that city's civilization. What it had agreed by itself is over.
- With no cities left, a civilization has fallen. Its record stays, with the cities it had.
- A city that has had enough of its ruler may rise and leave (`docs/unrest.md`).

## The war map

The town sheet has a War map page under Your town. It opens the Atlas (`docs/atlas.md`) with War chosen, so any Atlas shows it too.

- **On the land**: each side's borders in its colour, met cities, rumours, other towns, the members who are on, plans, the town's
  parties, and red banners where a siege or raid is due. The rival lords, armies and robbers that the town can see, and the sieges
  at cities it has met, stand there too (`docs/atlas.md`, "Whom the town sees"). Tribes, wellsprings and Claim Posts stand back.
- **In words**: what is due, up to three lines at the top right. A city you pick names its civilization: its ruler's city, its other
  cities, those it lost, whom it is at war with and how it stands to you.
  Then what its people are like in war, such as "Tank: never starts a war, and never ends one early" ([wars.md](wars.md#by-way-of-life)). A city you haven't met is counted but never named.
- **Plans**: press Pin a plan, click the land and write up to 40 letters. Any member may, 12 to a town. Members who are on hear of it at once,
  the others when they log in, until they have looked at the map. Whoever pinned a plan picks it and takes it down, and so may the leader, stewards and the Marshal.
- It orders nothing. Rules: `core/civ/rival/WarMap`; world side: `neoforge/civ/rival/WarMaps`, saved in `primordia_war_maps`.

## In code

- Ask `Civilizations.seat(server, city)` for the city that speaks for another, and never assume a city stands alone. A city in no civilization is its
  own seat, so callers need no special case. An id that was written down earlier (whom a pact is against, a nemesis)
  goes through `standIn`, as its city may have been won since.
- What the ruler agreed with a town is in that town's standing with the capital. `Dealings.inherit` moves it with the seat.
- Kept in `primordia_civilizations`: the civilizations, the cities each has lost, and the cities that are apart because a town held them when they came to be grouped. It is written once for
  each city and never worked out again. The rival city save is unchanged.
- **Old worlds** are grouped at the first start or the next town: cities nobody holds, by the same rules. Those a town holds stay
  as they are, in none. A treaty one city had is then its ruler's.
- A city nobody holds builds in its capital's look and colour, in the style of its own land (`CityLooks.own`). One that stands otherwise,
  as on an old world, flies the colour at once and is rebuilt a building a day.
