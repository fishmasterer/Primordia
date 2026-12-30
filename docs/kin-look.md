# What kin wear

A tribe's people show on their bodies what they do, how good they are at it, and whether the tribe is at arms. A look only: it
changes no number.

Code: `core/look/Dress` (what someone wears, packed in one synced number on the creature), `core/look/DressPainter` (paint and
cloth), `core/look/KinWear` (worn pieces), `core/look/ToolHold` (how a tool is held), `neoforge/tribe/KinDress` (who wears what),
`neoforge/client/TroopLooks` (drawing it). Pictures without the game: `src/test/.../KinLineUp`.

| Job | Paint | Cloth | Worn |
| --- | --- | --- | --- |
| Gatherer | Rows of seeds on the flank | Straw sash, cape of leaves | Basket on the back |
| Hunter | Claw marks, a mask over the eyes | Pelt over the shoulders | Quiver |
| Builder | A hand on each haunch | Leather harness and bib | Roll of tools |
| Guard | Chevrons, a bar down the face | Studded hide | A shield on each flank |
| Trader | Points on the cheek | Striped blanket | Packs and a bedroll |
| Healer | Rings within rings | Pale shawl | Bundles of herbs |
| Lord on the roads | None | Long cloak in a quieter shade of the side's colour | A clasp at the chest |
| Ruler | None | The same cloak | A clasp and a gold crown |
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
  the chief has called everyone to Follow, Charge or Hold. Rival raiders and allies who come to help always wear it.
- **A town's people** wear the town's clothes instead. A creature that leaves its tribe leaves its clothes too.
- **Tools** (`tools/art/make_tribe_tools.py`) are sculpted item models; in a slot they are still the flat picture. A tool someone
  already wears, such as the gatherer's basket, isn't drawn a second time.
- **How a tool is held** (`core/look/ToolHold`, `./gradlew toolHoldTests`) is found once for each body, so that nothing goes through a head or before the eyes. A
  hand leans the shaft to the side that is free. Jaws have it crosswise before the snout, and stand it up only while they work with it. A chief without hands
  has the staff upright at the shoulder. Other items in the jaws are crosswise too.
- **Cloaks** (`core/anim/Cloak`) are the one cloth that moves: cut once for each body, then laid over its back and hung round its flanks in
  84 thin pieces that sway as it walks. Seen from far away it is 16 pieces that hang still. A governor wears none; a ruler wears it at the bell and at the bargaining table (`Hall`).
  Look at them, and what they cost a frame, with `-Pshots=lords`.
- **A leader's own look** (`Dress.leader`) comes from one number: shade of hide, markings, build, size, and horns, a scar over one eye or
  neither. It travels in the dress, so nothing else is sent. An heir (`Dress.heir`) keeps the hide and the back of who came before.
- **Cost.** A new set of clothes takes about 15 ms to paint, so they are made one at a time, a few frames apart; everyone keeps
  what they had on until then.

## Faces, knacks and stories

- **Faces.** Every kin has the tribe's body, so a face is added from its id (`Dress.face`): one of seven markings, a pattern on the
  back, a keepsake, a shade of hide and a size from 0.92 to 1.08. The game client works it out alone, so nothing is sent or
  saved, and it never changes. A rival tribe's members share eight faces. The size is only drawn: the body is as strong as it was.
- **A knack** is the job a kin is born good at (`KinTalent.gift`), told in one line: "Good eye: builds faster". Skill
  changes nothing yet for healers, traders and criers, so theirs only says what they were born to ("Steady hands: a born healer"). What it is poor at
  still counts and is not told. A trade learnt in a town is named as "Gifted ...".
- **A story** (`core/tribe/KinStory`, `neoforge/tribe/KinStories`) holds up to three deeds with the day of each. A greater deed takes
  the place of the least. Saved in `primordia_kin_stories` by the creature's id alone, so a hero keeps theirs; forgotten
  when the creature dies. To tell a new deed, add a `Kind` with its greatness, a line under `primordia.kin.deed`, and call
  `KinStories.tell`.
- **The Kin page** (`client/KinScreen`, `neoforge/tribe/KinPage`) puts it all together. The view closes in on that kin where it stands, or by
  the fire when that place shows too little (`CampShots.close`). It stands still for the picture while the page is open. The words tell what it is doing, its marks of skill as feathers
  with the days to the next, its knack and its story. Picking a job gives it that job for good, and picking the same again lets it
  choose. A companion can be sent to the pack; a hero can be made once the tribe is a town. The arrows and the wheel go to the next kin.

| Deed | Told when |
| --- | --- |
| Hatched, joined | A kin hatches at the Totem, or a companion moves in |
| Won over | One of a rival's people joins after their tribe is won |
| Named weapon | The tenth hunt |
| Caught a thief | It strikes a rival's food thief |
| Held the camp | A guard who is alive at the camp when raiders are beaten off |
| Master | Five days of practice at one job |
| Beat a raider, beat a chief | It strikes the last blow |
| Became a hero, won a battle, made governor | A town's hero (`civ/hero`): made one, with an army that wins, given a place to govern |

## Kin at work

Every job done in one place has a move of its own (`WorkMoves`), so that it can be told from afar: fishing (with a second one for the catch), harvesting, hammering, hewing, drumming, crafting, watering, seeing to a fire, healing, lifting a load, drill, waving a sign, handing goods over, and laying a road.
A move is a loop of poses laid over the walk. It lands on one tick, when the client throws up the splash or the bits (`WorkFx`). A tool is tipped by the pose (`TOOL`), and one in a hand is aimed the way the body faces (`AIM`).
The server only sets the `Activity` (`CreatureEntity.workAt`). Whoever picks something up waits a moment while it bends down (`CreatureEntity.lift`).
`KinWorkFilm` in the tests draws them with no game running, and `./gradlew workMoveTests` checks that they loop and never snap.
