# How a tribe's camp looks after itself

A camp grows its own look as the tribe grows, so it reads as a place people live in and not as huts on a lawn. Nothing
here changes food, DNA, work or fights.

- **It has to look like Minecraft** (Sky, 27 Dec 2026). Every box is square to the grid and whole pixels in size, a block has
  few of them, and the detail is painted in textures of 16 pixels to the block. Roofs step like stairs, posts and walls are
  whole blocks, fences run straight with square corners. Nothing leans. Only flames and feathers are crossed flat sheets.
- **It is made of its land.** Huts, fence, gate, racks and firepit are of the wood, stone and roofing of the biome round the
  Totem: spruce in the taiga, sandstone and mud brick in the desert, snow and ice in the cold, bamboo in the jungle, and so on
  for twelve lands. They are the lands of the rivals' camps (`CampPlan.biome`), so the two match. The tribe's colours, the
  Totem pole and what each hut shows stay the same everywhere. It is the block state `land` (`neoforge/tribe/Land`), set as
  a block goes up and put right by the camp's sweep; blueprints don't name it. The table is `LANDS` in `make_camp.py`: a
  land's model is the plains' model with other textures.
- **The plan** is `core/tribe/CampDress` (pure, `./gradlew campDressTests`). It takes the fire, the huts, how many the
  tribe is and which way its front looks, and says which ground is worn (1 to 3) and where each thing stands. The same
  camp always gets the same plan. It has four stages, by huts (1, 3, 5) or members (4, 8, 12), whichever says more: a fire
  with seats, then drums and a hide rack, then the gate, the fence and a training patch, then more of all.
- **In the world** it is `neoforge/tribe/CampLand`, every two seconds for tribes whose chief is on: at most 12 blocks of
  ground worn a step and one thing set down, so a camp fills in over some minutes. It touches only natural ground in the
  tribe's own land, with nothing but grass on it. Flowers, crops and anything built stay. A thing a player takes away is
  not put back. What stands where is kept with the Totem (`CampThings`, `CampRefused`, `CampFront` in its data), and goes
  when the Totem goes, when the tribe disbands, or bit by bit when it becomes a town. The server setting `campLook` turns
  it off. It is off on the game test server, except where a test asks for it (`CampLookGameTests`).
- **Trails**: every member on its way somewhere may wear the ground it treads. New ground wears seldom and ground beside a
  path soon, so lines form where the tribe walks to work and wandering leaves nothing. Ground outside the plan heals.
- **The ground** (Sky, 28 Dec 2026) is levelled by the kin: `core/tribe/CampLevel` (pure) says how high each column should be and
  `neoforge/tribe/CampLeveller` has it dug. The circle within 5 blocks of the Totem and the fire is level, and so is the
  ground under each finished hut and a block round it, at the height the hut stands. From there it goes a block up or down for
  each block out, for 6 blocks, and climbs evenly from the fire to each door. Gaps under a hut are filled first, but not a cellar. Ground more
  than 6 blocks off stays, and so do trees, water, the way down into a mine or a cave, and what a player built (`Sculpting.Crew`, `PlacedGround`, as in a town).
  - Kin with nothing to do dig (`TownCrewGoal`). With none to spare for a minute of daylight it goes on without them.
  - Each part is levelled once, so a hole dug there later is left alone; a new hut has only the ground round it levelled.
  - New camps do this by themselves, unless somebody has built round the Totem already. Then, and in a camp that stood before, the chief is told once, if its ground is uneven, and says yes on
    the Totem's Camp page. The answer and what is level are kept with the Totem (`CampLevel`, `CampLevelled`).
  - When the tribe becomes a town, the town's own levelling takes over (`docs/city-look.md`). `campLook` turns this off too.
- **The front** faces the nearest rival's camp from the day there is one, and then stays. The gate stands there with the
  fence to both sides, and round two square corners a little way back. The other side is open.
- **The firepit** is the hearth's campfire in a kerb of cobbles: a campfire in every way (it cooks, it counts against
  prowlers, it drops the same). It takes the place of a plain campfire with nothing cooking on it and a clear block all round.
  Low by day, high from dusk to dawn, with a tall smoke that shows from far off.
- **The pole**: each rival won is a carved head on top of the Totem in that rival's colour, five at most. Which head goes by the
  rival's place among the five, as its kind does (`totem_head_<kind>`). Where something stands over the Totem (a hopper, a
  roof), the small heads round its top show instead. During a raid all the pole's eyes burn.
- **Night raids**: raiders carry torches that light the ground (drawn by `GlowLightClient`), and the camp's own torches and
  fire burn high from the first warning.
- **The wood pile** is split logs on two poles, ends to the fire: one log when the stores hold none, a course for the first, two
  from 16 logs and three from 48. It is of the wood each land burns (`BURNS` in `make_camp.py`), also where the huts are of stone.
- **Dusk**: the first two of the tribe drum at the camp's drums, unless it has a Drum Circle to go to.

The blocks are in `neoforge/tribe/CampBlocks`. The things can be walked through, have no item and drop nothing. Models,
pictures and block states are made by `python3 tools/art/make_camp.py`; `CampDressPreview` prints a plan at each stage.

## The huts

Each hut shows what it is for from a distance: its own roof, and a carved block over the front.

| Hut | Roof | What shows its use |
|---|---|---|
| Den | painted hides | horned mask, straw beds |
| Larder | thatch | fish, open front, baskets that fill and empty with the tribe's food |
| Watch Post | small thatch on stilts | eye, two beacon fires that are seen from far off, the tribe's flags |
| Mender's Hut | moss | bowl of herbs, pale hides with a painted hand, herbs hung to dry |
| Drum Circle | a ring of thatch open to the sky | great drum, flutes and tusk horn round the fire |
| Armoury | bark | club and axe crossed, a wall where each weapon hangs once the tribe has made it |
| Smoke Rack (none can be planned since 30 Dec 2026, the Larder smokes) | none | fish and hides over a smoker, with a smoke of its own |

- Walls, drums, signs and the cloth on a roof's pole wear the tribe's two colours, tinted like the Totem (`neoforge/tribe/HutBlocks`).
  Posts and roofs stay plain: paint on a block that repeats stripes the whole camp. Colour goes where someone would put it.
- They are the first style of each hut, `<hut>_camp`. The other two styles are as they were. **Huts put up before keep the
  blueprint they were built from** (`den`, `larder`...), so those files must stay; moving a hut gives it the new look.
- Costs, limits, beds, footprints and what a hut does have not changed. The Watch Post has the same two fires, and its
  lookout shoots from the same height. No part is an item or drops anything; where parts have to be paid for, it is in
  oak planks.
- Baskets and the weapon wall change by themselves (`CampLand.stores`). Blueprints leave those two states out, so that
  builders don't take a full basket for a broken one.
- Art, models and blueprints come from `python3 tools/art/make_huts.py`, run after `make_camp.py`.
