# Big rival cities

Six plans for rival cities, as large as the towns of large-battle games: 200 by 274 blocks to 428 by 275, against 81 by 81
for the square city of before. **A new world's cities are built on them, and so are those of an old world that nobody has been to and that have
room.** A city that stands keeps its size for good, and players' own towns don't change.

| Plan (`CityShape`) | Width by depth | Gate to keep | What sets it apart |
| --- | --- | --- | --- |
| `HILL` | 200 by 274 | 256 | The keep is high in a far corner, the ground falls away behind it |
| `HARBOUR_FORT` | 274 by 201 | 149 | The keep stands at the water, halfway in |
| `RIVER` | 281 by 225 | 195 | One side is a quay with jetties and no wall |
| `CROSSROADS` | 345 by 225 | 198 | Wide, walled all round, on two streets that cross |
| `LONG` | 191 by 401 | 372 | One bent street from the gate to a far keep |
| `GREAT` | 428 by 275 | 249 | Two markets, temples and greens. One a world at most |

The proportions (outline, one attacked gate with a second behind it, a weak stretch of wall on each side, a keep at the far
side) follow measurements of what many towns have in common. No town of another game is copied, and none of its data is here.

## How a plan is built

- **`CityShape`** holds a plan: the outline as a union of rectangles, the gate (always south, whoever places the city turns
  the finished plan), the keep, streets, side gates and open places. `outside(x, z)` says how far off the city a spot is.
  Nothing may work from a half-width: no plan is a square.
- **`BigCityBuilder.build(shape, kit, seed)`** gives the blocks, in every look and land. The same three
  always give the same blocks.
- **The old town** in the middle is today's city inside its wall street, with its square, Hall and twelve wards.
- **The colosseum's ground** (`Place.ARENA`) is 72 by 60 in every plan, its front on a street and clear of the wall street.
  It is open sand until the colosseum itself is built.
- **The rest** is cut by the seed into uneven blocks of houses, trades, gardens and yards. What stands near each open place
  goes with it: warehouses by the market, cloisters by the temple, barracks by the parade ground.
- **The edge** is a wall 9 high with towers, a quay, or a parapet over a drop (`CityShape.Edge`).

## Growing

`BigCityBuilder.build(ground, kit, seed, size)` is a city at a size, turned to the world. A village is the old town inside
a fence, 81 across. A town is the middle 141 of the same plan inside a palisade, with a gate on each side. A city is all of
it. Whatever the edge would cut in two is left out until the city grows over it, so growing adds houses and moves none.
A plan whose water or cliff wasn't there (`CityGround.Open.WALLED`) has its wall all the way round instead.

Each house, trade, place and tree keeps note of every block it is made of (`BigCityBuilder.Thing`), so what is left out goes
whole, a shop with its awning, and takes nothing of its neighbours along.

## The ground a city stands on

Each `RivalCity` has a `CityGround`: its plan, how many quarter turns it has, and what became of its open edge (a quay with
no water by it becomes a wall). It is chosen when the city is founded and never again. A city without a plan stands on
`CityGround.SQUARE`, the ground every city had before.

- Ask the city, not `RivalCityLayout`, whose sizes are only the square city's and the planets': `city.beyond(x, z)` for how
  far off its edge a spot is, `city.reach()` for the farthest it goes, `ground().wayOut` for where the way out of it ends,
  `ground().gateTowards` for the gate a road should lead to, and `ground().covers(size)` for the ground itself.
- As a village a planned city covers 81 blocks of its plan, as a town 141, and as a city all of it.
- It is saved in `primordia_rival_cities` v8 as `Ground` (`Shape`, `Turn`, `Open`). A square city has none.

`CitySites.choose(land, x, z, seed, may)` picks the plan and its turn from the world's noise, before any ground loads:
quays go to the water, the hill town to where the land falls away, wide plans come more often than deep ones, and water,
steep land or an island too small give none. The same spot and seed always give the same.

The square city's blocks are frozen by a sum in `BigCityTests`: cities in people's worlds are half built from them. Whoever
changes them on purpose raises `RivalCityLayout.PLAN_VERSION` and puts in the new sum.

## Where they stand

`BigCities` settles a new city's plan and turn once, as it is founded, and it is saved with it.

- **Finding a spot.** `roomy` asks first whether the smallest plan has room, which costs next to nothing; `plan` then reads the
  land. A city may look at `LOOKS` spots, and one that finds none is laid as the square city. Counted on the Overworld's
  noise, 42 of 53 dry spots had a place for a plan within 24 looks round them, at about 25 ms a look. `CoastRules.Land.rough` and
  `roughWet` make that possible: a whole column of noise takes 2.5 ms, and these about 0.1 ms, to within a few blocks.
  All of a new town's cities take a second of such reading, so `RingSearch` does it on another thread and `RivalCities` goes on
  from the same spot when it is back: a new town's Atlas fills over its first seconds, with the same cities as in one go.
  Whether a village is near is told by where the seed starts one (`EarlyCities.villageStarts`), which makes no land.
