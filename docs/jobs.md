# Jobs

The job system (redesign of 18 Dec 2026, design doc "Primordia job system redesign"). One job list serves the creature
stage, the tribe and the town. Built in seven steps; this file grows with each.

## The model (step 1)

- **Jobs are data:** `data/<ns>/jobs/<id>.json`, through the content pipeline (`/reload`, client sync,
  `/primordia content`). The file's path is the job id. Fields: `scope` (`tribe` or `creature`), `icon` (item id),
  `unlock` (`always`, `diet:meat` or `hut:<hut kind id>`), `sim_role` (the off-screen simulation role it counts as),
  `order` (default job order, lower fills first), `bias` and `weights` (skill weights, see `RoleSkills`) and `tasks`
  (task ids, tried in order). These replace the old `tribe/roles` weight files. Shipped: gatherer, hunter, builder,
  guard, trader (tribe, the five ids saves and the off-screen Economy use), hauler and scout (tribe since the Nest's step 7).
- **Tasks answer "can I run, and if not, why not"** with a reason code (`core/job/Reason`): `nothing_ripe`,
  `no_prey`, `no_plans`, `no_materials:<item>`, `store_full`, `cant_reach` and more. Codes name lang keys
  `job.reason.<code>`.
- **The ladder** (`core/job/Ladder`): order, survive, alarm, urgent need, routine, job, help out, free time. The first
  ready task wins; a member on free time keeps the reason its job's first task gave. In game the rungs are goal
  priorities, and members think about every two seconds, staggered by id (`Ladder.due`).
- **Activity** (`core/job/Activity`, game side `neoforge/job/Activities`, memory-only): what each member is doing,
  on which rung, and why not when blocked. The harvest, hunt, build and guard goals report to it.
- **Hauler:** the creature-stage "gatherer" (picks up dropped items for its owner) is now the hauler, to end the clash
  with the tribe gatherer. Creature saves upgrade (`SaveFormats.CREATURE` v2) and `Job.parse("gatherer")` still reads.

Code: `core/job` (tests: `./gradlew jobTests`), `neoforge/job`. Tribe roles still live on `TribeMember.role`.

## Who gets which job (step 2)

- `core/job/Allocation`: pins first (a pin takes its seat and is never moved), then seats are shared down the job
  order when there are fewer members than seats, then best fit: the highest (member, seat) skill pair first, with a
  member's current job worth 0.2 more so jobs don't shuffle. A seat nobody may take passes down the order.
- `core/job/AutoCounts`: Auto head counts from grown members, days of food, open hut plans and raids. Food first,
  then a guard (more in a raid), builders for open plans, a trader in a big fed tribe. Locked jobs keep the chief's count.
- `TribeWork` holds `auto`, `locked`, `pins` and `jobOrder` (tribe work save v2: old tribes load with Auto off). New
  tribes start with Auto on. A town's citizens find their own work (below).
- Every change (`TribeRoles.setTarget`, `unlockTarget`, `setAuto`, `pin`, `moveJob`) reassigns at once with the horn;
  the 30 second re-check stays as a safety net.

## Screens (step 3)

- **Work page** and one kin's own page: [the Totem's screen](tribe-screens.md).
- **Look card:** a tribe member's line adds what it is doing, or "Waiting: <reason>".
- **Whistle wheel:** sneak-use the Bone Whistle on a tribe member (or your own creature) for a wheel of the jobs it
  may take, with its skill in each; picking one pins it. Your own creatures show the Nest roles with work pips (docs/nest.md). `JobWheel`, `JobWheelScreen`.
- Payloads: `TotemTabsPayload` carries `auto`, `needs` and `workers`; `LookInfoPayload` carries task and reason;
  `JobWheelPayload` / `JobPickPayload`; `TotemActionPayload` adds AUTO, UNLOCK_JOB, PIN and MOVE_JOB.

## A town's crews (Dec 2026)

A town of a hundred can't be run a head at a time, so its Work page (`client/TownLifeScreen`) shows crews in place of the
tribe's people. A tribe without a town keeps its own Work page and `AutoCounts`.

