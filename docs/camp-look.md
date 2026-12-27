# How a tribe's camp looks after itself

A camp grows its own look as the tribe grows, so it reads as a place people live in and not as huts on a lawn. Nothing
here changes food, DNA, work or fights.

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
- **The front** faces the nearest rival's camp from the day there is one, and then stays. The gate stands there with the
  fence to both sides, and the other side is open.
- **The firepit** is the hearth's campfire in a ring of stones: a campfire in every way (it cooks, it counts against
  prowlers, it drops the same). It takes the place of a plain campfire with nothing cooking on it and a clear block all round.
  Low by day, high from dusk to dawn, with a tall smoke that shows from far off.
- **The pole**: each rival won is a carved head on top of the Totem in that rival's colour, five at most. Which head goes by the
  rival's place among the five, as its kind does (`totem_head_<kind>`). Where something stands over the Totem (a hopper, a
  roof), the small heads round its top show instead. During a raid all the pole's eyes burn.
- **Night raids**: raiders carry torches that light the ground (drawn by `GlowLightClient`), and the camp's own torches and
  fire burn high from the first warning.
- **Dusk**: the first two of the tribe drum at the camp's drums, unless it has a Drum Circle to go to.

The blocks are in `neoforge/tribe/CampBlocks`. The things can be walked through, have no item and drop nothing. Models,
pictures and block states are made by `python3 tools/art/make_camp.py`; `CampDressPreview` prints a plan at each stage.
