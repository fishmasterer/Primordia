# The Nest

How the Nest works as a home that creatures live and work in. Design: "The Nest: a home that lives" (22 Dec 2026,
https://claude.ai/artifact/BYR5hSsrvKFkVpKR7vAvM6). Built in steps; this file grows with each.

## Work pips

- `core/nest/NestRoles`: the seven Nest roles in the order the Nest's levels open them (Guard and Hauler 1, Gatherer
  and Hunter 2, Builder 3, Scout 4, Healer 5), and `rate(body, parts, weights)`, which gives any body a skill and one
  to three pips in each. The skill is the tribe's own sum (`RoleSkills`, weights in `data/primordia/jobs`), so a
  creature reads the same wild, in the pack, at a Nest and in a tribe.
- No pips means the body can't do it: a Hunter needs a mouth that eats meat, a Builder needs arms.
- Each role has its own marks for two and three pips, set over the generated wild species so about one in eight has
  three. After changing a job's weights, run `./gradlew nestRoleTests -Pspread` and move the marks to match.
- `Jobs.rate(body)` works on both sides. Draw pips only through `client/ui/WorkPips`: the Look card, the journal's
  species page (met and seen) and the editor's summary use it.
- `NestRoles.bestAt` sorts creatures by a role, for the storage page's "Best at" row; its first mark sorts by Might.

## The Nest screen

Its pages are the real Nest with small words over the picture, and no panel. Sky picked this from drawings (27 Dec 2026). The game goes
on meanwhile, the player stays where they are, and being hit closes the page.

| Page | What it looks at | What is there to do |
| --- | --- | --- |
| Nest | The Nest with up to six who live there round it, you before it, and what the last dawn brought on the ground | Evolve, sleep, New Generation (two presses, or a page that asks on a phone), Make Home, grow it; a click on somebody opens them on Creatures |
| Work | The Nest's ground from above, each resident with what it does | Pick one of the seven roles, click somebody to give it to them or to let them choose again, bring somebody from the pack or storage, let them all choose |
| Creatures | The picked creature on a stage | Move it, let it go |
| Stores | The Nest close by with what it keeps lying before it, and both sets of slots at the foot | Take and put; at a camp these are the Totem's three rows |
| Nests | The picked Nest: the real place where you are, else a scene of its land with those who live there | Travel, Make Home, open or close it to the team |

- The words for the pages stay in one place at the top (`NestFrame.words`). At a camp (a founded Totem stands on the Nest) the Totem and its
  Nest share one row of nine: Tribe, Members, Jobs, Huts, Rivals, Nest, Creatures, Stores and Nests. Opened from a Town Hall there is only
  the way back to the town's sheet (`TownTabs`). Each page is its own screen, and the server sends each one's payload.
- `NestScreen` (`OpenNestPayload`), `NestWorkScreen` (`OpenWorkPayload`, built by `nest/NestWorkTab`, answers sent as `NestWorkPayload`) and
  `NestsScreen` (`OpenNestsPayload`) are `NestSceneScreen`s, which share the camera, the names over things and the shelf with the Totem's
  screens (`PlaceScreen`, `CampView`, docs/tribe-screens.md). `CreaturesScreen` (`OpenCreaturesPayload`) has a stage of its own.
- Stores is a container: `NestStoresMenu` and `NestStoresScreen`, or `TotemStoresScreen` at a camp, both `StoresScreen`s. It places the
  menu's slots by the size of the window: side by side, or one over the other in a narrow one. `NestBlock.action` closes the container when
  another page opens, and the view goes on from where it was (`CampView.end`).
- `core/nest/NestShots` says where the view stands and where everybody and everything is in it. `client/NestView` tries it from eight
  sides and several heights and takes the one that shows the most, so it also works in a Den or among trees.
- While a page with this view is open the player's own body doesn't show, and nobody who stands large between the viewer and what is looked
  at does (`CampShots.inTheWay`), so a big creature by its Nest can't block it.
- A far Nest's scene is the editor's stage (`EditorStage.guests`): on the sea floor or in a cave where the Nest lies that deep.
- The role medals and the small picture of each kind of country come from `tools/art/make_ui_nest.py`. The rest of what it makes was for the
  panel these pages had before, and only `Theme.NEST` still uses some of it.
