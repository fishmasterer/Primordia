# The conquest of the world

Once a town has finished its Civilization stage, its leader may open Bannerlord's full map round it: 53 cities and 67 castles under eight
empires, with the tribes that feed them. It opens once in a world. Plan: https://claude.ai/artifact/LVeCDxdprDmoE9aBMrMFc5. None of the
numbers is playtested.

**So far no player can open it.** Its record, the search for its places and the opening are built; joining, leaving, winning and the leader's
choice come next.

| Part | Where |
| --- | --- |
| The record, the spots and who gets what | `core/civ/rival/ConquestRules` |
| World side | `neoforge/civ/rival/Conquest` |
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
