# Tribe camps anywhere

Players dig their camp into a mountain, hang it on a cliff, set it on a platform or build a dome under water. The Tribe
stage used to find the ground by the highest block of a column, which is the mountaintop there. It now goes by the
floors that can be walked to.

Code: `neoforge/tribe/CampGround`. Tests: `TribeBaseGameTests` (a camp in each kind of base).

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
