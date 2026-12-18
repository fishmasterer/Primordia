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
