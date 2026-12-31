# The hatchery

What an egg takes from the place it hatches in. In the first third of its time the land gives it one part, in the
second warmth shapes its build, and in the last the work it hears gives it a job. Redstone can run the place, and a part can be
bred into a family. Still to come: raiders who carry eggs off.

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
- The gift is that creature's own. Its young are born with the body it was laid with (`BondGrowth.born`), unless it breeds true (part four).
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

## Part three: the work it hears gives it a job

An egg in its last third listens as a sculk sensor does (`EggEars`, a vanilla `GameEventListener`), 8 blocks round.

| Sound | Nest job |
| --- | --- |
| A bell | Guard |
| A chest, barrel or other container opened or closed | Hauler |
| A crop planted or broken, a composter filled or emptied | Gatherer |
| An arrow or other projectile landing, a death | Hunter |
| Any other block placed or broken | Builder |
| A note block, a goat horn | Scout |
| Eating or drinking | Healer |

- Each kind counts once in 2 seconds. It needs 10 of one kind, and more than all other kinds together.
- Wool on the way keeps a sound out, by the same rule as for sculk.
- The hatchling has 5 fed days in that job, half of the 10 that make it Seasoned (`NestService`). A body that can't do the job gets nothing.
- Redstone works: a bell on a clock, a hopper into a composter, a dispenser of arrows. Nest creatures at work near by are heard too, if what they do makes one of these sounds.

## Part four: redstone and family lines

- A comparator beside an egg gives 5, 10 or 15 in its first, second and last third. Pistons can then swap snow for a fire, or clear wool from a bell, on time.
- An egg knows what its parents took from the land as eggs (`EggData.lines`), and its tooltip says so. If it takes the same part again, that
  breeds true: the part belongs to the body from then on, and its young inherit it by the usual rules (`Inheritance`). The generation
  after can take something new. The body's limits stay the same, so a line can't gather parts without end. Builds and jobs don't breed true.

Code: rules in `core/breeding/LandGift`, `EggBuild` and `EggCalling`, the world's side in `neoforge/breeding/LandGifts`, the egg in `EggBlockEntity`.

## Saves

An egg's block entity has an optional `Land` tag. An egg set down before this has none, and hatches as it was laid. A hatchling
with a gift or a changed build has `PrimordiaLand` in its persistent data. An older game ignores both.

## Tests

`BreedingTests.landGifts` and `eggBuilds`, `BreedingGameTests.fireSlimsAnEggAfterSnow`, `BreedingGameTests.snowGivesAnEggFur` and `lightningGivesAnEggASpark`. By hand: "Eggs and the land", "Eggs and warmth", "Eggs and work" and "Eggs, redstone and family" in the Test menu.

The egg is a solid block to fluids (`forceSolidOn`), so water flows round it instead of washing it away: `waterFlowsRoundAnEgg`.
