# The conquest of the world

Once a town has finished its Civilization stage, its leader may open Bannerlord's full map round it: 53 cities and 67 castles under eight
empires, with the tribes that feed them. It opens once in a world. Plan: https://claude.ai/artifact/LVeCDxdprDmoE9aBMrMFc5. None of the
numbers is playtested.

## The leader's choice

A button on the Towns page (`ConquestTowns.choice` and `press`), once the town has raised its last banner or its allies have joined it. Space
opens just the same, and a town may do both. **Conquer the world** begins the search, which changes nothing. Then the button says what was found,
and **Open the conquest** is pressed twice. Later it is **Join the conquest** for other towns, and **Leave the conquest** for those in it. If a town
plans a map and doesn't open it, another may plan its own after 3 days. The winners get a title on screen, a banner each, and a line at the Unity Spire.
Their leader is **King of the world** (`WorldKing`): a crown on the head, a title by the name, and a World Monument for the capital, which counts as a monument for the town's looks
and puts the crown on or takes it off. Whoever leads the town later has the crown and the title from then on. None of it makes anyone stronger.

| Part | Where |
| --- | --- |
| The record, the spots and who gets what | `core/civ/rival/ConquestRules` |
| World side | `neoforge/civ/rival/Conquest`, and `ConquestTowns` for the towns in it |
| Saved | `primordia_conquest`, and `Conquest` in `primordia_rival_cities`: which places came with it |
| Tests | `rivalTests` (`conquest`), `ConquestGameTests`; real land with `RealmBench` (`docs/realm-bench.md`) |

## From asking to open

| Stage | What it means |
| --- | --- |
| `NONE` | Nobody asked |
| `PLANNING` | Its places are being looked for, one look at the land at a time and away from the server's thread. Nothing is in the world yet |
| `READY` | The leader can see how many places fit. Under 30 new cities it can't open |
| `OPENING` | The places are being written down, all in one tick. A server that stopped meanwhile goes on with it at the next start |
| `OPEN`, `WON` | They stand |

- The full map counts what the town that opens it already has: 53 less the cities on its Atlas, and 67 less the castles round it.
- Cities lie 1,200 to 4,500 blocks from its hall, castles within 900 blocks of their lord's city, and at most 4 to a lord.
- No place lies where anybody has ever been, near a vanilla village, on claimed ground, or within reach of any town or player tribe.
- Each empire is a slice of the ring, so it lies in one piece and borders two others.
- A place is only built once somebody comes near. If it can't be built then, it is given up and stays on record with the reason.

In two spots of a real world (seed 77) all 46 new cities fitted, and 55 and 58 castles. The search took two minutes of reading land, of which
the server's thread did 1.3 seconds, 8 ms at most at once. In a game it looks every other tick, so it takes about ten minutes.

It was also opened in a real world of 0.42.0 with a town that had finished its stage: the town's 7 cities stayed as they were, and 46 cities, 58
castles and their tribes came in. After 30 days 4 cities and 7 castles were in other hands, the largest empire had 8 cities, and a tick cost 0.07
to 0.14 ms on average, with its longest at 12 to 19 ms on most days.

## The towns in it

- The town that opens it is in it. Any other joins by its leader once its own Civilization stage is over. The server setting `conquest` forbids both.
- Its cities go on the Atlas of a town in it. The Unity Spire, the union and the ring of 7 count `stageAtlas`, which leaves them out.
- A Launch Pad changes nothing here: a town with one may open it, join it and stay in it. Two towns in it may go to war for a place that came with it though only one of them has a pad (`TownWars.padsApart`), or its holder would be safe and nobody could win. For anything else the usual rule holds (`docs/player-wars.md`).
- A town that leaves ends its wars for the conquest's places at once.
- A town may leave after 5 days. It keeps what it entered with, gives back every place it conquered, and may join again after 10 days.
- Allied towns are one side, but only those in it: an ally outside is a side of its own and isn't drawn in.
- It is won by the side that holds every city and castle of it. The town with the most of them has the title.

`ConquestTowns.refusal` is the one place that says what a town may not besiege, raid, win over or go to war for:

| Whose place | Who may touch it |
| --- | --- |
| One that came with the conquest | Towns in it |
| One of the Civilization stage of a town outside it | No town in it, unless it is on its own Atlas too |
| One another town entered with | Nobody |
| One another town conquered, nobody of it on | Nobody, until it has been away for 7 real days |

Lords keep to the same (`Conquest.sheltered`): an empire's lords never go for a place of a Civilization stage, nor its lords for one of the
conquest. The last two rows are Sky's choice (27 December).

A town in it is raided and besieged itself as any town at war is (`docs/held-towns.md`): only while its people are on, and it always comes back. A
town outside is never at war with an empire, so none comes.

An empire's last city falls only to a player, as in the small stage. A side that holds more than half of the cities begins no war
(`Conquest.tooMuch`), and its lords take no more.

## Keeping the save safe

1. The record is on the disk as `OPENING` before the first place is written down, and the places are on the disk before it says `OPEN`.
2. Each start makes only what is missing. What stands is never touched.
3. Each place is marked in the cities' own file. If the record can't be read, it is made again from the marks, and there is no second conquest.
4. The cities' file went to version 10, so an older release refuses the world and doesn't run 53 cities by the rules for seven.
5. The last time a town was on is the latest real time seen, so it never goes back.
6. The whole plan stays on record, dropped places too.

## What it changes for the others

- An empire's cities fight through its lords and its wars alone, not by a city's own raids, preaching or absorbing.
- The sides of the conquest and those outside it have no border, so they never go to war with each other.
- Lords, roads and wars count its places from the day it opens, though none is built yet. Its walls count as they will be built.
