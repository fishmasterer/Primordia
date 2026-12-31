# Empires' headquarters

Every empire but the Gloam has one headquarters, at its home star: a city on its home world or a station in the Deep beside
it, by its temperament (`core/voyage/headquarters/HqKind`). The design is `space-remaster/headquarters.md` in the project's
files. Built so far: stations and cities, with a real model for the Trader's station and a plain stand-in for every model that
isn't there yet.

## A model

`HqPlan` is what a model gives: blocks, named spots (berths, the leader, keepers, guns) and the boxes of the six places.
`problems()` says what is missing, and `headquartersTests` runs it on every model. `HqStandIn` is a small example. A real
model takes its kind's place with one line in `HqModels`; raise its version when its blocks change, and stations that stand
are laid again.

## The Keep

`KeepPlan`, drawn with `Mason`: the capital of a warlike empire, 161 across with a landing field for four ships in front. One
straight way runs from the field through a cleft in the great wall, past the Exchange (west) and Envoys' Row (east), over the
parade ground and up a stair to the Seat between two horns. The War Hall lies west of the parade ground, the pit and the
barracks east. The bays in the great wall are three waiting berths and the Yard. Four guns stand at the corners.

`plan(dress)` is an everyday Keep. `plan(dress, other, state, gunsOut)` is the same place, with the same spots and boxes, as
it looks when attacked (red lights, gate and bay doors shut, smoke from the guns that are out, and a white cloth between the
horns once all four are), won (`other` is the winner's colour: their cloth and light on the Seat, hangars for them, the War
Hall dark) or partnered (cloth of both by turns). `seatAlone` is the Seat on its rock without the city, for a world where the
old city has to stay; it keeps to `SEAT_GROUND`.

