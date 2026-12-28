# The look of a city

What a player's town looks like besides its streets, wall and buildings, how its look and colour are picked, and how a
city that joins the town takes them on. The rules are in `core/civ` (`TownDress`, `TownForms`, `CityDress`,
`LookTuning`); the world side is `neoforge/civ/TownDressLayer`, `TownRefits`, `TownLooks` and `civ/rival/CityLooks`.
The server setting `townLooks` turns all of it off.

## What citizens build by themselves

Every 5 seconds, on loaded ground, for nothing. Towns founded before this get it the same way.

| Piece | When | Notes |
| --- | --- | --- |
| Hall | From the start, on the ground kept north of the square (21 by 9) | It takes 2 to 6 minutes. The leader hears when it starts and when it stands, and the Town page says how far it is. It has a storey for each size of town or each town level, whichever is more, up to four; two end towers from level 4 and a clock tower at level 5 (`TownDress.stage`). A stone base fills a dip of up to 12 blocks, a rise of up to 10 is cut. The north avenue runs through it. The Town Hall block stays in the middle of the square |
| Square | From the start | Paved, a stall, a lamp at each corner. Two more stalls from town level 2, two fountains from level 4, braziers before the Hall at level 5 |
| Streets | From the start | Dirt path, then stone from town level 2 (`TownStreets.tier`). A rival town has gravel |
| Avenues | Lamps and trees from a town, kerbs in a city or from town level 3, banners from level 4 | They follow the hills as the streets do. Doorsteps stay clear |
| Houses | When placed | Four sorts by plot, some with a shopfront. A blueprint id ends in `/v1` to `/v3` for the sorts after the first |

![A Merchant City at town level 5, its front-row Houses raised to level 3](city-look-level-5.jpg)

## The ground

Before anything else goes up, the citizens level the town (`core/civ/TownGround`, `neoforge/civ/TownGroundLayer`,
`neoforge/tribe/TownCrewGoal`). The order is square, Hall, streets, wards, then wall and houses, and the same again further
out when the town grows. Each layer waits until the ground it stands on is ready.

- **What it becomes.** The square is level with the Town Hall block. Each of the four avenues ends at the height of the land
  at its gate, at most 4 blocks up or down, and climbs there in steps of one block. A ward is flat. A stone wall holds a
  ward that is higher than what is beside it. Beyond the last ward the ground eases back to the land as it was.
- **Watchable.** Citizens with nothing else to do walk there, dig, fill and pave, three blocks every half second each, the middle
  first. When nobody has dug for a minute by day, the ground goes on by itself, more slowly than a crew would.
- **A player's blocks stay**, with the ground under them. Dirt, stone and the like a player places on a settlement's land is
  written down (`PlacedGround`), since it looks like ground. What was placed before this was kept is looked for once, before the
  first shovel: walls and pillars up to two thick, stone foreign to the land, stone bricks. A thick heap of plain dirt or stone
  from then counts as ground, and the Hall says so when it asks. A column more than 12 blocks off is left alone.
- **A wall that already stands** keeps the ground under it: the work ends at the street inside.
- **Buildings at the wrong height** and the old camp's huts are raised again one at a time, for free. The huts go together to one
  ward, the south-west one first, and those it has no room for to the nearest free plot. One with something in a chest or barrel
  stays. The Totem stays where it is and gets a stone step.
- **Older towns are asked first**, at the Hall. "Not now" is kept, and the Hall's "Level the town" asks again.
- **A town under a roof or under water** keeps its ground.

## The wall

By size: a village has a low stone wall with hedge, rails and lantern posts, and a roofed gate on each lane; a town a log
palisade on a stone foot, with banners, corner towers and gatehouses; a city a stone wall with towers. Each comes in the
look's stone, wood, roof and colour (`core/civ/TownRampart`). The town's level counts too (`TownWall.kit`): from level 3 a town's
wall is stone, and it is at least 7 high at level 4 and 9 at level 5. When the level rises the citizens rebuild it a gate or a few columns at a time.

- **It follows the land.** Towers and gates stand level. Between them the wall goes up and down a block at a time, never
  lower than the ground under it, on a footing of its own stone up to 12 deep. Where the ground falls away faster than that it
  drops with the cliff. Only gateways are cut. A gate above steep ground gets steps where they can reach it.
- **The land is measured once**, when a size's wall is first due and its chunks are loaded, and kept in
  `primordia_town_walls` by the wall's ring. A town's and a city's wall share a ring, so a city's goes up on the same line.
