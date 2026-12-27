# Trade agreements

Two lands agree to trade: their caravans prefer each other's cities, and every visit pays whoever owns the city. The rules are
Bannerlord's, with its money at a fifth. A **land** is a civilization, a city that stands alone, or a town of players with the cities it holds.

Rules: `core/civ/rival/TradePacts`, tested by `TradePactTests` in `./gradlew civTests`. In the world: `neoforge/civ/rival/TradeAgreements`,
kept in `primordia_trade_agreements`, tested by `RoamGameTests` and `TownGameTests`. It needs `roamingParties` and the city dealings.

## Who may have one

- At peace, and neighbours: a city of the one within 1,500 blocks of one of the other's, as for a war (`docs/wars.md`).
- Two for each land at most, and one with the same land.
- Not with a land whose capital is a Hermit city, nor with free and Charter cities.

## What it is worth to a ruler, 0 to 100

| What | Adds |
| --- | --- |
| Alike in wealth: `d` is how far apart the average prosperity of their cities is, 1,000 for each city or town level | 45 x (2,500 - d) / 2,500, and nothing from 2,500 apart |
| Shared border: the share of all foreign cities near its own that are the other's | share x 50, 30 at most |
| How safe the other's cities are, 0 to 100 | (safety - 85) x 0.4, from -5 to 0 |
| What its ruler thinks of the other, -100 to 100 | a tenth |
| Always | 2.5 |

A ruler proposes above 50 and says yes from 50. So wealth alone, 47.5, is never enough.

## How one is made

- **Rival rulers**, each dawn from day 5: each city of a land proposes with a chance of 0.25 x the lesser of 0.33 and 1 / (cities + 2), to one
  other land picked by chance. In Bannerlord each clan does so, and here a city is a clan. The other ruler answers at once.
- **A town asks** a ruler's governor, on the page Talk about trade. The leader, a steward or an Envoy may. The button says what is missing if it would be refused.
- **A ruler asks a town** only while somebody who may answer is on. The offer waits 3 such dawns, as others do (`docs/city-dealings.md`). A no costs nothing.
- Towns make none with each other yet.

## What it does

- **Caravans** count a partner's cities twice when they choose where to go. That goes for cities' caravans and for players' (`docs/roaming-parties.md`).
- **Each visit** of a partner's caravan pays 100 to the owner of the city: a town's fund, or the market keeper's purse of a rival city. The money
  is new. A town with nobody on gets nothing. Bannerlord pays 500 to a kingdom's clans.
- **War**: when a rival weighs a war on a partner, what there is to win counts 0.7. It isn't a ban.

## How it ends

- After 84 days, counted while the server runs. It isn't renewed, but can be made again.
- By a war between the two, at once. The one who was attacked thinks 50 less of the other. Between rivals that fades after 84 days. A town
  breaks one by attacking a city of its partner or by setting another city against it.

By a sum over 400 made-up worlds of 3, 2 and 2 cities and 200 days, the first is made around day 9 and 1.3 stand at any time.

## Not as in Bannerlord

Nobody pays the 200 influence, as there is none here to spend. Marriages and alliances, which add to the score there, don't exist here yet.

## Saves

`primordia_trade_agreements`: `Agreements` (`A`, `B`, `Until`) and `Grudges` (`By`, `On`, `Until`). A town's grudge is part of its relation
with the ruler. An offer to a town is progress in its standing, as other offers are (`offerTrade`).