All four capitals stand on `Capital`, which holds the frame they share (the field in the south, the way north along x = 0, the
four guns' order) and what happens to any of them when attacked or won: `cloth`, `alarm`, `smoke`, `House`. Each has the same
four doors in: `plan(dress)`, `plan(dress, other, state, gunsOut)`, `seatAlone` and `SEAT_GROUND`.

## The Sanctuary

`SanctuaryPlan`: the capital of a devout empire. White terraces on a hill, and one unbroken stair from the gate towers to the
hall under the spire, which has a halo round it. No wall in front: the ships wait on open courts. Its own place is the Shrine,
an open flower west of the stair with a shaft of light standing in it that is seen day and night. Pale cyan light, blue roofs.

## The Grove

`GrovePlan`: the capital of a warden empire. The Seat is a room inside a great hollow tree, lit through the split in its bark.
Its own place is the Garden, a tall cage of pale boughs in blossom west of the way, with beds from several worlds. The Exchange
is a ring of mushrooms round a pool, the ships wait under the first trees of the forest, and the edge is ragged, as a wood's is. Green
light, and green belongs to this empire alone.

## The Festival

`FestivalPlan`: the capital of a minstrel empire. The one way in runs under an arch of lamps, between striped tents and straight
over the Stage in the middle of its great bowl; the Seat is a round hall before a fan of eleven plumes. Its own place is the
Stage. The guns are four great horns. When attacked the tents' curtains fall and close the way.

## A capital's own blocks

Each city is built of fourteen blocks of its own: stone, wall, carved band, column, trim, coping, roof, roof slope, steps, floor
(with an inlaid tile), paving in flags 8 wide for wide ground, window, lamp and finial. `CapitalBlocks` registers them as
`keep_*`, `sanctuary_*`, `grove_*` and `festival_*`, and `goods(kind)` is what that empire's market can sell. `capital_cloth`,
`capital_panel` and `capital_banner` are shared, take their colour from a `dye` state and have no item.

A plan is still drawn in common blocks. At its end `dress()` hands `Livery` a table of what each of those becomes, and `Livery`
works out from the neighbours what a drawing should not have to say: which way a roof slopes and where it turns, coping
beside it, finials on free tops, joints in the paving, and wool that hangs one thick into banners. `alarm` runs after that, so
it names the new lamp.

All pictures, models, names, loot tables and tags come from `tools/art/make_capitals.py`. Change a set there and run it again.

## The other three stations

All four share `station/Kit` (gates, guns, stalls, halls, doors). `LensStation` is the Scholar's: a great eye turned on their
world, with a tower of books behind it. `WorksStation` is the Builder's: a scaffold round a half-built ship you walk in through.
`RoundStation` is the Envoy's: a garden ring round a round table, eight equal arms in eight colours, and guns under white caps.

`HqModels.plan(kind, dress, other, state, gunsOut)` is a station as things stand (`HqState`): attacked (red `station_alarm`
lights, doors shut on the way to the Seat, a smoking wreck for each gun that is out; once all four are, the doors open and the
lights by the leader's window burn white), conquered (the winner's colour, their own place dark) or partnered (cloth of both by
turns). Spots and boxes never change. `StationMoves.of` takes the same state for what the client draws. Who stands about, and
which ships wait, is for the server to say.

## A station in the world

`neoforge/voyage/headquarters/Stations`. The first time anyone is at an empire's home star, the first place in `HqSites`
where nobody is, or has a block, a claim or a ship, is taken and saved (`primordia_headquarters`), so an old world gets its stations
without touching a build. The blocks are laid a chunk at a time near players, and each chunk of the Deep remembers the
version it has (chunk attachment `station_chunk`). The room a station keeps (`HqPlan.STATION`) is held: nobody builds or
breaks there. In its boxes of air one breathes and has weight. The strip along the top of the screen shows where it is.

**Berths** (`HqBerths`): a pilot whose collar is within 24 blocks of a free berth is told so once, and the key that docks with
ships docks there, by `Docking.dockAt`. The hatch then leads onto the Dock and back. At war the Dock is shut to them. Without a
collar one flies up and walks in by an open berth.
The ship is drawn in until its whole hull is clear of the station, half a block off for a collar on its outermost side, and the sleeve
from the collar to the doorway is as long as what is left (`ShipEntity.sleeve`). A hull that reaches out more than 16 blocks past its
collar is told that it doesn't fit. On its way in a ship can't be let go. One key set for both docking and boosting docks where there is
something to dock with, and boosts elsewhere (`Docking.pressOrBoost`).

**The field** (`station/Field`, block `station_field`): `Kit.plan` closes every open edge of a station's air with a clear field, worked out from
the finished plan, so whatever a model leaves open is closed. A player, a companion or a dropped item inside can't get out through it;
anyone comes in through it, and ships and shots don't feel it. A berth's doorway stays free. It shows as a faint net within 3 blocks of a floor and not at all higher up.

**Over the edge** (`Stations.overboard`): someone on foot who leaves a station's air with no gear for space and no ship within 5 blocks
is set down in the nearest berth after 3 seconds, or in their ship if the Dock is shut to them. Their companions are fetched at once.
Station people are spoken to, never befriended (`Belongs`).

## A city in the world

`neoforge/voyage/people/Capitals`. The first city of the empire's home world, on its kind's plan. Its record is still that
city's (`planet_peoples`), so guns, sieges, white flags and tribute work as at any empire's city. Its place, turn and room are
in `primordia_headquarters`.

- **A world nobody has been to**: `CapitalSites.best` picks the most level of 600 places for it, and the other cities are put
  round that.
- **An old world**: the common city grows where it stands, turned whichever way the land is most level. It stays as it is, for
  good, if a town owns it, if it is a ruin, or if there is a claim or anything built on the ground it would take. A chunk
  counts as built on by its mark (`PlanetChanges`). The city marks its own chunks, so
  those that reach past its ground are held against the same chunk made again by the planet's generator (`FreshGround`): any
  block built or dug there counts, plain dirt and stone too. An armor stand, picture, boat or minecart left there counts as
  well. In doubt the common city stays.
- It is laid a chunk at a time, nearest to a player first, never over a player, a ship, a vehicle or a pet. The land is graded
  24 blocks round it. A destroyed one is laid again as a ruin, and its ground is free once all of that has come down.
- Its people stand at the model's spots. The leader and the Exchange's keeper talk as a city's chief and keeper do.

## Being a guest

`neoforge/voyage/headquarters/HqVisits`, for cities and stations alike.

- **Doors** (`HqRules`): at war nothing is open. Below 0 Standing the Dock and the Exchange are. From 0 the Yard, Envoys' Row and
  the leader's hall open too, from 40 the kind's own place, and to an ally everything. A place that isn't open can't be walked
  into: who tries is back where they last stood by right, told what it opens at. It goes by the model's box for the place, not
  by its doors, so each player meets their own. While a white flag is up over a capital, or once its empire has lost it, nothing is shut.
- **The leader's look** (`Dress.Job.REGENT`, `RivalLife.regent`): 1.4 times as big as their people, in a cloak, with one of eight
  headdresses after the kind's own headquarters (`KinWear.REGENTS`, drawn by `tools/art/redesign/lord_wear.py`).
- **Being received**: the first of a town to speak to the leader is received for all of it (`Received` in
  `primordia_headquarters`, by town and empire). `Since` is the day the world got headquarters. A town that had met the empire
  before that day counts as received while its Standing is 0 or more. Then the leader deals as an envoy does (`Empires.open`).
- **Who is in a station** (`HqPeople`): each at their spot while a player is within 56 blocks, never saved. The keepers of the
  Exchange and the Yard deal as an envoy does. The Row has an envoy of each written empire the host isn't at war with, as far as its doors go.

## Commissions

`core/voyage/headquarters/CommissionRules`, `neoforge/voyage/Commissions`. They are the empires' chains of jobs
(`data/primordia/job_chains`, docs/empires-and-spice.md), given and paid by the leader in person.

- An empire with a headquarters at its home star, or with one to come, no longer starts a chain on its board. Its leader gives one
  from 20 Standing or with a pact, once the envoy's favours are done. One at a time for a town, and 3 days' rest after a failure.
- The steps are ordinary jobs on the empire's board. The first takes the place of a job nobody has begun; each next one comes at
  once when the last is handed in, if one of its kind can be asked.
- After the last step the leader owes the town (`Owed` in `primordia_headquarters`) and pays when spoken to. If the empire loses
  its home first, the town is paid where it is.
- Each one paid is counted (`Commissions`: how many, then the bars Trade, Force and Influence) and adds 25 to the bar that most of
  its steps fit. The bars win the empire's home (below).
- Those done come round again after the others. A chain that was under way in an older world goes on as it was.
- An empire with no headquarters to go to offers and pays its chains by its board, as before.

## What each place does

- **Exchange** (`ExchangeRules`, `neoforge/voyage/HqMarket`): buys all seven spices every day out of the ship's hold, at plain
  worth, and tires of one as a post does (kept in `Empires.Data.glut` under `exchange|<empire>`). The ship may stand anywhere at the
  headquarters. A city's market keeper has the city's own goods too, and the
  blocks it is built of (`CapitalBlocks.goods`), 16 for 100.
- **A Trader's Floor** (their own place): the whole hold at the best price any post of that empire pays today, never under the Exchange's,
  once in 3 days for a town (`Used` in `primordia_headquarters`), with the same tiring.
- **The place only its kind has** (`OwnRules`, `neoforge/voyage/OwnPlaces`), from 40 Standing. Once in 3 days for a town, or once for
  good at the Council and the Shrine. The day is kept in `Used`:
  | Kind | Place | Does |
  | --- | --- | --- |
  | Builder | Foundry | the licence of one of the Gloam's modules, for twice what a yard asks for its class |
  | Scholar | Archive | charts every star on the way the player's ship would take to the Kiln, but for the Kiln's own: 1,600 |
  | Envoy | Council | ends one of the town's wars for half of `Deals.peacePrice`; never the Gloam's |
  | Warlike | War Hall | one of their ships flies with a player for 3 days, as an ally's does (`Hired`): 1,600 |
  | Devout | Shrine | another empire forgets the worst thing it holds against the town: free |
  | Warden | Garden | 8 each of a small plant, a bush and a tree, the plants of a food row: 800 |
  | Minstrel | Stage | the player's engineer or gunner works at 3 pips from then on (`Trained`): 1,600 |
- **The people** (`core/.../HqFolk`, `neoforge/voyage/headquarters/HqTownsfolk`): everyone at a `PERSON` spot has a name of their own, clothes and
  a job. The job comes from which place the spot is in, so the models say nothing about it: the first two in the Exchange keep shops, the
  first at the Dock (at the Yard where the Dock has nobody) is a pilot, others there are dock hands, in the leader's hall they are courtiers, and
  the rest are the kind's own people with lines of their own. Each also tells something true: a price, a war, a friend, who sells what elsewhere.
  - A pilot sells the way to one of the three nearest stars the town's map lacks, 400 each. Never the Kiln's own.
  - A courtier says the town's Standing and which door opens next.
- **The shops** (`HqShops`): two for each kind, open to anybody the Exchange is. Their wares are ordinary items at set prices, as many as one can pay for.

  | Kind | One | The other |
  | --- | --- | --- |
  | Trader | every spice, one lot of each a day for each player, at 1.5 times its worth, into the hold | six wares of the other kinds' shops, others each day |
  | Builder | ship materials | tools |
  | Scholar | enchanted books | instruments |
  | Envoy | gifts | things for a room |
  | Warlike | weapons and armour | food and arrows |
  | Devout | candles and lamps | potions |
  | Warden | seeds | things for animals |
  | Minstrel | music | festival food and rockets |
- **Editing a ship at the Yard** (`YardTalk`): the Yard's keeper opens the Shipyard on the ship a guest came in, at its berth or on the
  landing field. The work is free and done at once (`DryDock.yard`), from what the pilot carries and what is in the hold; what comes off
  goes to the pilot. At a berth the ship has to keep a collar that opens and must not end up in the station's walls
  (`Docking.refit`), and it is drawn in again by where the collar is now. New ships and the hangar stay at the pilot's own pad.
- **Yard**: licences and ships of class C are sold only here, while the empire has a headquarters. Other yards of theirs say so.
- **Envoys' Row** (`neoforge/voyage/EnvoysRow`): a word with an envoy is the town's first meeting with their empire. After that they
  say how their empire stands with the town, take a small or a fair gift (the hail screen's own, `EmpireDeals.gift`), tell what it pays
  most for today and who it fights, and open the talk a hail does, without a ship by their star. They sell and buy nothing. The Row's keeper
  opens an ally's Embassy for 1,600, no badge asked. It has no building, like those of older worlds; the town's envoy stands in it.
- **The war table**: an ally may ask the leader who the empire is at war with and where its freighters are. War fleets come on it
  when they fly between stars.
- **The empire's own ships** lie at the `WAITING` spots, one for each captain, and the board in the leader's hall lists what is out
  (`neoforge/voyage/Harbour`, docs/empires-and-spice.md).
- **An ally's ship** at a berth, or on a city's ground, is filled and mended free, as at a post of theirs (`ShipTools.postAt`). Others pay a post's price.

## Winning an empire at home

`core/voyage/headquarters/HomeRules`, `neoforge/voyage/Homes`. The leader says how the two stand, and signs there.

| | Partnership (Trade) | Union (Influence) |
| --- | --- | --- |
| First | the town has bought one of their stars, if they hold another | they have given it one, if they hold more than two |
| Bar | commissions of trade 25, lots sold by hand at the Exchange as for a pact, ten a day | other commissions 25, a day as allies 4, a call for help answered 10 |
| At 100 | 20 Standing and 80,000, from the fund or a purse | an alliance |
| Brings | 16 spice of their home world each dawn someone is on; every post of theirs fills and mends free, and counts as a way station on the Crossing board | two of their ships fly with each pilot |
| Both | their home counts as one star (`SpaceGoals.stars`), and every place at the headquarters is open | the same |

- The empire lives on and keeps its home, so any number of towns can have either. A town has one or the other with an empire, for good.
- It rests while the two are at war, and while the empire has lost its home.
- `Bonds` and `Lots` in `primordia_headquarters` keep it, by town and empire.

## Taking an empire's home by force

`core/voyage/headquarters/HqFight` (pure), `neoforge/voyage/HqFights`, `HqGun`, and `EmpireCities.capital` for the bombs. The same three layers at a city and a station.

| Layer | A city | A station |
| --- | --- | --- |
| The air | the empire's interceptors, led at war by a flagship, all a strength step above its other ships (`Voids.strength`) | the same |
| The guard | a wall of 24 bombs and 4 for each strength step | a shield of 500, times the ships' strength there; Beams wear it fastest |
| Four great guns | 2 bombs each, within 14 blocks | 250 each, times the ships' strength; safe while the shield holds. They warn 8 seconds, then fire up to 120 blocks |
| On foot | the white flag, then 10 seconds in the Leader's Hall with no guard left in it or before its door | the same, by a berth |

- Guns are twice as strong while the empire holds three stars or more.
- An empire that gives up in a star war never gives up its headquarters: it keeps that star until it is taken here.
- An empire ended here, or whose home world is broken, is saved as ended (`Ended` in the realms' file) and never gets its star back by itself.
- What bars a town from an ordinary star bars it here, and so does another town's Partnership or Union, unless the two towns are at war.
- It is one town's fight at a time, the first to hurt the place. Left alone 60 seconds it mends, and so it does after 30 minutes, or 10 under the white flag, so nobody keeps other towns out for ever. Nothing of a fight is saved.
- A city gives up only after the towns at its star. At a station's star, taking every town below doesn't win the star: the station holds it.
- Under the white flag no door is shut to that town, guards throw spears and stay beaten, and everyone else hides.
- **Won:** `StarWars.won` gives the town the home star, the empire's other stars become nobody's (their people stay), and the empire ends. Others remember it as two stars taken.
- **Bombed on:** 12 bombs more under the flag destroy a city. The empire ends, nobody gets the star, and the others remember it as three.
- **Afterwards:** whose it is comes from who holds the home star (`Homes.conqueror`), so one taken before this counts too. The Dock, the Exchange and the Yard go on, the Yard at half price for the town (`WonYard`). The leader, guards and envoys are gone and their own place is dark.
- **Looks:** `Homes.look` gives `HqState.CONQUERED` or `PARTNERED` and the town's dye. What is laid is compared with the model's version and that look, so it is laid again when either changes. A fight changes no block: players' games turn the lights and guns.
- Not yet: posting soldiers there, and its guns firing for the town.

## The Trader's station, the Port

`core/voyage/headquarters/station`. A merchant's balance: `PortStation` builds the hub, beam, docks and halls on a `Canvas`,
`PortRooms` furnishes them and marks who stands where. The empire's colour is only on cloth (`station_band`, tinted by the
client); brass and pale hull are the same for every Trader. The blocks are `neoforge/voyage/headquarters/StationBlocks`, and
their pictures come from `tools/art/make_station.py`.

`neoforge/client/StationView` draws what isn't blocks, so none of it costs the server anything:

- **From far off**, the same plan in cells of two blocks (`FarStation`), for each column whose own blocks haven't come yet.
- **What moves** (`StationMoves`): the ring of weights, the needles, two dishes and four guns, turned by the clock.
- **Its light**: the Deep lights everything evenly, so within 220 blocks that is dimmed and the lamps show.
