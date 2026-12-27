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

## Try it

`/primordia early tribe` puts a free tribe 40 blocks ahead, `/primordia early village` two sleeping villages with the first 90 blocks
ahead, and `/primordia early list` says where all of them are.
