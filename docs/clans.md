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
- **The city's new lord** is one of the victors' who has none: the one it was taken from before, else whoever took it until their side has
  voted, else the one from the greatest city. With nobody waiting it is a stranger, with a temperament of their own.
- **A city that comes back** to the side it was taken from has its old lord again the next dawn, unless either lord is out, hiding or held.
- **A family ends** when its lord dies without a city. One whose side is gone serves the side with the fewest cities on its world from then.
- The towns that know the city hear of each of these.

**Some never had one.** A side of two cities or more keeps one such family, and in the conquest of the world its share of 20 in all, by its
cities, up to 3. A new map of the conquest starts with them; elsewhere, and when one ends, a side that is short finds another with a chance of
1 in 10 each dawn. Their lord leads troops as the lord of a city of level 2.

## Renown

A family is known by the battles its lord has won: against another lord or robbers, at a tribe's camp, or on a city's wall. Renown is never lost.

- A battle is worth `0.75 × kind × enemy^0.75 × odds^0.45`: kind is 0.7 on a wall, 0.6 at a camp and 0.5 in the open, enemy their strength, and
  odds theirs over ours, 10 at most. Lords who fought side by side share it by the strength each brought.
- **Tiers** begin at 50, 150, 350, 900, 2,350 and 6,150. A lord leads as many troops as that of a city of their tier, 5 at most, or of
  their own city's level if that is higher.
- A lord begins with just the renown of their city's level, so nobody's troops changed when this came.
- It goes with the family: out of a city, into another, and to the lord's heir.

## Sway

What Bannerlord calls influence: what a lord's word weighs on their own side. It may fall below 0 and is never above 1,000.

| Earned by | |
| --- | --- |
| A battle won | `0.6 × enemy^0.75 × odds^0.15`, shared like renown |
| Taking a city or castle by storm | 30 or 10 more, and 10 for each of its tribes, shared by those who stormed it |
| Ruling a side | 3 a day |
| Marching in another's army | (troop strength + 20) / 200 a day |

It is spent on **armies** (`docs/lord-armies.md`) and on **votes**. A lord begins with 100 to 200, by their own luck. The Journal's Rulers pages show a lord's
sway, but not their renown, and the lords without a city of the sides whose ruler's city your town knows.

## Who gets a place

A city or castle that lords take in war is voted on by the lords of their side at the next dawn (`VoteRules`). Until then it is with the lord
who took it, or with their ruler if it is a castle and they have no city.

- **Who may have it.** A city: those of the side without one, and whoever has it now. A castle: any lord of a city, but on a side with 6 places or
  more nobody who would then hold over a third of them.
- **Three stand**, those with the best claim: Bannerlord's sum (`FiefRules.merit`), with renown for the clan's tier. Whoever took it, rules,
  or holds little has the better one.
- **Every lord backs one**, by claim, by how they like them (a like temperament, and a little by luck that never changes), and themselves before others.
  A vote costs 20, 60 or 100 sway and counts 1, 2 or 3 points, by how far their choice is ahead of the next in their eyes. Nobody spends more
  than the least if it would leave them under 100, and who has under 20 has no vote.
- **The ruler has the last word.** They follow the vote unless another is worth half as much again to them. That costs them 20 sway a point.
- Whoever had the city and loses the vote waits for the next. With only one who may have it there is no vote.
- The towns that know the place or its ruler's city hear how it went. A place that changed sides meanwhile is not voted on, and neither is
  one that a town takes, or a city that comes back to the lord who lost it.

**Ours:** a lord leads one city at most and lives there, so nobody with a city stands for another, and only lords of cities hold castles. Bannerlord's clans hold any number of both.

## Who rules

A ruler who dies is followed at home by an heir (`docs/leaders.md`), who rules until the lords of the side vote at the next dawn (`VoteRules.crown`).

- **The three strongest stand**, by the strength they lead and a little by renown, if they have a city and are neither hiding nor held. The family
  that ruled is one of them only if it is that strong.
- **What a lord makes of one:** 3 for the strongest of the side down to -3 for the weakest, 1 to 3 more for the family that ruled, and 3 for
  themselves. Liking doesn't count.
- **A vote costs 20, 60 or 150 sway** and counts 1, 2 or 3 points: 60 if the choice is ahead by 1, 150 by 3. Most points win, on equal ones the family that ruled.
- **The winner's city is the capital** from then. Wars, trade agreements, treaties, pacts and tribute go along, as when a capital falls. The lords
  without a city move there.
- The towns that know a city of the side hear who rules. If the capital falls before the vote there is none, and the largest city left rules.

## For code

A lord is known by the id of their city everywhere: on their party, army, siege camp and captivity. One without a city is known there by the
family's own id instead.

- `Clans.home(server, id)` is the city a lord rides from. For one without a city it is their ruler's **under the family's id**, so that whoever
  asks for its side, leader or ruler is told of the lord. It must never be saved or paid into: `Clans.real` and `Clans.place` have the city itself.
- `Civilizations.of`, `seat`, `together` and `RealmWars.side`, `atWar` take either id. A list of a side's cities never has a family's: ask
  `Roamers.ours`.
- When a lord goes by another id, `Roamers.renamed` changes it on everything that is theirs.
- A save from before has no families without a city, and all its lords keep theirs.
