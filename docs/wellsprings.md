# Wellsprings

Rich resource sites that towns and rival cities race for. Rules are in `core/civ/Wellsprings`, the world side in
`neoforge/civ/rival/WellspringWorld`. Working one and dealing for one are `core/civ/WellspringRules`, `WellspringDeals`,
`civ/vehicle/WellspringHaul` and `WellspringSermons`; the numbers are the `wellsprings` section of `civ_tuning.json`. Tests:
`./gradlew civTests` and `WellspringGameTests`.

## What they are

- Each town's Atlas gets one wellspring for every two rival cities (at least one), placed between neighbouring cities
  and a little toward the Hall, on dry unclaimed land at least 160 blocks from cities, Halls and each other.
- Three kinds: Stone (materials), Green (food) and Gold (treasure, 50 credits a good).
- The Atlas marks them with a drop: pale free, gold with a city on its way, red held, green yours. A dark middle is a
  spice cave below, with a gold dot in it once somebody has got in. Within 32 blocks
  a town's member sees a column of light at the centre and reads its state above the hotbar.

## Working one

A wellspring gives nothing until someone fetches it. It has a **store**, and vehicles carry what is in it home.

| What | Number | From |
| --- | --- | --- |
| The store | 60, and 12 more each dawn | ours |
| A harvester's load | 2 to 20 | Spore's 100 to 1,000 of money, at 50 to one good |
| Lost on the way home | three tenths | Spore |
| Lost with a railway home | 15 in 100 | ours |
| Any other vehicle's load, with a member or a crew aboard | 6 | ours |
| Loading one good | 3 seconds | ours |
| What a city that holds one takes a day | 6 | ours |

- A vehicle loads when it stands within 12 blocks of the wellspring's Claim Post, and unloads by itself within 40 blocks of the
  town's Hall or its own Workshop.
- A harvester's crew told to work a wellspring goes back and forth alone. It leaves when it is full, or with at least 2 when
  there is no more. One harvester's trips take all that a wellspring gives.
- Fetched every day, a wellspring gives about 8 a day, as it did before it had a store.
- What is aboard is lost with the vehicle. Nothing loads for a town with no member on.
- The post still costs its upkeep, and fades after 5 online days unvisited.

## The cave under a spice wellspring

Our own: Spore has nothing underground. A Spice wellspring's spice is in a cave (`core/civ/SpiceRoot`, a "root" in the code) about 40
blocks under it, and nowhere else (`Wellsprings.Site.fromCave`): a town that has claimed one gets nothing until it can get down there. Making it, and the ramps, is `neoforge/home/SpiceRoots`.

**A railway home** halves what is lost from a wellspring, whatever carries the load. A member makes one by riding a loaded vehicle from the
wellspring to where it unloads with 85 in 100 of the way on rails (`WellspringHaul.ride`, graded as trade routes are). It counts for 10 days the town
is online (`rail_loss`, `rail_days`) and each such ride starts them again. Another holder starts with none. A vehicle with rail wheels also unloads in
any city the town holds. The same ride to a rival city makes its trade route a Rail route.

| What | Number |
| --- | --- |
| Its store | 100, and 18 more each dawn |
| How deep | 40 blocks; 48 or 56 where something built is in the way; else that wellspring has none, and its spice is above ground as other goods are |
| Its size | 9 by 9 and 5 high, in a shell of terracotta |
| A city's ramp | 3 days' digging, 3 wide, half a block a step so that wheels can climb it |
| With `wellspringStores` off | nothing for a town before the cave is reached, then 4 a day more than another wellspring; nothing for a city before it is through |

- **It is made the first time its land is loaded**, in old worlds too, and only out of natural ground (the block tag
  `primordia:spice_root_digs`), air, water and lava. It waits while the land over it is claimed by anyone but the holder, or a player
  stands where it goes.
- **Holding it** is holding the wellspring: whoever's Claim Post stands above loads from it, and nobody else.
- **Working it.** Dig down to it, bring a vehicle in and stop: it loads as at the post. Where a member stops is where the town's
  harvester crews go from then on. A crew isn't sent before anybody has parked there. Out of
  sight, or once stuck, it is simply there after the usual time. If the place is blocked it goes to the post until a member parks below again.
- **Cities dig.** A city that holds one digs its ramp a third further each dawn, round and round from the ground beside the mound to the
  cave. It is drawn when the land is loaded. It never goes through what was built or someone else's claim, and stops there. Whoever takes the
  wellspring gets as much of the ramp as the city had days to dig. It gets no spice until it is through, then takes 6 a day.
  While it digs, its boring wagon stands in the ramp, nobody's to drive or break.
- **Wellsprings from before.** One a town held when spice moved underground still fills up above ground, 12 a day, until its cave is reached or
  its Claim Post is gone (`surface`; save format v4). So does one whose cave can't be made because others hold land over it.

## Taking one

- **A free one: a Claim Post** within 12 blocks of the centre. No survey is needed. It counts toward the town's cap.
- **A city's**, in any of Spore's four ways. The guards' screen and the crews' screens show how far you are as the three bars.
  Whichever way, the town's Claim Post then goes up there by itself, so there must be room under the cap.

| Way | How | What it takes | What the city thinks |
| --- | --- | --- | --- |
| Buy it | a trader, or you at a guard | Spore's price, relation 0 or better | nothing |
| Bribe the guards | a trader, or you at a guard | half that; not from a Martial city hostile to you | -20, heard at the next dawn |
| Preach | a horn, drum, harp or stage within 24 blocks | its 6 people, as in `docs/preaching.md` | -1 for each |
| Fight | beat its 3 guards, who fight only when struck | then place a post; the city stays away 4 days | -20 |

Spore's price is 1,400, and 600 for each city the buyer has, its own counted; a full wellspring costs all of it and an empty one half. So a
town with no other city pays 2,000 for a full one. That a bribe is half of it is ours.

A Merchant city's prices are a quarter higher, and so are all prices in person with no trader near. A trader hands the money
over in about 30 seconds. Called off, it brings back what is left, and what was paid counts next time.

- **A rival city** without one (Hermits excepted, and never a held or free city) sets out for the nearest free
  wellspring within 900 blocks and holds it 3 days later. Towns whose Atlas shows the city are told when it sets out
  and when it arrives. A post placed first turns the city back (relation -5).
- **A post nobody visits** may be lost: when it fades, a city with none and with the money pays its keeper and holds the
  wellspring at once. The town is warned one online day before.
- Win the city and its wellspring pays your town about 4 a day, with no guards, no post and no fetching.

The server setting `wellspringStores` turns stores and deals off: a post then pays 8 a day by itself, and a city's wellspring
is only taken by force.

## Multiplayer

- Wellsprings are shared by every town on the server: the first post holds it.
- Another team's wellspring sits behind its Claim Post on claimed land, so the usual land rules protect it. Only towns
  at war can break each other's posts, so a Peaceful town's wellsprings are safe. Nobody can preach at them or bribe anyone there.
- **Buying one from another town.** Use its post with an empty hand to make an offer at Spore's price. That town's leader or a
  steward answers within 5 minutes. No money moves until they agree, and then the post changes hands.
- A city one team holds works its wellspring for that team; other teams can't drive its guards off because it has none
  to fight. Taking it means taking the city.
