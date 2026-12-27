# In-world ways to run a tribe and a town

From the Minecraft feel and depth audit (24 Dec 2026, finding 2 and 3), accepted by the owner: the most-used things a
player does in the Tribe and Civilization stages also work in the world, beside their screens. Rule: nothing here
removes or weakens a Spore mechanic. Every screen button still works the same, and each way below goes through the same
code, price and checks as its button.

## Tribe: the three most-used actions

| Action | Screen | In the world |
| --- | --- | --- |
| Hatch kin | Totem, Hatch | The chief uses a vanilla egg (item tag `primordia:hatch_offerings`) on the Totem. Same food and DNA as the button; the egg stays in hand. `TotemBlock.useItemOn` |
| Give a member a job | Totem, Work page, a click on the kin | Use a tool on the member: the job boards' tools (hoe gatherer, axe builder, sword hunter, pickaxe miner, shovel earthworks, chest hauler, emerald trader, spyglass scout, note block crier, and the tribe's own tools), plus fishing rod fisher, shield guard, glistering melon healer. Pins it as the tab does; the same tool again unpins it. The tool stays in hand. `tribe/KinTools` |
| Plan a hut | Totem, Huts tab, Plan | Craft a Hut Stake (2 sticks, 1 string; unlocked by holding a Totem). Use it at the sky to choose the first hut the tribe may plan now; sneak + use at the sky for the next. It pays the hut's food when staked, as a stake from the tab does. A screen stake can be changed the same way; a packed-up hut's stake can't. `HutStakeItem.pick` |

Already in the world before this: food into the Totem (use food on it), a meal out (sneak + empty hand), the Totem's
stores (a container), racks, the alarm drum and the chief's staff.

## Civilization: the three most-used actions

| Action | Screen | In the world |
| --- | --- | --- |
| Put up a building | Planner, Town Blueprint | A building built by hand counts (below). Paper used on the founded Hall hands the leader or a steward a Town Blueprint, as the town's sheet does. `TownHallBlock.useItemOn` |
| Raise the town's level | Town sheet, Your town, the bell | Use the Hall holding the next level's item (logs, then copper, iron, redstone, diamonds). Same price; if anything is short, the message says what and the screen opens. `TownHallBlock.useItemOn` |
| Throw a street party | Town sheet, Loyalty | Set a cake down within the party's reach of the Hall, on the town's land. Same food, money, waits and refusals (`Moods.party`). The cake stays. `civ/TownTokens` |

Already in the world before this: promising protesters what they want (sneak-use one), job boards, guard posts, Town
Chests, the alarm bell.

## Saying how

Playtest 24 Dec: it wasn't clear that the Town Blueprint picks another building when used at the sky. Taken in hand,
and every half minute while held, it says so on the action bar (`TownBlueprintItem.hint`), and its tooltip reads "Use
while looking at the sky: pick another building". A Hut Stake in hand already repeats its uses on the action bar; it
now names sneak-use at the sky for another hut, and a blank stake says to use it at the sky.

## Hand-built buildings count

`core/civ/HandBuilt` (the check), `neoforge/civ/HandBuilts` (the world side).

- Build on a free plot of your town, on its land. Then set the kind's **work block** down inside, or use the Town
  Blueprint set to that kind on the building. Leader or steward.
- Work blocks are block tags `primordia:town_work/<kind>`: House a bed, Granary a composter, Watchtower a fletching table,
  Market a cartography table, Barracks a smithing table, Workshop an anvil, Temple a brewing stand or enchanting table,
  Playhouse a jukebox or note block, Works a blast furnace, Shaper's Hall a stonecutter, Fountain a water cauldron,
  Statue a chiseled block, Garden a flower pot. The Unity Spire and the Bone Arch can't be hand-built.
- The check: the work block; at least as many built blocks as a copied plan needs (24, or 3 for a civic object); and,
  for anything but a civic object, a door and a roof over at least 4 spots to stand in (two open blocks on a floor, a
  solid block above).
- Every rule of the kind still holds (inside the grid, one Shaper's Hall, Town size first) and it pays the kind's money.
  The stockpile pays no materials: the blocks are its materials.
- It is copied as it stands into a plan of its own (kept with `primordia_own_plans`, never made the town's plan for the
  kind) and recorded with a work order that is already done. So the damage check, repairs, moving and levels work as
  for any building, and builders mend it as it was built. Blocks a copy leaves out (metal and gem blocks, block
  entities such as a barrel) aren't mended, and the player is told.
- Only one plot: a ward-sized kind built by hand counts on the plot the work block is on.

Not yet: taking the work block away later doesn't stop the building counting (the damage check only looks at the
copied blocks). The client's ghost doesn't preview the check.

Tests: `CivTests.handBuilt`, `TownGameTests.aHouseBuiltByHandCountsAsATownBuilding`, the egg and Hut Stake in
`TribeGameTests.foundingFromTheScreenThenHatchingAndRenaming`, tools in `TribeWorkGameTests.autoPinsAndJobOrderApplyAtOnce`.
