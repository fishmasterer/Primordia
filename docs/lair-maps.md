# The apex lair maps

The map to an apex's lair, from a fossil, a Lair Rumour or the Nest, is a painted hide. Each of the twelve lands has its own:
the hide, its stitches, its paints and what is tied to it go with the land. In the middle, in a red ring, is the lair.
Round it is the real land, 512 blocks across, drawn from the start. The player's arrow moves over it as on any map.

**It never shows the apex.** What waits there is for the player to find out. A carved totem hints at it with one trait at the most,
such as horns or a wide mouth, and the map's name and tooltip say nothing of it. Keep it so when you change anything here.

| Piece | What it does |
| --- | --- |
| `progress/LairMaps` | Makes the map: Minecraft's own filled map, locked, with the lair in the middle. Each kind of ground is saved as one of Minecraft's map colours. The component `primordia:lair_map` holds the land |
| `core/arena/LairMapArt` | Puts the picture together from the land's art and its ground: tones, shores, waves and the little drawings. Pure, with tests in `ArenaTests` |
| `client/LairMapPainter` | Shows it in the hand (`LairMapMixin`) and in item frames, and picks the icon |
| `tools/art/make_lair_maps.py` | Draws the art of each land, `textures/map/lair/<land>.png`, and the icons |

- **Every map carried works.** The lair is built, and its apex comes, when somebody with the map comes near (`Goals.lairTick`, `LairMaps.carried`),
  also if they were given a newer map since, or the map by a friend, or have dealt with that land.
- **The lair is a walk away.** A map leads to the nearest such land at least 224 blocks off (`StageGoals.LAIR_MAP_LEAST`), on a side left
  to chance, and to a nearer one only where there is none farther off.
- **A new kind of ground** goes at the end of `LairMapArt.Ground`, `LairMaps.COLOURS` and `GROUND` in the script. A saved map
  holds its colours, so never move or reuse one. A new drawing goes at the end of `Sign` and `SIGNS`.
- **Look at them** with `./gradlew lairMapPreview`, which writes all twelve to `build/lair-maps/preview.png` without the game.
- **A map from before this** has no `lair_map` component, and looks as it did. So does the Nether's Soul Lair Map.
- The biomes are read from the world's generator, as seen from the sky, so making a map loads no chunks.
