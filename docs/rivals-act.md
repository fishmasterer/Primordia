# Rival cities acting on their own

Each placed rival city that no town holds and no other city has taken in acts once every 3 days at dawn. Rules: `core/civ/rival/RivalAims`
and `RivalActRules`, tested by `./gradlew civTests`. World side: `neoforge/civ/rival/RivalMinds` (whom it goes for) and `RivalActs`
(when). Numbers: the `rivals` section of `civ_tuning.json`. Game tests: `RivalAimGameTests` and `TownGameTests.rivalsActOnTheirOwn`.

A **side** is a city with those that answer to it, or a town with the cities it holds. The town itself counts as one of its cities.
Cities of one civilization never go for each other, and share the nemesis their ruler chooses from every side any of them can reach
(`docs/civilizations.md`).

## Whom it goes for

Every side it can reach within 512 blocks and isn't friendly with (relation under 20) gets a score. The highest wins.

| What | Score | From |
| --- | --- | --- |
| Each step of opinion against it (10 relation) | +1 | Spore |
| Each city the side has | +2 | Spore |
| Each wellspring it holds | +0.5 | Spore |
| Each of its cities that can be reached | +4 by land, +3 over the sea | Spore |
| It went for this side last time | +5 | Spore |

It goes only with enough in stock: `(its strength + 1) / 2 x (600 x its cities + 1,400)` of money, at 50 to one good, all goods counted
together. None of it is spent.

- **Nemesis.** Each city has one, chosen anew every 6 dawns: a chance from 0 to 99 for each side in reach, and 100 more for one that has
  already set itself against it, a town that has named it its enemy included. One that refused a town tribute has two chances to choose that town. A city that raids thinks 4 steps less of that side, one that preaches 3 and one that trades 2, as in Spore. A town is told when it is chosen.
  It also decides who comes to a town with an offer, and who is pleased when the town fights whom (`docs/city-dealings.md`).
- **Size.** Every other city thinks 0.4 steps (4 relation) less of a side for each city past its first and, once it has a second
  city, 0.2 steps (2 relation) less for each wellspring it holds. For a town this is a third as much on easy and half again as much
  on hard (the `civDifficulty` setting), and the Atlas shows it. All Spore's. It takes 40 relation off a town at most, which is ours:
  a city turns hostile at -50, so size alone never does it.
- **Each other.** Rival cities think 3 steps less of each other than of a town, as in Spore.

The reach, the friendly line, the 6 dawns and the stock it takes are ours.

## What it does

| Leaning | Act |
| --- | --- |
| Hawk | raids the nearest city of that side and carries off a fifth of its stock, or announces a raid on the town for the next dusk |
| Preacher | sends preachers to the nearest city: one a town holds loses 6 loyalty, in a free one its nation gains 6 Influence, which first pulls down whoever leads there. A town whose Temple is in reach loses nothing |
| Dove | runs a trade route to its nearest free neighbour |

The shares are Spore's: of small sides a quarter raid, a quarter preach and half trade; of sides with two cities half raid and half
preach; of larger ones a third each. A city alone goes by its trait (Martial raids, Devout preaches, Merchant and Builder trade), which
gives the first of those. As cities come to answer to it, a Merchant or Builder city may turn. Hermits keep to themselves.

- A Merchant's route runs whatever it leans to. A Devout city with nobody to preach to holds a festival.
- A city that did none of this may take in a much weaker neighbour, within the limits below. A pact's war comes before all of it.
- Raiders and preachers bound for another city go there by road, and it happens when they arrive.

## How big they grow

Rival nations grow with the player, never with the days (`RivalGrowth`). What counts is how many cities the largest town that has the city on
its Atlas has, its own first town among them. All of it is ours, and none of it playtested.

| The player's cities | What rivals take for themselves |
| --- | --- |
| 1 | Nothing. They race for wellsprings, raid, preach and trade |
| 2 and 3 | Cities that stand alone |
| 4 and 5 | Those of larger nations too. If no nation has 3 cities, the largest announces at dawn that it takes in its weakest neighbour within 512 blocks, however strong |
| 6 and more | Nothing |

A nation holds at most the player's cities and one more, and always up to 3. One that is larger already, as in an older world, loses nothing and takes no
more. The lords' sieges of each other's cities (`docs/sieges.md`) keep to the same limits, but not their sieges of a city a town holds, the
Conquest's cities, nor cities no town has on its Atlas. Nations still raid, preach and trade at the limit.

A free city's level keeps step too: it rises above the level its ring gave it by none at 1 city, by 1 at 2 to 5 and by 2 from 6. Under 6 cities only one free
city on the town's Atlas is ever at level 5. One that is higher already keeps its level. A city a town holds has no such limit. A fed army opens
Force on level 1, 2, 3 and 4 at 1, 2, 4 and 6 cities, so there is always one left that it can take.

## How a new ring is dealt

The three cities nearest a town are each most open to a different way (`DealRules`), so that whichever way a player likes there is one to begin with:
a Devout one by Force, for it has few Defenders, a Martial one by Influence, for its people are unhappy, and a Merchant one by Trade. The first village of a
new world is one of these at random, its partner another, and the nearest band of a town's first ring is filled up with what is missing. The cities further
out take their trait from their seed.

It is only for cities that are made then. A city that is on record keeps its trait, in an older world too, and a town that has its ring gets later cities
from their seed, as when another member joins. The nearest band is level 1, the next level 2 and the outer level 4 (`RivalCityRules.BANDS`).

## On the road

