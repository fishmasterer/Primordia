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

## The day it watches

Until they hatch a player is a plain human, and the ship that will take them is in their sky the whole time. Where it is comes from the
world's clock alone (`core/moment/Watch`), so friends see it in the same place. Only players who are still human see it.

| Time | What |
| --- | --- |
| First moment | The eyes open on the ledge, and the goal is written over the valley: "Make a Nest before dark". Nothing before the choice at the Nest says what becomes of them, neither here nor on the Journal's first page (the Guide does, for who looks it up). The mouse turns the view from the start, the feet are free after 5 seconds (`DayMoments.Waking`) |
| Before dawn | One star with four rays stands low beyond the valley, in the first view |
| Morning | It comes nearer and is seen to be a dark shape, pale with the air between |
| 5,400 to 6,600 | It hangs 250 blocks over the Nest spot. It passes the sun, and its shadow crosses the shore from west to east |
| 11,800 | It starts down. Once it is 130 blocks up the view is pulled toward it a little, and animals stop and look up |
| 12,650 | Its lights run along it. At 13,000 it hangs where the opening finds it |
| 13,080 to 22,900 | Its light is on the ground at the Nest spot. Then it goes up again, and comes down each evening until the player hatches |

- **The spot** is the valley's Nest spot, or the player's own Nest once it stands under open sky. So the star is also the way to the shore.
  In a world with no start valley, before there is a Nest, only the old crossing star is there (`OpeningSigns`).
- **It answers.** Two slow blinks and a hum when the player first has the makings of a Nest, a Nest in hand, a Nest that stands, or comes to the great
  bones, and when they stare at it for 2.5 seconds.
- **The light is safe.** Within 7 blocks nothing hunts a human, and nothing that hunts appears within 32. The lamp in it is a light block that only
  the client has.
- **It takes nobody who didn't choose it.** When a player picks the sea at a Nest it hangs over, the opening begins with it there
  (`Opening.HANGING`) and leaves out its coming.
- **The goals** (`neoforge/moment/Watching`): pinned "Make a Nest before dark" over a line for what is left of the day, then the one next step.
- **What it saw.** What the player did most as a human (`core/start/Habit`, from the game's own statistics) gives their first body its colours and one part known from
  the start. The part still costs its DNA. The choice screen says so before they choose. Who did nothing much gets the plain body.

| Habit | Known from the start |
| --- | --- |
| Hunter: kills | Beak |
| Forager: plants, leaves, logs | Grazing mouth |
| Swimmer: blocks swum | Paddle legs |
| Digger: stone and soil | Grasping arms |
| Wanderer: blocks walked | Insect legs |

With staged moments off nothing moves the view: no waking scene and no pull at dusk. The ship is there all the same, since the goals point at it.

## Looking at it

- `-Pshots=firstday` plays the whole day, from the ledge to the opening over a Nest in the light.

- `./gradlew runGameTestServer -PvalleySamples=20` lists the valleys of twenty seeds in `build/valley-samples/valleys.tsv`.
- `-PvalleySamples=made:1000,8919` makes the land of those seeds and saves every block round the start.
- In the game: `/primordia test go valley`, or Test menu, Town, Start valley.