- **Who works where** (`core/civ/crew/CrewSeats`): ordinary citizens find their own work. Each finished building asks for hands, half as
  many again or more at a higher level (`BuildingLevels.factor`), and so do the tribe's huts and the tools on the Job Boards.

  | Asks | Hands |
  | --- | --- |
  | Granary | 6 for food |
  | Barracks, Watchtower | 4 and 2 guards |
  | Temple | 2 healers |
  | Works | 3 miners and 2 haulers: the 5 workers it needs to earn all it can |
  | Workshop | 1 miner and 2 haulers |
  | Market | 3 traders |
  | Playhouse | 2 criers |
  | Shaper's Hall | 2 street diggers |
  | Watch Post, Mender's Hut, Larder | a guard, a healer, a trader |
  | A tool on a Job Board | one of its job |

  At least a quarter go after food first, half while there is under two days of it, and then nobody trades, scouts or cries. In a raid a quarter
  stand guard. Then come builders for the open plans, and the buildings in the order above, so a Works has its 5 before a Workshop gets any. One
  citizen in 40 scouts. Hands nobody asks for go after food and help the builders, two to one, so a town with few buildings loses nothing. A
  building opens its job as a hut does. The numbers are ours, but for the Works' 5.
- **By name:** the player gives a job only to those they know by name: hatched by them, befriended, or a hero. `TribeRoles.known` is the one rule.
  They keep it, and the rest fill in round them. Whoever drives a vehicle is no hand to share out while they do (`Drivers.busy`), but for a guard. Everyone else says that they find their own work.
- **Older worlds:** shares of 0 to 4 blocks and numbers held by the player still work (`CrewShares.targets`) and show as "You set this", with one
  button, Let citizens choose, that lets go of them all. Nothing sets new ones in a town. A job once picked for a newcomer is let go.
