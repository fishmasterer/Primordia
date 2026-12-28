# Families of lords

Bannerlord's lords belong to a clan, and the clan holds the places. Ours belong to a city, so this gives every lord a **family** that is there
without one. Rules: `core/civ/clan` (`Clan`, `ClanRules`), tested by `RoamTests` in `./gradlew civTests`. In the world: `neoforge/civ/war/Clans`,
kept with the leaders in `primordia_leaders`, tested by `RoamGameTests.aLordOutlivesTheirCity`. None of the numbers is playtested.

## A lord without a city

- **When lords take a city**, or a town storms it, the lord it had rides on for the side that lost it, if that still has a city and feeds fewer
  than 2 families without one (3 in the conquest of the world). Their party, army, captivity and temperament stay theirs. Otherwise they bend the
  knee and lead the city for the victors, as every lord did before.
- **They live at their ruler's city**: they set out from it, rest and find troops there. They lead as many troops as the lord of a city of the
  level they lost, and do whatever other lords do. They are called "of" their side.
- **The city's new lord** is one of the victors' who has none: the one it was taken from before, else the one from the greatest city. With
  nobody waiting it is a stranger, with a temperament of their own.
- **A city that comes back** to the side it was taken from has its old lord again the next dawn, unless either lord is out, hiding or held.
- **A family ends** when its lord dies without a city. One whose side is gone serves the side with the fewest cities on its world from then.
- The towns that know the city hear of each of these.

In Bannerlord a clan without a place waits for a vote on the next one. Votes, renown and influence are not built yet.

## For code

A lord is known by the id of their city everywhere: on their party, army, siege camp and captivity. One without a city is known there by the
family's own id instead.

- `Clans.home(server, id)` is the city a lord rides from. For one without a city it is their ruler's **under the family's id**, so that whoever
  asks for its side, leader or ruler is told of the lord. It must never be saved or paid into: `Clans.real` and `Clans.place` have the city itself.
- `Civilizations.of`, `seat`, `together` and `RealmWars.side`, `atWar` take either id. A list of a side's cities never has a family's: ask
  `Roamers.ours`.
- When a lord goes by another id, `Roamers.renamed` changes it on everything that is theirs.
- A save from before has no families without a city, and all its lords keep theirs.
