# Swapping goods with a rival tribe

Dec 2026, after Sky's note: trade is no third way to win in Tribe. It is there to teach what markets do in Civilization. This
replaces deals with deadlines, the haggled pact and Traders who ran off with food by themselves.

Rules: `core/tribe/TribeMarket`, tested by `TribeMarketTests`. World side: `neoforge/tribe/TribeTrade`, tested by
`TribeTradeGameTests`. Screen: `neoforge/client/TribeTradeScreen`, laid out by `core/tribe/SwapShots`; the chief's face is
`core/anim/ChiefFace`.

## The swap

- The chief of the player's tribe greets a rival's chief and chooses **Trade**. A hostile one won't. A won one will.
- Only tribes of the land swap goods. Those of the sea and the caves have their Meeting Stones, and those of the Nether barter at
  their Totem.
- Two mats lie on the ground: theirs on the left, yours on the right. Goods go by the **crate of 16**. Crates are laid down with + and -.
- The rival chief shows what it thinks. Nothing changes hands before Trade is pressed, and being turned down costs nothing.

| What you give is worth | The chief | Trades |
|---|---|---|
| under 0.65 of its price | turns away | no |
| less than its price | tilts its head | no |
| its price or more | nods | yes |
| 1.5 times its price or more | hops | yes |

- **Prices** are a city's (`CityGoods`), with a mark-up of 6% on what the tribe gives. A good is low, fair or high there. Each crate
  taken makes the next dearer, and each given makes the next worth less. The stock drifts back day by day.
- **What it has**: its craft by its kind (string, leather, honeycomb, coal or iron), and up to two goods of its land. **What it is
  short of**: three goods, which change as a city's do.
- A swap **warms nobody**, counts for no way of winning and doesn't turn the tribe towards any style.

## Who carries it

- Everything within 48 blocks counts: what the chief carries, what Traders have on their backs, and saddlebags of companions.
  Goods leave Traders first, then bags, then pockets, and arrive in the same order.
- Use goods on a Trader to load it: whole crates out of the chief's pockets, **4 at most**. It comes along until an empty hand takes
  the goods back. Loaded crates show as barrels on whoever carries them (`CreatureEntity.crates`).
- The server works the whole swap out again on copies. Either all of it happens or none does.

## Saves

- What a rival holds is kept with it (`RivalTribe.Trade`: the stock, and the day it was looked at).
- Rivals v7 (`SaveFormats.rivalMarket`): an open request is closed with one message; a pact that waited for its price is honoured for
  nothing, and warms the rival by 30. Friendship stays. A rival that was won by trade stays won.

## How a tribe's style comes out

The Tribe card (`TribeCard`) used to give Industrious for trade. Now it is for **mixed play**: a third or more of the wins
came another way than the one used most. Of five rivals that is 3 to 2 either way; 4 to 1 and 5 to 0 are Aggressive or Kindred.
