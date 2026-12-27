# Dealing with a rival city

Step 3 of making the Civilization stage work as Spore's does. Everything here is done at the city's governor, and gifts, words
and the answer to a demand also by letter from the Atlas once the town has met the city. As in Spore those need no visit. A pact, a paid raid,
stopping trade and buying the city do. Rules:
`core/civ/rival/CityDealings`, tested by `./gradlew civTests`. World side: `neoforge/civ/rival/Dealings`; the screen is
`CityTalk`. Numbers: the `dealings` part of `data/primordia/civ_tuning.json`. Sums below are before the money scale.

| Deal | Who | What it does |
| --- | --- | --- |
| Gift | any member, own purse, one a day for the town | 1,000, 2,000 or 4,000 for relation +10, +20 or +40; a third of that under a treaty |
| Kind or hard word | leader, steward or Envoy, one a day | relation +10 or -10 |
| Bargain | leader, steward or Envoy, once in 3 online days for each city | credits and goods for credits, goods, a war beside the town or an end to trade: see "The bargaining table" |
| Break the pact | leader or Envoy only, asked twice | the town pays 4,000, relation -50, the treaty ends |
| Pay for a raid | leader, steward or Envoy | 600 a level of the city paid; at dawn it raids a weaker city, which takes it as the town's war |
| Tribute | leader, steward or Envoy answers | 600 a level of the city that demands it |
| Trade agreement | leader, steward or Envoy, with a ruler | for 84 days caravans prefer each other's cities, and each visit pays the city's owner: `docs/trade-agreements.md` |
| Stop or start trade | leader, steward or Envoy; breaking a promise not to trade, leader or Envoy only, asked twice | caravans and crates stop; the Trade bar holds for 3 days, then falls as usual |

- **A pact** is a war against a third city, bargained for at the table: a treaty stands, and that city's relation with the town falls to -40 at least.
- **Cities at war through a pact** raid each other whenever they are due to act, the stronger on the weaker, in place of what
  their trait would do. A pact ends when any town comes to hold either city; the treaty stays. Besieging a city under treaty
  breaks it, at -50, and only the leader or the Marshal can: the banner must be planted twice within 10 seconds.
- **A treaty** means the city doesn't raid the town or its cities, and sends no relief against its sieges.
- **A raid** follows `RivalActRules`: under three quarters of the raider's strength, a fifth of the stock. For a pact or for pay
  a city goes up to 1,024 blocks.
- **Tribute**: at a dawn with a leader or steward on, the most hostile city (-50 or worse) that is stronger than the town may
  demand it. Three such dawns without an answer count as a refusal, -10. Paid, it neither raids nor asks for 3 online days.
  Refused, it doesn't ask again until the relation has been above -50. One demand at a time, and none on Peaceful or
  with raids off. Answer at the governor or with `/town tribute pay` and `/town tribute refuse`.
- **Surrender**: with three quarters of the Atlas held for 2 online days, each city the town never attacked joins by itself,
  unless another town has a treaty with it. It is held as Joined, and hangs the banner of the route the town has won most
  cities by.

- **Civilizations**: a treaty, a pact and tribute are the ruler's and hold for every city of its civilization. The pact is asked at the capital
  (`docs/civilizations.md`).

## The bargaining table

Bargain, on the governor's screen, sits the player down with the governor. Rules: `core/civ/rival/CityBargain`; world side: `neoforge/civ/rival/Bargains`;
screen: `client/BargainScreen` over `client/editor/Hall`; numbers: the `bargain` part of `civ_tuning.json` (`BargainTuning`). It needs a visit.

- **The sum.** Everything on the table has one worth, and the governor says yes when what it gets counts for as much as what it gives. Credits count in
  full. Goods are worth what the city's market pays or asks for them now, and count 40% for the side that gets them and 210% for the city that
  gives them. So a swap of goods is always poor, and credits close the gap. The 40%, the 210%, the quarter and the 3 days follow Bannerlord.
- **What the town may ask for:** credits, up to a quarter of the market keeper's purse; goods from its stock; one war; one end to trade.
- **A war beside the town** costs 4,000 with a city that barely likes it, less the better it does, and one that surely would (relation 80) pays 2,000 for it itself.
  Only a ruler makes war, on the cities a pact could be against. A shared enemy is cheaper, from a relation of 0.
