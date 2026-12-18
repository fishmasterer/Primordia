# Jobs

The job system (redesign of 18 Dec 2026, design doc "Primordia job system redesign"). One job list serves the creature
stage, the tribe and the town. Built in seven steps; this file grows with each.

## The model (step 1)

- **Jobs are data:** `data/<ns>/jobs/<id>.json`, through the content pipeline (`/reload`, client sync,
  `/primordia content`). The file's path is the job id. Fields: `scope` (`tribe` or `creature`), `icon` (item id),
  `unlock` (`always`, `diet:meat` or `hut:<hut kind id>`), `sim_role` (the off-screen simulation role it counts as),
  `order` (default job order, lower fills first), `bias` and `weights` (skill weights, see `RoleSkills`) and `tasks`
  (task ids, tried in order). These replace the old `tribe/roles` weight files. Shipped: gatherer, hunter, builder,
  guard, trader (tribe, the five ids saves and the off-screen Economy use) and hauler (creature).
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
  tribes start with Auto on. Town job boards set town counts, so Auto skips a town that has them.
- Every change (`TribeRoles.setTarget`, `unlockTarget`, `setAuto`, `pin`, `moveJob`) reassigns at once with the horn;
  the 30 second re-check stays as a safety net.

## Screens (step 3)

- **Jobs tab** (was Roles): the needs strip (food days, materials, safety; the short one glows with one line), the
  job list in job order (icon, name and mastery stars, filled over wanted, live line such as "2 harvesting, 1 waiting:
  nothing ripe", - and +, the lock when Auto runs, up and down arrows), the picked job's members (skill pips, what
  they do, pin) with the best two of the rest and "Give job" (a pin), and the footer: Auto, the order, idle and why.
- **Members tab:** each card has the job icon and what the member is doing. Clicking opens its page: every job skill
  as a bar with the best marked, why it has its job, and job buttons that pin it.
- **Look card:** a tribe member's line adds what it is doing, or "Waiting: <reason>".
- **Whistle wheel:** sneak-use the Bone Whistle on a tribe member (or your own creature) for a wheel of the jobs it
  may take, with its skill in each; picking one pins it (pack creatures just take it). `JobWheel`, `JobWheelScreen`.
- Payloads: `TotemTabsPayload` carries `auto`, `needs` and `workers`; `LookInfoPayload` carries task and reason;
  `JobWheelPayload` / `JobPickPayload`; `TotemActionPayload` adds AUTO, UNLOCK_JOB, PIN and MOVE_JOB.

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