- `nest/Resident` is what a Nest remembers of each creature living there: id, name and body. `NestKeeping.check`
  refreshes it while the creature is loaded, the Nest block saves it, and `NestLedger` keeps a copy, so the Nests tab
  can show a far Nest without loading it.
- `nest/NestList` builds the Nests tab and answers its Make Home (`ChooseHomePayload`), which works at any distance.

## Roles

- `core/nest/NestWork` decides who does what from the Nest's saved list, loaded or not: a pin holds while its role is
  open and the body can do it; with Auto the others take food first, then whatever the Nest lacks, best body first. A
  creature pinned to a role that isn't open yet helps with an open one until it is.
- The Nest is the authority while a creature lives there (`Resident.role`, `pinned`, `working`). `NestJobs.sync` puts
  its word on the loaded creature (`WorkState.role` and `pin`, saved in `CreatureRecord.NestLife`), and the pin goes
  with the creature to the pack, storage or another Nest. A job from before roles becomes a pin.
- `NestGoals` holds the work when you are near: Gatherers pick and replant (and forage when nothing is ripe), Hunters
  hunt to 16 blocks past the ground and never below the tribe's breeding floor, Haulers take what has lain about for
  ten seconds, Guards patrol by day and keep the tribe's two watches from dusk, and Builders build plans in the
  Nest's ground from the chests near the Nest and fetch wood and stone. Food goes into the Nest, the rest into its item
  store, and chests or barrels within 12 blocks take what a Hauler brings and the store's overflow. With no room
  anywhere goods stay where they are and the Hauler says `no_chest` or `store_full`.
- Only Guards fight for the whole ground. The others defend themselves (`NestWork.SELF_DEFENCE`).
- The day is the tribe's (`DayRoutine`): dawn meal, midday break, dusk at a campfire in the ground or the Nest, night
  on Straw Beds, which mend. Each working resident eats `NestWork.MEAL` at dawn. One that misses out rests until food
  comes; nobody starves or leaves.
- The Bone Whistle's wheel is the same in the pack and at a Nest. In the pack a Hauler, Guard or Builder works round
  its post as before; Gatherer and Hunter wait until the creature lives at a Nest.
- A camp's residents are its tribe's members: none of this runs for them. They keep their roles as tribe jobs
  (`docs/jobs.md`, last section), and only the Scout's lead and the Healer's eggs are still the Nest's.

## Dawn pay, the land and the store

- `nest/NestYard` is what an owned Nest keeps loaded or not: the item store (9, 18 or 27 slots, `NestLevels.storeSlots`),
  the last look at its land, its meals and what came in. `NestLedger` holds and saves it, so nothing here loads a chunk.
  Breaking the Nest spills the store. A camp's store empties into the Totem's.
- `NestDawnPay.pass` pays every owned Nest once each dawn, up to three dawns after a jump in time: first what the fed
  workers brought in (`core/nest/NestDawn`), then the new day's meals. Working hours in which the Nest was loaded are
  taken off (`watched`), because the residents did that work themselves.
- A Nest is not a `SimGroup`. Those groups hatch and lose members on their own and keep four abstract amounts; a Nest's
  residents are the player's creatures, never leave, and bring real items. Founding still turns residents into members.
- `NestLand.look` counts what the ground holds every two minutes while loaded: plants by what they yield, animals above
  the breeding floor, trees and rock faces, and grass or water to forage. The dawn pay and "This land gives" read it.
- Food changed while a Nest was unloaded stands in the ledger (`NestLedger.owe`) until the block loads and takes it over.
- A fed Hauler at an outpost carries its store to the owner's camp in the same world, else the home Nest
  (`HAUL_PER_PIP`). At a camp it goes on to the nearest Town Chest once the tribe has a town, else the Totem; without one the
  goods wait, and the Nests tab says so.
- The owner gets one line at dawn naming what came in, and the Nest tab keeps it as "This morning".

## A home in any layer