- **An end to trade** with the town's enemy, for 5 online days, costs 2,000 at a relation of 0 and nothing from 80 up.
- **Money** is the town's fund's. Goods come from and go to the player's bag and their town's vehicles within 48 blocks, as in a market.
- **Make it fair** changes the credits only. The scales on the table and the bar show the same thing.
- **Paying too much** adds 3 to the relation at most. **A gift**, with nothing asked for, goes by the rule for gifts: one a day.
- **Rest.** A city that closed a deal bargains again after 3 online days. It still takes a gift.
- **Tribute** it demands can be met at the table too, part of it in goods. Nothing can be asked for until it is.
- The server works every sum out again, and all of a deal happens or none of it. The last day is kept as progress (`bargained`), so the save format is unchanged.
- **To try it:** the Test menu's The bargaining table. Pictures: `./gradlew runClient -Pshots=bargain`.

## Cities that come to you

As in Spore, rival cities also come with offers of their own. Rules: `core/civ/rival/CityOffers`; world side: `neoforge/civ/rival/Offers`;
numbers: the `offers` part of `civ_tuning.json` (`OfferTuning`). Two cities are **enemies** when one is the other's nemesis
(`docs/rivals-act.md`) or a pact sets them against each other. **Dislike** is a relation of -20 or less.

| It asks | When | Accept | Refuse | Bargain |
| --- | --- | --- | --- | --- |
| Stand together against its enemy | it doesn't dislike the town, its enemy does, and the town has two cities or more, its own counted | a pact as above: 2,000 to the fund, and war | relation -10 | 4,000 instead, as likely as it is to agree to a pact; if not, it takes back its offer |
| Stop trading with its enemy | it dislikes the town, which has an open route there | the trade stops, relation +10 | relation -10 | 2,000 to the fund instead of the +10, one time in two; if not, that is a refusal |

- **When.** At a dawn with a leader or steward on, a city that has something to ask does so one time in four, and then rests 6 online
  days. A town hears one thing at a time, tribute included. Hermits, besieged cities and those that answer to another never ask.
- **Answer** at the governor, by letter, or with `/town offer accept`, `refuse` or `bargain`. Three such dawns without an answer count as a refusal.
  An offer is dropped if it no longer makes sense, say because the two made up or a town took one of them.
- **A stopped trade** is a promise for 5 online days. Starting it sooner costs 30 relation with the city that asked.
- **From Spore:** who asks what of whom, the three answers, the step a refusal costs, the 2,000 and the 4,000. In Spore the city that proposes has
  a second city too; most of ours have one, so that is left out. The odds, the days, what a stopped trade earns and the 5 days are ours.

## What a town can do back

Whatever rival cities do to a town, it can do to them, at the same price and under the same limits. Rules: `core/civ/rival/CityDemands`;
world side: `neoforge/civ/rival/Demands`; numbers: the `demands` part of `civ_tuning.json` (`DemandTuning`). While at least one of these can be done,
the governor's "Say a hard word" becomes "Be hard on it", a page with the hard word and whichever of the three apply. The rest are absent, not greyed out. They take a visit.

| Deal | Who | When | What it does |
| --- | --- | --- | --- |
| Demand tribute | leader, steward or Envoy | a ruler whose whole side has under three quarters of the strength of the town and its cities, with no treaty and no pact of the town's against it | paid: 600 a level of that city to the fund, never more than a fifth of its stock, which it gives up. The town may not besiege its side, or set anyone on it, for 3 online days, and its ruler takes no gifts from the town for as long. Relation -10, and -5 with each of its friends. Refused: relation -10, and it is twice as likely to choose the town as its next nemesis |
| Ask for an embargo, at the bargaining table | leader, steward or Envoy | a city that doesn't dislike the town and trades with an enemy of the town's | that trade stops for 5 online days, for 2,000 or less |
| Name an enemy | leader only, asked twice | a ruler with no treaty, while the town has no named enemy | for 6 online days its side thinks 20 less of the town and its enemies 10 more. It can't be taken back |

