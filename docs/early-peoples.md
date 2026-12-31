# The peoples a world starts with

A new world has three small tribes and one civilization of two villages in it before anyone has a Nest. They are the same records the
game makes later, placed early, so the five tribe wins and the 7 cities on a town's Atlas stay what they were. Design:
https://claude.ai/artifact/NMiiTRgFP9WKcqyqTDMwuy. Rules: `core/tribe/EarlyPeoplesRules`, tested by `./gradlew rivalTests`; world side:
`neoforge/tribe/EarlyPeoples` (tribes) and `neoforge/civ/rival/EarlyCities` (villages), tested by `EarlyPeopleGameTests`.

One more tribe lives on the sea floor and one in the caves, by rules of their own: [low-tribes.md](low-tribes.md).

## Placing

| | Tribes | Villages |
| --- | --- | --- |
| How many | 3, of 4, 5 and 6 members | 2, level 1, one civilization |
| From the world's spawn | 300 to 700 blocks, else as far as 2,400 | 1,000 to 1,600 blocks, else as far as 3,000, else none |
| From each other | 250 blocks | 375 to 625 blocks, or 300 to 500 in a world from before big cities |

- Placed once, when the server starts, by the world's seed. Only the records are made: a camp or village is built when its ground first
  loads, like any other.
- Never within 1,200 blocks of a Hall, Totem or Nest, and never over a chunk that was ever made. That is read from the 4 KB index at the
  head of each region file (`EarlyPeoples.Made`), so no chunk is loaded or made to find out.
- The server setting `earlyPeoples` turns it off. While it is off nothing is noted, so it can be turned on later.
- Kept in `primordia_early_peoples`: that it was done, the two villages' ids, and that the sea's and the caves' tribes were done.

## A free tribe

- An ordinary `RivalTribe` whose owner is `RivalTribe.NOBODY`. **Every loop over all rivals must ask `isFree()`**: it has no relation, no
  route, no raids and no place on anybody's list.
- It defends itself, and chases nobody more than 48 blocks from its camp. Its chief is an ordinary fighter, not a champion.
- It makes good one lost member a dusk, and has a chief again after a day. If its Totem is broken, it sets it up again at dusk. A kill there pays what a wild creature of that species pays.
- **Taken on:** when a place among a new tribe's five rivals is due, the nearest free tribe within 400 blocks of its Totem takes it, and the
  game makes only the rest. It keeps its people and its camp, and starts whole, whatever was done to it before: that place's size, chief
  home, Totem standing, and a first impression like any other.

The tribes of a rival city are free tribes too, and are never taken on: `docs/villages.md`.

## An early village

- An ordinary rival city on no town's Atlas. Until it is on one it is **asleep** (`EarlyCities.asleep`, worked out and never saved): it grows
  nothing, doesn't act, and other cities neither raid, take in nor trade with it. `RivalActs.free` says no for it.
- **Woken:** a town's Atlas takes it in where it falls in one of the ring's bands, and counts it toward the 7. It stays the size it is, and
  may now grow as far as that band's cities do, a day at a time.
- **Both wake together.** They stand under one ruler, so the other comes onto the same Atlas even when it stands outside the ring, and counts
  in its outer band.
- A Totem can't be founded within 320 blocks of a sleeping village, where the ring's first band starts: its town would have the village at its
  gates and off its Atlas. Whoever nests there is told so at once.

## Land to stand on

The same for every rival city, early village and rival camp:

- Its place is chosen on ground that is dry over all it will cover, by the world's noise (`DryLand`, `RivalCities.dry`, `Rivals.dry`), so
  nothing has to be loaded. In a marsh the lowest ground counts as wet.
