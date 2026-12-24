# Minerals

One mineral to each of the eight kinds of world (Fable's audit of 23 Dec 2026, item 4), so there is something to dig for
and a reason to go to another kind of planet. Rules in `core/galaxy/PlanetMinerals`, the game side in
`neoforge/voyage/Minerals`, the ground in `neoforge/worldgen/MineralSeamsFeature`. Every data file and texture of them is
written by `python3 tools/art/make_minerals.py`: change that, not the files. Tests: `smallFindsTests`, `MineralGameTests`.

| Mineral | Kind of world | Story planet |
| --- | --- | --- |
| Moonpearl | Cratered moon | Hush |
| Cinderite | Volcano world | Scald |
| Sunstone | Dune sea | |
| Tidestone | Archipelago | Selke |
| Carnelite | Mesa badlands | Fallow |
| Mossjade | Sinkhole karst | Verdance |
| Rimeglass | Broken ice shelf | Brumal |
| Violite | Strange highlands | Loft |

An anomaly has one of the eight, by its seed. The hidden home planet, the Kiln and the End have none.

- **Where.** A seam lies only where rock is open: a cave's wall, a cliff's face, or a sea floor under more than 4 blocks of
  water. Never on ground that is walked over, and never within a find or a pad. Up to 2 seams of 2 to 4 blocks to a chunk.
- **The chunk rule.** The feature `primordia:mineral_seams` reads and writes its own chunk only, so a pruned chunk comes back
  the same. Ground made before it has none until it is pruned and made again.
- **A seam** gives 1 or 2 pieces (a stone pickaxe or better; Fortune helps; Silk Touch takes the seam). A geode holds a piece
  or two besides. The first on a planet pays 15 DNA and names the mineral on the planet's page.
- **What it makes.** Captain's gear of tier I from six pieces of any minerals, and tier II from three each of two kinds
  ([captain's gear](captains-gear.md)). Eight blocks to build with from one piece, their bricks, stairs and slabs, and a lamp.
- **From a colony.** One on a galaxy planet sends one piece a dawn home among its goods ([colonies](colonies.md)).
- **What it isn't.** No empire buys it, and no job asks for it: Space's money is Spore's.
- **Rich at depth.** Under y -8 there is one more seam a chunk, of up to nine blocks ([planet depth](planet-depth.md)).
