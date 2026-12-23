# Planet depth: caves of a planet's own, and land that hangs over land

What a rolled planet has that a height map can't say. Kept in its recipe as one optional part, `depth`
(`PlanetRecipe.depth`, `core/terrain/PlanetDepth`). A planet saved without it is the planet it was, to the block.

## Caves

- **Style.** A planet has one of six, rolled from its seed (`PlanetDepth.roll`): warrens (the caves of home), halls, tubes,
  galleries, clefts or burrows. A style bends the game's own cave noises by six numbers, and the numbers are saved in the
  recipe, so tuning a style never moves a cave somebody has been in. A planet with none has every number at nothing.
- **Gardens.** The feature `primordia:cave_life` (`neoforge/worldgen/CaveLifeFeature`, `core/galaxy/CaveLife`) lays patches
  on cave floors: ground, a few lights, plants, and what hangs over them, one garden to each of the eight minerals' worlds.
  Where nothing lives there is only stone, crystals and light. It writes inside its own chunk, and hanging plants are laid
  full grown, so nothing keeps growing in a chunk nobody has touched. All of it is the game's own blocks.
- **Ground made before.** Seams and gardens are worked out chunk by chunk and never cross into the next, so on a planet saved
  before them a chunk gets its own when it is next made, and still meets its neighbours. Only the caves themselves must not
  move, and they don't.
- **Rich at depth.** Under y -8 a chunk has one more seam of the planet's mineral, and seams there run to nine blocks, not four.
- **Saving.** A `depth` that doesn't read is an error, unlike a `character`: ground without it would not meet the chunks
  already made. `upgradeSavedPlanets` never gives a planet one. `runtime_planets` is v5 for caves and v6 for rises.

## Under a sea

A planet with 12 to 45 blocks of water over level floor somewhere has one more find beside those it is dealt, by rolls of
its own, so the deal on land doesn't move (`PlanetSites.sea`): a glass dome with air in it, a giant shell, or a ring of warm
chimneys. Each sends up bubbles a diver can breathe in, as far as the top of the sea, so it is seen from a boat.

## Rises: isles, arches and tables

- **Listed, not a field.** A planet with rises has a list of 16 to 36 pieces, each `Rise(kind, x, z, y, radius, height,
  turn, seed)`, laid when the planet is rolled, last of all: after its pads, finds, lair and people are known. Like a
  `Site`, a piece is clear of all of them. Nowhere else on the planet does anything change.
- **Kinds.** `ISLE`: a slab of land with a ragged underside, floating 28 to 60 blocks over the ground. `ARCH`: a stone
  bow with both feet in the ground. `TABLE`: a broad cap on a narrow stem, an overhang all the way round.
- **Solid is a pure function** of the piece and x, y, z (`core/terrain/RiseShapes`), with a bounding circle and a top and
  bottom, so a column with none near costs one look at a short list.
- **In the generator** it is the outermost step of the final density: `max(ground density, rises)`. It isn't interpolated,
  so its shape is exact. Caves and noodles never cut it. The router's height functions don't know of it.
- **The land's height stays the land's.** `TerrainScriptFunction.height`, the planet's score, its pads, regions and finds
  read the height map as before. A rise is something on it.
- **Dressing.** The heightmap's top in a rise's columns is the rise's. The dresser paints the rise's own top and body,
  and then the ground under it from the ground's real top. Trees and small finds stand on whichever is the top.
- **Dealt** by a planet's place in the order a pilot meets them, about three planets in eight, one kind each. The first
  piece stands in sight of the first pad.
