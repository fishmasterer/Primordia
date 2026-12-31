# Raids at dawn

A town sends its garrison to raid a village or free city, for captives and loot. Rules: `core/civ/war/DawnRaidRules`, tested by `./gradlew civTests`. World side:
`neoforge/civ/war/DawnRaids`. Game test: `SiegeGameTests.aGarrisonRaidsACityAtDawn`. None of the numbers is playtested.

- **Order.** "Raid at dawn" beside a city on the Atlas opens a page like a letter (`CityTalk.raidPage`): your garrison against theirs as far as you know it, what a win
  brings and what it costs. The leader, a steward or the Marshal gives the order, and only one stands at a time. It can be called off until the town's next dawn.
- **Who goes.** Everyone of the garrison at home who can fight. They are back at once, and nobody sees the fight. With raiders at home that dawn they wait for the next one.
- **Who can be raided.** Any city on the Atlas that you have met, that no town holds, that is not under siege and has not paid you to leave it be.
- **The odds.** Chance plays no part, and only guards who are at home count: a city whose army is on the road is easier to raid. As strong as the guards is a win, twice as strong an easy one, weaker is a defeat.

| | Beaten off | Win | Easy win |
| --- | --- | --- | --- |
| Its guards knocked out | up to a quarter | half | half |
| Its stockpile | nothing | a tenth | a fifth |
| Its market keeper's purse | nothing | a quarter | half |
| Captives | none | those knocked out who live, as far as the Jail has room | the same |

- Those of its guards who fall die by the chance of their tier, as in any fight nobody sees (`docs/knock-outs.md`). It hires nobody that day or the next. A Hermit city's stores can't be found.
- **Yours** learn from it, and some are hurt or lost, as in a raid on the town nobody was home for (`docs/squads.md`).
- **It costs** 30 relation with the city, and so with its whole civilization, and 10 with each other nation one of whose cities trades with it, win or lose. It ends any treaty, as an attack does.
- **Saves.** The order is `raid.ordered` in the town's standing with the city. No format changed.
- Test menu: "Raids at dawn".
