# Holding and using things

How any body holds Minecraft's items and uses them. All of it is drawing: nothing here changes what an item does.

- **Where** (`core/look/Grasp`): the right and left fist, the bite and the left flank, read off the drawn mesh in the pose it is drawn in. The place of a fist in
  a hand comes from the arm's own model (the `hand` bone and its `grip_*` fingers), so new arms need no numbers. It travels with the boxes in `MeshLod.Posed`.
- **How** (`core/look/ItemHold`): each kind of item has a grip point, a way up and a size. Tools stand in a fist and lie across the jaws, buckets hang from their handle,
  blocks are carried under the paw. A body without arms has its main item in its jaws and the other one at its flank; a shield always goes to the flank.
- **Which kind** (`client/HeldItems.kind`): from the item's class, or from how its flat picture leans in a player's hand, so other mods' tools work. An item with a
  shape of its own is held as its model asks, upright.
- **Use** (`core/anim/HandMoves`): poses laid over the walk for a bow, a crossbow, a shield, a throw, a drink and a look through a spyglass, and for each kind of swing.
  A swing bends or rears to where the player looks. Without arms a shield is turned to the blow with the whole flank.
- **Fingers**: `FightPose.Ch.GRIP` and `GRIP_LEFT` shut a hand; `ArmGrip` has how far.
- A tribe's sculpted tools are still placed by `ToolHold`, now from the drawn hand.

Pictures without the game: `HoldSheet` (bodies by items) and `HoldFilm` (before and now, moving). Tests: `HoldingTests`.
