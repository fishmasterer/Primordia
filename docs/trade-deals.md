# Trading with a rival tribe: deals and the pact

> **27 Dec 2026:** trade is one way to warm a rival, no longer a route with its own count. Warmth 90 wins it
> (`docs/rival-relations.md`, "One meter, five wants").

Dec 2026, after Sky's note that trade was "only a matter of time": Traders and a Larder used to win any rival with six
deliveries and no choices. Now trade is deals with deadlines, and a pact with the rival's chief.
The ideas come from the Wares mod's delivery agreements, Millénaire's village needs and Spore's city buyout.

The rules are in `core/tribe/TradeDeals`, `PactRules` and `RivalTribe` (`deliver`, `tradeDayEnd`, `dealOn`,
`pactReady`, `sealPact`). The numbers are in `RivalRules` (`PACT_POINTS`, `GIFT_METER_CAP`). The game side is in
`neoforge/tribe/Rivals` ("deals and the pact").

## The route

- A Trader's standing run (10 food from the store, one every 5 minutes) warms the rival by 6, but Traders alone take it
  **no further than 55**. There they stop going on their own.
- The rest comes from **deals**. A rival posts one deal at a time: some loads of one of its goods, by a deadline.

| Deal | Wants | Worth | Open for |
|---|---|---|---|
| Load | 1 load | 6 warmth | 2 more days |
| Big order | 2 loads | 15 warmth | 3 more days |
| Rush | 1 load | 9 warmth | by tomorrow night |

A load is 16 items (3 buckets of water). The first deal is always a plain load. After that the kinds come round in a
cycle of four (two loads, one big order, one rush), turned by the rival's seed. A deal never wants the same goods as
the one before.

- The chief fills a deal by bringing its goods to the rival's Totem, or by handing them to a Trader, who walks them
  over. Its worth counts at once and the next deal is posted the same moment, so a busy chief can go quickly.
- "More days" count after the day a deal is posted, so a deal posted late in the day never lapses that dusk.
- A Trader carries one load for a rival at a time. If its deal closed on the way, the rival takes the load as a gift.
- A deal that lapses (its last day's dusk passes) costs nothing, and the next one is posted for tomorrow.
- A Greedy rival warms more from every run and deal.

## The pact

After about two deals (4 points: a load counts 2, a rush 3, a big order 5) the pact opens: the rival's chief names a price in loads of the goods it is
asking for.

- The price is 3 loads, one less from meter 40, one more under meter 10, and one more if the rival is Greedy.
- The chief has a lowest price it keeps to itself: a load under its asking price, two from meter 40, never under one.
  A Forgiving chief gives a load more ground and a Stubborn one a load less, so a Stubborn chief under 40 won't move.
- **Haggling** (`Rivals.haggle`, for the chief talk screen): an offer at or above the lowest price is agreed for the
  day. An offer under it costs one of 3 tries a day, and the chief meets it halfway back to its asking price. The last
  try ends the talk until tomorrow. Haggling isn't saved, so a restart only gives back the day's tries.
- **Paying**: bring the price (the agreed one, or the asking price) to the rival's Totem, or call `Rivals.payPact`.
  That seals the pact and warms the rival by 30, once. Deals go on afterwards.
- The chief's own deals wait while the pact is open. Traders go on.
- A rival that joins after a pact, or after loads and no songs, counts as won by Trade, with the usual 150 DNA, spoils and alliance.

## On the chief talk screen

With a pact open, the rival chief's screen (`RivalChiefScreen`, choices from `neoforge/tribe/PactTalk`) offers "Seal the
pact" (enabled when you carry the price) and "Offer N loads" one and two loads under the current price, while tries
are left and no price is agreed yet.

Greeted, a chief that isn't hostile names its price, or repeats the one agreed today. It names it, takes or refuses an
offer, and seals the pact in its tribe's voice (`RivalChiefTalk.pact`): the fixed trait sets the words, and the hidden
trait adds a few when it turns an offer down. "Who are you?" tells the
player the hidden trait, and with it how far the chief will give way.

The hooks underneath:


`Rivals.pactTerms(server, rival)` returns a `PactView` (asking price in loads, the goods, items, tries left, whether a
price is agreed) when a pact is open. `Rivals.haggle(player, rival, loads)` returns the chief's `PactRules.Reply`
(agreed, counter, or ends the talk). `Rivals.payPact(player, rival, held)` takes the goods and seals it.

## Saves

The trade compound gains `Deal` (the current deal's number) and `DealDay` (the day it was posted, -1 before one is).
Nothing else about a deal is saved. `primordia_rivals` is format v2: the step `SaveFormats.rivalTradePoints` doubles an
older save's `Deliveries` into points, so a route keeps its share of the way.
