# The crowns

A crown is an ending of a stage. This page covers the **King of creatures**. It is built in steps; what is listed under "Built" is in the game.

## Built

- **The lands.** Twelve Overworld lands count (`core/crown/Crown.Land`, the same names as `ApexDesigns.Lair`). Apexes of the Nether and of other planets don't. Each land has a step, `HOME`, `HARD`, `FAR` or `DEEP`; change a land's step there and the page, the maps and the skulls follow.
- **The tally.** `CreatureProgress.Hunts` keeps, for each player, the lands dealt with and which way: `befriended` or `defeated`. The first way stands. A land from a save made before the crowns is only `dealt`, and counts all the same. The fields are optional, so old saves load.
- **The crown.** `Crowns.check` gives it when all twelve are dealt with while the player is still a Creature (`Crowns.open`). The mix of ways picks one of three (`StageGoals.style`): Kindred, Adaptive or Hunter. It is kept in later stages.
- **The Journal page** (`JournalScreen`, Crown) shows each land with its state, its step and what the body lacks to go there. The server makes the page (`Crowns.page`), the client only draws it.
- **Maps at the Nest.** After the first apex, a Creature within 16 blocks of their own Nest asks there for the map to any land not dealt with (`Crowns.askMap`). The first map of all leads to the nearest home land (`StageGoals.FIRST_MAP_HOME`).
- **Water and caves.** The reef needs a body that breathes water, the caves one that breathes air. Who can't go to the reef gets Gill slits at the Nest for DNA (`Crown.OFFER_DNA`).
- **Whose friend you must be** before an apex can be calmed: `ApexKin` gives the species that really live round its lair, in water and underground too.

## The arena world

Every challenge is fought in an arena of its own, made for it and gone afterwards. `neoforge/arena` follows the [battlefields](battlefields.md); the ground is `core/arena` ([arenas](arenas.md)); the numbers are `core/crown/ArenaRules`. Nothing in the game leads there yet but `/primordia arena visit <land>` and `leave`, for operators.

| Piece | What it does |
|---|---|
| `Arenas` | The challenges going on: asks, brings everyone, runs the fight, takes everyone home |
| `Arena` | One challenge, and what a handler works with: places, blocks, players, packs, the apex |
| `ArenaHandler` | Runs an arena's things. Set with `Arenas.handledBy`; one is made for each challenge |
| `ArenaWorld`, `ArenaLevel`, `ArenaChunks` | One world, `primordia:arena`, with a row of arenas 2,048 blocks apart, each with its own biome. It opens for the first challenge and closes 30 seconds after the last person leaves. Always noon, never rain |
| `ArenaPacks` | The companions that come along |
| `ArenaGuard` | What an arena never does to anyone |

- **Going.** The ground is made while everyone waits where they stand, then all are brought there. After 3 seconds, in which nobody can be hurt, the fight begins. It lasts 15 minutes at most.
- **Coming back.** To the very spot, by the same `FieldTrip` as a battlefield's, kept on the player. Logging out, being taken elsewhere, or 30 seconds past the edge ends it for that player, and counts as lost. When the server stops everyone goes home before the world is saved. After a crash they log in where they came from.
- **Nobody dies.** Whoever would is downed as anywhere if a teammate can still get them up, and else is taken home. When all are down it is lost. Who loses waits 2 minutes.
- **Nothing is lost.** What is thrown away goes back into the pack; no command, pearl or teleport leads in.
- **The pack.** A companion never leaves the world. It waits unseen where it stood (`CreatureEntity.away`, never saved), and a copy fights for it (`standFor`, as a hero's on a battlefield). So a crash can neither lose nor double one. A copy is never saved, can't leave the arena, isn't on the roster, and has an empty pouch; what it is given there goes to its owner. Its health and bond go to the companion afterwards, and one that fell comes home with a quarter of its health. Alone you bring three, two players two each, three or four one each.
- **The ground** changes only through `Arena.change`. Block and fluid ticks are never scheduled, so water and sand stay where they are put. Only `Arena.place` brings in creatures and falling blocks.
- **At most 4** challenges at once (`apexArenas` in the server config).

## Tests

`CreatureGameTests` (`everyLandsApexMakesAKing`, `everyApexHasKinThatLiveThere`), `PlanetArenaGameTests` (`lairMapsSuitTheBody`). `ArenaGameTests` goes to an arena and back alone, by logging out, and as a group of two. `crownTests` checks the numbers.
