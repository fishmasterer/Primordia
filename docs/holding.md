# Holding things

How any body holds Minecraft's items. All of it is drawing: nothing here changes what an item does.

- **Where** (`core/look/Grasp`): the right and left fist, the bite and the left flank, read off the drawn mesh in the pose it is drawn in. The place of a fist in
  a hand comes from the arm's own model (the `hand` bone and its `grip_*` fingers), so new arms need no numbers. It travels with the boxes in `MeshLod.Posed`.
- **How** (`core/look/ItemHold`): each kind of item has a grip point, a way up and a size. Tools stand in a fist and lie across the jaws, buckets hang from their handle,
  blocks are carried under the paw. A body without arms has its main item in its jaws and the other one at its flank; a shield always goes to the flank.
- **Which kind** (`client/HeldItems.kind`): from the item's class, or from how its flat picture leans in a player's hand, so other mods' tools work. An item with a
  shape of its own is held as its model asks, upright.
- **The fist** (`core/look/Fist`): a handle goes across the palm. The hand is turned thumb up (`FightPose.Ch.HAFT`, `HAFT_LEFT`, set by `HeldItems.closed`), and each finger
  bends at each of its joints until it lies against the handle. It is worked out from the arm's model, so a new arm needs a `hand` bone, fingers `grip_0_0`,
  `grip_0_1`... with a bone for each joint, and a thumb `grip_9_0` if it has one. An arm may say it itself: a bone `hold` at the middle
  of the handle, and a clip `hold` that shuts the fingers. A hand without fingers has the handle right through it.
- **Afloat**: an arm whose model has a bone `float` on its palm (the ender arms) never closes on a thing. It hangs in the air before the open hand, as far off as it takes
  to clear the palm (`ItemHold.afloat`), and the arm keeps its own stance.
- A tool turns with the fist, so it follows the forearm in a blow.
- **Fingers**: `FightPose.Ch.GRIP` and `GRIP_LEFT` shut a hand: `BodyMesher.HELD` is how far.
- A tribe's sculpted tools are still placed by `ToolHold`, now from the drawn hand.

Pictures without the game: `HoldSheet` (bodies by items). Tests: `HoldingTests`.

## The off hand

Only a body with two arms has one (`form/OffHand`, `CompanionRules.hands`): what gets into the off hand of any other creature goes back into its inventory, or drops if
that is full. A player without a creature's body keeps theirs.

## Using it

`core/anim/HandMoves` has a keyed `Clip` for each thing a player's creature does with what it holds, and `client/UsesHands` picks it: pickaxe, axe, shovel, a blade's two
blows, placing, throwing, a spear held to throw, bow, crossbow, shield, eating, drinking and a spyglass or horn. One arm works and the other only balances, but for a bow
and a crossbow; the body leads and the hand comes last. A body without arms does each with its jaws, its neck and its weight, and turns the flank its shield is slung at.
`Grasp.toMouth` finds how an arm reaches the mouth. Channel `OWN` switches the plain swing off meanwhile. `ActFilm` draws them with no game running.

## Pincers

A pincer has small things, blocks and buckets between its two tips (`PINCH`, `ItemHold.pinched`, `Fist.tips`), its hand unturned, so that the open claw shows. What has a
handle goes crosswise between its jaws, as in a fist.