- **How far out it stands** is `TownWall.ring(size)` and nothing else. A bigger size needs only its ring there.
- **It goes up** every 5 seconds: each gatehouse whole, one a pass, and then the wall between them six columns at a time. A gate
  waits until all of it is loaded. The Test menu's towns start with their wall, Hall, square and streets finished.
- **Trees** that grew on its line are felled. A player's blocks stay, and the wall goes round them.
- **Older worlds.** A wall from before this was level with the Hall, on banks of dirt. The first time its town is loaded it comes
  down, dirt and all, and the new one goes up in the same pass.
- **Rival cities** stand on graded ground and keep `CityBuilder`'s level wall, which sieges are measured by.

`java -cp <test classpath> dev.primordia.core.TownWallPreview [look...]` writes every size on hilly land for
`tools/town-preview/render.py`.

**Nothing replaces a player's blocks.** A block may go only over natural ground, or over what the citizens would have put
there for another size or another look the town has had (`TownWall.mayReplace`). If the Hall's ground is built on or too
steep, it waits, and the leader hears what is in the way and where; the Town page's "Needs you" list keeps saying it
(`HallGround`). A camp hut in the way is moved to a free outer plot once nothing else is, if the tribe has a builder, no other
hut is in work and its chests are empty. Ground nobody holds joins the town's land. The citizens' own lamps and trees are not counted as civic objects
in the town's mood.

**Another storey** goes on a standing House only when a player asks: use the Town Blueprint, set to House, on it twice,
in a city. It costs 15 materials. It is a work order with a new blueprint id (`/s3`); a blueprint an id names never changes. The same use raises any
building to level 2 or 3, which changes what it does: `docs/building-levels.md`.

## The land a city stands on

`core/civ/SiteSurvey` looks over every plot of the largest city size before a Town Hall goes down (`neoforge/civ/TownSites`).
A plot is usable when four fifths of it is within a block of its middle height and no more than a tenth is water. When fewer than
45% of the plots are, or the Hall's own ground is too steep for the citizens to build it, the first use of the Town Hall
warns and the next one places it anyway. A new tribe's Totem on such ground says so too, because the first Hall has to
stand beside it. The Found a town screen shows the count.

Trees standing on a plot are felled when a building is ordered there, and those round it when it is finished
(`TownClearing`). A tree with anything built onto it stays, and still blocks the plot. Trees on empty plots stay.

Leaves of a tree that is gone don't hang over a town (`TownLeaves`). The game's own decay only works near a player, and never
on leaves that touch a log, which the posts of a town's wall and houses are. One chunk of each town is looked over a second,
and leaves that grew there and hang on no tree fall. Leaves a player placed stay, and so do any on a log that is not the town's own.

## Look and colour

One of six looks and one of eight colours, picked at the Town Hall block when it is founded and changed later by the
leader on the Hall's **Look** page, or with `/town look <look> [colour]`. Another look costs 2,000 credits, another colour alone 500.
The wall and its banners change at once. The Hall, square and avenues change as the citizens get to them. Buildings
change as work orders, two at a time; they count all the while. `Placed.from` keeps the form a building is changed from,
so builders clear only blocks of the old form.

In code the two together are the *palette*, one word in a blueprint id: `primordia:town_form/house/merchant_oak/yellow`.
A look's own colour is left out, so the ids of standing buildings didn't change.

## The land's style

A biome can give a town or city its materials (`core/civ/Land`, laid over a look by `CityKit.on`). The land gives walls, roofs,
paving, masonry, trees and open ground; the look keeps its colour, lamps, wall height and special buildings. The lands are the
camps' biome groups (`CampPlan.biome`). The plains have none: a town there has its look's own materials.

- **A land counts only once it is in `Land.SHIPPED`.** All six are. From then on what it
  builds never changes, because blueprint ids name it. Until then no palette or id can name it. `civTests` holds a digest of every building in
  each land's style (`LAND_BUILT`); a new land adds its own.
