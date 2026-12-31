# Winning a rival city: three bars and an offered price

Step 1 of making the Civilization stage work as Spore's does. Rules: `core/civ/rival` (`Bar`, `Bars`, `RivalCityRules`,
`CityPrice`), tested by `./gradlew civTests`. Numbers: `data/primordia/civ_tuning.json`, read through
`core/civ/CivTuning`, so a data pack can change them.

## The bars

Each city has three bars: **Trade**, **Influence** and **Force** (`TRADE`, `SWAY`, `FORCE` in code), 0 to 100. They never
add up. Each source fills one (`LoyaltySource.bar`), times the city's trait.

**They are the city's, not each town's** (`core/civ/rival/CityRace`), as in Spore. Each bar has one leader or none. What the leader
does raises it. What anybody else does pulls it down first, and takes the lead with what is left over. A leader is a player town or a
rival civilization. Whoever has the city never leads there: what they do only pulls the leader down. A town that loses or takes a
lead is told, and its card names who else leads what.

- `CityStanding.bars` is only a view of the race: the town's number where it leads, else 0. `RivalCityData.setRace` is the one place that changes it.
- A town's deeds go through `RivalCities.addLoyalty` or, for preaching, `RivalCities.preached`. A rival nation's go through `Races.push`, and what it leads stops at 75 at a city nobody's town holds; its moves on what a town holds go through `RivalMoves.act` and can fill a bar.
- When a city changes hands, the race for it begins again.
- At dawn a lead is dropped if its nation is gone or has the city by now.

| Bar | Filled by | When full |
| --- | --- | --- |
| Trade | crates, Fairs | the city can be bought, and joins as a Partner |
| Influence | Feasts, Songs, championships won there, Temples, visitors, a parked banner mast, preaching vehicles (`docs/preaching.md`) | the city joins as Kindred; the Grand Festival can win it from 75 |
| Force | an assault: 60 with the defenders beaten, the rest as the Hall's doors break (`docs/sieges.md`). Beaten off, it goes back to the tribes' share | the city joins as Occupied |

