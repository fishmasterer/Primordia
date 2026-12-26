# City prices

What a rival city pays for a crate follows how much of that good it has, as in Mount & Blade II: Bannerlord. It is step 3 of the
Bannerlord plan. Rules: `core/civ/rival/CityPrices` and `PriceBand`, tested by `./gradlew civTests`; world side:
`neoforge/civ/rival/CityMarket`; numbers: `crate_glut` to `crate_scarce` and `mark_up` in the `income` part of `civ_tuning.json`.

| The city has | The keeper says | A crate pays | Trade bar |
| --- | --- | --- | --- |
| Far too much | "We're drowning in it." | 50 | 1 |
| Plenty | "We have enough." | 75 | 2 |
| Its usual share | "A fair price." | 100 | 3 |
| Too little | "We need this." | 150 | 6 |
| Almost none | "Name your price." | 200 | 8 |

A crate is 16 of one item. The pay is times the difficulty's share, and the bar times the trait's, as before.
A city pays for a crate of its own speciality, but that adds nothing to the bar or its loyalty, since it may have just been bought there.

## Where a price stands

- A good **rests** at plenty if the city sells it, at too little if it is one of its three wants, and else at its usual share.
- Every **2 crates** sold there make it a band cheaper, and every 2 bought a band dearer; 3 in a stone city (level 4 on). The first
  crate of a want each day pays 150 as long as the town sells one a day of it, as it always did.
- The city evens out **a crate a day**, and makes 2 lots a day of what it sells. A price moves 3 bands at most.
- It is the city's own stock, so two towns that sell to it share it. A Merchant's caravan brings 2 crates a day of its
  partner's first want.

| What happens to it | What is dearer |
| --- | --- |
| It lost a fight in the last 3 days, has under 2 days of food, or held a festival yesterday or today | food, one band |
| It has no food at all | food, two bands |
| It is at war through a pact | timber, stone, metal, sand, clay, glass and coal, one band |
| Another town besieges it | everything rests at 200, and falls as crates get in |

The town that lays a siege never gets the siege's prices. A crate of something to eat adds 48 food to the city's store, so a
hungry city can be fed.

## Buying

The market keeper sells 4 lots a day of its speciality to each town, 2 of a worked good such as iron, a crate each, from the buyer's own purse. The price is what
the city would pay for the same good once the lot is gone, and a fifth more; half that mark-up in a city the town holds, and none
in a Partner. So a lot sold straight back never makes money, and one carried to a city that is short of it does. Gifts
and the Fair still count in lots of 8 or 16.

## Knowing prices

The keeper's screen shows what each want pays now, and what it pays for the crate in your hand. The Atlas's Trade page shows them too
while the town knows the city's true numbers (`docs/city-sheet.md`). A chief's **News** ends with one line of price news: the most
urgent trouble at a met city, or else the best good to carry from one met city to another.

Market crews and trading vehicles sell what pays most first.

## Pace

`TradePriceSim` (in the core tests) sells crates day by day under these prices and the ones before. With all three wants in turn a
neutral city's bar fills in 17, 9 and 6 days on a trail, road and rail, the same as before. With one want alone it takes 17, 11 and 11
days, where it took 20, 16 and 12.

## Saving

`Shelves` in `primordia_rival_cities`: for each city, the goods away from their usual share, how many crates and on which day. A
file without it loads with every price at rest, so the format has no new version. `Festivals` in `primordia_rival_acts` is the
same.

Left for later steps: carts that carry real goods and blockade, trade rank, the bargaining table.