- `core/nest/NestPlace` says what layer a Nest is in, `nest/NestPlaces` reads it from the blocks round it, and
  `NestBlockEntity.place()` keeps the answer for five seconds. It is never saved. Four deep in water it is a **Reef Nest**;
  with no daylight and four solid blocks over it and beside it, a **Den**; else a Nest on land. Dig or drain and it changes.
- No Reef Nest within 96 blocks of an ocean monument, and no Den in the deep dark.
- The block's `look` state (`land`, `reef`, `den`) only shows it. A Reef Nest holds water; one from an older world, which had
  a pocket of air, fills the first time it looks round.
- Levels cost what the layer has (`NestLevels.items(level, place)`). Any sea plant counts for kelp, any cave plant for moss.
- Only who breathes under water can live at a Reef Nest (`CreatureElements.canLiveAt`), and there it swims like one born to
  the sea. One with lungs only that lives there all the same (from before this, or its Nest was flooded) stays, has no role,
  and says that it can't breathe there (`NestPlaces.breathless`) until it has gills or another Nest.
- An owned swimmer goes as fast in the water as it walks (`SwimControl`); Minecraft's own swimming is under half that.
- At a Reef Nest Gatherers pick kelp, sea pickles and shell beds, or find seagrass, and Hunters catch fish. Whoever looks for something on the
  ground looks from the bed under it (`NestPlaces.footing`), as it may swim far above. Haulers look up to the top of the
  water, where loose things float; with nothing loose they comb the bed (`ReefChores`, `core/nest/ReefCombing`). A Builder
  with no plans digs sand, gravel, clay or stone from the bed (`Fetching.STOCK_BED`), which stays whole. A Healer with
  nobody to tend picks its packmates clean, which is only for show. At dusk they gather round a warm vent (water over magma) if there is one.
- In a Den they find mushrooms, moss and glow
  berries; there is little to hunt until caves have life of their own. In an unlit Den who can't see in the dark works at
  half speed (`NestPlaces.sight`), and brings half at dawn.
- Raids come by the way in: through open water to a Reef Nest, only by kinds that swim, with two Drowned at night; along the
  caves to a Den. With no way in, no raid.
- An owner without a dry spot by a Reef Nest comes back in the water beside it.
- A tribe can be founded at a Reef Nest by a body that breathes there ([low-tribes.md](low-tribes.md)).

## Needs, goals and looks