- **Leaders:** one befriended creature may lead each crew. It works there, and everyone at that job gets 0.05 to 0.15
  more skill by how good the leader is (`TribeRoles.skill`, and guards' fighting), past the cap on a body's own skill.
  A leader that is away or down gives nothing. A creature leads one group at a time.
- **Goals** (`core/civ/crew/CrewGoals`): one crew a day can have a goal, set before dusk on the Work page under More. It asks
  for as much as the crew brought in yesterday, or a fair day's work for its hands if that is more, counted from when it is
  set (`JobToday`). Builders finish a building instead. Met by dusk, the crew has 0.1 more skill
  the next day. Missed, nothing is lost. Guards, healers, traders, scouts, criers and street diggers have none.
- **Specialities** (`core/civ/crew/Specialty`): after ten goals met under a leader, a crew picks one of two and keeps it for
  good: Gatherers Planters or Foragers, Hunters Trackers or Trappers, Builders Masons or Raisers, Miners Deep or Broad,
  Haulers Porters or Runners. Trappers never kill: the animal is let go and rests for a quarter of a day.
- `civ/Crews` keeps all this in `primordia_town_crews`. Leaders are stored by group id (`crew/<job>`), so groups that
  aren't jobs can have a leader as well: a Barracks' squad is `squad/<id>` ([squads](squads.md)).
- `TownCrewsPayload` goes out just before `TotemTabsPayload`; `TotemActionPayload` adds LEAD, LET_CHOOSE, GOAL and SPECIALTY.
- **Orders:** in a town the order wheel has two rings (`client/TownWheelScreen`). The inner one picks who and the outer
  one the order. The groups are `OrderWheel.CREWS`, an open list: each names its people and its own orders. Guards keep
  the whistle's orders. `tribe/CrewOrders` carries out the rest: work near a spot first (a day), follow me, gather round
  (10 minutes), go home (a day, and guards stay out), work late (one night), back to work. They are not saved. The Work
  page's Call them is gather round.
- **Name tags:** befriended creatures within 24 blocks wear a heart, their name and their job's medal, the nearest 12 at
  most (`tribe/TownPeople`, `client/FriendTags`). The others wear none.
- **People page** (`client/TownLifeScreen`): friends, or the people of one House, in the street before it ([the Totem's screen](tribe-screens.md)).
  A House's name comes from its plot (`core/civ/crew/HouseNames`), so
  nothing is saved. Homes are `civ/Homes`. Find makes them glow for 20 seconds and tells the way.
- Pictures: `./gradlew runClient -Pshots=people` founds a town and goes through these screens in about a minute.
- Tests: `./gradlew crewTests`, `coreTests` (wheel), `CrewGameTests`.

## No more idling (step 4)

- **Help out** (`tribe/HelpOut.HelpGoal`, after every job's own goals): a member with no job, or whose job's tasks
  are blocked, carries dropped items near the Totem (lying 30 s or more) into the Totem's stores, else forages. Guards
  never leave their post. Builders with no plans now help out instead of harvesting.
- **Scouting:** a hunter with no prey walks the claim's edge (`ScoutGoal`) and tells the chief when it spots raiders.
- **Urgent need:** with food under a day (`Needs.URGENT_FOOD_DAYS`) every member but guards and hunters takes food
  work. A damaged hut's repair order is picked before new building.
- **Stuck bubble:** a member blocked for ten seconds with nothing to help with shows `StatusBoard.Reason.STUCK` over
  its head (an icon for the reason, and "Waiting: <reason>" up close) until the cause clears (`job/JobWatch`).
- **Grouped alerts:** at most once a minute per tribe the chief gets one line naming the biggest fixable group and
  its fix, such as "Builders waiting for Oak Planks (3). Put some in the Totem's stores." It replaces the per-order
  builder message for tribe builders (pack builders keep theirs).

## Step 5: the day

`core/job/DayRoutine` keeps the tribe's day (ladder rung 5). Times are day ticks, 0 = sunrise.

| When | Everyone except the night watch |
|---|---|
| Dawn, 23200 to 0 | Walk to the Totem and eat |
| Morning, 0 to 5500 | Work |
| Midday, 5500 to 6500 | A short break where they are, in two halves (members alternate by their place in the tribe) |
| Afternoon, 6500 to 11500 | Work |
| Dusk, 11500 to 13800 | The fire, for everyone |
| Night, 13800 to 23200 | Sleep: in a finished Den (4 beds each, taken in member order), else round the fire |

- **Night watch.** Guards split into two watches by their place among the guards. The first holds from dusk to midnight and then sleeps; the second goes to the fire, sleeps, and holds from midnight to dawn. When a raid is on its way, hunters stay up too.
- **Urgent work wins.** A raid that has arrived wakes the camp. When food is under one day, everyone the food need pulls in (all but guards and hunters) keeps working through the routine.
- **Work late** is a new tribe wedge on the order wheel. The coming night the tribe skips the fire and works until midnight, then sleeps until mid-morning (3000). It lasts one night and is not saved.
- **Speed rebalance.** A worker used to work all day except the dusk fire (21700 ticks). Now it works 11000. Harvest, forage and build timers are divided by `DayRoutine.WORK_SPEED` (old hours over new, about 1.97), and a hunter's kill gives that much more food, so a day's output is unchanged. Creature builders outside a tribe keep their old speed. Off-screen income is untouched.
- **Rival cities** keep their own day (`core/civ/rival/CityRoutine`, PR 338). Their townsfolk are separate entities, so the two routines never touch the same creature.
- The routine shows on screen as tasks: Eating, On a break, At the fire, Sleeping.

## Step 6: jobs you can watch

- **Healer** (new seat, `healer`): unlocked by the Mender's Hut, which is now its unlock rather than a heal bonus on its own. Healers carry the healer staff, walk to the most hurt member in the work range (members in a fight count as more in need), and tend the fire when nobody is hurt. The heal itself is still `TribeCombat.heal`, now a pulse round every healer at the Mender's rate. A Den alone no longer makes a hidden healer. Auto gives one healer seat from four members once it is unlocked. Off-screen it counts as idle.
- **Guard patrol**: by day a guard walks the edge of the claim (the scout's walk) and warns the chief of raiders it sees. From dusk it keeps watch at its post, and a raid on its way keeps it there. A whistle order still holds it where it is sent.
- **Builder fetching** (`core/job/Fetching`, `neoforge/tribe/Fetch`): a builder waiting on logs, planks or stone, or with nothing to build while the stores hold under 32 logs or cobblestone, fetches them. Wood is real: it chops a living tree inside the claim (logs of one wood, at most 40), replants that tree's sapling on the soil, and carries the logs home (planks at four to a log when planks are what it waits on). Stone is not dug: it works a rock face that stays whole and brings back 8 stone a trip. Nether woods, bamboo and other blocks are not fetched.
- **Trader** (`neoforge/tribe/TribeTrade`): use goods on one to load whole crates onto its back, four at most. It then follows the chief, its crates can be seen, and they count in a swap with a rival's chief (`docs/tribe-market.md`). An empty hand gets them back and sends it home. Unloaded, it carries what lies about like any idle member.

## Step 7: town jobs

- **Job boards** now hold up to six tools (`JobBoardRules.MAX_TOOLS`). Each hung tool asks for one more of its job. Using a board with an empty hand opens the Totem's Work page, from beside the board; sneak-use takes the last tool down. Old saves move a board's single `Hung` tool into the new `Tools` list (`SaveFormats.JOB_BOARDS` v1).
- **Miner** (new seat, `miner`, unlocked by founding a town): hung as a pickaxe. Works the rock face nearest a pickaxe board (the face stays whole, like a builder's stone fetch) and carries 8 cobblestone a trip, plus 2 coal every fourth trip and 1 raw iron every eighth, to the nearest town chest, else the Totem. Off-screen it counts as a builder.
- **Crier** (new seat, `crier`, unlocked by founding a town): hung as a note block. Walks to the Town Hall, beats the drum, which counts as entertainment for the town's Mood; members near are thanked once per 2400 ticks. Off-screen it counts as idle.
- **Earthworks** (`earthworks`, unlocked by founding a town): hung as a shovel, four at most. The crew paves the town's roads at dawn from the stockpile ([roads](roads.md)), or does the Shaper's Hall's order ([landshaping](landshaping.md)), so by day its members help out. Off-screen it counts as idle.
- **Off-screen role mapping**: `SimGroup.count` maps every job through `JobCatalogue.simRole`, so new jobs fold into the five sim roles.
- Town jobs are hidden until the tribe has a town. Every job can be mastered (0.39.1; before that only the five original roles, though the menus offered it for all).
- A new journal page, Jobs, covers seats, boards and the day.

## Hauler and Scout in the tribe

- Both are tribe jobs without a hut, last in the default job order. Auto spares a hauler from 7 grown members and a scout from 9, once the stores hold two days of food. On a job board a chest is a hauler and a spyglass a scout.
- **Hauler:** `HelpOut.HelpGoal` with `job` set, among the jobs' own goals: takes what has lain about for 10 seconds (30 for others helping out). With nothing about it helps out like everyone.
- **Scout:** walks the claim's edge (`ScoutGoal`), finds a lead each dawn at the camp, and raids are announced three times earlier with their side named.
- **Talents** are drawn from `RoleSkills.TALENTS`, a fixed list of the first eight jobs. Never add to it: every living member's talent would change.
- **Roles that come along** (`TribeRoles.arrive`): a creature joining starts in the role it had. One its owner picked stays pinned. A role whose hut isn't built is pinned too, and a pinned job is open (`Unlocks.held`). Nobody else can be pinned to a job without its hut.
- Service at a Nest counts in the tribe (`NestService`), and each fed day at one of the seven roles adds to it.

## The Town Hall runs the town (Dec 2026)

- **The town sheet** (`docs/town-sheet.md`) is what the Hall opens. It has no tabs: each page is opened from it and has one way back (`client/TownTabs`). Page keys are in `civ/HallDoors`.
- **Doors:** the Hall shows Look and Goods itself, and the sheet opens the numbers. Every other page is a `TownHallActionPayload.DOOR` that `HallDoors.open` answers: People, Work and Totem open the town tribe's Totem screen, Items the Totem's stores, Nest, Creatures and Nests the camp Nest's screens, and Players, Planner, Towns and Offers the screens they opened before. Those Totem and Nest screens have the way back to the sheet, and their actions work from beside the Hall: `HallDoors.covers` answers the range checks in `Tribes.action`, `NestBlock.action`, `CreatureMoves.move`, `NestList` and the Totem's stores. Sleeping in the Nest still needs you at the Nest.
- **Job Boards** open the town's Work page (`HallDoors.fromBoard`, `TownViewPayload`), and the other pages then work from beside that board too. A tribe with no Hall standing gets the Totem's Work page.
- **The Totem after founding** opens the Hall's People page for a town member (`HallDoors.fromTotem`); its Totem page has no Disband or rename.
- **One rule for seats:** the Work page always sets seats (Auto, or - and + and the lock). Hanging a tool on a Job Board adds one seat of its job and locks it; taking it down removes the seat (`JobBoards.seat`).
- **Today's numbers:** `job/JobToday` counts what each job brought in today (food stored, stone mined, items hauled, blocks built, heals, thanks), memory only. The Work page shows it for the picked job.
- **Players** (People > Players) lists the players with the rank table: Leader, Steward, Citizen.
- **Needs you:** the sheet's right card, while no number is picked, lists things to fix, each opening its page (`civ/HallNeeds`): four welcome lines in a town's first three days (each goes once its page is opened), the bell ready, protests or riots, a short job, an empty builder, guard or crier seat, offers waiting, and the next size's first unmet need.
- **Hall Desk** (`civ/HallDesk`): once the Hall building's ground floor stands (90% of the village Hall), the citizens' pass over the Hall (`TownDressLayer.raiseHall`) sets a desk in its west room, and sets it again if broken; the leader hears once a run. Using it opens the Hall screen as the bell does, and anywhere inside the building counts as at the Hall (`HallDoors.reaches`, `covers`). It drops nothing.
- **Guidance:** the Found-a-town page's middle card is "What moves to the Hall"; the Totem's Tribe tab says when the tribe is ready to found a town; the journal's Founding a town and Jobs pages describe the Hall.
- Still to come: Buildings under Plan.

## Kin tend the camp (Dec 2026)

Palworld audit idea 9, with idea 2's Crafter (`tribe/CampChores`, numbers in `core/nest/Tending`). Both are on the Help
out rung, after carrying what lies about.

- **Furnaces:** a member with nothing from its own job loads a furnace, smoker or blast furnace on the tribe's land
  with ore, raw metal or raw food (`c:ores`, `c:raw_materials`, food) and fuel from the Totem's stores, eight at a
  time, then brings back what a finished or stuck furnace made. Sand, logs and stone stay for the builders. Fuel is
  coal or charcoal first, then a coal block, then planks; logs are the Firepit's. A furnace holding a fuel kin don't
  use is left to the chief.
- **Kin always burn real fuel**, never a heat part: every member wears the chief's body, so one heat part would light
  the whole camp for free. Vanilla cooking speed.
- **Cooked food** goes into the tribe's food at what its raw food was worth (`CampChores.rawWorth`), the same points the
  Firepit's meals use, so the dawn meal bonus is not doubled. Kin take it out only as far as the food store and the
  day's intake have room.
- **The Crafter:** a Builder with nothing to build works a Crafter on the tribe's land from the Totem's stores, at a
  Nest's pace, and carries the results to the Totem.
- Blocked members say why with the codes jobs already use: `no_materials:minecraft:coal`, `no_materials:<item>`,
  `store_full`.

## Your creatures in the Pen (Dec 2026)

Palworld audit idea 10 (`tribe/Pens`, `PenPostBlockEntity.moult`, `PenRules.Kind.TAME`).

- **Led in:** the tribe's chief or one of its players leads their own creature (a pack creature or a resident) into a
  closed Pen on a lead. At the next look the Pen takes it off the lead and keeps it round the post (`CreatureEntity.penAt`):
  it leaves its Nest and its job, and takes the Nest order with the post as where it is kept, so it is out of the pack
  and no Nest work runs for it (`NestJobs.lives` and `NestKeeping` skip it). A wild plant-eater still joins without a lead.
- **Each dawn** it eats from the Feeding Trough like other livestock (it doesn't graze), gives no food points, doesn't
  breed, and a fed one moults one item from the moulting table (`nest/Moults.shed`) into the tribe's stores, else the
  post's slots. Its saved `moulted_on` is set, so a brush gets nothing more that day. Three hungry dawns and it leaves,
  waiting where it stands, until it is fed by hand.
- It shares the Pen's room with the animals. The Bone Whistle, Storage or fainting take it out of the Pen
  (`Pens.forget`).
