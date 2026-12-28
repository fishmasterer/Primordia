# What people say of a town

A town makes itself a name by what it does, as a lord does in Bannerlord. People in rival cities and lords on the road speak of it, and like the town more or less for it.
Rules: `core/civ/rival/TownName`, tested by `TownNameTests` in `./gradlew civTests`; world side: `neoforge/civ/rival/TownNames`, saved in `primordia_town_names`, tested by
`VillageGameTests.aTownIsKnownByItsDeeds`. None of the numbers is playtested.

## Four sides

Each runs from -100 to 100. Nobody speaks of it before 25, and from 60 everybody has heard. It never fades: only deeds of the other kind change it.

| Side | Good | Bad | Ruler who goes by it |
| --- | --- | --- | --- |
| Mercy | merciful, very merciful | harsh, cruel | Devout |
| Faith | honest, true to its word | unreliable, faithless | Merchant |
| Giving | generous, very generous | stingy, greedy | Builder |
| Courage | brave, fearless | timid, cowardly | Martial |

A Hermit doesn't listen to talk.

## Deeds

| Side | Up | Down |
| --- | --- | --- |
| Mercy | Spare a city you took 15, let a captured leader go for nothing 8, help on the road 3 a day, bury fallen foes 3 a day | Devastate a city 35, pillage one 15, raid a tribe 8, raid a city at dawn 8, strip fallen foes 4 |
| Faith | Do what a governor asked 4 a day | Break a treaty or pact 35, a trade agreement 25, a promise not to trade 20, let a governor down 8, rob a caravan 6 |
| Giving | Deal with a city's trouble 5 a day, a gift 3 a day | Demand tribute 8, leave troops unpaid or hungry 3 a day each, send people in need on 4 |
| Courage | Take a city 10, beat foes 1.5 times as strong as your party 6 | Call off an assault 5, pay a lord to let you pass 5 |

Small good deeds count once a day for the whole town, so that nobody buys a name in an afternoon. Chat tells the town's members when it becomes known for something or stops being so.

## What it does

- **Rulers and lords** think 5 better or worse of the town for each of the two levels, by the one side their temperament goes by. It is a line on the city's card
  ("You are known as merciful"), holds as long as the name does, and never drifts. They say so when they are met, in their hall or on the road.
- **A city's market keeper, captain and priest** have two tempers each (`docs/city-sheet.md`), and not all of them admire the good end. Each is worth 5 a level on top of what their
  city thinks, which opens or shuts their places for recruits. Their page says what they like, and they greet the town by what they feel most about.
- **The Journal's Town tab** has "Known as", the strongest first.
- Nothing else reads it: no price, bar, war or raid goes by it but through what a city thinks of the town.

**From Bannerlord:** a lord's mercy, honour, generosity and valour move by deeds in much larger steps down than up; people like those who are as they are and dislike the opposite.
**Ours:** the name is the town's, not one player's, since a town's deeds are shared; a ruler goes by one side only; a voice may admire the bad end; and the numbers.
**Left out:** the calculating side, which has nothing to stand for here.

**Balance check, December 2026:** the size is right, as a ruler's 10 is what one gift of 1,000 credits gives. Because nothing fades, a patient town gets to 60 by small daily deeds in a few weeks
(faith, giving and mercy have such deeds, courage has none) and stays there. That is fine at this size. **If anything larger ever reads the name, such as prices, war sums or lords who change sides, slow the
daily deeds first.**

Rival cities make no name for themselves, so a 30-day run without a player is the same with and without this, and no run covers it: it is tested by its rules only.

Heroes judge the deeds themselves, not the name (`docs/hero-hearts.md`).
