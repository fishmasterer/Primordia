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

## Tests

`CreatureGameTests` (`everyLandsApexMakesAKing`, `everyApexHasKinThatLiveThere`), `PlanetArenaGameTests` (`lairMapsSuitTheBody`).
