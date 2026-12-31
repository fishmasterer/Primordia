# What a town earns

As in Spore a town has one money: credits, in its fund. Materials and food stay goods in its stores. Until December 2026 it
also had wealth, a second money; one wealth became 50 credits, which is what a good is worth to a city.

A town makes money by itself, all of it into the town's fund, where every member can see it. It is what pays for cities,
vehicles, gifts and grand acts. Numbers are in the `income` section of `data/primordia/civ_tuning.json`; the rules are in
`core/civ/TownIncome`. One of our days stands in for a minute of Spore's.

| Source | Pays | Number from |
| --- | --- | --- |
| Founding the town | 1,000, once. Towns founded before this get nothing | Spore |
| A finished Works | 400 a day for each House beside it, and for the Hall when it stands beside the square. A level 2 or 3 Works earns 1.5 or 2 times that | Spore; levels are ours |
| A held city | 400 a day for each level, as if it had one such link a level: 2,000 at most, what a guide gives for a well built city. One you have planned makes what its Works earn by their links when that is more (`docs/planner.md`). A Partner pays 1.5 times, a Kindred city half, an Occupied one half for its first 3 days, and all pay a tenth less for each city over the cap | Spore, shared out by us |
| A Merchant city, and one whose governor trades | A quarter more each, half more with both | ours |
| A Market by a House, a Workshop by a Market | 50 a day each, and 50 for each level above the first | ours |
| Treasure in a Town Chest | 50 for an emerald, 25 for gold, 100 for a diamond; 50 a citizen a day played, 20 minutes whoever sleeps (25 for each past 40), then a quarter of that | ours; the emerald's is a Trade Post's price |
| A Partner's caravans | 100 a day while the route runs | ours |
| A crate brought to another player's town | 100, or 150 for one it wants, and 50 to the town that takes it | ours |
| A good fetched from a wellspring | 50, on top of the good. A full load of 20 brings 1,000 and the smallest 100 | Spore |
| A rival's raid on the town beaten, with a member who struck a raider | A tenth of what a dawn brings the town, 100 at least (`raid_share`, `raid_least`). Pillager raids pay nothing | ours |
| A crate a city takes | the good's usual price, 60 to 200, times 0.3 to 3 by how much of it the city has (`docs/city-prices.md`), times the difficulty's pay | ours: no source gives Spore's |

| What it pays for | Costs |
| --- | --- |
| Buildings, besides their materials | Market and Barracks 500, Workshop 1,000, Temple 1,500, Shaper's Hall 2,000, Unity Spire 3,000 |
| Town levels 2 to 5 | 500, 1,500, 4,000, 8,000, beside the materials and the item carried to the bell |
| Each vehicle and each Claim Post, a day | 50 |
| Eight Levies | 600 to recruit, 120 a day (`docs/squads.md`, "Army cost"). A town with one Works by one House keeps more than half its income |
| A festival, a trade route, a new look, a held city's new type | 500, 250, 2,000 (500 for a colour), 400 a level |

All ours: Spore's buildings cost money alone (a house 1,600, a factory 1,200, entertainment 800), and ours cost materials for
that. A member with the rank pays from the fund, or from their own purse when it holds too little.

**Losing it.** A lost raid takes a fifth of the fund and 1,000 at most. A lost Tribute siege by another town takes a fifth and
3,000 at most; a beaten attacker pays a tenth, by the same most.
While a town is at war with another its leader can't pay money out of the fund.

**Old saves.** When a world is first opened, each town's wealth goes into its fund at 50 credits each, as "The old treasury".
A datapack's `town_goods` that still says `wealth` is read as 50 credits a point. In `civ_tuning.json` the mood numbers
`link_market_house_wealth` and `link_workshop_market_wealth` are now `..._money`, in credits, and `link_works_house_wealth` is gone.

**Old Cheer.** Until December 2026 citizens dropped Cheer, a second currency the bell spent from level 2. When a world from
before is first opened, each town's Cheer pays 70 credits a point into its fund, as "Your citizens' old Cheer": only as much as
its levels to come would still have asked for (10, 25, 45 and 70), so 10,500 at most and nothing at level 5. Its leader is told
once (`CheerRules`, `Cheer.fold`). Citizens still thank you with hearts, which are only to be seen. A rival city's own growth
costs what it did (`TownLevel.cityMoney`).

**Staff.** A Works needs 5 citizens (7 and 10 when raised). With fewer, all Works earn the share that is staffed.

**Mood.** The mood by itself changes nothing here. A riot halves the day's pay while the mood is under 50, and a street party or
festival doubles it while the mood is over 50, except what held cities pay.

**Days.** Everything daily is paid at dawn of a day a member was on. An offline town earns nothing and loses nothing.

Each day on the town sheet shows what the Works earn, the building ghost shows it before you place one, and the fund's list names each
source.
