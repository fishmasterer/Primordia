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
- **A glow that breathes**, flares when the body is hurt or strikes, and gives real light from the parts that glow ([Glow light](elements.md#glow-light)).
- **Shade where parts meet**: under a jaw, behind a leg, round the foot of a spike.
- **Living eyes**: the highlight sits on the side the sun or moon is on, pupils go wide in the dark, and at night an open eye that
  looks your way shines back from 3 to 40 blocks off.
- **Grass, flowers, bushes, saplings, crops and seagrass that bend** out of a body's way and swing back. A plant has four stems that are
  pushed one by one (`PlantLean`), and its pictures are cut into blades that bend over from the root (`PlantBend`), so it parts round a
  body and never tilts as one flat sheet. Bushes give way less than grass, and seagrass is slow to rise.
- **Plants that stand in the view's way thin out and lean aside** (`LivePlants.clearView`), on your own screen only: in first person what stands
  higher than your eyes within 3 blocks of them, all but gone within 1.7; from behind, what stands between the camera and your body, less and
  less of it toward the body. A small body in tall grass sees where it goes and is as well hidden from others as before.
  They are drawn after the chests and signs and leave no mark in the depth, so nothing behind them is hidden.
- **From behind a small body the view stands over its back** (`client/SmallView`): up to a block higher than the game's own for the lowest eyes,
  and as the game's from eyes 1.5 blocks up. Never into a block.
- **Rearing up to look** (`core/anim/Lookout`, `form/Lookouts`): hold Rear up (Caps Lock, a button on the phone) and any body on land goes up on
  its hind legs, front feet tucked in, and sways there, its head level and turning with the view; two legs stretch up on their toes, and no legs lift the front as a snake does. The eyes
  really are higher, by what the body gives and the room over it, to 2.6 blocks at most. It walks at 0.4 of its pace like that. A blow, a
  jump, a sprint, sneaking or water brings it down. Everyone near sees it. `./gradlew lookoutPreview` draws it on eight builds of body.
- **Giants** (2.2 blocks wide and up) shake the view a little and bring leaves down.

- **Effects of the mod's own** in place of the game's hearts, stars and puffs: bonds, notes in the singer's colour, threats, claw arcs,
  and blows that knock off fur, feathers, scales or shell in the body's colours. Breath shows in the cold, sleepers blow bubbles,
  hunters drool, flies circle the badly hurt, eggs leave shell, and DNA that is won flies to the player.
- **Marks on the ground before a heavy blow**, filling up until it lands: pale when it can be blocked, red when it can't. Only for
  creatures that aren't yours, and not on battlefields.
- **Air that suits the land**: gold savanna mornings, haze over deserts and jungles, and a sky that goes with them.
- **Small life**: insects by day, fireflies on warm nights, seeds on the wind, flocks of birds overhead and shoals under the water.
- **Herds on the horizon**, from 100 blocks off, of the species that live in that land. They are a sight only, and can't be reached.
- **Land that is lived on**: bare earth round a wild nest, a winding path from it to the nearest water within 40 blocks, claw marks on trees at
  the edge of the herd's ground, and bones for 20 minutes where a creature died.

### Staged moments

| Moment | When | What |
| --- | --- | --- |
| A new body | The editor shuts and the body has changed | The view goes round in front while bits in the old colours fall off. The only one that takes the controls; hold Jump to skip |
| A species | The first look at a wild one, within 24 blocks | The view eases toward it and its name writes itself |
| An alpha, an apex | The first look, within 24 or 40 blocks | The view sinks, it roars, the grass blows flat and the edges of the screen darken |
| A new evolution level | As it is reached | Light gathers at the head and the world brightens |
| Lying downed | All the while | The world goes grey and quiet |

They take 3 to 5 seconds the first time in a world and 1.6 after, without moving the view. None but the apex's begins in a fight or within 5
seconds of a blow, and a blow ends them. `stagedMoments` in the client's settings makes them all short or turns them off, with the ship's opening.
In a place too tight for the view, a new body gets the short one.

The setting is `creatureGraphics` in the client's settings: RICH (the default) or PLAIN, which has the game's round shadows and none
of this. It changes at once. The game's own settings hold too: Entity Shadows turns the shadows off, and
Particles thins out or stops the specks. Under an Iris shader pack the pack's own shadows are used.

## How it works

Everything is worked out on each client from where a body is now. Nothing is sent, nothing is saved, no block is changed and there
are no shaders of the mod's own. The one exception is where far herds stand, which the server tells. A body that swims free has no shadow, prints or dust.

`CreatureRenderer` hands each body it has drawn to `client/ground/Grounding.body`. The shadows, prints and light are drawn together
after all entities. What needs no Minecraft is in `core/ground` and is tested by `./gradlew groundTests`, and `core/look/LivingSkin` by `./gradlew livingSkinTests`.

| Part | Where | How |
| --- | --- | --- |
| Shadow | `ShadowMask`, `SunSlant` | The body's boxes are thrown on a grid of pixels along the light; each block's top takes its piece as a few rectangles |
| Prints, rings | `FootStamp`, `Prints` | One square each from a sheet made at start: 6 kinds of foot, 5 sizes, 16 headings. The newest 700 are kept |
| On the hide | `BodyMarks`, `Coat` | The faces that look at the camera are drawn once more over the body, at the same depth |
| Shade, eyes | `core/look/LivingSkin` | Painted into a design's atlas once, from how it stands at rest (about 3 ms for each new design, 10 with very many parts). The highlight is one pixel drawn where the light is |
| Plants | `PlantLean`, `LivePlants` | Plants near a body are left out of the land's mesh and drawn by themselves until they stand still |
| Specks | `Motes`, `MoteParticle` | The server sends a `Motes` kind as it would one of the game's; a client at PLAIN shows the game's own instead (`Motes.plain`). What bodies give off and the marks are in `BodyEffects`. The mod's own particles, 400 at most. `tools/art/make_motes.py` draws them |

### The air, small life and far herds

Only in the overworld, and only at RICH. `core/air` and `core/wild/FarHerds` hold what needs no Minecraft (`./gradlew homeAirTests`).

| Part | Where | How |
| --- | --- | --- |
| Colour of the air | `HomeAir`, `Air`, `ClientLevelMixin` | Each kind of land tints the sky and haze by the hour |
| Insects, fireflies, seeds | `SmallLife` | `Motes` round the camera, which are left out first when many are alive |
| Birds and fish | `Flock`, `Flocks` | Worked out from the time and place, so no entity stands behind them |
| Far herds | `FarHerds`, `FarHerdSender`, `FarHerdsClient` | See below |

Real wild creatures live only within about 96 blocks of a player. The herds seen from 100 blocks on are figures that show which
wild species lives in that land: they can't be reached, hunted or counted, and shrink away before anybody gets there. The world's hashed seed
(the one clients have anyway) and the time say where each herd is, so nothing is saved. Every 2 seconds the server works out the herds near each player, in loaded
open land only (none within `FarHerds.REACH` of a city, castle, camp or claimed town: figures stand on whatever is highest, roofs included), and sends the list (`FarHerdsPayload`: a design's key, a place, a count and a seed for each, 12 herds at most) if it has
changed. The client works out every member's place and step from that, 60 figures at most. They are drawn 1.6 to 2.6 times life
size, as they could not be told from the grass otherwise. With mob spawning off there are none.

### Worn land

`WornLand` draws it over the blocks and changes none. Each client finds the wild nests in the chunks it has, and works their paths and marked
trees out from them (`core/ground/Trail`), again every 20 seconds as more land loads. A mark goes when its block does. A path is one square for each block, cut from a
picture of worn ground in four steps. Bones are only those of deaths this client saw, and at one nest in three.

### How moments start

`client/moment/StagedMoments` starts each from what this client knows already, so the server sends nothing for them. `core/moment/Staged`
has their curves (`./gradlew momentTests`), and `MomentPlayer` plays them (`docs/opening.md`). What was seen in which world is in the client's
own settings (`momentsSeen`), as numbers made from the world's place and the thing. `./gradlew runClient -Pshots=moments` starts each as in play and takes pictures.

## What it may cost

1.5 ms of a frame with 40 creatures in view. `./gradlew runClient -Pshots=ground` logs the cost of each scene and takes each with
the setting at RICH and at PLAIN (`SHOT_ONLY=mud,crowd` for some of them). It was 1.1 ms for 40 on 27 Dec 2026, drawn without a
graphics card. Set `LP_NUM_THREADS=2` on such a computer, or the drawing takes every core and the figure jumps about by half. What keeps it there:

- Shadows are made anew each frame only within 6 blocks. The others wait a few ticks and at most 6 are made in a frame;
  with more to make, all wait longer, so that each body gets its turn.
- All coats are drawn in one go after the bodies: changing buffers for each body cost more than the coats.
- From 14 blocks a shadow's pixels are twice as big, and dust and scratches are left out.
- A far figure is one ready-made mesh for each pose of its design, with no parts of its own to work out.
- Plants bend within 16 blocks of the camera, at most 160 at a time. Only those that lean are cut into blades, finer within 5 blocks.

## Finer parts

Sky, 27 Dec 2026: "why cant our creatures and parts look as good as the apexes?" The answer is drawn by
`tools/art/redesign/fine.py` and the `fine_` files beside it: ten mouths, five pairs of eyes, 29 legs, all 24 bodies of the home
planet, and the horns, brow ridges, back ridge, cowl, frill, crest, back sail, tail blade, tail fan and holding paw.

- **Finer**: `"primordia:grain": 1.5` in a part's `geo.json` says its numbers count the sheet's pixels, at one and a half to a pixel of
  the body. `GeoModel.Cube.size` is the size in the world and `px` the size on the sheet. A part without it is drawn as ever.
- **Irises**: white in a mask is the iris, coloured by the creature's seed from those that stand out against its hide
  (`PartArt.iris`). A pupil must stay `1E1B26` and its highlight `F0F0F0`: `LivingSkin` finds them by colour.
- **Shadows** of reds, oranges and browns go to a deeper brown, not to wine (`Ramp`).
- **Wild species** have their muzzle, legs and tail end sized to their body (`WildDesigns.fitted`), which changes no stat. Creatures
  that are already in a world keep the shape they were made with.
- **Head pieces** (horns, frills, crests) stand on the skull: `CreatureLook.onHide` passes over hair painted on flat planes.
- **What Sky turned down** (27 Dec 2026): sticks and bars that run out past a fan, thin fingers, stacked slabs at an ankle, a sail with a
  comb for an edge, and a crest that lies flat and is the same colour as the fur. A frill stands up and is paler than the body.
- **Small living eyes** (`LivingEye`): Sky turned down painted eyes ("creepy and soulless") and picked these from four designs on 27 Dec
  2026. A white, a dark pupil in a thin iris that slides over it, and lids of the creature's own hide. All of it follows from the time and the
  creature's seed: it blinks, glances about and looks at whoever stands close before it, and its lids show its mood. A part has them when its
  model holds the bones `iris`, `pupil`, `lid`, `lid_line` and `lid_low` (`living_eye` in `fine.py`). All eyes but the fly's
  have them. `big_eye` in `fine_eyes.py` makes those with an iris of their own drawing: one as wide as the eye fills it and stays while the pupil moves,
  a pupil may be a bar, a slit or several cubes, and `lash` rides on the upper lid. Sky picked 14 of 16 on 31 Dec 2026 and turned down the
  cuttlefish's wavy pupil and a fly's eye of chequered facets with a spot. Those two went in redrawn: one solid drooping pupil, and a smooth glossy dome.
- **Feet** (`fine_feet.py`; Sky, 31 Dec 2026): a few big smooth shapes in proportion to the leg. A first paw was "too polygonal compared to the rest of the body", the next "so chonky".
  Toes are bones (`toe`, `prop` and the like) that `core/look/FootMotion` moves by where the foot is in its step (`core/anim/Tread`): they lift, spread and push off, webs open in water, talons
  close in the air. No box of a foot goes under the ground while it is down. `toe_joints.py` gave toes to the older feet without changing how they look.
- **Parts of wild species** come from the list of the release their world was begun in (`WildPool`, `WildLooks`), so a new part never changes
  the animals of a world already being played. A new part for wild life goes on the newest list while that release is not out (then write
  `wild-species-<release>.txt` anew with `WildPoolTests print new`); once it is out, it needs a list and a number of its own.
  Body plans are held back the same way: 0.50.0's third list (`WildPool.THIRD`, wild looks number 3) has no new part, but deals four more plans
  after the first twelve (`BodyPlan.FIRST`, `WildPool.plans()`): `stinger`, `rearer`, `humpback` and `tyrant`. Nothing was modelled for them (Sky,
  1 Jan 2027: "it should be using parts we already have"): each wears bodies the older plans have (`WildDesigns.CAST`) on a spine of another shape,
  and keeps its pose when it must shrink. A new plan goes at the end of `BodyPlan.ALL` with the list that brings it.
  `WildPoolTests print new new` prints the third list's numbers.
  Worlds already being played get it on newcomers, species added beside their own (`docs/habitats.md`).
- **Eyes of wild species** are of their kind of animal (`WildDesigns.eyed`): owl and hawk eyes on birds, frog eyes on amphibians. A new eye goes into
  `EYES` there. One animal in 150 is born with another kind's eyes (`WildDesigns.oddEyed`, Sky, 1 Jan 2027: "a very rare occurrence"); its species keeps its own.
- **Iris colours** are an animal's ambers, browns, greens and greys. The eyes that are mostly iris (a bone `hues`) have fuller ones too: blue, jade, violet, red.
- **Starter faces**: the Basic mouth is drawn anew for each of the 24 home bodies (`fine_faces.py`, art `mouth_basic_home_<body>`), a beak on a bird, jaws on an
  ant. It stays one part with one set of stats; `core/look/HomeFace` picks the drawing, and any other mouth takes the face's place.
- **Mouths grown from faces** (`fine_jaws.py`): Long bill, Duck bill, Horned beak, River jaws, Stag jaws, Wide gape and Tube snout, for any body. Wild species
  don't wear them (`WildDesigns.settled`), so those of a world that is being played stay as they are.
- **Mouths of other stars, and the Snuffler snout** (`fine_soft_mouths.py`): a nibbler, an ape's muzzle, a trunk, feelers, a grin and a petal bud, and a sniffer's
  snout from jungle fossils or from breeding two sniffers. A mouth keeps low beside the nose, so that the eyes look over it.
- **Eating**: a mouth with a clip `eat` in its `anim.json` eats in its own way. The clip's bone `head` turns the whole head: x up, y to the right, z a tilt.
- **Hides and shells** (`fine_hides.py`) are drawn in rows, bones `row0`, `row1` ... from the head back. `CreatureLook.drape` lays each row on the back at its
  own place, as wide as the body is there, so a hide bends with the body and breathes with it (`HideMotion`). It stays between the root of the tail and the shoulders
  (`HIDE_FROM`, `HIDE_TO`) wherever it is put, and is drawn in on a short trunk, so the neck is bare. Sky picked them on 31 Dec 2026. A shell that sits on
  the back like a saddle, or is one pale colour whatever the creature's, was turned down.
- **Power organs** (`fine_organs.py`) can sit anywhere: `OrganSeat` puts one on the box of the body, the head, the tail or a limb that is nearest, draws it no wider
  than that, and it goes with that box. `OrganMotion` fills it before the blow, by its bones' names. Levels 2 and 3 have more pieces and are no bigger. Sky turned down
  big machines that only fit on the back, and round swellings ("Looking like warts"), on 31 Dec 2026.
- After `fine.py`, run `tools/art/make_tiers.py` with the parts' names for their levels 2 and 3.

## The coat every creature wears

Sky, 29 Dec 2026, on four art styles taken from popular mods: "let's go with conblemon's style". `core/look/CleanCoat` paints it, from our own art, over the
finished sheet of every creature but the small swimmers of the sea, which wait for a new shape.

- Which of the three colours a texel has, its lines and its markings stay as drawn. Its shade is worked out anew from where it is on the body at rest: soft
  patches in half steps, lighter tops, darker feet and spine, a dark line round fins and leaves. So the shading runs on from box to box, and hardly any speckle is left.
- Colours come out fuller and brighter than picked, but keep their hue. A neon green is held back so that it doesn't glare.
- Eyes, lids and what no box shows at rest keep the shades they were drawn in. Pupils, highlights, teeth and claws are fixed as before.
- `LivingSkin`'s corner shading and all light effects go on top. A design takes 2 to 3 ms more to make, once, when it is first seen.

## Coat patterns

Sky, 31 Dec 2026: "How about body patterns?" and "lets have tiers of rarity of patterns too. the player can also unlock them by befriending a creature with such patterns".
`core/look/CoatPattern` draws them, inside `CleanCoat`, from where a texel is on the body at rest, so a marking runs on over the neck, legs and tail in any three
colours. A sculpted hide in the body colour takes the pattern by itself. Eyes, teeth and claws never do. Before this, most patterns didn't show on sculpted bodies.

| Tier | Patterns | Who may wear them |
| --- | --- | --- |
| Common | Plain, stripes, spots | Everybody, from the start |
| Common | Dark back, pale belly, saddle, ridge, mottled, banded tail, speckles, brindle, streaks, chevrons, blots, cape, dipped rear, dark socks, dark points, blaze, collar, back line, side line, striped legs, frosted back | Whoever learnt them |
| Uncommon | Bands, long lines, dapples, patches, belt, marbled, diamonds | Whoever learnt them |
| Rare | Rosettes, giraffe patches, scales, mask and socks, cheetah | Whoever learnt them |
| Very rare | Warning rings, eyespots, glow spots | Whoever learnt them |

- Sky, 1 Jan 2027: "don't make them open from the start, at most 3 open from the start". A body keeps the pattern it has on, and a player who changes it in the
  editor keeps the old one as learnt. Colour schemes give their colours without a pattern that isn't learnt.
- `core/genome/CoatPatterns` holds the tiers. Learnt ones are saved with a player's unlocked parts as `pattern:<kind>`. `GenomeValidator` refuses one that isn't
  learnt, unless the body wore it already. The editor lets you try any on, and says how to get it.
- **Learning one:** `Progression.learnPattern`, for befriending a creature that wears it, being taken in by its herd, or bonding with its species (Allied or Dominated).
- **Wild species:** `core/wild/WildPatterns.wear` marks a design as it is made, by its kind of animal, its land and its own number. The tier is drawn first, with
  `BucketOdds.DEFAULT` (60, 30, 8.5 and 1.5 in 100). It works in worlds already begun. Creatures already there keep the coat they were saved with. Glow spots
  are only on natives of other planets. A creature's coat, if it is one to be learnt, is on its look label.
- **Not alike** (Sky, 1 Jan 2027: "We need more variety, especially commons"): a wild coat ("calm_spots") differs by species, from its number: the size of the
  marks, pale ones for dark, and a second small marking. An animal is one of four of its species ("calm_spots~2", `CoatPatterns.individual`), given as it spawns:
  its marks sit elsewhere and its base colour is another shade. `ColourMorph` still tints herds on top. A player's design has neither. The lists in `WildPatterns`
  may not change after 0.49.0 without a way for older worlds to keep their picks.
- Tests: `coatPatternTests`, and `befriendingTeachesACoatPattern` in the game.

## Standing on the ground

All of a body shows over the ground, whatever its shape (Sky, 27 Dec 2026: "half of the body is in the water"). `CreatureRig` lays a body with no legs on the
lowest point of its spine, and keeps it there while it breathes, slithers or lies low. Heads, tails and parts are bigger than the spine knows of, so
`CreatureLook.lift` measures the drawn boxes at rest and says how much higher the body has to be. Whoever draws a creature passes it to `CreatureRig.pose`,
so new art needs nothing done for it. The legs of a raised body are drawn that much longer, so its feet stay on the ground on the flat and on slopes
(Sky, 28 Dec 2026: "that dude walking on air"). In the editor's sea a body with no legs hangs a little over the sand. `GroundedBodyTests` tries hundreds of designs.

## Out of walls and ledges

A body beside a wall or a ledge is drawn a little off its place, so that it isn't inside the blocks (Sky, 28 Dec 2026: "why he clipping through
the ground?"). The game's hitboxes are square and slim, and a long body's head, tail and legs reach out of them. Hitboxes stay as they are: a box as
long as the body would get stuck in every gap. `core/anim/KeepClear` takes the design's outline as it is drawn at rest and picks the shortest way that
leaves the least of it in blocks, never further than the body reaches past its hitbox (1 block at most, times its scale), never through a wall and never
out over a cliff. `client/ClearOfWalls` asks it for creatures within 40 blocks, every 3 ticks while they move and every 10 while they stand, and the body
glides there. Its feet, shadow and light go with it. Only the picture moves: ways, blows and clicks go by the hitbox.

Left out: anyone ridden or riding, gliding, hanging, burrowed or on a battlefield, and players' own bodies. One that goes down stays where it was drawn. A foot that
is inside a wall all the same stays level with the others (`LevelGround`). `KeepClearTests` stands wild species in every direction by a wall, a ledge, in a corner and on a
hillside; `KeepClearPreview` draws them before and after.

## Parts from Minecraft's mobs

A mob you would know anywhere teaches a part of its own (`"unlock": {"type": "mob", "mob": "minecraft:fox"}`), drawn in `tools/art/redesign/fine_mobs.py`
and `fine_beasts.py` and moved by `core/look/MobPieces.java` and `BeastPieces.java`. Its own part comes before the ones it shares with others (`MobParts.ownFirst`), and breeding two of a gentle kind
teaches it for sure (`MobParts.bred`). `MobBalanceTests` compares each with every other part at tier I. A new one fails the tests if:

- another part, or two others together, give the same or more for the same price and complexity;
- it gives the same or more than a part that was worth having, for the same price or less;
- it buys more of any stat per point of complexity than today's best detail or body part, since those can be stacked.

A part's glow is added to its own colour, so a pale part needs a faint one (alpha 20 to 40). The Breeze coil's was 150 to 190 and it showed as flat white patches.

## Necks

Each kind of home body has a neck of its own (`Neck`): how long, how steep, how bent and how thick. Heavy bodies, shells, toads and insects have short ones or none, hunters' just clear the shoulders, and grazers, deer and tall birds hold their heads high. Each species' is up to 15% longer or shorter than its kind's, by its id. It is read from the body when a creature is drawn and never saved.

- The body's size, hitbox, eye height and seat go by `CreatureRig.bodyPoint`, as if the head sat at the spine's end. Only what is drawn goes by `spinePoint`.
- An arm is carried in a stance of its own (`core/look/ArmStance`): one for every day and one for when the creature is roused (`FightPose.Ch.ROUSED`, eased in `CreatureEntity`). The stance gives way to a blow, to whatever is in the hand and to a job such as mining or eating. The eleven plain arms are drawn by `tools/art/redesign/fine_arms.py`: one bold shape each, with a bone for every finger joint (`grip_N_K`) so that a fist closes round a handle.
- Parts between 0.74 and 0.84 of the spine stand on the neck and turn with it; from 0.84 they ride the head. Arms are held at 0.75 at most (`CreatureRig.armSeg`), and hides stop at the shoulders.
- The head is out of the hitbox, so `CreatureEntity.headBox` is what a blow or a shot at it hits (`HeadHitMixin`). It is where the head is at rest: it doesn't follow a head that is down to eat.
