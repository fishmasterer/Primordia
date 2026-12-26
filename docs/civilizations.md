# Rival civilizations

A world's rival cities stand in groups of two or three, each under one ruler. A town deals with the ruler for all of them, and
wins the cities one by one. Rules: `core/civ/rival/CivilizationRules` and `Civilization`, tested by `./gradlew civTests`; world side:
`neoforge/civ/rival/Civilizations`, tested by `CivilizationGameTests`. Design: https://claude.ai/artifact/NMiiTRgFP9WKcqyqTDMwuy.

## Who stands with whom

- The 7 cities round a first town make civilizations of 3, 2 and 2; 9 make 3, 2, 2 and 2. Neighbours stand together: the
  grouping makes the ways between the cities of each as short as it can. Ties go by city id, so one ring always gives one result.
- Cities that are added later, for a player who joins or a second town, make civilizations of their own. A city with
  no other within 1,500 blocks stands alone until one comes.
- **Capital**: the highest level, then the most citizens; a Hermit city only if there is no other, as its chief
  keeps out of all dealings. Its chief is the ruler ("Ruler of Aurmark"); the others keep "Chief of".
- Each civilization has a name, a colour that no other in its world has while there are colours left, and the look of its capital.
- Free cities between two towns and Charter cities are in none.

## One foreign policy

| Belongs to the ruler, and holds for every city | Stays with each city |
| --- | --- |
| Treaty, pact, tribute, nemesis | Relation, gifts, words, trade, favours, paid raids, sieges |

- **Pacts and tribute** are settled at the capital, or by letter to it as before. Another city's chief says where its ruler
  sits. A pact is against a whole civilization and goes on while that has a city left. Tribute is asked once, at the capital's price.
- **Besieging any city** of a civilization under treaty breaks the treaty, and the ruler thinks 50 less of the town. The other cities don't turn on it.
- Its cities never raid, preach in, or feel crowded by each other. What a city makes of the other sides is as before
  (`docs/rivals-act.md`).
- **Union**: a treaty with the ruler covers all its cities, but each must also be Friendly (relation 30) to count as an ally.

## When cities change hands

- A city that a town wins leaves its civilization. If it was the capital, the largest city left rules, one that another
  city took in only if there is no other. Treaties, pacts, tribute and the nemesis go on under the new ruler.
- A city that is free again goes back to its civilization while that stands. Otherwise it stands alone.
- A city that another rival city takes in changes to that city's civilization. What it had agreed by itself is over.
- With no cities left, a civilization has fallen. Its record stays, with the cities it had.

## In code

- Ask `Civilizations.seat(server, city)` for the city that speaks for another, and never assume a city stands alone. A city in no civilization is its
  own seat, so callers need no special case. An id that was written down earlier (whom a pact is against, a nemesis)
  goes through `standIn`, as its city may have been won since.
- What the ruler agreed with a town is in that town's standing with the capital. `Dealings.inherit` moves it with the seat.
- Kept in `primordia_civilizations`: the civilizations, the cities each has lost, and the cities that are apart because a town held them when they came to be grouped. It is written once for
  each city and never worked out again. The rival city save is unchanged.
- **Old worlds** are grouped at the first start or the next town: cities nobody holds, by the same rules. Those a town holds stay
  as they are, in none. A treaty one city had is then its ruler's.
- `CityLooks` still builds each city in its own look and colour; the civilization's comes with the biome styles.