- **Room.** Between the outlines of two cities lie at least 110 blocks. One great city a world.
- **Claims.** The chunks its plan covers, and one chunk round them as far as it is free. Corners a plan leaves out can be
  somebody else's, and a build there doesn't turn the city away (`SiteSurvey`).
- **Moving.** Land that turns out not to take a city sends it to the nearest spot that has room for any plan, with that
  spot's plan. With none it is a square city from then on.
- **Old worlds.** A city that stands is never touched. One nobody has seen yet is asked once whether its spot takes a plan
  (`RivalCityData.settled`). Charter cities stay square: a player chose their ground.

**Rings.** A world whose first cities are placed with plans has `Rings.WIDE`: bands of 400, 700, 1050 and 1450 blocks, and
everything reckoned between two places a quarter further (roads, realms, raids, escorts, preaching, springs). Every other
world has `Rings.USUAL` for good. The rules keep their numbers for the usual rings: callers turn a rule's distance into this
world's with `wide`, or a distance here into the rules' with `usual`. Neighbours and a siege's relief go from edge to edge
(`Rings.neighbours`). What is reckoned from a city's middle, such as meeting it, goes by `RivalCity.within`, which counts from
the edge of a city on a plan.

## Building one

`BigCityWorld.grow` lays a city a strip at a time: 96 blocks of one row, then the next, then the slope round it. After each
strip where it is is saved (`Shown` and `Works` in `primordia_rival_cities`), so a restart goes on from there. Its plan is
drawn off the server's thread, as that takes up to half a second. All the blocks of one city take about 2 s in all, spread over
its strips, at most 4 ms a go.

- **The quay or the drop** is looked at once, when the city is laid and before its first block, and saved (`Open`). Half of
  the ground before it must be water near the city's level, or lie well under it. Else the wall goes all the way round.
- **Growing** begins the day after its holder is told, and not while anybody besieges it or for two days after a defeat. Where
  the city stood already only the blocks that differ between the two sizes change, and only where the old block is still
  there: what somebody else put there stays. New ground is looked over first, and a chunk somebody has built on is left out.
- **Nobody is built over**: a strip waits while a player stands where one of its blocks goes.
- **The colosseum** (`Colosseum`) stands in the plan's own place, built with the rest. `Colosseums.of` answers for it, turned
  as the city is.
- Its citizens' looks don't change with who holds it yet: `CityLooks.dress` works on the pieces of the square city.

### The land round it

Every city's land is graded over 32 blocks from its wall (`RivalCityLayout.bankHeight`): level at its foot, then no steeper than it must be.
Land that is gentle already stays as it is, and the bank goes round corners and wanders a little, so it doesn't look like steps. A tree on
ground that changes is felled whole (`RivalCityWorld.fell`), a lake is held back, and a colosseum outside the wall keeps its own bank.
`./gradlew runGameTestServer -PcitySamples=8100:12` builds cities on a seed's real land, says what is wrong with how each sits and saves its
blocks for `tools/town-preview` (`CityLandSampler`). `CityLandGameTests` keeps the two worst cases.

### In the marsh

A big city there stands two over the land on a deck, as a square one does (docs/city-look.md): piles under its edge, steps at every
gate it has at each size, and pools beside it (`Marsh.strip`, a strip at a time as its land is graded). Between the houses are ponds, and
boards lie under its wall. Its quay is no higher over the water than anywhere else. Its steps don't count as somebody's building when it grows.

### Mending

`RivalCityLayout.BIG_PLAN_VERSION` is saved with each city on a plan. One that stands from an older version is gone over once, as if it
took the look it has (`BigCityWorld.mend`): it goes from the plan it was built on (`BigCityBuilder.build` with that version) to today's, a strip at a
time, once its ground is loaded and nobody fights over it. Gaps are filled only where they are still empty, so what players put there stays.

Up to version 4 the rise under a keep was hollow, with a yard one block thick over it: gravel and red sand of it fell in (29 Dec playtest). Now it is
solid, a paved way with a kerb leads from the gate to the door of the great hall, and a yard that fell in is filled where it is still empty.
Whoever lies in the pit is put before the door first. `BigCityTests` finds sand or gravel over nothing in any plan.

