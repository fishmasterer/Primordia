# Apex homes

What an apex's lair in the Overworld looks like, and how the apex lives in it. The fight is somewhere else (`docs/arenas.md`).

| Where | What it does |
| --- | --- |
| `core/arena/LairDen` | The plan of a home: ribs (plains, desert, coast, savanna), spikes (snow, hills, badlands) or dead trees (forest, jungle, swamp) round the ring, rubble against it, a bed, claw marks, lights. The sea's reef and the caves' hall only take marks on their floors |
| `neoforge/progress/Dens` | Lays the plan over a ring, new or from an older save, once for each apex (`PrimordiaDen` on the apex). `LAID` goes up when every lair has to be laid again |
| `neoforge/entity/LairLife` | The apex rests in the middle and prowls inside its ring. It looks at whoever comes within 30 blocks and roars at them once in a minute and a half. What is wild keeps 34 blocks away |
| `core/arena/LairAura` | Each land's mist and drifting things, and how near one has to be |
| `core/look/EyeLights` | Where an apex's face glows, found on its glow sheet |
| `neoforge/client/ground/LairPresence` | Draws the eyes, their trail, the glow behind it, the mist and the colour of the distance |

- **What players made stays.** A column that is claimed or holds anything a player made is left alone, and two blocks round it. The plan only fills what is empty and marks natural floor.
- **A lair is found again by its ring's bones** (`LairSites.ringNear`), so they stay the top of their columns, and the four gaps stay open. `LairHomeTests` checks both for every land.
- **Older saves.** An apex with no ring, or with the small one of 7 blocks, is housed (`Dens.house`) when a player who still has to deal with it comes near. One found outside its ring walks home, and after 20 seconds it is put there.
- **Seen from further off.** A lair is made from 96 blocks away if the land about it is loaded already (`StageGoals.LAIR_SEEN_RANGE`), else from 48 as before.
- **Old bones are no lair.** The small old ring has bones at two spots only, so its stones must stand as well (`LairSites.isRing`). Without that, the great
  bones of a start valley were taken for one, and the apex moved in there with no ground laid.
- **Whole on any ground.** A lair is laid within 40 blocks of its mark, where there is least it would have to leave standing, and the ground is made level: a slope
  is cut and filled, and water filled in. Two lands' lairs near each other each get their own.
- **Settings.** All of the drawing goes with `creatureGraphics`. A shader pack keeps only the eyes. The roar's shake follows `screenShake`. Nothing flashes: the glow swells once in four seconds.
