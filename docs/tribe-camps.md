# Tribe camps anywhere

Players dig their camp into a mountain, hang it on a cliff, set it on a platform or build a dome under water. The Tribe
stage used to find the ground by the highest block of a column, which is the mountaintop there. It now goes by the
floors that can be walked to.

Code: `neoforge/tribe/CampGround` (the rooms), `neoforge/tribe/CampWay` (the way in), `core/tribe/HutRoom` and
`neoforge/tribe/HutRooms` (rooms as huts). Tests: `TribeBaseGameTests` (a camp in each kind of base).

## The rooms

`CampGround.look(level, from, radius)` walks out from a spot over floors a member can stand on: one step up, up to 3
blocks down, through wooden doors, never through water or fire. At most 4,000 spots, nearest first [ours]. Only blocks
are read, so client and server agree. The server keeps a look for 10 seconds (`reach`). A Totem is *covered* with
anything over it but leaves.

| What | Open camp | Covered camp |
| --- | --- | --- |
| Hut spots (gold markers) | As before | On the rooms' floors or carved into the rock beside them, up to 12 blocks over or under the Totem, always with the doorway on such a floor |
| Patrols and scouting | The land's edge, on the surface | The rooms and tunnels, as far as the land's edge |
| Prey | Within 12 blocks up or down | Within 32, but only on ground that can be walked to |

In every camp:

- **Places** round the fire, the Totem and the Larder (`CampGround.place`): the plain ring where it is floor, else the
  nearest free floor. Being right under a place, a floor below, no longer counts as being there (`TribeLife.off`).
- **Food**: with nothing near, gatherers look over all the camp's floors within 48 blocks, however high or deep.
- **Building**: a builder with nowhere to stand goes to a floor near the block, not to the top of the mountain.
- **Ores, calcite, smooth basalt and dripstone** are natural ground that a hut may replace (`primordia:hut_clearable`).
- **A hut whose doorway faces rock** can still be staked under cover; the chief is told.
- **Doors**: members open wooden doors on their way and shut them behind them (`TribeLife.DoorGoal`). One open door is
  narrower than most bodies, so they squeeze through.

## The way in

`CampWay.way` walks backwards from the Totem over the ground a raider can cross, out to 48 blocks and at most 9,000
spots [ours], so every spot it knows also knows the next step to the Totem. The **mouth** is where that way leaves the
cover. Raiders, prowlers and food thieves use it when the Totem is covered; an open camp plays as before.

- **Arriving**: on open ground the way in can be reached from, not on the mountaintop over the camp.
- **Coming in**: along the way, round bends and through wooden doors, which they open. An iron door keeps them out.
- **Fighting**: raiders only go for those they can see, so nobody is chased through rock.
- **Guards**: the first guard holds the mouth; the others hold the Watch Posts or the Totem.
- **A sealed camp**: raiders wait outside and leave when their time is up. They never break blocks, take no food, and
  a raid that never got in pays no DNA.

Creature-stage nest raids (`nest/Raids`) still arrive on the surface.

## Rooms as huts

The chief carves or builds a room and sets a hut's **marker block** down in it. It is that hut at once, for the hut's
usual food, first-build DNA and all.

| Hut | Marker (block tag `primordia:hut_room/<kind>`) |
| --- | --- |
| Den | Straw bed or any bed |
| Larder | Composter |
| Watch Post | Fletching table (by a window: arrows leave from beside it) |
| Mender's Hut | Cauldron or brewing stand |
| Drum Circle | Note block or jukebox |

- **The room**: what can be walked to within 4 blocks of the marker, ended by doors. It needs 9 floor spots under a roof
  (20 for a Drum Circle) and a way to it from the Totem [ours]. Leaves are no roof.
- **One room, one hut**, but two far corners of a great hall can be two huts. The limits per hut hold.
- **Only the chief's blocks count**, on the tribe's land. Sneaking while placing keeps a block plain furniture. In the
  open, in a hut that stands, or past the hut's limit, a marker is a plain block and nothing is said.
- **The room is never touched**: builders don't mend it, raiders can't burn it, packing it up takes no block.
- **Taking the marker away** (or packing the room up) ends the hut, and the chief gets a stake that costs no food. The
  next marker of that kind in a room uses that stake up instead of food.
- Racks, stands and the Smoke Rack are furniture already, so they have no marker. A tribe that is a town follows the
  town's rules instead (docs/in-world-actions.md, "Hand-built buildings count").

# Five rival camps

A tribe's five rivals each have a camp of their own shape (`core/tribe/RivalKind`, `KindCamp`). The land still gives the materials
and the rival its colour. The fire, the Totem behind it and the gap in the fence are where every camp has them.

| Kind | Camp |
| --- | --- |
| Hungry | Huts on stilts over a pond, a jetty, three bare drying racks, a thin fence of reeds. No pond in the Nether |
| Proud | You walk in through a fighting ring. A palisade with skulls, trophy poles, a champion's stand |
| Musical | Two great drums and two small, chimes of bone, banded roofs, painted posts |
| Frightened | Two rings of thorns with stakes outside, a bend in the way in, a lookout, huts under leaves, and the place where a beast broke through |
| Warlike | A skull for a gate, four watchfires on towers, sharpened trunks, dark hides |

- **Worn earth.** The ground is bare by the fire and along the way in and wears off to the land's own towards the fence, in patches.
- **How it feels about you** shows at the gate (`CampSigns`). A friendly camp flies your colour on the east post beside its own. An
  angry one shuts its gate. The gate is only a sign: you can open it by hand, and it stands open once there is a fight or your kin
  come within 10 blocks. A flag that was taken down stays down.
- **Camps that stand already** keep their shape, and show their mood too. A planet's people keep the older camp.

Pictures without the game: `CampPreviewExport` into `tools/town-preview/render.py`.
