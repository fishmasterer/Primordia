# Landshaping: the Shaper's Hall

Our own extra: Spore has no landshaping in its Civilization stage, only in Space. So the ground is moved by the same code as
the ship's Shaper (`docs/planet-tools.md`, "Shaping the ground"): `Sculpt` for how, `Sculpting` for where and the blocks. Rules
in `core/civ/road/ShapeRules`, the town side in `neoforge/civ/road/Shaping`, the preview in `client/SculptGhost`. World data
`primordia_shaping`. Server setting `townShaping`. All numbers are ours. Tests: `CivTests.shaping`, and in `TownGameTests`
`shapersHallShapesTheTownsOwnGround` and `shapersHallPaysForATunnel`.

- **The Hall** is a town building: 120 materials and 2,000 credits, one a town, from Town size.
- **The Shaper's Stake** (an iron ingot over two sticks) marks two corners, 16 by 16 at most. Sneak-use picks the work: Level (to the first
  corner's height; ground more than 12 off stays), Smooth, Raise by 1 to 4, Lower by 1 to 4. What will change is drawn
  see-through while the stake is held, and the price is said. Use in the air orders it. Only the leader or a steward can.
- **Price**: 1 material for 8 blocks moved, paid at once. Columns that can't be touched aren't counted.
- **The crew**: the Earthworks citizens shape 64 columns each at dawn, before any road work, on a day a member is on. The
  ground moves when that land is loaded, 10 columns at a time.
- **One order a day** for each town, and one under way at a time.
- **What stays**: all a ship must leave alone (anything but bare ground, block entities, nests, what the world generated, ore,
  ground by water that could run off the town's land), and all land but the town's own claim. The town's square, streets,
  building plots and roads stay too. Each column is checked again just before it moves, so what was built since the
  order stays. Where somebody stands the crew comes back, and gives up after 5 minutes.
- At home nothing remembers who placed a block, so dirt or stone a player put on the town's land counts as ground, as it does for a
  ship. Only the leader and stewards can order there.
- **Tunnels**: with the Hall, a road stopped at a hill can be paid for at its Road Marker (`docs/roads.md`).
