# Colonies, climate and food webs

Voyage's planets, once somebody lives on them. Rules without Minecraft are in `core/voyage`; the world side is in
`neoforge/voyage`. Everything is decided on the server.

Every "dawn" here is the world's: a planet's own day ([planet-sky.md](planet-sky.md)) moves only its light and sky,
so a colony's gauges, spice, lots and raids keep the home world's day however long the planet's is, or whether its
sun moves at all.

| Part | Rules | World |
| --- | --- | --- |
| Air, heat, devices, slipping back | `Climate` | `Climates`, `Terraform` (the blocks) |
| Rows of plants and animals | `FoodWeb` | `Climates.census` |
| Levels T0 to T3 and what they give | `TerraRules` | `Climates.settle` |
| Ground and air at each level | `TerraLook` | `TerraChunks` |
| Colonies, plots, lots | `ColonyRules`, `Outpost` | `Outposts` |
| Mood | `ColonyMood` | `ColonyMoods` |
| Spice, vents, routes | `SpiceRules`, `Vents` | `Outposts.sell`, `Empires` |
| Raids and blights | `Threats` | `ColonyThreats` |
| Soldiers posted there | `PostRules` | `civ/war/ColonyPosts`, `PostHints` |
| The colony's page, and what to build | `ColonyAdvice` | `ColonyDesk`, `ColonyBuilds`, `client/ColonySceneScreen`, `client/ColonyBuildScreen` |
| Vehicles built there | `HaulRules` | `civ/vehicle/ColonyVehicles`, `PostHints` |
| Its planet, cargo, colours, sanctuary | | `client/ColonyScreen` |
| Its soldiers, its vehicles | | `client/ColonySoldiersScreen`, `client/ColonyVehiclesScreen` |
| What is said once, when it first matters | | `ColonyLessons` |
| Depots | `DepotRules` | `Depots` |

## Levels

| Level | Distance under | Rows | Colonies | Buildings each | Lots | Hazards |
| --- | --- | --- | --- | --- | --- | --- |
| T0 Barren | | 0 | 1 | 4 | | full speed |
| T1 Sheltered | 30 | 1 | 1 | 6 | | half |
| T2 Settled | 20 | 2 | 2 | 12 | +1 | a quarter |
| T3 Living | 10 | 3 | 3 | 20 | +2 | none |

- As in Spore, water sets no level. A planet has a water of its own, and what shows is kept in a range worked out from air
  and heat (`Climate.range`): cold keeps ice, thick cool air is wet, a planet near perfect has some water, and a hot
  planet with no air has none. Cool a boiled planet and its own water comes back. Spore's code has the sum but not its
  numbers, so those are ours. Water Pumps, Drains and the two water tools move it only inside that range, and what they
  change is the sea, the rain and the look of the grass.
- As in Spore, air and heat count as one distance: the straight line from (air 50, heat 50) to the two gauges, so the
  levels are circles. A save from before this keeps the level it had: its gauges are moved in just far enough.
- As Spore caps a colony's buildings by its planet's level, a colony may have 6, 12 or 20 buildings: Spore's own
  three caps. A Barren planet's 4 are ours, so a new colony has something to do. Buildings raised before a planet fell stay; only
  new plans wait.
- **Room for 20.** A colony has 30 plots: a village's ten round the square, and a ring of 20 more across the inner street
  (`ColonyRules.RINGS`, the town's own grid, a step short of a town's 58). Every colony founded before has the new plots at once: its old ones
  haven't moved, and the save is the same, since it already kept a plot by its quarter and cell. Buildings stay one plot
  each. Plots across the street from each other count as beside each other, as in a town.
- **What it earns.** The usual layout by a vent makes 3, 8, 20 and 34 spice a dawn at the four levels and the best 6, 12, 24 and 40,
  70 at most with every extra (see "Colonies" below). Goods grow less than Houses do, since the route home still
  carries 2 lots a day, 2 more for each Market up to 3, and a parked ship's.
- **Colonist training.** Anyone of the town buys it with their own DNA at an Outpost block (`TribeUpgrades.COLONIST_TRAINING_DNA`,
  saved in `primordia_tribe_upgrades`): 600, then 1,200, for the colonists of every colony of the town. 15% and 30% more health and attack, over a
  body's own, with the crest and war paint that kin wear. From tier 1 they fight a blight's sick creatures as a Nest's Guards do; at tier 2 they
  count as one more turret when a raid or a blight isn't answered. The price is under what the four planets of the first two stars pay (about 2,700 DNA; `VoyageTests.spacePays`).
