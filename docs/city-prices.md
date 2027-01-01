# City prices

A rival city has real stock of each good, makes some and uses some every day, and its prices follow from that, as in Mount & Blade II:
Bannerlord. It is step 3 of the Bannerlord plan, and the prices half of release 5 of the second one. Rules: `core/civ/rival/CityGoods` and `MarketTuning`,
with `CityPrices` for what a city is going through and `PriceBand` for the keeper's words, tested by `./gradlew civTests`. World side:
`neoforge/civ/rival/Markets` (stock, purses, caravans, prices seen), `CityMarket` (one look at a city's prices), `MarketDesk` (a trade) and
`client/MarketScreen`. Numbers: the `market` part of `civ_tuning.json`, with `crate` and `mark_up` in its `income` part.

A crate is 16 of one item. A market deals in the 23 goods of `RivalCityRules.GOODS`; a route still takes a crate of anything else, at half the usual pay.

## Stock

| People | Needs, of each good | Uses a day | Makes a day: speciality, from its land, other, wanted | Keeper's purse |
| --- | --- | --- | --- | --- |
| 12 (level 1) | 6 crates | 0.84 | 1.34, 1.09, 0.84, 0.50 | 600 |
| 24 (level 2) | 9 | 1.26 | 2.02, 1.64, 1.26, 0.76 | 1,200 |
| 24 (level 3) | 9 | 1.26 | 2.02, 1.64, 1.26, 0.76 | 1,800 |
| 40 (level 4) | 13 | 1.82 | 2.91, 2.37, 1.82, 1.09 | 2,400 |

- A city needs 3 crates of each good and one more for every 4 people, and uses 14% of that a day at the usual price: less of what is dear and
  more of what is cheap. So left alone its stock settles at 3.1 times its need of its speciality, 1.9 times of what its land gives, all
  of the rest, and 0.3 of what it wants. "Other" goods come with passing traders.
- **Supply** is what the city is used to having. Each day it goes 15% of the way to the stock. The price looks mostly at the supply, so a
  glut comes on slowly and fades slowly: a store that is doubled in one go brings the price to 0.86 at once, to 0.73 on day 8, and to 0.93 after 40 days.
- What nobody of a city's home (land, sea or caves) can make reaches it as little as what it wants: `LayerGoods`, [doors.md](doors.md).
- A besieged city gets nothing in, and only uses: under a town's siege and under rival lords' alike (`Sieges.shut`). It sells nothing, and no route delivers there.
- It is the city's own stock: every town and caravan shares it.

## Price

**Usual price x (need / (0.714 x supply + 0.286 x stock)) to the power 0.6, never under 0.1 or over 10 times the usual one**, as in Bannerlord, times the difficulty's share. Usual prices run from 60 for
cobblestone to 200 for iron (`CityGoods.WORTH`), and 50 for anything a market doesn't deal in.

| Price, of the usual one | The keeper says | Loyalty, at a city the town holds |
| --- | --- | --- |
| under 0.5 | "We're drowning in it." | 1 |
| under 0.85 | "We have enough." | 2 |
| under 1.25 | "A fair price." | 3 |
| under 2.2 | "We need this." | 6 |
| 2.2 or more | "Name your price." | 8 |

At a city it doesn't hold a delivery fills the Trade bar by Spore's sum instead ([city-bars.md](city-bars.md)).

- Each crate is paid at the price halfway between before it and after it, one after the other. The keeper keeps 6% each way: it asks 1.06 times
  the price and pays the price divided by 1.06. A city the town holds takes the same, and a
  Partner takes nothing, which is ours. So a crate sold straight back never makes money.
- Trouble raises what a city needs: food by 1.6 times after a lost fight, with under 2 days of food or at a festival, and by 2.5 with no food at
  all; timber, stone, metal, sand, clay, glass and coal by 1.6 at war; everything by 2.5 under a siege by lords or by another town. The town that lays a siege never gets
  its prices.
- **An empty food market makes the city hungry.** Its people buy 0.35 of what they eat there. While the shelves hold half of the food they settle at with nobody trading,
  they find all of it; below that it falls in a straight line to nothing on empty shelves (`Markets.fed`, `CityGoods.shelved`). A town of 24 kept bought out has 13 days until its people
  leave. The city sheet shows it as "Too little food at its market". Only a siege costs a hungry city troops, never this. Lords' parties buy no food below that half (`Markets.forArmies`).
- A crate of something to eat adds 48 food to the city's store, so a hungry city can be fed.

## Whose body

What a city uses and makes also goes by the bodies of its people ([peoples.md](peoples.md)). Rules: `core/people/BodyNeeds` and `KeeperFear`, tested by `./gradlew civTests` (`PeopleTradeTests`).

| Good | Who uses 1.6 times the usual | Who uses 0.4 times |
| --- | --- | --- |
| wheat, pumpkins, sugar cane, honeycomb | who eats only plants | who eats only meat |
| cod, beef, porkchops | who eats only meat | who eats only plants |
| wool, leather | the bare-skinned on cold land | who has fur or plates, and all sea people |

- What a city uses changes what it needs, so the price follows by the same sum as ever. Left alone, food its people live on rests at about twice the usual price and what they have no use for at about 0.6. Bare people in the
  cold pay about three times what furred ones do for wool. More traders come with what is used most (`CityGoods.CALLS`), so nothing rests at over about three times its usual price because of a body.
- Only what its people eat counts as food at their market and feeds the city. Nothing that happens to a city makes it need what its people have no use for.
- **How they live** is what they make, on top of what their land gives: a Hunting pack and Hidden hunters beef, porkchops and leather; a Herd wheat and pumpkins, and never meat or leather; a Tank cobblestone and clay; a Wing honeycomb and
  string; Burrowers clay and coal; Scroungers leather and string. Below the land what a city makes goes by its home alone ([doors.md](doors.md)).
- **Fear.** Where the people eat no meat, a player whose own body eats only meat pays 2 points more of the keeper's cut each way, and 3 if it can frighten. It fades as the city comes to like their town and is gone at 30 (Friendly).
  A city the player's own town holds never asks it. Nobody is ever kept out for what they are.
- **Home markets.** Wing people and burrowers trade without a toll outside their city, and with one in its streets: "Home markets on the land" in [doors.md](doors.md).
- The screen says why under the price of a good chosen ("They eat no meat."), and "They fear your kind" under the player's Trading.
- A city from before this gets beef and porkchops on its shelves the next time anybody looks, and its stock drifts to the new prices over some weeks.

## What your workers grow

A player's town grows one good on its Workers' bodies ([job-bodies.md](job-bodies.md)). Rules: `core/people/BodyGood`; world side: `neoforge/civ/BodyGoods`.

| On the Worker body | Grows |
| --- | --- |
| Fur, a fleece or a pelt | white wool |
| Plates or a shell | leather |
| A hoglin's mane, a strider's bristles, a fox's brush | string |
| An ink sac | ink |
| A bee's stinger | honeycomb |

- Each dawn every grown Worker of the tribe's own line gives as many as the tier of the part, so 1 for a first one and 4 at most, and 64 for a town at most. Two parts don't add up: the best one counts, and the first in this table of two alike.
- It goes into the chests and barrels at the town's Market, or within 10 blocks of its Town Hall if it has no Market. Never into a Town Chest. What doesn't fit waits, 128 at most.
- From there it is like any other stack: crews and vehicles sell it, and players use it.

## The Market screen

The market keeper opens it. It is a place (`client/MarketScreen`, laid out by `core/civ/rival/StallShots`): open ground near the player with the keeper's counter on the left and the
player's cart on the right, and a crate for each good. - and + move crates in and out of the trade, held down they go on, and All takes as many as can be had and paid for.
What is in the trade is gold. The good chosen shows its price now and after the trade. A table holds 3 to 5 crates, and "4 more" at its end turns to the next. Nothing happens until Trade, and then all of it or none: the server works the
sum out again, and refuses it if the prices have moved.

- Goods come from and go to the player's bag and the holds of their town's vehicles within 48 blocks. Only plain stacks count, never a named one.
- **Weapons** the player has and nobody wears have a page of their own, on the cart; those in the trade lie on the counter. A market pays a quarter of what one is worth (`MarketRules.WEAPON`), the same in every
  city, out of the same purse. It never has them on sale. They count for no route, Trade bar or trade rank. The one picked is shown next to what the
  player fights with.
- **Orders** are the third page, on the counter. A city posts one order for a weapon every 3 days and keeps each open for 9, so it has 3 at most
  (`core/civ/rival/WeaponOrders`). An order names a blade, and any weapon with it that is plain or better fits. It pays 1.5 times what the weapon is worth,
  with better pieces than its blade counted as no better. That is six times what the market gives, and it doesn't come out of the purse. A level 1 city asks for
  tiers I and II, the others for II and III. All players share a city's orders, and the first to bring a weapon fills one. The order that ends first takes the
  best weapon in the trade. Only which ones were filled is saved.
- The money is the player's own and the keeper's. The **keeper's purse** is 600 times the city's level, and each morning closes a quarter of the gap to a full one,
  and what towns buy adds to it. All towns share it.
- A crate sold also counts as a delivery on an open route, as long as the route carries more that day: it fills the Trade bar and fills
  contracts, but the town's fund gets nothing for it.
- A crate of a good the town bought there in the last 6 days wins nothing for the Trade bar, whoever brings it. Nor does the city's speciality.
- The second line about a good names the best price among other cities whose market this player has seen, for 20 days. Talking to a keeper is enough to see it.
- A hostile city (-50 or less), a stopped trade or a siege closes the market.

Hand over a crate, in the keeper's talk, still pays the town's fund, from the city and not from the purse. Market crews and trading vehicles do the
same, with what pays most first.

## Caravans

Goods travel by caravans that choose their own road: "Caravans" in [roaming-parties.md](roaming-parties.md). They sell where a good is dear and buy where it is cheap, at the same
prices and out of the same purse as everybody, and carry gluts off. In a sum over five cities, five caravans bring a wanted good from 2.1 to 1.4 times its usual price.
Cities of the sea, the air and the deep send none: there a Merchant city and its partner send each other up to 3 crates a day of whatever makes the most, which arrive before dusk.
The same goes for every city while `roamingParties` is off.

## Workshops

A player can own a workshop in a rival city, one in each, bought from the market keeper. Rules: `core/civ/rival/WorkshopRules`, tested by `./gradlew civTests`; the world side and the keeper's page are `neoforge/civ/rival/Workshops`.
It has no store and no screen of its own: all it uses and makes goes through that market, at its prices and out of its purse, as in Bannerlord. Sums are before the world's money scale, and a fifth of Bannerlord's, as a caravan's are.

| Workshop | Uses | Makes | Tools |
| --- | --- | --- | --- |
| Glassworks | sand | glass | 200 |
| Weaving mill | string | white wool | 200 |
| Tannery | wheat | leather | 200 |
| Redstone mill | cobblestone | redstone | 600 |
| Coppersmith | coal | copper | 600 |
| Honey house | sugar cane | honeycomb | 1,000 |
| Ironworks | coal | iron | 1,000 |

- **A day**: two tries at dawn, and one more if the first try of the day before failed: a failed try is used up, and one after it is kept. A try turns half a crate into one crate. It stops when the market has nothing to use, when the goods would bring no more than 20 over what they take, when
  the keeper can't pay, or when it can't pay itself. It pays a fifth of the keeper's cut.
- **Money**: it starts with 2,000 and costs 20 a day whether it works or not. Its owner gets a fifth of what it has over 2,000 each dawn, whether they are on or not. Under 1,000 the owner's purse pays the 20 if it can. One that can't pay is sold.
- **Price**: tools + (4,000 x the city's level + 2,000) / 5, so 2,200 to 3,000 at level 2. It sells for half of (tools + 100 x level + what it holds). Other tools cost their price, and what it holds stays.
- **How many**: one, and one more for each trade rank. A city has room for 4 that players own. One in each city for a player is ours: Bannerlord only has the room of the city.
- **War** between the city and the owner's town takes it at once with all it holds: when the town besieges the city, or is at war with the town that holds it. While nobody of the owner's town is on it only stands still, so a war declared
  overnight takes nothing before anybody could sell it. That is ours, for servers. A siege by others has no rule of its own. A held city about to rise has nobody at work.
- **Trade rank**: a fifth of the usual price of what it sells counts as profit, while its owner is on.
- **What it brings**, from a sum over five cities and all seven kinds: about 15 a day at the middle with no caravans and 32 with five, up to 88 for a kind that suits its city, so most pay for themselves in 40 to 120 days. A kind makes its own goods cheaper there.
- **Not here yet**: bringing its goods from your own store, and sending what it makes there. Bannerlord has both.

## Knowing prices

The keeper's screen shows what each want pays now. The Atlas shows them too, beside the city under Trade, while the town knows the city's true numbers
(`docs/city-sheet.md`). A chief's **News** ends with one line of price news: the most urgent trouble at a met city, or else the best
good to carry from one met city to another.

## Pace

`TradePriceSim` (in the core tests) sells crates day by day under these prices and the ones before cities had prices. With all three wants in turn a
neutral city's bar fills in 24 days or more, 9 and 6 days on a trail, road and rail. With one want alone it takes over 24, 13 and 10. The fund gets 4,500 in 24 days on a road,
where flat prices gave 7,200.
A trader who carries leather from where it is made to where it is wanted, of the same size, makes about 400 to 1,480 on the first trip. The same trip every day soon pays
next to nothing, and every third day about 15 to 80: a trader does best going round many cities and goods.

**Wider worlds.** A new world's rings are a quarter wider (`docs/big-cities.md`, "Rings"). `RoadTradeSim` sends a player and caravans round seven cities, with every way
taking as long as it does in the world, for 60 days in 40 worlds. Trading by road pays the same, because what limits it is how fast cities want more, not how far they are apart:

| A day | Usual rings | Wide rings |
| --- | --- | --- |
| A player with 16 crates, 4 trips a day at most, on foot (4.3 blocks a second) | 288 | 291, in 3.6 trips |
| The same at 7 and at 9 blocks a second | 286 and 285 | 285 and 286 |
| The only caravan there is, before wages | 262 | 253 |
| Each of 3, and each of 6 | 101 and 54 | 100 and 54 |

The deliveries that count a day still fit: there and back to the furthest city (2,900 blocks) can be done 1.8 times a day on foot, 2.9 at 7 blocks a second and 3.7 on rails, and a trail, a road and a rail count 1, 2 and 3.
So no price changes with the rings.

A city's wants last 9 days (`RivalCityRules.WANTS_ROTATE`). Bannerlord has no wants that change, so this number is ours. It was 3: with a stock that moves this slowly a want was over
before the city ran short of it, its price stayed at 1.08 of the usual one, and a road took 14 days to fill the bar.

## Trade rank (on screen: Trading)

A player's profit in cities' markets teaches them Trading, and each rank of it does something for them wherever they trade. Rules: `core/civ/rival/TradeRank`, tested by `./gradlew civTests`; kept as the Trading of their sheet ([skills](skills.md)), 75 points to a rank.
The Market shows the rank under its title; point at it for what it gives and what the next one takes.

| Rank | Trading | What it gives |
| --- | --- | --- |
| 1 | 75 | the Market shows what each good will cost tomorrow, if nobody trades there |
| 2 | 150 | today's prices in every city the town has met, for Where to sell it |
| 3 | 225 | nothing more of its own |
| 4 | 300 | whole cities may be bought from their ruler, at the bargaining table (`docs/city-dealings.md`) |

Each point of Trading also takes something off the keeper's cut, both ways, and each rank allows one more workshop. The cut is Bannerlord's `6% / (1 + 0.002 x skill)`; at each rank it is 6%, 5.2%, 4.6%, 4.1% and 3.75%.
It comes from the Trading of the player who trades, or of a hero beside them who knows more, on the Market screen only. Ranks 3 and 4 used to add 3% and 5% to what goods bring; that is gone, because Bannerlord has nothing like it.

- **Profit** is what goods bring over what the player paid for them, before the world's money scale. The game remembers how many crates of each good they bought and for how much; those are sold
  first. Any other crate is from home, and a sixth of what it brings counts. A deal at a loss takes nothing away, so a rank is never lost.
- The game counts crates bought against crates sold, at the average paid for that good. It doesn't follow the items: crates bought and then eaten, lost or given away still count as bought,
  so the next ones sold are measured against what those cost.
- It belongs to the player, not the town. Only trades on the Market screen count, not crates handed over or carried by crews.
- What a hero's selling talent adds is paid on top, not from the keeper's purse, 12% at most, and never for goods bought in the same city that day.
- **Pace**, from the sums of `TradePriceSim`: carrying goods between cities of level 2, one city a day, makes about 110 a day, and eight crates from home count for about 35. That is 1,300 and 420 raw experience of Trading a day. How long a rank takes depends on their Charm and their focus in it, and the last one needs all of both.

## Saving

World data `primordia_city_markets`, version 3 (since the skill sheet, which has the profit now), a file of its own: each city's stock, supply (optional: without it the supply starts at the stock), land goods, day, purse and what towns bought there; the
caravans on the road, and under `Caravans` (optional) what each of those that choose their road carries, and whose it is if a player owns it; the prices each player has seen; under `Workshops` (optional) the workshops players own; and, under `Traders`, the goods each player bought and still has (optional). An entry that can't be read is left out and the rest is kept. A city that isn't in it starts today. Its goods start where they would settle, except those that
`Shelves` in `primordia_rival_cities` still has pushed: they start with the stock that their old price stood for. `Shelves` is only read for that, and
nothing adds to it any more, so that file's format is unchanged.

Left for later steps: goods from bound tribes, blockade. Deals of more than goods: "The bargaining table" in [city-dealings.md](city-dealings.md).