- `core/nest/NestNeeds`: Food (a day of meals for everyone with work), Beds (one of the tag `primordia:nest_beds` in the ground for each
  resident) and Safety (the Guards' work pips together match the raiders the Nest can draw). Raids come only to the home
  Nest of an online owner from evolution level 2; anywhere else Safety is met. Pips rather than heads, because three
  places can't hold three Guards and still have anyone working.
- All met at dawn, before the meal: the Nest is Thriving that day and work goes a quarter faster, both the real work
  (`NestCare.speed`) and the dawn pay. Falling short costs only that. Beds of an unloaded Nest are those last seen.
- `core/nest/NestGrowth` holds the goals before each level; the cost stays in `NestLevels`. A Nest keeps its level.
  Most goals are the owner's own deeds as a creature, read from the journal (`NestUpgrades.deeds`): friends, species
  met, alphas in the Chronicle, and the tallies `fossils`, `migrations` and `born_friends`. At most one goal a level is
  the home's, counted in `NestYard`. What was done early counts. A camp has no goals.
- Moving a Nest (`entity/MovedNest`): the Nest that drops carries the level it earned, its owner and whether it was their
  home. Only that owner can place it. It stands at `NestLevels.standing`, never past their evolution level and, as an
  outpost, a level below the home; what it earned is kept (`Earned`) and comes back free once it may, when its screen is
  opened. A moved home is home again if the Nest that took over is lower. Its stores spill, migration room and the
  counts in `NestYard` are lost, as before. A level 1 Nest drops a plain one.
- `NestCare` counts a raid that got nothing, and an egg that hatched in the
  ground. `NestYard.raid` becomes `raidMorning` at dawn, for the Nest tab.
- The Nest block has a `level` state, kept in step by its block entity, for its five looks in each layer
  (`tools/art/make_nest_looks.py`, which also draws them side by side). `client/NestRing` reads the ground's size from it
  and draws motes along the edge while you hold the Bone Whistle or have a Nest screen open.
- A Straw Bed is crafted from three wheat over three sticks, a Kelp Bed (which holds water) from three kelp over three
  seagrass, a Moss Bed from three moss blocks over three hanging roots.

## Fainting

A player's own creature that nobody gets up in time faints (`CreatureEntity.downedUnrescued`, `nest/Fainting`), also when
it falls out of the world. The whole saved creature is kept in `CreatureStorage`'s own `Recovering` list with the Nest it
recovers at: a resident's own, else the home Nest, else none (Storage). `core/nest/Recovery` has the numbers: a day and
20 food at a Nest, half the time with a fed Healer, two days for nothing in Storage. It works from the `NestLedger`, so
no chunk is loaded for it; the creature is put back once its Nest is loaded and its owner is in the world. A resident
keeps its place and its pin (`NestJobs.barred` keeps it from work). The hours slept through at that Nest count. A camp
pays from the tribe's food. `permanentDeath` in `primordia-nest-server.toml`, or a Hardcore world, brings back dying for
good, with the boss-fight mercy of `CreatureEntity.spared`. Tribe members, wild creatures and rivals never faint.

## Getting well by itself

`core/companion/Resting` has the numbers. A hurt creature in Storage goes from nothing to full health in a day of play (20 minutes), for
no food; hours its owner sleeps through count. `CreatureStorage` keeps the share of health it went in with and the game time it rests
since, so nothing runs meanwhile. One stored before 0.46.0 has no share and counts from nothing, never below the health it had. In the pack a hurt one mends by itself 15 seconds
after the last blow it took, while it fights nobody (`PackSkills.rest`), from nothing to full in 30 minutes: slower than Storage, food or a Healer.

## Field skills in the pack

`core/companion/FieldSkills` (rules and numbers) and `nest/PackSkills` (the world side, once a second per player). A
creature that walks with its owner has the skill of the one role its body is best at, from two pips; three pips or
Seasoned make it strong. A Guard turns the owner's attackers on itself for a few seconds (bosses half as long), a Hunter
hits the creature the owner struck first harder, a Scout marks an alpha, a Fossil or prey with a glow, a Gatherer finds
food from real plants or water beside the way in unclaimed country, a Hauler picks up drops nobody threw down and hands
them over when the owner stops, a Builder speeds up digging Fossils, and a Healer mends the most hurt of owner and pack
who has fallen back and not been hit for 4 seconds, counted one by one, also while the others fight (one pulse a pack). None of them earns DNA. The pack display shows the role mark,
gold underlined when strong (`HudStatePayload.Member.skill`), and the Look card says what the skill does.

## Moulting, saddlebags and courtship foods

From the Palworld audit (ideas 3 to 5). None of them earns DNA, and the player's own body still changes only in the editor.

**Moulting.** `core/remains/Moulting` is the one table for every place a living creature gives an item from its body: one
item a day, picked from what a take of one of its parts gives at Remains (`RemainsRules.drops`), never DNA, a Genetic
Sample or a body piece. A vanilla brush on your own pack creature or resident sheds it, at the armadillo's wear of 16
(`nest/Moults.brush`). At dawn a Thriving Nest's residents each moult one into the store (`Moults.dawn`, from
`NestDawnPay`). A day is the Nest's day, dawn to dawn, and the creature's saved `moulted_on` plus `NestYard.moulted` (who
moulted at the last dawn) keep the two ways to one item a day. The Pen (idea 10) reads the same table.

**Saddlebags.** `core/companion/Saddlebags`. A chest on your own creature with two or more Hauler pips (Seasoned counts)
gives it bags: 9 slots, 15 at three pips, as a donkey's. At most three of one owner's creatures wear bags. Its Hauler field
skill puts what it picks up in the bags first, and carries the rest as before. Sneak-clicking it opens the pouch with the
bags' open slots below. Shears take the bags off, dropping the chest and what was in them. The bags drop where it faints
or dies, the Creatures screen won't move it to Storage while they hold anything, and anything still in them when it is
stored by other means drops beside it.