- **A Depot** (40 materials and 1,500 money, a building's place, on a Sheltered world or better, one a colony) fills the tank and mends the whole hull of a ship that
  holds still over its planet in the Deep for 3 seconds, once a dawn for each ship. It serves the town's ships and its allies', and none while an enemy
  is within 160 blocks. It burns 2 spice from the store each dawn that somebody of the town is on, before the route sells; with less it is closed until it
  can pay. It can be switched off, and a lost raid can shut it until the next dawn (`Depots.shut`). Landing at any colony still refuels for nothing.
  Saved in `primordia_depots`. `Depots.atStar` tells the galaxy map where one is open.
  An allied empire that has the town's Embassy serves ships the same way over any planet of the stars it holds (`Depots.embassy`), on the same
  once a dawn. It ends with the alliance or the Embassy.
- **Goods from home.** One colony at a time can be chosen, at its Send goods page, for the barrels within 8 blocks of the town's Launch Pad to send to: 2 loads of 16 items a
  dawn, 1 more for each city the town holds, 8 at most (`CargoLink.homeLoads`). It is the cargo link run the other way, kept under the town's own key `@home`, so the save is the same.
  While it is on, what the routes bring home goes in the chests there and not in the barrels.
- **A governor.** One of the team's heroes can govern a colony for more spice and a better mood (`docs/heroes.md`, "Governors").
- **Kin.** The first 10 Houses bring 2 colonists each, so a big colony has as many as before: 22, and its friends' camps'.

- At the home star (Hush, Selke and The End) "Colonies" is for each town: see "Room for newcomers".
- One climate and one level for a planet, shared by every team, saved in `primordia_voyage` under `Climates`.
- Story planets start at fixed gauges (`Climate.STORY`); a made planet's follow from its hazards, and
  its water from how much of it is sea too (`PlanetRecipe.seaShare`).
- The Air Pump, Air Vent, Heater, Cooler, Water Pump and Drain each move a gauge 2 a dawn, loaded or not. The first 5 that have
  something to do count. A device rests at 50.
- Ground a ship shaped (`docs/planet-tools.md`) is left as it is when a planet's level turns the rest, like ground somebody dug.
- A team alone on a Living planet can colour its sky and water at the Outpost block (`docs/planet-tools.md`, "Colouring").
- A ship's climate tools push a gauge 4 at once, a team once a day for each gauge: `docs/planet-tools.md`. The devices
  are what work while you are away.
- A planet rises to the lower of what its climate and its rows allow. When the climate has stood higher than its rows
  for 3 dawns, the gauges slip back 2 a dawn until the rows hold them. This never happens while every team with a
  colony there is offline. Nothing built is lost; colonies over the limit sleep, the newest first. Once it has
  slipped to what its rows hold, the devices rest until another row is filled. The colony's soil stays.
- A planet never slips below the climate it began with. One that began mild enough for T1 keeps T1 once it is reached.
- The climate is shared, so it can slip for a team that is offline while another team there is on. The offline
  team's colonies only sleep.
- A save from before water gets the planet's own (`Climate.watered`). The save holds a planet's own water, not what shows, so
  saves from when water was a third gauge of the level read as they are; a planet water was holding down rises.
- Land greened by Emitters before this is "rooted": the planet keeps that level with no rows. Emitters still work.

- **The sky shows it.** Once a planet's air, heat or water has moved, its weather follows Spore's grid: cold
  gives snow, hot and dry dust or ash, mild and wet rain, thick air thunder, and a Living planet is never ash or dust
  ([A planet's sky, day and weather](planet-sky.md), "Weather"). Weather never lays snow or lets lightning burn within a
  colony's reach.

## Rows

8 each of a small plant, a bush and a tree, and herds of 4 of two grazers and a hunter, growing or living within 48
blocks of a colony. No kind counts twice on a planet. The land is counted every half minute while someone is near and
when the Outpost block is used, and remembered after. Grass doesn't count. Residents with the Gatherer or Hunter role (a
tribe's, or fed ones of a Nest there) can stand in for one grazer or one hunter, one place in a row at most.

A planet with two full rows falls sick half as often, and one with all three never, whatever its level (`Sickness.keepsWell`). A sickness already there goes on.

## Ground

`TerraChunks` turns a chunk when it loads or when its planet's level changes, at most 3 ms a tick. What each column
becomes follows from the planet's seed, so a chunk thrown away by a prune turns the same again. A turned chunk
remembers the ground it had (chunk attachment `turned_ground`) and turns back if the planet does. It leaves alone
claimed land, buildings, and any column somebody placed or broke a block in. It writes only inside its own chunk, and
does not make a chunk look used to a prune. Wild creatures still go by the planet's first biomes
(`TerraChunks.nativeBiome`), and the game's own natural spawns are kept off raised planets.

## Colonies

- **Choosing the spot** (`KitSpot`, `client/KitSpotClient`). With a kit in the hand on a planet, the Outpost block and a ring stand in light where the
  colony would go: the block looked at within 8, else the ground 6 ahead. Green can stand, red can't, and the line says why. A pillar in the spice's colour stands
  over the nearest vent, and the tag says "On a vent" or "Gathers only". The server decides and sends its word four times a second. Use founds it there.
- **The colony's page** (`client/ColonySceneScreen`), at the Outpost block, is the colony itself with a few words over it. Four boxes are the round it goes in:
  spice, world, build, quiet. It opens on the one that needs the player most (`ColonyAdvice.most`), and one gold button does what that is about.
  With 2 defence an ordinary raid settles itself, so Quiet counts to that.
- **What to build** (`client/ColonyBuildScreen`, `ColonyBuilds`): the chosen building stands see-through on the free plot where it does the most
  (`ColonyAdvice.spots`: a Works by a vent and Houses, a Hall by Houses and away from Works), with only the numbers that change. Building it there
  costs and follows the same rules as the Town Blueprint, which still puts one on any plot.
- Founding goes through one method, `Outposts.found`. The Outpost Kit calls it, used on the ground or on a Nest.
- **Spice a dawn** (`ColonyIncome`). The colonists gather 2, 3, 4 or 6 by the planet's level. A Works (Workshop) within 48 blocks of a
  vent makes 1, 1 more a level and 1 more for each House beside it; with the Outpost block itself that near, every Works there does. A
  Works needs 5 colonists, as in a town: with fewer, all make less by the share there is. The mood's speed counts on it all. A
  governor (50% at most) and Spice Savant (50%) add up, to 75% more.
- **One star, one full colony.** Of a town's colonies at a star the one that makes the most pays in full, the others half, rounded up. Of equals
  the oldest does. It is worked out each dawn.
- **Colonies from before.** The first time a world opens with these rules, what each colony made by the old ones is saved with its mood. If
  the new rules give less, whoever of its town is on at a dawn is told, and that dawn takes nothing. Each later dawn with someone on takes at most a tenth of
  the old amount. Each Works it had then can become a House for nothing: click it on the colony's page, then the gold button (`Outposts.swap`). The Works comes down, and the colonists
  raise the House on its plot. Asleep, a colony's fall waits; under water it halves with the rest.
- **Mood** (`ColonyMood`; until January 2027 a colony had "cheer"). A town's mood (`docs/town-mood.md`), in its words, 0 to 100 with 50
  in the middle, from fewer causes. It starts at 50, or higher if its causes say so, and moves a fifth of the way to where it is heading, a
  point at least, at each dawn someone of the town is on for.

  | Cause | Gives |
  | --- | --- |
  | Building links | 3 for each House beside a Hall (Temple), -3 for each Works beside one, -3 for each Works, 20 at most either way |
  | Entertainment | One Hall needed for every 10 colonists: +5 each, or -5 for each missing. A governor's loyalty (1 to 5), and 3 with Pleasing Performance, 20 at most either way |
  | The land | 5 for each level of the planet |

  A colony makes goods and spice at the speed a town in that mood works: x1.1 from 80, x1 from 50, x0.95 from 35, x0.85 from 20, and half
  below that. There are no protests. The town is told when one falls below 50. The server setting `townMoods` turns it off, and every
  colony stays in the middle. Saved in `primordia_colony_moods` by where the colony stands; one with nothing saved starts afresh.
- A new colony has 4 spice in its store (`SpiceRules.FIRST`), a lot to sell the day after.
- A planet has 6 to 10 vents at spots fixed by its seed, the first two a short walk from the landing zone.
- **Built by hand** (after No Man's Sky's bases). A House, Market, Granary, Workshop, Temple or Watchtower a player builds
  on a free plot counts as the colony's once it passes the town's own check: the kind's work block, a door and a roof
  (`docs/in-world-actions.md`, "Hand-built buildings count"). Set the work block down last, or use the Town Blueprint
  set to that kind on it. It takes one of the planet's 4 to 20 places and pays the kind's money, not its materials, and
  what it does and who it is glad to stand beside are the same. Leader or steward. Buildings on a planet are never mended, by hand or not.
- **Your own designs.** A colony raises the town's own single-plot plans (`docs/jobs-and-building.md`, "Your own designs"),
  and *Copy this plot* works on a colony's plot. A plan for a whole ward is not used here: a colony's buildings fill one plot each.
- A route can sell whole lots to one Trade Post each dawn at 70% of the day's price, paid into the town
  fund (`docs/empires-and-spice.md`, "Credits"). It posts `SpiceRouteEvent`.
  With a pact with the empire that buys, the load flies on that empire's freighter and is paid when it lands (`docs/empires-and-spice.md`,
  "What empires do, done by ships").
  With a **Market** it may name two posts (`Outpost.buyers`) and sells the dawn's lots at the one that pays more that day, or the
  only one that buys the spice or still trades with the town. One Market is enough. The event names the post that bought, so a
  pact's bar fills for that empire alone. The second post is saved as `SellsToo`, only where there is one.
- **Local minerals.** A colony on a galaxy planet sends raw iron, and one piece a dawn of its planet's own mineral
  ([minerals](minerals.md)) in place of one of them (`ColonyRules.MINERAL`), whatever its size. Digging a seam is still far
  quicker. The story planets' colonies send their own goods and no mineral.
- **Cargo links** (after Starfield's outposts; `CargoLink`, `CargoLinks`). Send goods on the colony's page points a
  colony at another of the town's colonies, or home. **Barrels** within 8 blocks of its Outpost block send what is in them and
  **chests** there take what comes; at home it comes to the Launch Pad's chests like any goods. It rides on the route there already
  is: 16 items of cargo fill one of its lots, so Markets and a parked ship carry both. Cargo goes first and the colony's own goods wait.
  - Barrels are packed while the colony is loaded, up to 16 items for each lot its store holds (128, or 512 with a Granary), so
    the link runs at dawn with nobody there. What comes to an unloaded colony waits, up to 256 items, then its links rest.
  - Items are kept by kind alone, so anything worn, named, enchanted or filled stays in the barrel. Spice stays too: it has its own
    store and route, and is sold out of a ship.
  - Any member may point it. Unlinked, what was packed goes back to the chests there. If a colony goes, what its link held goes to the pad.
  - Saved in `primordia_voyage` under `CargoLinks`, by town and colony; older saves have none.
- **A star just won by war** makes half for 3 days, or all of it as soon as 4 soldiers are posted at the town's colonies there
  (`StarWar.unrest`, `StarWars.unrest`). It halves the spice of its colonies and what its spared cities pay the town fund.
  - **The loser comes back once** (`StarWars.comesBack`): at the first of the next 3 dawns that the town isn't being left alone after other trouble,
    it raids one of the town's colonies at that star, as any raid of an empire's at war. Not after peace, not if it has no star left, and not if it is
    a Trader or a Diplomat. A raid it makes there on its own turn counts as the one.
- **Soldiers.** The Soldiers page of the Outpost block's screen (`ColonySoldiersScreen`) sends soldiers of the town's garrison to the colony, 12 at most with those on
  their way (`PostRules`, `ColonyPosts`). Whoever may plant the War Banner gives the order, and not while there is trouble at the colony, an
  alarm at home or a garrison too hungry to march. They leave the garrison at once, are there at the next dawn, and come home the same way.
  - They are the same stacks as at home: they are in one place at a time, still count as the town's own (`Garrisons.ownTroops`), and learn,
    heal and fall by the garrison's rules. If the colony goes, all of them are in the garrison again; if the town goes, they go too.
  - They eat 3 food each a dawn, from the colony and never from the town: its food store (64, or 256 with a Granary), 6 for each filled row,
    then spice from its store, 1 for 6 food, before the route sells any. Food used on the Outpost block goes into the store, and so does what
    "Hand in food" takes from the bag: the first plain food, never a rare one or one with an effect. With too little of
    both the spice stays and they go hungry as a garrison does: slower, and from the third dawn some ill. None leave.
  - In a raid nobody answers, each 4 strength (a tier II soldier is 1) counts as one more Turret, and who falls follows from their strength.
    With somebody there they stand by the Outpost block, never saved: they shoot at the nearest ship within 32 blocks for a share of a
    Turret's shot, Fighters shoot back, and they go for a blight's creatures. Who fell is hurt or dead once it is over.
  - While the whole town is offline they neither eat, go hungry nor are hurt. Those on their way still arrive.
  - The first dawn there is something to guard (a raid came once, or the planet is Sheltered) and somebody to send, whoever may send them
    gets a toast, a new Journal page and a tracker line (`PostHints`).
  - Saved in `primordia_colony_posts`, by town and colony.
- **Vehicles.** The Vehicles page (`ColonyVehiclesScreen`) builds a saved design, the player's own or the town's, at a colony with a finished Works (`HaulRules`,
  `ColonyVehicles`). Whoever may build for the town orders one at a time, ready at the next online dawn; it is stood before the Works once the colony is loaded.
  - It costs its items and its money as at home. The items come from the player's pockets and the containers within 8 blocks of the Outpost block. Land vehicles only.
  - It is the town's like any other and counts toward the same limits (`Vehicles.limits`), but is never towed to another world.
  - One with a hold hauls: each 9 slots bring 1 a dawn, 1 at least and 3 at most. **Spice** comes from a vent no Works reaches, one vent to a hauler,
    into the colony's store; **minerals** are the planet's own, into the chests there. Four at most are busy.
    All the spice hauled in a dawn is at most half of what the colony makes itself (`Outposts.spiceInPeace`, rounded down), and never over 8. At a star newly won by war what comes in is halved too. The numbers are ours and not play-tested.
  - The haul is worked out at dawn, loaded or not. A knocked-out one, or one whose town is offline, brings nothing.
  - **Seen at work** (`ColonyVehicles.rounds`, `Errand.COLONY`). While a player is within 96 blocks, a colonist climbs in (`Drivers.send`) and each busy hauler drives to
    its vent, or 44 blocks out for minerals, waits 10 seconds and comes back. It turns round where the way stays shut for a minute or the land isn't loaded. One colonist
    always stays on foot. With nobody near it stands parked by the Works. None of it changes what the dawn brings.
  - **War vehicles** (a design with a weapon). Each that isn't knocked out counts as one Turret, two at most, seen or not (`ColonyVehicles.turrets`). When an attack comes with
    somebody there, a colonist drives each at the nearest foe within 64 blocks of the Outpost block, taking a hauler's driver if nobody is free. One with a bolt thrower or
    catapult hits as hard as a Turret, every other second, within 40 blocks. Nothing here goes by the numbers of a siege, and it is not play-tested.
  - Saved in `primordia_colony_vehicles`, by town and colony.
- **Their two pages** (`ColonyPlaceScreen`) are line-ups before the Outpost block, like the Barracks' own. The posted soldiers stand by kind, with their food in barrels and
  a box each with - and +; held down, all of a kind go. The designs stand three at a time, with what building one changes under them, and "Here" shows those already there.
  Both say **Defence**: what `ColonyThreats.turrets` counts for a raid nobody answers. With 2 (`Threats.HOLDS`) nothing is lost. A click picks, a second one does the gold button.
- **Defence** is what `ColonyThreats.turrets` counts: Watchtowers, a fed Nest Guard, trained colonists, each 4 strength of soldiers, war vehicles (2 at most) and a governing hero (1).
  A colony with 2 settles an ordinary raid by itself: no call and no loss, one line in the chat. Somebody within reach of it still gets the fight, and an empire at war always calls.
- **Gloam raids** (`GloamRules`, `GloamRaids`). From the goal of four stars on, while the town is at war with the Gloam and hasn't lit the Kiln, they raid its colonies near their
  space: 1 dawn in 4 where that is one hop (`EmpireLand.REACH`), 1 in 8 at two. Each is called a dawn ahead, takes the place of an ordinary raid, waits out a calm day and never comes while the town is offline.
  - An ordinary raid's ships and one interceptor, all the Gloam's. Defence 3 holds them, with at least 1 from soldiers or a governing hero; any less only halves the loss, a quarter of the store at most.
  - Beating one in person, or the patrol at a star by their border, is a win, one a day. After 3 a ship less rises at each stop in their space (`GloamRaids.rising`), and the Crossing board counts it.
  - One that gets away with spice also shuts the colony's Depot until the next dawn (`Depots.shut`). The raid's dark ring and red beam come with the space moments. The numbers are the plan's and not play-tested.
  - Saved in `primordia_gloam_raids`, by town. `/primordia space climate threat gloam` sends one at once.
- Any member of the town may collect the spice or set the route, whether or not they have finished Civilization. Only
  founding needs that, and only the leader or a steward places buildings.
- Raids and blights are rolled once a dawn for the whole town: a chance of 1 in 8 for each of its colonies, counting 3 at most, then a calm
  day (`Threats.today`). So a town with one colony has trouble about every 9 dawns, and one with three or thirty about every
  4 (73 minutes). A sickness brings the calm day too, and an empire at war waits 3 days after any trouble. None comes in a colony's first 3 days, nor while
  its whole team is offline. Every member online is told, wherever they are, and so are the players of allied towns
  (`ColonyThreats.ally`); the star map marks the star. They have 5 minutes to get there if one of the team is flying in that
  star system, else 10. Any of them who gets there starts the fight. If nobody online can fly, turrets settle it at once. Only blights come to a Living planet. Full
  food rows keep a blight off by the rule of a planet's sickness (`Threats.comes`): half as many with two rows, none with three. If the whole team leaves while one is under way it
  is called off, on purpose: a crash or a bedtime must never cost spice.
  Otherwise turrets settle it: one spice at least is lost, a thirty-second of the store at rank 1 and up to a quarter at rank 10 by Spore's six-step curve, half that with one Turret, none with
  two. The server option `colonyFullStakes` puts the whole store at risk and lets threats come while a team is away.
- A raid is Corsair ships with jobs, Spore's raid (brief W1, `core/voyage/fight/RaidRules`, kinds in
  `data/primordia/ships/npc/<kind>.json`): **fighters** go for the team's ships and players, then the watchtowers;
  **bombers** drop a charge every 6 seconds on the nearest building, and three charges knock a watchtower out until the
  raid ends (no block is ever broken); the **raider** hovers over the Outpost block for 20 seconds, takes the share the
  standing turrets allow (the same cap as above), and runs. Bring it down before it gets 96 blocks away (or 25 seconds)
  and it drops the spice in a case only the robbed town can take from for 5 minutes, then anyone; it lies 10 minutes.
  Bring every raider down before it takes anything and the rest break off. As in Spore the size is drawn
  between a low and a high number for the player's level, which is the highest rank among the town's members there
  (`RankScale`): one or two fighters and a raider at rank 1, three or four fighters, a raider and two or three bombers
  at rank 10. Blights are still the planet's own creatures gone mad.
- No colony is founded within 64 blocks of a camp's or a city's held ground (`docs/planet-peoples.md`).
  So no Outpost is placed to take a city's spice vent. Each camp or city Friendly with the colony's town is one more free
  House's worth of hands to it (`PlanetPeoples.friends`), and a city's wall engines guard the town's ships near it from Corsairs.
- A planet with a colony can fall sick like any planet with life (`docs/empires-and-spice.md`, "Sick planets"), on top
  of its colonies' blights. If the sickness fails, the colony's planet drops a level.

## Water

The rules are in `WaterRules` (pure). None of them moves a block that is there.

- **Rain**: on a generated planet water joins the weather grid ([A planet's sky, day and weather](planet-sky.md), "Weather"): above
  70 the planet counts as having a sea and storms half the time and up to three fifths; under 25 it never rains or thunders.
  The story planets have no storm cells, so there `PlanetRain` decides: above 70 it rains that often in spells of 4,000 ticks,
  under 25 or with air under 20 never, and between them they have the world's own weather. With `doWeatherCycle` off nothing
  differs. On a story planet over 70 the client draws rain even in land made without any.
- **Dry grass**: under 40, grass and leaves turn towards straw on every client there (`PlanetSkies`).
- **From afar**: on the galaxy map and in the Deep a planet turns bluer and cloudier, or dustier, by how far its water has moved.
- **Floods**: above 85, a colony whose Outpost block is within 3 blocks of the sea's height makes a quarter less goods and spice, and
  water splashes in its streets (particles only). Its team is told when it floods and when it dries. A Rain bringer that takes
  a planet past 85 under a star an empire holds is felt by that empire as `city_flooded`.
- **The sea in new land** (`Seas`): **the coast you have seen stays, and the coast you have not seen yet follows the gauge.** A chunk gets
  its sea as its ground is laid, one block higher or lower for each 8 points water has moved from where the planet began, 6 at
  most. It keeps that for good, saved in `primordia_seas` (v1), even if a prune throws the chunk itself away.
  - It never moves more than a block a chunk away from land that is there, and the 8 columns beside a lower chunk keep that
    chunk's sea. Water runs 7 blocks, so new sea can't reach old land.
  - Chunks within reach of a landing zone, Waymark, find, camp or city always have the planet's own sea: those were placed to be dry.
  - Only planets whose sea is water have this. Lava and ice stay as they are.
  - Anything that needs the sea's height at a spot on a planet asks `Seas.level`, not the generator.

## Sanctuary

Spore's zoo planets, as something a town makes ([young-worlds.md](young-worlds.md)): the last tab of the Outpost
block's screen on a Living planet.

## Uber Turret

Spore's: bought, placed on your own planet, and nothing that raids it gets past (`neoforge/voyage/UberTurrets`). It is sold
on the Planet tab of the Outpost block's screen for 6,000 credits, stands within 48 blocks of the Outpost, one a colony, and
fires every 2 seconds, for 40, at the nearest raider, Corsair or enemy empire's ship within 96 blocks. A raid nobody answers takes
nothing from a colony that has one. The range, damage and rate are ours; the price is Spore's 750,000 at the rate of
`EmpireRules.SPOREBUCKS`, 125 of its coins a credit.

For many players: it fires at players' ships only while their town is at war with its own and the server allows PvP, and
only then may they break it, five times slower. It never fires at players while nobody of its town is on. It holds a beam on
a player's ship for 2 seconds first, with a rising tone, and loses the shot if the ship leaves its range or sight; one shot
takes at most 35% of the ship's full hull, shield first. What it brings down pays nobody and moves no standing. Raiders and explosions never do. Its place is saved in
`primordia_voyage` under `UberTurrets`, by town and colony.
## Room for newcomers

`core/voyage/HomeStar`. A first drive reaches the home star only, so towns that came first can't use it up.

- On its three planets each town has the whole number of colonies for itself, 1 to 3 by level, and the number asleep is
  counted by town too. Every other star is first come, first served. The planets are `Planets` of the star "home".
- Colonies of different towns stand 96 blocks apart there, so no plant or herd is within reach of both. One town's own
  keep the usual distance. If the charted land has no such spot left, the Outpost Kit says so and names the other two.
- A planet two or more towns have colonies on never slips back, whatever rows empty (`HomeStar.shared`): anybody may hunt
  a wild herd or cut a plant. A failed cure takes no level from it either. It still rises. The Outpost block says so. With one town left it slips like any other.
- One town can't take the planet's level from another. While another town has a colony there, its climate devices can't
  be broken (`Climates.keepsDevice`; in a war they can while one of them is online, as with a ship's climate tools), and a
  Lift Beam finds nothing to take in a herd or plants the present level needs (`Climates.holdsLevel`). A town alone on a
  planet does as it likes.
- Nothing is saved for colony room. A colony that slept because an older town filled the planet is awake at its next look.
- The way out is the home town's jobs: `docs/empires-and-spice.md`, "Jobs".

## Debug commands (operators)

| Command | Does |
| --- | --- |
| `/primordia space climate show` | This planet's gauges, rows and level |
| `/primordia space climate set <air> <heat> [water]` | Set the gauges |
| `/primordia space climate rows <0-3>` | Count this many rows as filled |
| `/primordia space climate dawn [n]` | Run n dawns here now |
| `/primordia space climate threat <raid\|blight>` | Send trouble to your nearest colony here |

## Nests on a planet

`core/nest/NestOnPlanet` and `PlanetNests`. A Nest can be placed on a planet like anywhere else.

- On a Barren planet only its own species work; the others rest (their pins are kept) until it is Sheltered. The End is
  left out, as Nests stood there before planets had levels.
- Its Builders put a little of the planet's spice in the Nest's store each dawn, one a work pip and at most what a
  colony's kin find by hand, until their owner's town has a colony there.
- Its Scout also tells of the planet's Waymark, however far off, until its owner has the mark.
- The Outpost Kit used on a Nest founds the colony with its block on top, under the usual rules. Loaded Builders of the
  Nest are the first colonists; kin fill what is left. They stay residents and stay their owner's. One that leaves the
  Nest or its role is replaced by kin.
- A fed Guard at a Nest of the town's within 48 blocks counts as one Turret, and joins the fight when you are there.
