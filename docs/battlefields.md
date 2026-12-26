# Battlefields

Where field battles are fought: worlds apart from home, made from the land where two parties met. The design is
"Field battles in Civilization" (https://claude.ai/artifact/KjBs5akL6wt41fKrqgrQiQ). This page covers the ground. Nothing in
play goes there yet.

```
land, hills, water, woods, seed ── FieldPlan ──> FieldScore ── fit ──> FieldChunks ──> the world
                                       ^             |
                                       └── a fault: tried again, up to 24 times
```

`core/field` has no Minecraft imports, so a battlefield can be judged and tested with no world running, as a
[generated planet](generated-planets.md) can.

| Piece | What it does |
|---|---|
| `FieldPlace` | What a battlefield is made from. The same place always gives the same ground |
| `FieldLand` | The nine kinds of land: their blocks, trees, plants, and the game's biome they are dressed as |
| `FieldPlan` | The ground's height, blocks, rocks, ruins and trees, and the features worth holding |
| `FieldScore` | What is wrong with a plan: steep ground, a wet or rough zone, facing zones at different heights or with unequal room, a middle that can't be seen, no way across |
| `FieldSize`, `FieldSide` | How much of it is fought on, and the four edges armies come from |
| `FieldChunks` (`neoforge/civ/field`) | The chunk generator: one plan to each 1,024-block square |

## The ground

- **One big shape each** (`FieldPlan.Form`): a hill, a river with two fords, a ridge with a gap, a ruin, standing stones, a
  marsh, or the shore. It lies in the middle, so there is always something to race for. Coast is always a shore, and a place
  with water has the river (a swamp has the marsh). The rest are dealt by the
  place's seed from the shapes that suit its land: ridges with a pass for snow, ruins for jungle, stones and ruins for forest.
- **Four glades.** Armies may come from any side and the field may be any size, so each side has a glade kept dry, open and near
  level. Big features stand in the middle and in the corners between the glades. On a shore only the two sides along it are used.
- **A fair start.** At least 72% of the ground in and round each zone is open and dry, and facing sides differ by at most 15%. What lies
  in the middle can be seen from both start lines over the ground (trees aren't counted): stones stand on a mound, land slopes down to a river.
- **The marsh** has an island with a broken tower, and an old road to it from every side. Off the road it is wading.
- **No cliffs.** At most 3% of the largest field may be more than a block's step. In practice it is near none, except round a swamp's pools.
- **Past the field** the land climbs into hills, and wood grows in patches. Everything eases to one height at the edge of the square,
  so neighbours in one world meet without a wall.
- **Water** always stands at y 62. Swamp pools are a block deep, so troops can wade.
- **Trees** are the game's own, each with dice of its own, so ground made again grows the same trees.

Making 640 by 640 blocks, trees and all, took 5 to 8 seconds on the build machine. Judging a plan takes about a fifth of a second:
do it off the server thread.

## Pictures

    ./gradlew runGameTestServer -PfieldSamples=1
    java tools/planet-samples/Render.java build/field-samples <textures> <pictures>

The first makes one battlefield of every land in a real level and saves its blocks (`FieldSampler`); the number picks which. The
second draws each from above, through a soldier's eyes from both sides, and as a map. It is a stand-in for the game's own picture.
`<textures>` is the game's `textures/block` folder, unpacked.
