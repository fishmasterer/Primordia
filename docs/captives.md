# Captives

Beaten foes who are taken alive, as in Mount & Blade II: Bannerlord. They are troops of the other side, never anybody with a name, and
no player, companion or kin is ever held.

Rules: `core/civ/war/CaptiveRules` and `Captives`, tested by `./gradlew civTests`. World side: `neoforge/civ/war/Captured` (taking them,
their dawn) and `Ransoms` (selling them). None of the numbers is playtested.

## Taken

- **A won fight** with a party, on a battlefield or on the spot: all of the foes who are knocked out as it ends and live are caught. The leader chooses who of them comes along, as far as they can be guarded (`docs/loot.md`); until then, and if they never do, it is
  the best of them. Whoever still stands gets away (Bannerlord catches a quarter of those). A test battle against made-up foes gives none.
- **A raid beaten off** by a town, if an army walked to it: the raiders who fell and live go to the town's Jail, as far as it has room.
- **Their side** misses them: a rival city has lost them, as it has its dead, and must hire others (`docs/city-sheet.md`). A player's troops are gone from their party.

## Held

- **By a party:** one for every 2 of its troops (`GUARDS`). **In the Jail:** 16 for each Barracks of level 2 or 3 (`JAIL`).
- Beside the roster, not in it: `Party.captives`, `Garrisons.Garrison.jail`. They don't fight, count for no strength, take no room from
  troops, learn nothing and are paid nothing. Their wounds are seen to at once.
- **Dawn** (`Captured.dawn`): they eat as the troops they are with do. Those beyond the limit get away, those who won't serve first and of them the best. Then
  each of the others may offer to serve: 40, 30, 20, 12, 6 or 3 in a hundred by tier. Whoever has offered stays willing.
- A party that is beaten loses all of them. One that goes home puts them in the Jail, and those it has no room for get away at dawn.

## What to do with them

- **Take them in:** Let them join on the Party screen makes those who offered into troops of the party or garrison, for nothing.
- **Sell them** to any city or village: speak to its chief with the party beside you. It pays a quarter of the recruit price of their tier
  (`docs/squads.md`), as in Bannerlord, before the money scale. Those of its own serve it again. It goes to the town's fund (`MoneyRules.RANSOM`)
  and comes out of the city's market purse (`docs/city-prices.md`), which trade spends too: with that empty it buys no more until morning.
  The limit is on purpose: a small city can't afford a good captive, so the player carries them to a larger one, and ransom never becomes the best income.
- **Let them go.**

## On the screen

Captives is a page of the Party screen: the Jail on the left and those with the party on the right, or the buying city on the left. They
stand in the yard as troops do, in grey. It is all one `PartyDraft`: `HAND_OVER`, `ENLIST` and `FREE` are its steps.

## Saved

`Captives` and `Willing`, two lists of stacks beside `Stacks`, in `primordia_garrisons` and `primordia_armies` since version 3 of both. An
older save has none.

Tests: `GarrisonGameTests.captivesAreTakenHeldAndSold`, `beatenRaidersGoToTheJail`.