- **Trade** goes by Spore's sum (`TradeRace`): a delivery adds 8 times its value over the nation's cities and 6. Its value is ours, as Spore counts carts and we count crates: 6 (a cart of six crates, so that hauling by hand and a market's income both stay worth it),
  half again more for what the city is short of, half for what it has far too much of, and 1% more for each point of relation above 0. Under 0 none
  counts. A city counts 7 deliveries a day from one town at most. Each sale at a Fair is worth 1, up to 10.
- **A city's own tribes** are worth 33 points together, shared equally, on the bar of the way each was won (`Races.tribeWon`).
- **Allied towns** never pull each other down: while one leads a bar, what the other does for that bar isn't counted, and it is told so.
- Three online days without a crate and Trade falls 2 a day. Citizens won by preaching drift back; nothing else falls.
- While the relation is -50 or worse, no bar passes 50. While another town holds the city, none passes 75.
- Where one number is needed (who holds a free city, who is ahead in a contest, how many guards stand down) a town's
  fullest lead counts, or its loyalty if it holds the city: `CityStanding.footing`.
- **Loyalty** is only for a city you hold: how firmly. A city that rebels or is let go leaves what is left in the bar it
  was won by.

## What a player sees

One bar for each city, on the Atlas, the Towns menu and its list (`client/ui/CityBar`). The way the town is furthest
along fills it in its path's colour (Trade blue, Influence green, Force red), and the other two are marks on it. They are
not stacked, since they never add up. Where a cap holds, the rest of the bar is shaded. Hovering it gives the three
numbers and why it stops. For a city the town holds the same bar is its loyalty. The relation is a face with its band
beside it, and its number and reasons are on hover (`AtlasView.feeling`, `AtlasView.progress`). The rules and what is
saved are still three bars.

## Buying a city

With Trade full, the town's leader or a steward names one of five offers: 4,000, 8,000, 16,000, 24,000 or 32,000, times the money scale. They need
the money to make one. The city never tells its price (`CityPrice`, `bars.price`): 1.1 times what it is worth (500, 1,440 a building and 1,000 more for a Watchtower), times a fifth of its
nation's cities and three more, two thirds of that for a city that stands alone, less what the town's deliveries there have been paid (4,000 at
most), and never under 2,000 or over 16,000. So 4,000 buys a free village, 8,000 a free city or a nation's village, and 16,000 anything. The sums are Spore's.

| The offer | The city | Standing | With each of its trade partners |
| --- | --- | --- | --- |
| 16,000 or more over the price | sells | +60 (ours) | +20 (ours) |
| 8,000 or more over | sells | +40 (ours) | +10 (ours) |
| 1,200 or more over | sells | +20 | |
| from 120 under to 1,200 over | sells | no change | |
| up to 1,200 under | refuses | -10 | |
| lower still | refuses | -30 | |

A refusal costs no money, but Trade falls back to 50 (ours). What was refused is remembered until the next delivery, which brings the price down. The town's
fund pays, or the buyer's own purse if the fund can't. The contracts at 25, 50 and 75 are as before; the third earns the keeper's word on which offer would do.
In worlds from before this, what earlier deliveries were paid is reckoned at 70 each.

**The table** (`client/CityOfferScreen` over `Hall`, `CityOfferPayload`) opens from Buy the city, a word of the ruler, a governor or the market keeper once Trade is full.
The five offers lie on it as piles of coins. Under each stands Refused, Lower still, Fund too small or Not tried, and the city's answer is said over the table.
The price never reaches the client; only the keeper's word, once the third contract is kept, tells which offer would do. The picture: `./gradlew runClient -Pshots=bargain`.

The twelve grand acts are in [grand-acts.md](grand-acts.md). What else a town may agree on with a city, at its chief, is in [city-dealings.md](city-dealings.md).

## Old saves

`SaveFormats.RIVAL_CITIES` v13 made the bars the city's: the town that was furthest along on each leads it with what it had, and a town
that had something on a bar another leads is told once. Cities already held aren't touched.

v2 puts the one loyalty a town had at a city it doesn't hold into the bar of the route that
brought in the most, or of the newest gain in the log, or Trade. Held cities keep their loyalty.

## Defenders, and the three ways in (Civilization remaster)

- **Defenders** are one number for a town or a city (`core/civ/war/CityDefence`, read through `neoforge/civ/war/Defences`): each soldier at
  home 1, a citizen 0.05, a Watchtower 4, a Guard Post with an engine 8, an iron golem 4, a snow golem 1 (3 of each at most, since they can be farmed), and all of it times 1.33 behind a
  palisade or 1.67 behind stone. A war vehicle at home with a crew aboard adds 4, three at most. It is never saved. What only a look can tell, such as golems, is as it was when the place was last loaded.
- **Garrisons are smaller** than before the remaster (12, 25, 45, 70 and 100). In an old world a quarter of the troops above the new size
  leave a city at each dawn, unless a town holds it or it is besieged.
- **Ways in** (`WayIn`, read through `WaysIn.of(server, city, town)`): Force is open to an army of 2 times the Defenders and half open from
  1.5; Influence is open at a Mood of 0 to 2 pips and half open at 3; Trade is open from a Standing of 20 and half open from 0. An army is
  the town's soldiers wherever they are, times what its war vehicles add (docs/sieges.md, "Machines and people"). `Defences.against` has all of
  it for one city, and its words for the card (`ForceDoor`).
- The numbers are `bars.defenders` in `civ_tuning.json`, all ours. The garrisons (5, 8, 13, 14, 21) are set so that
  a new Merchant city reads 6, 12, 19, 33 and 45 Defenders by its level, with its citizens, tower and wall: set them from that, not by themselves.
- **A trait shows on the card and multiplies nothing.** It sets the garrison (`bars.defenders.traits`), adds to the Mood (`bars.crowd.ways`) and to the
  Standing (`RivalTrait.relation`: Martial -15, Devout and Builder 5, Merchant 30, Hermit -30). A nation has one Standing, so its capital's trait
  counts for all its cities.

| Trait | Defenders | Mood | Standing | Easiest at first |
| --- | --- | --- | --- | --- |
| Martial | x1.6 | 1 to 2 pips | -15 | Influence |
| Devout | x0.5 | 4 to 5 | 5 | Force |
| Merchant | x1 | 3 to 4 | 30 | Trade |
| Builder | x1.7 | 3 to 4 | 5 | Trade |
| Hermit | x0.8 | 3 to 4 | -30 | Force |

## What rivals do with them to you

Rival nations win a town's cities by the same three bars (`RivalMoves`, rules and numbers in `core/civ/rival/MoveTuning`, `bars.moves` in the tuning; all ours, from the
balance of rivals). Who moves, where and when is the rivals' own choice (`docs/rivals-act.md`); `WaysIn.toRival` says how open a place is to them.

| Way | What comes | It fails | What it does |
| --- | --- | --- | --- |
| Force | a raid, then a storm | a raid with fewer than the place's Defenders, a storm with fewer than twice as many | a raid carries off a fifth of the stock and puts Force at 30, a storm takes the city |
| Influence | stage vehicles that stay a day | from 4 pips of Mood, or with a Temple of the town's in reach | fills by the same sums as a town's preachers, at half strength |
| Trade | a day's deliveries in one cart | while Standing is under 0 | 6 a delivery, more the better they think of the town |

- **By road**: all three drive there and can be stopped, which their city holds against whoever did it. Parties aren't saved: a restart calls them off.
- **Each dawn** a rival's Force falls by 40 and its Influence by what drifts back in a day. What the town does there pulls them down as well.
- **A full Trade bar is an offer** at the next dawn, for what the city is worth. Sell, and the fund is paid. Refuse, or say nothing until the dawn after, and the bar
  falls to 50, the city loses 20 loyalty and Standing falls by 10. A city under 25 loyalty sells itself, and the town is still paid.
- **The first town is never taken.** A full bar there goes back to 50. A raid on it is fought on its square as before.
- Nothing moves while none of the town's people are on.
- `CityEvent.RivalMove` tells how a move that was under way ended.
