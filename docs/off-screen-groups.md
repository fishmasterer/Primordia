# Off-screen groups and the resource ledger

Tribes, wild camps and rival towns are **data first**. Each group lives in world data (`primordia_groups`,
versioned via `SaveFormats.GROUPS`) with its members, tier and shared stores. Entities are only spawned to show
members while a player is near, like Cobblemon's stored creatures and MineColonies' citizens.

## Core (`dev.primordia.core.sim`, no Minecraft)
- `Resource`: FOOD, MATERIALS, WEALTH (treasure, which a player's town gets as money), FUEL. DNA stays per player.
- `Stockpile`: immutable stores with a cap. `take(cost)` is all or nothing.
- `IncomeRule` / `Economy`: daily income per resource: `flat + perWorker × role count + perMember × members`.
  `Economy.TRIBE`: every member eats 1 food, the land gives 2 food and 1 material, gatherers +2 food, hunters
  +3 food, builders +2 materials, traders +1 wealth. Guards earn nothing.
- `SimMember`: id, species, role (`Roles`: idle, gatherer, hunter, builder, trader, guard), health, age.
- `SimGroup`: id, name, owner (`core.ownership.Owner`), species, home, tier (camp, village, town), growth,
  members, stock, last simulated day, rival flag.
- `Simulation.day`: income and upkeep; a surplus hatches one member (up to the tier's cap), hunger drives the
  weakest off; growth plus materials raise the tier.
- `Simulation.catchUp`: brings a group to today, simulating at most 30 days and skipping the rest.
- `GroupBook.advance(today, budget)`: catches up a fixed number of groups per call, round-robin, so far-away
  rivals keep progressing at a fixed cost. `absorbRivals`: a rival at least twice as strong within 256 blocks
  absorbs the weaker one (members and stores).

## Game (`dev.primordia.neoforge.sim`)
- `GroupRegistry`: the saved data, plus the ledger API `deposit(group, resource, n)` and
  `withdraw(group, cost)` for jobs, building and trade.
- `GroupSim`: every 2 s advances 8 behind-time groups and, once a day, lets rivals absorb each other. When a
  player comes within 48 blocks of a group's home (chunk loaded) it catches the group up, then shows up to 6
  members as `CreatureEntity`s tagged with their group and member id. When nobody is within 80 blocks they are
  removed and their health written back. Killing a shown member removes it from the record. Saved display
  entities re-link when their chunk loads, or are dropped if their member is gone.
- Rival members get their species as group owner (nobody can command them); a player tribe's members are
  assigned to its owner through `Ownership.assign`.

Op commands: `/primordia group rival|tribe <name>`, `list`, `info`, `give <resource> <amount>`,
`simulate <days>`.

Tests: `./gradlew simTests` (core), `GroupGameTests` (batch `groups`).
