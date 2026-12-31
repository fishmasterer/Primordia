# The hatchery

What an egg takes from the place it hatches in. Two parts are built: in the first third of its time the land gives it one
part, and in the second warmth shapes its build. Later parts are its calling from what it hears, redstone chambers and
lines that breed true.

## Part one: the land gives a part

| Round the egg | Part | Rule |
| --- | --- | --- |
| 4 blocks of snow or ice | Fur (`body_fur`) | No water and no fire beside it: they cancel out |
| 4 blocks of water | Gill slits (`gill_slits`) | No snow or ice beside it |
| Darkness | Glowing eyes (`eyes_glow`), in place of the eyes it had | Sky and block light 3 or less, and neither of the above |
| Lightning within 4 blocks | Spark gland (`spark_gland`) | Settles it at once, whatever else is there. A lightning rod or a channeling trident helps |

- "Round the egg" is 2 blocks each way and one up and down, the same as warmth. "Fire" is fire, lava, magma or a lit
  campfire. A Nest and moss keep an egg warm without driving off the cold.
- The egg looks every 2 seconds while its chunk is loaded. What it saw in more than half of the looks of its first third is what it takes.
- One part an egg, only one its keeper has found (any tier; it gets tier I), and only if the body stays one a young creature can have.
  The hatchling's gift doesn't count as finding the part again, so eggs can't refine it.
- The gift is that creature's own. Its young are born with the body it was laid with (`BondGrowth.born`).
- An empty hand on the egg says how long is left and what the land is doing. So does setting it down where the land gives something.
- Breaking an egg starts everything over, as it always did.

## Part two: warmth shapes its build

| Round the egg in its second third | Build | Time |
| --- | --- | --- |
| Fire, lava, magma or a lit campfire | One step slimmer | Hatches sooner, as warm eggs always did |
| 4 blocks of snow or ice | One step bulkier | That third takes twice as long |
| Both, or neither | As it was laid | |

- The steps are bulky, middling and slender. The ends are the Bulky and Slender body traits (`core/part/BodyTraits`): 3 health and 0.01 speed one
  way, 2 health and 0.01 speed the other. No new bonus was made for eggs.
- A Nest or moss makes the egg hatch sooner and leaves its build alone. Water doesn't matter here.
- The body stays one a young creature can have, or it isn't changed.
- Snow left in place after the first crack gives fur and then bulk. For fur on a slender body, swap the snow for a fire in between.

Code: rules in `core/breeding/LandGift` and `EggBuild`, the world's side in `neoforge/breeding/LandGifts`, the egg in `EggBlockEntity`.

## Saves

An egg's block entity has an optional `Land` tag. An egg set down before this has none, and hatches as it was laid. A hatchling
with a gift or a changed build has `PrimordiaLand` in its persistent data. An older game ignores both.

## Tests

`BreedingTests.landGifts` and `eggBuilds`, `BreedingGameTests.fireSlimsAnEggAfterSnow`, `BreedingGameTests.snowGivesAnEggFur` and `lightningGivesAnEggASpark`. By hand: "Eggs and the land" and "Eggs and warmth" in the Test menu.

The egg is a solid block to fluids (`forceSolidOn`), so water flows round it instead of washing it away: `waterFlowsRoundAnEgg`.
