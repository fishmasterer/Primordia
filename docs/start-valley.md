# The valley a new world begins in

A new world begins on a ledge over water, a little before dawn, with great bones standing across the valley, a herd at the shore and a worn
path down to it. The land itself is what the seed makes: nothing is carved, only a good place in it is found. Rules: `core/start`
(`StartValley` finds it, `StartGround` says what is put there), tested by `./gradlew startValleyTests`; world side: `neoforge/start`, tested by
`StartValleyGameTests`.

## Finding it

- Once, on `LevelEvent.CreateSpawnPosition`, before any chunk is made. Only in an overworld of the game's own noise settings. The server
  setting `startValley` turns it off. A world made before this, a flat world and one with no such place keep the game's own spawn.
- The land is read from the world's noise (`StartLand`), so no chunk is loaded. First one rough reading every 16 blocks, out to 640 blocks from
  0, 0, scored in 16 directions. Then the best few are read closely. It takes a few seconds.
- Green land first (biome tag `primordia:start_valley`), any dry land if there is none.

| Spot | What it is |
| --- | --- |
| Start | A level ledge 13 to 48 blocks over the water, nothing before it higher than the feet |
| Water | Open water at least 5 deep, 40 to 112 blocks out, in the middle of the view |
| Nest | Level shore with water 3 deep within 9 blocks (Begin in the sea needs it within 12), with the bones in view where the land allows |
| Path | The easiest dry way from the start to the Nest spot |
| Beach | A low bank where the first herd stands |
| Bones | The most level open ground in view beyond the water |

The start faces between the water and the bones. All of it is kept in `primordia_start` and read with `StartWorld.valley(level)`, on any thread.

## What is put there

- With the land (`StartFeature`, each chunk its own part): the bones and the path, then grass by the ledge for a Nest's seeds and a tree
  behind it for its sticks.
- No tree is made on the ledge, the path, the Nest spot or the bones, nor where it would rise over the line from the ledge to the water or the
  bones (`StartTreesMixin`; saplings grow anywhere). Trees low in the valley stay.
- No home find is dealt where it would forbid a Nest on the ledge or the shore, or crowd the bones.
- The herd: six plant-eaters of the ledge's own land, put at the beach once, when somebody first comes near.

## The first moments

- The world's clock starts at 21,600: stars out, first light about a minute off.
- A player's first time in the world puts them on the ledge itself, facing the valley. Friends stand beside them.
- Until the first dusk is over nothing that hunts appears within 48 blocks of the ledge, the path, the Nest spot or the beach. What appears
  further off may still walk in.

## Looking at it

- `./gradlew runGameTestServer -PvalleySamples=20` lists the valleys of twenty seeds in `build/valley-samples/valleys.tsv`.
- `-PvalleySamples=made:1000,8919` makes the land of those seeds and saves every block round the start.
- In the game: `/primordia test go valley`, or Test menu, Town, Start valley.