Every plan ends with a last look over what stands side by side in it (`PlanTidy`): a lamp or a bell under a hollow roof gets a beam, half a
bed its other half, a ladder a post to lean on and an open top, a stall whole cloth instead of a carpet on air, a door over water a board,
and a window onto a wall is bricked up, in the old town too where something was built up against it since. `CityBuilder.untidy` draws a city without that. The difference between the two is what a square city
or an old town that stands is given, in the looks, wards and ruins it has (`CityLooks.mend`). A square city from version
`RivalCityLayout.MENDABLE` on isn't stamped again for it. In a player's town a form never changes once a town may stand in it, so what is
raised now is a tidy form with an id of its own (`TownForms.Form.tidy`), and what stands from before keeps its own.

Up to plan 2 a city with a wall all round took every side of itself for open, so no land was graded round it and a hill could stop up its
gates (28 Dec playtest: "the entrances are blocked"). One that stands gets its slope after the rest (`BigCityWorld.grade`), but not in a
chunk outside the wall that holds a chest or eight built blocks.
`BigCityTests.sound` looks for each kind of fault in every look, land and size.

### When it changes hands

`CityLooks` counts its old town in pieces as it does a square city, for the old town stands the same way round and block for block as one
whichever way the plan is turned (`BigCityBuilder.oldTown`). Those take the holder's colour at once and its look a building a day, fall when
the city is taken by force, and are put up again. All the rest of it goes by the wall's piece: when that changes, `BigCityWorld.restyle`
rebuilds what differs between the two palettes, a strip at a time and saved like growing (`Work.from`). It waits while the city is fought
over, and while the look itself changes the city can't be besieged, for its wall is of two kinds.

## Besieging one

A siege asks `Walls.of(ground, size)` for everything about a wall: gates, winches, towers, how far outside it a spot is, where
it can be climbed and broken, and where the last stand is made. There are three kinds: the square, a castle, and a big city
on its plan. Before it is a city a planned one has a square fence or palisade with four gates, and today's siege.

- **One side is stormed**, at the great gate with a second gate 12 blocks behind it. Climbers and siege towers go on that stretch only, and
  the breach opens in one of its two weak stretches. The side gates are left alone, and are no way for the besiegers to win.
- **The quay and the drop are barred** while a siege is on: whoever crosses that edge is set back where they stood
  (`SiegeGround.bar`). No defender stands within 32 blocks of open water, and a blow from far outside the locked ground does nothing.
- **The garrison** mans the attacked side alone. The square's share waits and comes up the streets for whoever gets in,
  and one who has nobody left to fight goes to look for them. Nothing is spawned where no land is loaded.
- **The last fight**, if enough of the garrison ran, is in the keep's great hall (`docs/castles.md`): the governor at the high seat, up to 4 who shoot on the gallery, and you just inside the door.
- **Time.** An assault has a minute more for each 60 blocks over 72 between the gate and the keep.
- A city that is being built or added to can't be besieged, by players or by lords.

## Its people

As many as in any city, and they live and walk within 70 blocks of the bell (`CityLife.ABOUT`): the old town, and the streets and open places
round it. Their streets are read once a minute as everywhere, which takes about
6 ms here and 2.4 ms in a square city.

## Checks

`./gradlew bigCityTests` builds 36 cities and walks each on foot from the great gate. Every door, the square, the keep and
every side gate must be reachable, no ground may lie bare, and nothing may stand outside but the tops of towers. It does the
same for 72 villages and towns, which must also keep every house they have in the whole city.

To look at them: `java -cp <test classpath> dev.primordia.core.BigCityPreview merchant::river martial:taiga:hill:town:1` writes
blocks for `tools/town-preview/render.py`.

## What they cost the server

Measured on natural land with one player at a view of 10 chunks, on a 4-core machine. A tick has 50 ms.

| What | A tick on average | 1 in 100 over |
| --- | --- | --- |
| Riding across wild land | 7 to 10 ms | 30 to 40 ms |
| In the square of a square city, its people out | 13 ms | 42 ms |
| In the square of the great city, its people out | 12 to 14 ms | 20 to 30 ms |
| While the great city is built | 9 to 13 ms | 16 to 60 ms |

- **Nothing waits for ground.** `hasChunk` says yes of a chunk that is only asked for, and reading it then stops the server until it is
  made: that was a second or two for one city. `RivalCityWorld.ready` asks whether it is there, and a survey reads each chunk as it comes.
- **It should stand before anyone gets there.** The survey starts 400 blocks off its edge, and a city that isn't there at all goes up at up to
  16 strips a go in the same 4 ms. A village is whole about half a minute after its ground is read, the great city two to three minutes.
  A rider who comes straight at one still sees the last of it go up.
- **Nothing drops.** Blocks are set without telling their neighbours, columns are cleared from the top, and fences and panes are joined up after.
  The great city left 875 items lying about before that.
