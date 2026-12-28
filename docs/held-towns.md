# A town a ruler holds

Sky chose on 27 December that a rival who wins a siege of your town takes it for real, as in Bannerlord. This is that, bounded so that
nothing a player built or owns is ever lost. Config `townsCanBeTaken` (on); off, a ruler at a town only raids it. Code: `HeldTowns`,
rules in `HeldTownRules`, the fight in `TownRaids`, world data `primordia_held_towns` (Town, Holder, City, Day, Troops).

## The siege

- Only the **ruler** of a side takes a town: the lord of its seat. Every other lord only raids (`docs/town-wars.md`).
- Only in a war that goes, with a member of the town on and home, in a town past its first 3 days and outside its safe days, and with
  at least twice the strength that stands guard in it.
- He stops 90 blocks from the Hall and the town is told. He **camps a day** before the first assault.
- The assault is at night, his troops 18 at a time. No block is broken and there are no engines.
- The town falls only if his troops **hold the square for 2 minutes with nobody of the town in it, while its people are home**. Anyone
  of the town who steps back into the square starts that hold from nothing, so one death loses no town.
- Beaten off, or held till dawn: the siege is over, he goes home, and his side stays away 7 days played.
- If every member leaves during the assault it is lost as a raid is lost, with a raid's takings. The town is **not** taken.

The people of a town from before 0.43.0 are told once, at their next login, that a ruler can take it (`HeldTowns.warn`). The world
knows it has told them by the file `primordia_held_towns`, which is written even while nobody holds anything.

## While it is held

Whoever of the ruler's troops is left stands in the town, up to as many as the town could post itself. Nothing is carried off at the
taking, and nothing built is removed.

| Its people can | Its people can't |
| --- | --- |
| walk in and out, use their own chests, beds and stations | build or change town buildings or the plan (`Roles.may`, act BUILD) |
| keep party, heroes, items, and take their own troops out of the town | post troops in it, or make its citizens troops |
| spend the fund, which stays theirs | take in what the town itself earns a day from trade and works: it goes to the holder's market |
| keep the cities and castles they hold and what those pay | |
| trade, fight on, make peace, finish the stage and go to space | |

No lord comes to a held town and no city raids it, so no third side ever takes it from its holder.

## Getting it back, as it was

- **Retake it.** The leader or Marshal, or an ally's, plants a War Banner within 48 blocks of the Hall at night. The banner comes back
  to them and those who hold the town come out about the square. Killed to the last before dawn, the town is free. If not, it stays
  held, and those of them who fell are gone for good, so the next night is easier.
- **Buy it back** at any chief of the side that holds it, for 10 days of the town's income, by whoever may spend the fund.
- **Any peace** gives it back.
- **After 20 days played** it comes back by itself. Both are told 5 days before.
- When the holder's city is no more or has changed sides, it is free at the next dawn.

## Not built

A deal for it at the bargaining table, the holder's banner and troops to be seen in the town between fights, and anything between two
towns of players.

Tests: `RivalAimGameTests.aRulerTakesATownAndItComesBack`, `aLordFallsOnTheTown`, `anOldTownIsToldThatItCanBeTaken`; `WarTests.heldTowns`.
