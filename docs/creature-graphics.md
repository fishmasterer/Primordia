# Creatures in the world

What ties a creature's body to the place it is in. Sky, 27 Dec 2026: "is there a thread working on actually improving the
creature stage graphics too? Not just the creature editor".

## What a player sees

- **A shadow of its own shape**, in the ground's own pixels: long in the evening, straight under it at noon, soft under trees and
  in rain. It bends over steps. Players with a creature body have one too.
- **Footprints** in sand, snow and mud, and in bare earth in the rain. The kind of foot, its size and its heading show. They fade
  over a minute, sooner in the rain, and go when their block does.
- **Dust, snow, mud and grit** from each footfall. A small body has to run to raise any; a big one does it at a walk.
- **Rings and splashes** in shallow water, and silt on the bed under deep water.
- **Hides that show where they have been**: dark and dripping from water or rain, mud to the knees, dust from sand, snow on the
  back, and scratches on a body that has lost more than a quarter of its health. Water washes the rest off.
- **A glow that breathes**, flares when the body is hurt or strikes, and lights the ground round it at night.
- **Shade where parts meet**: under a jaw, behind a leg, round the foot of a spike.
- **Living eyes**: the highlight sits on the side the sun or moon is on, pupils go wide in the dark, and at night an open eye that
  looks your way shines back from 3 to 40 blocks off.
- **Grass and flowers that bend** out of a body's way and swing back.
- **Giants** (2.2 blocks wide and up) shake the view a little and bring leaves down.

- **Effects of the mod's own** in place of the game's hearts, stars and puffs: bonds, notes in the singer's colour, threats, claw arcs,
  and blows that knock off fur, feathers, scales or shell in the body's colours. Breath shows in the cold, sleepers blow bubbles,
  hunters drool, flies circle the badly hurt, eggs leave shell, and DNA that is won flies to the player.
- **Marks on the ground before a heavy blow**, filling up until it lands: pale when it can be blocked, red when it can't. Only for
  creatures that aren't yours, and not on battlefields.

The setting is `creatureGraphics` in the client's settings: RICH (the default) or PLAIN, which has the game's round shadows and none
of this. It changes at once. The game's own settings hold too: Entity Shadows turns the shadows off, and
Particles thins out or stops the specks. Under an Iris shader pack the pack's own shadows are used.

## How it works

Everything is worked out on each client from where a body is now. Nothing is sent, nothing is saved, no block is changed and there
are no shaders of the mod's own. A body that swims free has no shadow, prints or dust.

`CreatureRenderer` hands each body it has drawn to `client/ground/Grounding.body`. The shadows, prints and light are drawn together
after all entities. What needs no Minecraft is in `core/ground` and is tested by `./gradlew groundTests`, and `core/look/LivingSkin` by `./gradlew livingSkinTests`.

| Part | Where | How |
| --- | --- | --- |
| Shadow | `ShadowMask`, `SunSlant` | The body's boxes are thrown on a grid of pixels along the light; each block's top takes its piece as a few rectangles |
| Prints, rings | `FootStamp`, `Prints` | One square each from a sheet made at start: 6 kinds of foot, 5 sizes, 16 headings. The newest 700 are kept |
| On the hide | `BodyMarks`, `Coat` | The faces that look at the camera are drawn once more over the body, at the same depth |
| Shade, eyes | `core/look/LivingSkin` | Painted into a design's atlas once, from how it stands at rest (3 to 5 ms for each new design). The highlight is one pixel drawn where the light is |
| Plants | `PlantLean`, `LivePlants` | Plants near a body are left out of the land's mesh and drawn by themselves until they stand still |
| Specks | `Motes`, `MoteParticle` | The server sends a `Motes` kind as it would one of the game's; a client at PLAIN shows the game's own instead (`Motes.plain`). What bodies give off and the marks are in `BodyEffects`. The mod's own particles, 400 at most. `tools/art/make_motes.py` draws them |

## What it may cost

1.5 ms of a frame with 40 creatures in view. `./gradlew runClient -Pshots=ground` logs the cost of each scene and takes each with
the setting at RICH and at PLAIN (`SHOT_ONLY=mud,crowd` for some of them). It was 1.1 ms for 40 on 27 Dec 2026, drawn without a
graphics card. Set `LP_NUM_THREADS=2` on such a computer, or the drawing takes every core and the figure jumps about by half. What keeps it there:

- Shadows are made anew each frame only within 6 blocks. The others wait a few ticks and at most 6 are made in a frame;
  with more to make, all wait longer, so that each body gets its turn.
- All coats are drawn in one go after the bodies: changing buffers for each body cost more than the coats.
- From 14 blocks a shadow's pixels are twice as big, and dust and scratches are left out.
- Plants bend within 16 blocks of the camera, at most 160 at a time.

## Finer parts

Sky, 27 Dec 2026: "why cant our creatures and parts look as good as the apexes?" The first parts of the answer are drawn by
`tools/art/redesign/fine.py`: three mouths, the round eyes, two legs, horns, brow ridges, the back ridge, the cowl, the tail blade and
five home bodies (`kit_home_stalker`, `_newt`, `_glypto`, `_critter`, `_tallneck`).

- **Finer**: `"primordia:grain": 1.5` in a part's `geo.json` says its numbers count the sheet's pixels, at one and a half to a pixel of
  the body. `GeoModel.Cube.size` is the size in the world and `px` the size on the sheet. A part without it is drawn as ever.
- **Irises**: white in a mask is the iris, coloured by the creature's seed from those that stand out against its hide
  (`PartArt.iris`). A pupil must stay `1E1B26` and its highlight `F0F0F0`: `LivingSkin` finds them by colour.
- **Shadows** of reds, oranges and browns go to a deeper brown, not to wine (`Ramp`).
- **Wild species** have their muzzle, legs and tail end sized to their body (`WildDesigns.fitted`), which changes no stat. Creatures
  that are already in a world keep the shape they were made with.
- After `fine.py`, run `tools/art/make_tiers.py` with the parts' names for their levels 2 and 3.
