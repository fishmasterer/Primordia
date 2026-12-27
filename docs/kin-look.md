# What kin wear

A tribe's people show on their bodies what they do, how good they are at it, and whether the tribe is at arms. A look only: it
changes no number.

Code: `core/look/Dress` (what someone wears, packed in one synced number on the creature), `core/look/DressPainter` (paint and
cloth), `core/look/KinWear` (worn pieces, and how a tool is held), `neoforge/tribe/KinDress` (who wears what),
`neoforge/client/TroopLooks` (drawing it). Pictures without the game: `src/test/.../KinLineUp`.

| Job | Paint | Cloth | Worn |
| --- | --- | --- | --- |
| Gatherer | Rows of seeds on the flank | Straw sash, cape of leaves | Basket on the back |
| Hunter | Claw marks, a mask over the eyes | Pelt over the shoulders | Quiver |
| Builder | A hand on each haunch | Leather harness and bib | Roll of tools |
| Guard | Chevrons, a bar down the face | Studded hide | A shield on each flank |
| Trader | Points on the cheek | Striped blanket | Packs and a bedroll |
| Healer | Rings within rings | Pale shawl | Bundles of herbs |
| Rival chief | Bands over the head | Cloak edged in bone | Feather mantle |

Anyone between jobs, or in a job with no clothes of its own, wears a plain band in the tribe's colour.

- **Any shape.** Paint and cloth are worked out for each pixel from where it lies on the body: how far back, how far down, how far
  round. Cloth is the body's own boxes again, a little larger. Worn pieces are parts seated as any part is. Nothing is made for one species.
- **Colours.** The tribe's colour is the second colour of its hide, a rival's the colour its camp flies. Paint is the tribe's
  colour where it stands out on that hide, or else chalk, red earth, woad, yellow or soot.
- **Marks of skill.** One feather after a day's practice at the job, a string of teeth too when practised, three feathers for a
  veteran (`KinTalent.marks`). Kin training counts for the same marks, so there is one thing to read; its old crest and cheek
  paint are only drawn on those who wear nothing.
- **War paint.** Soot over the eyes and red claws on the shoulder, while raiders are on their way or here, the alarm has sounded, or
  the chief has called everyone to Rally or Defend. Rival raiders and allies who come to help always wear it.
- **A town's people** wear the town's clothes instead. A creature that leaves its tribe leaves its clothes too.
- **Tools** (`tools/art/make_tribe_tools.py`) are sculpted item models; in a slot they are still the flat picture. A tool someone
  already wears, such as the gatherer's basket, isn't drawn a second time.
- **Cost.** A new set of clothes takes about 15 ms to paint, so they are made one at a time, a few frames apart; everyone keeps
  what they had on until then.