- **Whether it pays** goes by the gap in strength: 30% just under three quarters, up to 90% at a quarter or less. A Martial city is 0.6 times as likely, and
  a Hermit is never asked. The answer is the same all day. One demand a day for the town, one of the same city in 6 online days, and none
  while a city's own demand waits for an answer. Goods count 50 each, as in `docs/rivals-act.md`.
- **Friends** are the other cities of its civilization, and those it trades with.
- **The town's enemy**, for an embargo, is the one it named, one that dislikes it or has it as its nemesis, or one a pact of its own is against.
  Rival cities always dislike each other enough to agree.
- **A named enemy** counts as having the town set against it, so it is all but sure to choose the town as its nemesis in turn. A city whose
  enemy it is may agree to a pact against it from a relation of 0, four times in ten at least.
- Tribute and a named enemy are the ruler's and move with the capital. An embargo is the city's own.
- **To try one**: `/primordia test dealing <tribute, embargo or enemy>` sets two cities near you up for it and says which governor to visit.

## A shared enemy

When a town declares a siege on a city, sets another against it or stops its vehicles on the road, that city's enemies think 15 more of the
town for 5 online days. The town is told which. It holds once however often the town fights, and not for a city that dislikes the town or
that the town has lately fought too. Spore does the same with a passing opinion; the 15 and the 5 days are ours.

## Several towns on one server

- No deal ever sets a city on a player's town, or on a city a town holds. Tribute, an embargo and naming an enemy are only for cities no town holds. A paid raid whose target is taken first gives the
  money back to the fund.
- Everything belongs to the town. Each deal is told to every member who is on, with the name of who made it.
- Free cities and Charter cities make no deals.
- Server settings: `cityDealings`, and `cityOffers` for what cities ask by themselves.

What is kept is in the town's standing with the city, as progress (`dealings`, `pact`, `hired`, `embargo`), so the save format is
unchanged.

## Ending the stage by alliance

As in Spore, the stage can also end with no more cities to win. A town with at least 4 cities, itself counted, whose every
city left on the Atlas is its ally (under treaty and Friendly, or held by an allied town) is offered a union at dawn. Cities other towns took are
excused, no more of them than the town has won. The leader accepts on the Towns page or with `/town unite`, asked twice. Allied
cities nobody else holds or is allied to join the town, and the stage ends just as it does when the last banner goes up; no
Unity Spire is needed, and the star falls near the Hall. Rules: `core/civ/UnionRules`; world side: `neoforge/civ/Union`.

## Favours and news

Playtest 24 Dec: "the chiefs of other towns are practically useless other than greeting". So each governor also does
something for a town in its own city's way. Rules: `core/civ/rival/ChiefFavours`, tested by `./gradlew civTests`; world
side: `neoforge/civ/rival/Favours`; the buttons are on the governor's screen (`CityTalk`).

| Trait | Favour | Warm (relation 40 or more) | Close (75 or more), or a held city |
| --- | --- | --- | --- |
| Martial | Lend soldiers | the next raid on the town within 5 days comes with 2 fewer raiders (never fewer than one) | 4 fewer |
| Merchant | A loan of coin | half the city's tribute price into the town's fund | the whole tribute price |
| Devout | A blessing | Regeneration and Hero of the Village for 10 minutes, on every member who is on | 20 minutes, Hero of the Village II |
| Builder | Stone and timber | 24 materials into the stockpile | 48 |
| Hermit | What it knows | the nearest city on the Atlas the town hasn't met is met | the nearest two |

- Any member may ask. A favour costs 5 relation, and the same city grants one every 3 online days. A Hermit with no
  city left to tell of grants nothing.
- **A city the town holds**: its governor grants the large favour for nothing, whatever the relation, and its screen
  shows the governor and a button to move the governor to its next focus (as sneak-using the Hall does).
- **News**: any governor that isn't hostile (and every held city's) says what it has heard, most urgent first and three
  at most: its own city has the town as its nemesis, a raid on the town is announced, another met city has the town
  as its nemesis, which city another has its eye on, and the weakest met city nobody holds. After those comes a line of price news
  (`docs/city-prices.md`).
- Under siege a governor still won't talk: its answer is its last stand by the bell.
- Kept in the town's standing with the city as `dealings` progress (`favourDay`, `soldiers`, `soldiersUntil`), so
  the save format is unchanged.