- Each unbuilt one is looked at once a session, so one that an older version put in water moves before anyone gets there.
- One whose real ground then turns it away (water, a claim, somebody's build) moves to the nearest land that takes it and never tries a
  failed spot again. A city looks up to 1400 blocks out but stays in its band of every town's ring; a camp goes round its ring, then
  nearer and further. The Atlas, signs and roads read its place from the record, so they follow.
- A city with no land in reach leaves the record and the Atlas, and the town's ring is filled again within a day if there is room. A camp with
  none is left off the Atlas and looks again in a day. One that stands is never moved.

## A creature on city land

Whoever of a city's people is nearest walks up and shoves a player at the Creature stage toward the edge (`CityShoo`). It never hurts and
nobody follows. A city that a town holds, and a player whose team has a town, are left alone.

## A creature and a free camp

Rules `core/tribe/CreatureDeeds`, world side `tribe/EarlyDeeds`, tested by `CreatureDeedGameTests`. A creature is a player at the Creature
stage whose team has no town. The tribes of a rival city are not part of this: only towns win those (`docs/villages.md`).

- **Stealing.** Using a camp's barrel gives a day's food once a day a camp, if no member is within 6 blocks. If one is, the camp chases you
  (48 blocks at most) and remembers a thief.
- **Friends.** Win over one member a day as you would a wild creature. It stays with its tribe. After three the camp is your friend, forgives a
  theft and feeds you at its Totem once a day. Striking one of them ends it. A friend is never one of the five wins.
- **Hunters.** One day in three, wild hunters come for the camp while you are near (`EarlyHunters`, never saved). Strike them and see them all fall
  for a share of food, and the first time a sample of a part that tribe has and you lack.

## A creature and the carts

One trade cart goes back and forth between the two villages while both sleep, by the same code as every trader (`civ/rival/RivalRoads`; the
creature's side is `EarlyCarts`). It is there only while a player is near, and never saved. The carts of any rival civilization work the same way.

- **Robbing.** A beaten cart drops a day's food for a pack and a crate of goods, once a day a civilization, and is off the road until
  tomorrow. The first one gives a sample of a part its people have and you lack. Its guards throw spears from their seats. They knock a creature
  flat and roll on, and never follow it.
- **The crate** is no use to a creature, except laid at a free tribe's Totem.
- **Defending.** One day in three, hunters come for the cart. Drive them off for some food.

## What is remembered

Kept for each player and people in `primordia_creature_deeds`, never on the people's own record.

| What you did | What it is worth |
| --- | --- |
| Robbed a cart | 10 less with that civilization, to -30, when your town first meets one of its cities. It counts once for all of them, and a town's players are added up and held to 30 |
| Kept hunters off a cart | 10 more, to +30 |
| Were a camp's friend when your tribe takes it on | 20 more, and no raid from it for 3 days |
| Were seen stealing | 20 less, so it is the first to raid |
| Laid a crate at its Totem | 10 more. All of a camp's together stay within 20 either way |

## A tribe for hire

Rules `core/tribe/Contracts`, world side `civ/rival/TribeContracts` (world data `primordia_contracts`), tested by `TribeContractGameTests`.

By day, while the chief is within 48 blocks of the Totem of a tribe of 8 or more that has no town, the nearest city within 2,400 blocks may send a
messenger with one offer. Use the messenger to hear it. Saying no costs nothing. One offer a day, and each city rests 3 of the chief's online days
after its own. A contract lapses after 3 days, at no cost.

| Contract | What you do | Pay, besides 2 days of the tribe's meals |
| --- | --- | --- |
| Escort | Stay within 32 blocks of the city's trade cart for at least half its way and until it arrives. Robbers come once | 5 standing |
| Lair | Beat a pack 120 to 220 blocks from the Totem, towards the city | An axe one tier above your best tool (stone at least, diamond at most), 5 standing |
| Waystation | Be near it for 8,000 ticks of one night. Robbers come twice. It is put up for the contract and taken away after | 5 standing |
| Raid | Conquer a rival tribe that serves the hirer's enemy | A veteran who joins the tribe, 10 standing |

- **Who serves whom.** A rival tribe serves a city of its own species within 1,200 blocks, and is only a target while that city is at war with the
  hirer. A new world has one civilization, so raids are offered only once a town has woken more of them.
- **Later.** Standing is kept for each civilization, 30 at most, and an enemy of the hirer thinks half as much worse. It is added when the town the
  tribe founds first meets a city, together with what its leader did to that civilization's carts, 30 at most in all. Each contract also puts 100
  credits by, 500 at most, paid into the town's fund when the Hall is founded.
- **Data for both sides.** `Contracts.Hire` names its hirer and its worker as a `Side`, so a town can hire and a free tribe can work, and it keeps its
  price so another hirer can better it. Only cities hiring players' tribes is built.

## Try it

`/primordia contract escort`, `lair`, `waystation` or `raid` brings a messenger to your Totem at once, with the work close by.


`/primordia early tribe` puts a free tribe 40 blocks ahead, `/primordia early village` two sleeping villages with the first 90 blocks
ahead, `/primordia early cart` sends a cart rolling past you, `/primordia early hunters` brings hunters for the cart or free camp near you, and
`/primordia early list` says where all of them are.
