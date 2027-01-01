# Armour on creatures

Sky, 1 Jan 2027: "we really need to redesign armour on creatures too". Before, every box of the body was drawn again a little bigger in
the armour's texture, ears, horns, frills and fur too, so any armour looked like crumpled foil.

## What a player sees

- **Helmet**: a cap, a brow, cheek plates behind the eyes and a plate down the nose where there is room. Nothing comes over the eyes, and
  ears, horns, crests and manes stick out of it.
- **Chestplate**: plates that lap down the back, a breastplate, a strap under the belly and guards on the front shoulders.
- **Leggings**: plates over the rump, on each thigh and on the knees. A body with no legs has those on its rear only.
- **Boots**: shin guards with a cuff, and a shoe the toes and claws come out of.
- **Each material has its own make** (`Barding.Style`): stitched leather in its dye, chain with a ragged hem, ridged iron, gold with a crown,
  diamond with crystals, netherite with horns and spikes, turtle shell in scutes, and our own Hide with fringe, beads and feathers.
- **Armour trims** colour the rims, crests and spikes. Enchanted armour glints. Another mod's armour is plate in its own colours, or leather if it takes dye.

It is only a look. The client option `showArmour` still hides it. Lords and rulers in cloaks show none, as before.

## How it works

1. `CreatureLook.mesh` notes which of its boxes are the head, chest, hips and each leg's bones, and gives a frame that moves with each (`WearPoints`).
   `MeshLod.Posed` carries them, so far bodies drawn from shared poses wear armour too.
2. `Barding.cut` measures the body once as it stands at rest and makes a piece: a list of boxes, each on one of those frames. Tufts, spines and fins are
   left out of the measuring, so they come through the plates.
3. `BardingPainter` paints every face pixel by pixel, in six tones taken from the armour's own texture (`tones`), so resource packs and mods count.
   It lights a plate first (from above, rounded), then draws the material on it: rings, seams, hair, lozenges, facets, chevrons, scutes. Armour has
   two pixels to one of the body's (`Barding.FINE`), since most plates are four or five body pixels wide. A small plate gets its light and its edge only.
   Sky saw the first paint on 1 Jan 2027: "the texturing is bad". It was flat and pale, with a bright frame round every plate.
4. `client/ArmourRenderer` keeps the cut and painted pieces (by body, slot, material, dye and trim) and only moves them each frame.

`BodyMesher.armour` is the old rough guess at where armour goes. It is not drawn; captain's gear and crowns use it to find a place to sit.

Tests: `./gradlew bardingTests` (every home body, every style: all four pieces, on the body, off the eyes). Pictures: the last two rows of
`./gradlew runClient -Pshots=looks`, also in the release run.