As in Spore, rival cities' vehicles cross the map. A trade route has a cart that goes back and forth all day. Raiders and preachers
set out within 4 minutes of dawn. All drive straight from one city to the other at 3.5 blocks a second, whether or not anyone sees them;
within 80 blocks of a player, on dry ground, one is a real vehicle with a crew of two.
A real one drives all the way (0.39.1): it turns aside round what stops it, and its timetable waits while it is more than 8 blocks behind.
It is put in its place only when it has been held up for 10 seconds and no player can see it go or come, or, walled in, after 5 minutes.
The same goes for the carts and war parties of planets' cities (which keep to the time of day), road caravans, and vehicles on errands.

- Knock out the vehicle or bring down its crew and it goes no further: no raid, no preaching. A stopped trader is off the road until the
  next day; the goods, settled at dawn, still count.
- A city sends no second party of a kind while its last is still on the way.
- The crew throws spears at whoever strikes it, and at nobody else.
- The city whose party it was thinks 40 less of the town that struck it, and a trader's partner 20 less. Those are Spore's 4 steps for an
  attack and 2 for one on a trade partner; a city the town has never met doesn't know whom to blame. Speed, times, crew and distances are ours.
- A town is told when raiders set out for a city it holds, and when someone else stopped them.
- Raiders who arrive where a lord of that city's ruler stands have to beat that lord first, and robbers may carry off a trader's load
  (`docs/roaming-parties.md`).
- If the city changed hands on the way, or its town has nobody on when they arrive, nothing happens. A siege of either city calls them
  off, and so does a restart of the server.

The server setting `rivalRoads` turns this off. Then raids and preaching happen at dawn, unseen.

## What is spared

- A town and the cities it holds, from raids, unless the raider's side is at war with it and that war goes on (`docs/town-wars.md`).

- A town with nobody on, in every way.
- A town set Peaceful, as every new town is, unless the city dislikes it (relation under 0) for something other than its size. Only
  Open towns are raided or preached at by a city that is merely neutral.
- The only city a town holds.
- A town itself, from preachers. Free cities that towns founded, and towns under a treaty or that paid tribute.
- The usual raid rules still bound raids on a town: its first days, one raid at a time, and days between them. An announced raid waits
  for a dusk when someone from the town is on.

The server setting `rivalAims` turns choosing, leanings, nemeses and the dislike of size off. Then a Martial city raids the weakest
neighbour it dislikes, a Devout one holds festivals and a Merchant trades.

## The next move, saved

`RivalPlans` holds, for each town, the moves rival nations mean to make against it, in `primordia_rival_acts` v3 (`Plans`). Days are the town's own online days, so nothing happens while nobody from it is on.

- **Choosing.** Two dawns before a move lands (sooner with a Watchtower) `MoveRules` says how many nations move. They are taken in the order of Spore's score. Each picks a way by its lean and by how open the doors of its target are. A town alone sees one raid and one visit of preachers, once it has a Works. At 2 and 3 cities the newest city is the target, at 4 and 5 two different ones, from 6 the one with the fewest Defenders.
- **Peaceful towns** are attacked only for something they did. Preachers and carts come to them as to anybody.
- **Carrying out.** Each dawn `newDay` hands what is due to `RivalMoves.act`, and `CityEvent.RivalMove` says how a party on the road fared. This is the only way rival nations act against a player's side outside a realm war: by itself (`RivalMinds`) a city goes only for other rival cities, and a festival pulls at nobody's. With `rivalAims` off the old acts come back and no moves are chosen.
- **A warning** goes to the town's News when a move is told (CHOSEN): who comes, where to and by which way.
- **Stages.** A nation is seen on EYES, CHOSEN, ROAD, LEADING and LAST_PUSH, and ends as BEATEN or DROPPED. Each change posts `RivalEvent.Moved` once it is saved. `RivalPlans.against(town)` and `at(target)` answer the same at any time. A party on the road isn't saved, so after a restart it sets out again.
- **A Dead Calm** over the city it sets out from puts a move off by a day.
- **After a beating** its nation leaves that place out of the next two rounds. After a raid that won, its next Force move there is a storm.
- **Introductions.** After its first city a town gets a visit from the nearest nation's ruler, who stands at its Hall (`RulerVisits`, `visit`, `spoken`) for three days at most, then the first move (`firstMove`): that nation, that city, that way. Towns that held a city before v3 get neither.
- **Two at once.** On the third dawn at 4 cities, or the dawn after the first flight once the lessons say so (`Ready.flown`), two nations press two cities by two ways. Nobody else moves until then. If no two nations can, it is tried for 3 more dawns and then let go. From that day the two are allies (`RealmPacts.stand`), and at the first dawn at 6 cities so are the other nations that have no ally, two and two, the largest first. With realm wars off there are no alliances.
- **The last city.** From 6 cities, a nation with one city left and a Standing of 20 or more asks for a treaty, once. At -50 or less, when the town's army is 3 times its Defenders, it gives in on 1 dawn in 4: the ruler stands at the Hall and the city is the town's the dawn after, as one won by Trade. An offer of a treaty stands for 3 days. `RivalEvent.Offered` is posted when either begins and ends.

## Shoring up

When a town wins a city, the nearest city to it that no town holds makes the same way a little harder for 6 days (`ShoreRules`, `Shoring`): 15%
more Defenders counted after Force, 10 more Mood after Influence, or its own nation's 2 deliveries a day of 6 points after Trade. A second time by
the same way adds as much again and then no more; another way takes its place. Cities that only came along with another count as one. Its card
says so, and `RivalEvent.Shored` is posted when it begins, grows and ends. Saved as `Shores` in `primordia_rival_acts` v3.
