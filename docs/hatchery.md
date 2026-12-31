# The hatchery

What an egg takes from the place it hatches in. Part one is built: the land gives one part in the first third of the
egg's time. Later parts (its build from warmth, its calling from what it hears, redstone chambers, lines that breed true)
wait until this one has been played.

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

Code: rules in `core/breeding/LandGift`, the world's side in `neoforge/breeding/LandGifts`, the egg in `EggBlockEntity`.

## Saves

An egg's block entity has an optional `Land` tag. An egg set down before this has none, and hatches as it was laid. A hatchling
with a gift has `PrimordiaLand` in its persistent data. An older game ignores both.

## Tests

`BreedingTests.landGifts`, `BreedingGameTests.snowGivesAnEggFur` and `lightningGivesAnEggASpark`. By hand: "Eggs and the land" in the Test menu.

The egg is a solid block to fluids (`forceSolidOn`), so water flows round it instead of washing it away: `waterFlowsRoundAnEgg`.