**Courtship foods.** `BreedingRules.Courtship`. Crouch-feeding both parents their species' favourite food (the one that
impresses it) raises twins from 10% to 25%. A golden carrot, which any diet takes as a courtship treat, raises each
mutation roll from 2.5% to 5% (about 14% for at least one). A pair counts only when both had the same treat. The parents'
rest after laying is unchanged, so eggs per hour stay bounded.

## Might and companions worth bringing

- `core/companion/Might` is one number for how strong a creature is: the root of what it can take times what it deals,
  with a starter body at 10. It comes from health, attack, defence, speed and abilities, which all come from parts, and
  gives the fighting word (Bruiser, Striker, Runner, Flier, Swimmer), the parts that give the most, and the odds
  against a boss. `entity/Mights` works it out for loaded creatures, stored ones and players.
- The server sends it, because attack isn't synced: in `LookInfoPayload` (with the odds and who is most at risk, for a
  boss) and in each `OpenCreaturesPayload.Row`.
- A player's own creature keeps the wild health multiplier and gets 15% more health and attack for each evolution level
  of its owner above 1 (`CreatureEntity.growWithOwner`, a saved attribute modifier). A tribe's or a town's member has
  its part stats, because raids are tuned to them.
- A boss's wide move (`MoveRules.wide`) does half to a companion it isn't aimed at. A companion more than 6 blocks
  behind runs until it has caught up, is walked through by its owner, moves aside while they work (`GiveRoomGoal`), and
  never attacks a creature its owner is impressing.
- `./gradlew mightTests -Pspread` prints the Might of the generated wild species and the bosses.

## Travelling between Nests

`core/nest/NestTravel` (rules and numbers) and `nest/NestTravels`. The Nests tab's Travel button takes a player who
stands in a Nest's ring to another of their Nests in the same dimension, free, after lying curled up for 3 seconds.
The whole pack that follows them comes. An enemy within 16 blocks, a hit in the last 10 seconds, a raid on either Nest, a boss fight
or a migration stops it, checked at the start and again at the end. A teammate's Nest is listed once you have stood in
its ring (`NestYard.visitors`), and its owner can close it (`NestYard.closed`). A camp, town or colony with a Nest under
it is a Nest here too; tribe members and townsfolk stay. The far chunk loads only for the teleport itself.

## Ranged parts

- `core/companion/Shot` has the three shots (Spit gland, Quill back, Acid sac): reach, falloff, wait, damage, and the
  rule that a body uses only the first ranged part it wears. `form/SpitGlob` is what flies, `form/AcidPools` what acid
  leaves. A shot does well under a bite's damage over time, and less the further it flew.
- A player's shot winds up first (`form/PlayerShots`) and a blow in that moment spoils it. A creature tells its shot the
  same way, and `CombatState.shotFree` lets only one shooter at a time tell a shot at the same target.
- `entity/ShooterGoal` keeps a shooting creature 6 to 10 blocks off; `standSpot` alone chooses where it stands.
- Everything a shot does to its target (damage, poison, slow, pool) is scaled by `CreatureEntity.shotShare`, 1 for every
  creature today and 0 to turn it away. A boss's hide belongs there and nowhere else.

## The Scout, the Healer and long service

- `core/nest/NestScouting` and `nest/NestScouts`: a fed Scout brings at most one lead each dawn, chosen from what was
  seen round the Nest while it was loaded (a wild herd nest or creature of a species you haven't met, a Fossil, an
  alpha, a herd). It prefers another kind than last time and never repeats one of its last eight places. Coming within
  24 blocks follows it, which counts for level 5 and pays nothing. The lead stays on the Nest tab until followed or
  replaced.
- With a Scout at the home Nest a raid is announced three times earlier and comes from one side, which it names.
- A Healer (`NestGoals.HealGoal`, numbers in `core/nest/NestHealing`) goes to the owner's downed and then hurt creatures
  in the ground, one Healer to each. It mends less on one hurt in the last five seconds, pays a food point of the Nest
  per 4 health and waits without food. Getting a downed one up is free but needs every enemy 8 blocks off. While a fed one
  lives there every egg its owner set down in the ground is warm (`NestCare.healerWarms`), and with nobody hurt it sits
  by one.