- **Home world only**, whatever a planet calls its biomes (`TownBuildings.landAt`).
- **Its shapes** are in `LandShapes`, and every building takes them through its kit. Desert: flat roofs behind a parapet with a shade
  on them, domes in the city's colour, palms, round pools, cloth over the avenues, and a stone wall round towns too. Snow: roofs two up
  for one across, white over the upper half, firs, frozen ponds and woodpiles. A rival city also has snow on its tops; your own town
  leaves that to the weather.
  Swamp: hipped mud-brick roofs, boardwalks, lily ponds, mangroves on their roots. A new rival city is laid 2 over the marsh on a
  deck (`LandShapes.DECK`), so its own heights are as anywhere: a quay of boards round the wall, piles under its edge, pools beside
  them and steps at the gates (`Marsh`). Its saved look says so (`Deck`), and one laid
  before that stays on the ground however it grows. In your own town the streets stay on the ground
  and each building stands 1 up on its own piles, with a stair at its front (`LandShapes.lifted`).
  Taiga: log halls under sod, firs, boulders and berry gardens. Savanna: mud walls under thatch, hipped roofs hanging a block past the
  walls, flat-topped acacias. Your own town's houses fill their plots, so their thatch
  ends at the wall. Jungle: bamboo on mossy stone, roofs part moss and leaves, giants over the houses, clumps of bamboo and
  bridges over the avenues. `LandShapes.cover` lays the sod, thatch and moss last of all, on the blocks the kit marks as roof
  (`CityKit.OPEN`), so steps and wall walks of the same wood stay as they are. Their city walls are
  their own too (`Land.wall`): stakes of bark on mossy stone in the taiga, bamboo between jungle logs in the jungle.
- `./gradlew landPreview -q -Pcities=martial:desert:town,hearth:snow:forms` with `tools/town-preview/render.py` draws them.
- **In a palette** it rides on the wood: `martial:birch@desert:cyan`, or `birch@desert` in the timber look. In a blueprint id it is one
  more word after the style: `primordia:town_form/house_martial_birch/desert/cyan/v1`. A palette or id without one means what it
  always meant (`CivTests.landForms` holds every such form to a digest).
- **Your town**: a new one builds in its land's style. The box on the Look page, or `/town look land on` and `off`, changes it for nothing.
  The land's name is saved with the town, so a land that ships later changes no town by itself.
- **Rival cities**: a city is saved in its land's style when it is laid. One with nothing saved is from before that, in its look and
  wood alone, and rebuilds itself in the land's style, one building a day. A held city told to keep its look keeps it, land and all.

![Desert: a Martial town and a Devout city](city-land-desert.jpg)

![Snow: a Hearth town and a Martial city](city-land-snow.jpg)

![Swamp: a Merchant town and a Martial city, water drawn as glass](city-land-swamp.jpg)

![Taiga: a Merchant town and a Martial city](city-land-taiga.jpg)

![Savanna: a Merchant town and a Martial city](city-land-savanna.jpg)

![Jungle: a Merchant town and a Martial city](city-land-jungle.jpg)

## A city that joins

It flies the holder's colour from that moment. Then its own citizens rebuild it in the holder's look, one building a day
that the holder is online: 25 pieces (`CityDress`), the buildings first and the streets, Hall and wall last. Containers with
something in them stay where they are.

- **Keep its look**: the holder's leader may say so on the Towns page, and may take it back.
- A **Befriended** city builds whatever is new in the holder's look from the start.
- A **Partner** keeps its market in its own look.
- Where several towns have a share, the town with the seat decides.
- A city nobody holds goes back to its own look, one building a day.
- It keeps its own land's style, whatever the holder's town builds in.

## Building in a city you hold

Whoever holds a city works its land by the rules of their own town, however they won it: its people and their team build, break and open what is
there, a guest and an allied town's people use doors, and everybody else is kept out (`Claims.holder`). Where they placed or broke a block is kept
(`CityHands`), and the city's own work leaves it alone: mending and new looks go round that block, and growing or grading the land round that column.
What besiegers break isn't kept, so it is put right.

## What is kept

- `primordia_city_hands`: for each city, the places its holders changed.

- `primordia_towns`: `Dress` (a town's colour, whether its buildings are being changed, and the `Land` whose style it builds in), and `From` on a building
  while it changes. Both are left out when there is nothing to say.
- `primordia_town_ground`: each town's answer, the heights of its four gates, how far out the ground is done and how far it goes; and
  the dirt and stone players placed, by settlement.
- `primordia_town_walls`: the land each town's wall was fitted to, so the wall doesn't move when the ground does.
- `primordia_city_looks`: each city's pieces, the day of the last change, and whether it keeps its look. A city in
  its founders' look and wood alone has no entry; one in its land's style always has.

## Numbers

Section `look` in `data/primordia/civ_tuning.json`: `change_look` 40, `change_colour` 10, `raise_house` 15. Spore lets a
nation keep the style and colour it began with, so these three are ours, as are the storeys and the one building a day.