- `core/nest/NestService`: ten fed days in a role make a creature Seasoned there, one more pip and a little skill for
  good; a creature with three pips gets a fourth, drawn as three with a light in them. The days are saved on the creature
  (`CreatureRecord.NestLife.days`). The dawn pay counts them in `NestYard.served`, also for a Nest nobody is near, and
  `NestJobs.credit` hands them over when it is loaded. Rate a creature with `NestJobs.ratings` or `Row.ratings`, never
  the bare body, where its service should count.

## Chores at vanilla blocks

Palworld audit ideas 1 and 2 (24 Dec 2026, https://claude.ai/artifact/SZxTCgviBy9wpJok67nvqH). Rules and numbers are in
`core/nest/Tending`, the world side in `nest/Chores` (shared with kin) and `nest/NestChores` (the goals). Both goals sit
one step below the roles' own (`NestChores.PRIORITY`), so they run only while a resident's role has nothing it can do,
and the role takes it back as soon as it has. A camp's residents are kin and use `tribe/CampChores` instead.

- **Which parts count** is the `"chores"` list in a part file: `kindle` (`spark_gland`, `scoria_vents`, `magma_treads`,
  `shock_horn`, `shock_fan`, `arm_shock`) or `water` (`mouth_spitter`, `mouth_siphon`). Tiers share their base's. The editor's part tip
  says it.
- **Tending:** a resident with a `kindle` part keeps furnaces, smokers, blast furnaces and campfires in the ground lit
  while they hold something to cook. A furnace must have an empty fuel slot; one visit gives a coal's worth of heat
  (`HEAT_ITEMS`) with no fuel used, and the resident comes back when it runs low. A campfire out with food on it is lit.
  A `water` part keeps farmland wet, a 3 by 3 patch at a time (vanilla's water does 9 by 9), visited once any of it
  dries to `DRY_AT`.
- **One block for each work pip** in its role, the fourth for long service: a tender keeps at most that many furnaces or
  patches at once (claims last two minutes past the last visit, memory only), and two tenders never share one.
- **The Crafter:** a Builder with nothing to build works a vanilla Crafter in the ground whose pattern is set (any item
  in a slot that isn't turned off). Each set slot is topped up to two from the Nest's store and chests so the pattern
  is never used up, the Crafter makes one craft by hand (its own flash and sound, nothing thrown out of its face), and
  the Builder carries the results home. One craft every 8 seconds at one pip, 6 at two and 4 at three, not sped up by a
  Thriving Nest, so a redstone clock stays the better tool. It stops when the store is full (`store_full`) and says what
  it lacks (`no_materials:<item>`), which a Builder may then fetch if it is wood or stone. Crafted goods aren't counted
  as brought in.
- Balance: a tended furnace cooks at vanilla speed, so tending saves fuel and nothing else; wet farmland grows at
  vanilla speed, so bone meal keeps its use; the tender eats its dawn meal like any worker; no DNA.
- Game tests: `ChoreGameTests`.

## The box (the Creatures tab)

`CreaturesScreen` shows everybody in storage whole, on cards (`BeastTile`, pictures by `BodyStills`). `core/nest/Box` has the order: newcomers, then the
starred, then by newest, bond, Might or name, with plain ones of a kind in one bunch. A new one, a starred one and an alpha never lie in a bunch.

- The same tab opens at a ship, with who is aboard in the place of who lives here (`ShipBox`, `docs/ship-interiors.md`, "Shipmates").
- `BoxMarks` keeps the star, the New mark, the day it joined and its land in the creature's persistent data, so they go with it everywhere.
- The server refuses to let a starred one go. With a full party a move into it names who rests (`CreatureMoves.swap`), and nothing moves if either can't.
- `WhoRests`: one befriended with a full party waits beside the player for up to 90 seconds. Once it has its name, `FriendPopUp` asks at the right edge while the game goes on: Swap opens `WhoRestsScreen`, and Send to box fills up over 10 seconds, after which the friend goes there by itself, marked New. Its time runs only while it can be seen.
