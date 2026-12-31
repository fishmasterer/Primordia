# Inside a ship

Shipyard step 5 (`docs/shipyard.md`). Every ship has rooms behind its bay door that follow its design, safe in every case below, and
two ships can dock so that their crews walk across.

![A cabin, furnished](ship-room.png)

![The cockpit and its helm](ship-cockpit-room.png)

## The rule above all

Nobody is ever stuck or lost inside a ship, and nothing left inside is lost with it. Every way a ship can
go from round someone has a line in the table below and a check in `InteriorGameTests`.

## Where it is

- One world, `primordia:aboard`, holds the insides of all ships. `Interiors` opens it in code as the server starts, as the
  Deep is, so old worlds have it too. It is empty, its lamps are never off, and nothing spawns there.
- A ship gets a plot when someone first goes in: a number on its record (`ShipRecord.plot`), kept in the hangar and from
  one body to the next, and never used again. Plots lie 1024 blocks apart (`Rooms`, pure), so nobody keeps another ship's inside loaded.
- `primordia_voyage` keeps the last number given out and, for each plot, the ship's owner and where the ship was last seen.
- People inside aren't in the world outside, so nothing has to move them when the ship flies, lands or warps.

## The rooms

`Rooms.of` (pure) turns a design into its rooms.

- Cockpits, cabins, bay doors, holds, pens, reactors, engine stations and docking collars are rooms. Every other module is
  solid, unless it is the only way between two of them.
- A cell is 5 by 4 by 5 blocks and shares its walls with its neighbours, so 4 by 3 by 4 are free. Neighbours of one kind are
  one open room. Others have a doorway two wide and three high, and a ladder leads to a room above. Nothing the ship puts in a room stands on top of a ladder (`ShipyardTests.ladders`). Players
  are creatures of 0.5 to 2.5 blocks, so every way through has to fit the tallest: a game test walks both.
- A room joined to the rest only by a truss, a tank, an engine or the like has a passage through that, two wide, by the shortest
  way (`Rooms.walked`); one that goes up is a shaft with a ladder. So nobody is shut out of their cockpit.
- Only rooms that can be walked to from a bay door are there. `ShipyardTests.rooms` walks through every starter and every
  ship an empire sells.

| Piece | Where | Use it to |
| --- | --- | --- |
| Bay Door | bay door, two blocks wide and three high in its wall | go out |
| Ship Display | beside the door | read where the ship is, where it is bound, its hull and its energy from across the room. Using it opens the same with the ship itself in view (`client/ShipStatusScreen`), and whether the door stands open or why it is shut (`Interiors.doorState`). It also says so by itself when the ship lands, lifts off or gets somewhere new |
| Helm | cockpit | sit down at the helm, if it is free and you may fly the ship, or in the next free seat to look out. Its screen shows speed, height, heading, hull and energy |
| Dashboard | beside the helm, where the cockpit has a windscreen | sit down beside the pilot. Its screen is a map of the land and the ships round this one, with its nose up |
| Engine Console | engine station | sit down as the engineer. Its screen shows thrust, the warp's charge, hull and energy |
| Ship Seat | before each of these | the same as what it looks at. It is a low cradle, for any body |
| Ship Hold | each hold | open the ship's own bay, if you have the Hold right |
| Lockers and cabinets on the walls | most rooms | open the same hold from there: in the Galley, Workshop, Lab and Sick bay on what belongs in that room first (below) |
| Benches | cabins and the Galley, by the layout | sit down; Sneak gets up |
| Tables and counters | the same | lay down one thing to show it, and take it up again with an empty hand |
| Wall screens | bay door, hold, Quarters | read them; the bay door's and the hold's open the hold or say what is outside |
| Docking Hatch | docking collar | go over to the ship you are docked to |
| Windows | cockpits, cabins and pens, in walls with nothing beside them | look out, from the floor up, so that every body can |
| Lamps | with an empty hand, sets the light of the whole room: warm, white, low, or the room's own | |
| Reactor Core | | look at |
| Ship's Nest, Bunk, Larder, Stove, Fitter's Bench | the rooms to live aboard, below | see what the room does; the Fitter's Bench opens a crafting grid, the stove cooks and a bunk says how comfortable the ship is |

The walls have a dark skirting and cornice, the ceilings are dark, and the deck differs by the kind of room: cockpit, cabin and pen,
hold and bay, engines, and plain. `tools/art/make_ship_rooms.py` writes the textures and models. Ships from before this get the new
walls and pieces the next time someone goes in; a player's block that stands where a seat or the dashboard now goes is taken up with
all it holds and lies by the door.

### Every maker its own rooms

A module's file may say whose rooms it has (`"inside"`, `Inside`); one that doesn't is fitted out as the ship's cockpit is. So
a ship of one maker is of one piece, and in a mixed one each side of a wall belongs to its own room. A ship of plain parts is dressed by what each room is for (below).

| Inside | Cockpits | What it is like |
| --- | --- | --- |
| Iron | Kestrel | steel floors, pale equipment walls with red lines, bundled pipes, square doors, red seats |
| Dome | Curlew, Heron | white quilted walls, many small lockers, a navy floor, round hatches and windows, green seats |
| Parlour | Puffin | white floors, grey-green panels, yellow lines, windows like a lattice, tan seats with ladder backs |
| Lantern | Mantis | white floors with dark grilles, off-white between dark ribs, lines of light, grey seats edged in red |
| Works | Finch, Mantis command bridge | near-black, scuffed and striped, amber posts that lean in, amber lamps, orange seats in a cage |

Screens, lockers, shelves, pictures and pipes on the walls, pipes and lamps under the ceiling and the rims of doorways only stand out by a few
pixels and nobody bumps into them: they take no room from what players place, so old ships get them with nothing moved.
`Rooms.looks` picks them by what the room is for, and `tools/art/make_ship_insides.py` draws them all.

### What each room is dressed in

Each floor tells what its room is for (`Zone`, a state of the deck blocks), and the client works out the rest from the blocks round a
wall as it draws it (`RoomTrim`, pure; `RoomDress` on the client). So nothing of it is saved, and a ship from before has it from the next
time someone goes in.

- **Plain walls** have a panel by the room: tan pads over wood in the Quarters, teal in the Bunk room, cream over brown doors in the
  Galley, charcoal and hazard stripes round the engines, blue-grey in the stores, dark panels with switches on the bridge, white and
  sea green in the Sick bay and the Lab. Along the top runs a trough of pipes, and dark posts stand where a wall ends.
- **Every ship**, a maker's too, has a thin lit strip along its walls in the room's colour, and a beam over each doorway that says what is
  through it, with a strip in the light of that room. A floor plan reads by its colours: red is the engines.
- **Lockers** stand in plain rooms, one to three to most rooms, two blocks high: wood where people live, pale in the Galley, Sick bay and Lab, steel elsewhere.
  Each opens the ship's hold, as a maker's do ("Lockers on the walls", below). They are where the walls of every plain ship have always had one noted
  but not shown, so nothing is saved for them and older ships have them too. No picture, trophy or shelf goes over one.
- **At eye height the panels are flat**, so a picture, a frame or a torch that a player hung on a wall is still seen.
- **Who lives there shows**, in plain ships: a picture of the crew, notes or a jacket on a wall here and there, a rug in the Quarters, a plant in a
  corner of the rooms to be in, blankets on the bunks and a mug by the levers. None of it is a block. A block or a frame that a player
  puts there takes its place, and the plant and rug can be walked through and over. Some of the bridge's switches go on and off.
- **The shelf of finds** (`FindShelf`, pure; `Shelves` on the server, `ShelfClient`): niches in the Quarters' wall with a solid globe for each world the
  ship's owner has landed on, home first, then in the order they were reached. It holds twelve: home and the newest eleven. Look at a globe
  for its name, and use it to open that world's page in your Journal. A made planet has its real ground; home and the story's planets have
  it once somebody flew among them, and land made up in their own colours until then. It is for show only. A maker's ship has it too. It takes
  the wall with the clearest floor before it, and moves to another when a player puts a block there. Nothing of it is a block or saved:
  the landings are the ones the Journal has always kept, so an old save's shelf is full at once. A globe is about 350 faces, drawn up once with the wall.
- **Pennants and plates** (`Trophies`, pure; `Shelves` on the server, `TrophyClient`): a pennant in the colours of each empire the owner's town is
  allied with, eight at most, and boards of brass plates for the last twelve ships the owner brought down, four to a board, each with a stud in the
  colour of whose it was. Look at one for its name, and a plate for the day too. They hang at eye height in the Hall, else the Dock, the Bridge, the
  Galley or the Bunks, never on a doorway's edge or before a screen, and move when a player puts a block there. A pennant comes down with its
  alliance. None of it is a block. The plates are saved with the voyage (`Beaten`), so ships beaten before there were any have none.
- **Lamps are set for each room** (`Lamps`, `Interiors.LampBlock`): each use of a lamp goes to the next of warm, white, low and the room's own light, for all
  lamps over cells of the same sort of room that go on to each other. The strips, walls and floor take on the colour. Low gives 11 light and not 15.
  It is kept in the lamp's block, so it needs no save of its own; mending the rooms leaves it and a refit takes it along with its room.
- **A lamp hangs over the middle of its room** (`Lamps.OFF_X`, `RoomDress.middled`): a room is four blocks wide, so that is where four blocks meet. The lamp's
  block is one of the four; it and its centrepiece are drawn half a block off it, and using any of the four sets it. By a stairwell it stays on its own block.
  With a ladder or something built beside it, a centrepiece is drawn at two thirds.
- **At the ship's night the lamps go down** by 1.8 levels more, between 12800 and 14000, and come up from 22500. Only how it looks.
- **The light lies in pools.** `RideSky` draws the lamps as if they were 3.5 levels dimmer. The lamps still give 15 to the game, so crops grow as
  they did. Below that a room is a quarter darker at most when it is night outside.
- **One centrepiece to a room** (`RoomTrim.centre`): what the room is known by hangs round its first lamp: pots in the Galley, a hoist in the Stores and the Bay,
  a glowing heart in the engine room, a ring lamp in the Sick Bay, lanterns in the Bunks, a hay rack in the Pens, a bell in the Dock, and so on. The bridge has its
  windows and the Quarters their shelf. It is only drawn, no lower than two blocks over the floor, and gives way when a player builds under the ceiling round
  the lamp. `tools/art/make_ship_centres.py` draws them. Plain ships only: a maker's rooms have their own look.
- `tools/art/make_ship_trim.py` draws the parts. A big class C ship has about 7,000 faces more than bare walls, drawn up once with the walls.
  Look at the rooms with `-Pshots=dress`.

| Starfield | Ours | Differences |
| --- | --- | --- |
| three sets of rooms: two makers share one with steel or white floors, two another in black or white, the fifth has its own | the same three, in five colourings | our own drawings; the furniture is what our rooms do |
| cockpits differ from line to line, some with stairs; the marks of one line share theirs | 14 layouts for the 47 cockpits and bridges by makers, each after pictures of its own counterpart | on our blocks: a room is as big as our hull is, the helm is off the middle by half a block in a room four wide, floors are level |
| a captain's quarters, a workshop | laid out after pictures of one that shares the design | the other rooms, bay doors and collars have their maker's look and our own arrangement: no picture of theirs was found |

**One part's own layout.** A module's file may say what stands in it and where (`"fit"`, `Fit`): rows of a piece, its place in blocks
from the module's left, bottom and back corner, and the side it has its back to. It turns and mirrors with its module. The game
leaves out whatever would stand in a doorway or before a ladder, but never the helm, and moves what the room is for to a clear
corner. A chair on its own seats someone as one before a dashboard does. `tools/ship-parts/insides.py` holds every layout, with
what it is after; `make.py` writes them into the module files. Between its own decks a part has only the stairs or ladder of its
layout. Tests walk the smallest and the biggest body from the bay door to every seat and deck of each.

The pieces and walls can't be broken, pushed or blown up, not even in creative, and have no items. Going in puts back
whatever of them is missing. Players place and break ordinary blocks in the free space. Sleeping in a ship passes the night
outside it if nobody is awake out there.

**A refit** redraws the rooms the next time someone goes in, or within a second for someone inside. What players put
in a room goes with it (`Moves` in core says where, `Furniture` carries it): the same module first, then the nearest of the same
part, then the nearest room of the same kind. A room of a maker's own is turned or flipped with its
module, and its furniture turns too, with all it holds. A plain room is furnished by where its walls are, whichever way its module
is turned, so there furniture is only carried along. Frames,
paintings and armour stands go along, and so does what lies on the ship's tables. All of it is taken up before the new rooms are
drawn and put down after, in one tick, and then saved at once.

**A Furniture Crate** has what no longer has a place: all of a room that is gone, or what a wall now stands in the way of. There is
one for each room, by a wall near the door, never on the floor right before it. The food of a Larder that goes is in the Galley's.
Build says so in chat before the work starts. Use puts everything back in a room of the same kind, and a new room of that kind
takes it by itself as it is built. What finds its place taken stays in the crate. Broken, a crate gives everything as items. It
can't be carried off, only a player with the Furnish right can use or break it, and a ship with one inside isn't scrapped.
Creatures and things that lie about are never packed: they come to the door if their room is gone. A crippled ship keeps its
rooms as they are.

Not inside: a Town Hall, portals, and a place to wake up (beds and anchors work but set none; a death near a ship with Quarters is another matter, below). Players can't hurt each other.

### Rooms to live aboard

A cabin's module file may name a `room` (`RoomKind`, interiors brief R1). Each room is a cabin with one fixed piece at the middle
of its back wall, facing in; the rest of the cell is free for the player. A room works only when it can be walked to from the
bay door, and each kind is capped for each ship, so stacking rooms gives nothing. Over the cap is a flight check error; a room
nobody can walk to is a warning ("does nothing until it is joined"). The Crew number in the Shipyard says what each room does.
Neighbouring rooms of different kinds have a doorway between them, as any two kinds do. Old ships have none and fly as before.

| Room | Cap | Opens | Pieces | What it does |
| --- | --- | --- | --- | --- |
| Quarters | 1 | rank 2 | Ship's Nest, two bunks | 2 bunks for shipmates. The Ship's Nest opens their screen ("Shipmates", below). Whoever dies inside, or within 96 blocks of the hull, wakes up beside it if the ship is theirs to board and nearer than their own place to wake up (`WakeAboard`): not if another player killed them, on land of somebody who isn't their friend, or while the ship is crippled |
| Bunk room | 2 | the pad | two bunks | 2 bunks for shipmates each |
| Galley | 1 | the pad | Larder, Stove | food a player eats aboard fills 20% more saturation, and the stove cooks meals ("Meals", below) |
| Workshop | 1 | rank 2 | Fitter's Bench | a crafting table whose recipe book counts what is in the hold too, and takes from it what you don't carry (`BenchMenu`), for whoever may open the hold; near the bench the hull mends from iron in the hold (`docs/shipyard.md`, "Mending") |
| Gunnery | 1 | rank 3 | Gunner's Desk | adds a seat; use the desk to take the gunner's seat, which fires the belt's weapons and points the turrets at a monster or Corsair it looks at (`docs/shipyard.md`, "Fighting") |
| Sick bay | 1 | rank 3 | Medic's Station | everyone aboard, players in its rooms or seats and creatures in its rooms, mends 1 health every 2 seconds once they have gone 10 seconds unhurt and the ship 30 seconds unhit (`SickBay`). Never the hull. While the ship is the one its owner has out and isn't crippled, its owner's fainted creatures get well in half the time, wherever they recover; a Healer at the Nest adds nothing to that (`Recovery.speed`). Its screen shows the health of everyone aboard and the rule |
| Engine room | 1 | rank 3 | Engine Board | knocked-out systems mend twice as fast (five times with crew at the engine station too). Its screen is a plan of the ship: a system without power is red, and named, and the hull is beside it. It makes no energy and adds no reach |
| Lab | 1 | rank 4 | Study Bench | surveys a player makes while this is their ship (riding it, inside it, or within 64 blocks) pay 25% more DNA, rounded down and paid with the first, so never twice (`SurveyRules.labMore`). Its screen shows which species of the world outside you have surveyed and how many are left. At the bench you study the creatures aboard ("The Lab's bench", below). It never surveys for you |
| Chart room | 1 | rank 4 | Chart Table | anyone aboard reads at the table where there is work and what a post paid when they were last there ("The Chart table", below), and from there the galaxy map; only the pilot, at the helm, sets a course |
| Greenhouse | 1 | rank 4 | three beds | one plant from the hold becomes 8 in a day, wherever the ship is ("The Greenhouse", below) |

Bunks stand two high, one over the other. "Help me choose" in the Shipyard has **Live aboard**, which offers Quarters, a
Galley, a Bunk room and a Workshop in that order, each put where it can be walked to.

| Spore | Ours | Differences |
| --- | --- | --- |
| No ship interior: the ship is one object with an inventory | rooms that each serve one of Spore's loops | a room informs, carries, mends or seats; it never acts at a distance, and never does a loop for the player |
| Nothing mends a ship in flight but a Repair pack (`cSPEnergyRepairToolStrategy`) | the Workshop mends 1% for an iron ingot every 3 seconds, only after 30 seconds unhit, never past 60% and never a crippled ship | a slow patch after a scrape; a dock is still the only way back from a beating |
| No food aboard | the Galley's 20% | a small comfort for living aboard; shipmates eat from the Larder |

### Meals

At the stove (`Galleys`, `Meal`) one of five meals is cooked from the ship's hold and eaten on the spot. It makes one hazard fill the meter half as
fast on the next landing. Nothing is carried, so there is never a meal to stock up on or run out of, and no world needs one.

| Meal | Against | From the hold |
| --- | --- | --- |
| Hearty Stew | Cold | 2 cooked meat, 2 potatoes |
| Melon Ice | Heat | 4 melon slices, 1 snowball |
| Honey Tea | No air | 1 honey bottle, 2 sweet berries. The bottle stays in the hold |
| Kelp Rolls | Pressure | 3 dried kelp, 1 cooked fish |
| Glow Pie | Dark | 2 glow berries, 1 carrot |

- What counts as each is an item tag, `primordia:meal/<need>`, which a pack can change. Something with a name of its own is never cooked.
- One meal counts at a time: the last one eaten. It waits, also through a restart, until its eater is out on a world or in open space, away from the
  ship's shelter, and is over once they are back inside a ship or in a seat. Dying ends it too.
- Where more than one hazard gets through, the meal does its share: against one of two it saves a quarter (`Meal.pace`).
- Whoever has the Hold right may cook. A Galley that can't be walked to from the bay door cooks nothing.
- The screen (`GalleyScreen`) is the Galley itself, as the shipmates' screen is the ship: the view stands before the stove (`MealShots`) with the dishes
  on it and on the Larder if that is beside it. Click a dish, scroll or use the arrow keys, and the hazard outside is chosen at first.
- Three add-ons (`AddOn`, `AddOns`) make the Galley better. They are blocks, crafted from the spices of other worlds, and count anywhere in the ship's
  rooms, once each. The **Spice Rack** (planks and any three spices) lets the last two meals count together. The **Cold Box** (iron, a chest and Frostclove)
  makes what is eaten last for two landings. The **Stock Pot** (copper and Emberpepper) halves what a meal takes from the hold, rounded up. Models and
  data by `tools/art/make_addons.py`.
- The dishes are models, made by `tools/art/make_meals.py`.
- **What a meal leaves.** A steaming pot stays on the stove, and a plate and a mug on the Larder, until the next breakfast (`CrewWork.morning`). The Larder
  remembers until when, and `LivedIn` draws them. They are only for looks: nothing stands in the way, and they make room for the dishes of the cooking screen.
  Sky picked them from drawings (28 Dec 2026). Models by `tools/art/make_lived_in.py`.

### The Chart table

"Where to next?" (`ChartTableScreen`): the room's lamps go down and the galaxy hangs over the table, with every place that has something for the reader over it.

- A place is there for a job of the towns of everyone aboard (`Ledgers.slate`), and for the prices the reader saw there. A player's prices are written down
  only by being there: using a Trade Post or its envoy, or visiting a colony (`Ledger`, `Ledgers`, saved with the voyage). A call from afar writes nothing, and the
  screen always says how long ago it was. Jobs come first, then the prices seen last, 16 places at most.
- The one picked is large at the right, up to three more hang behind it, and the ship flies from where it is to the one picked. A planet looks as it does in its
  sky once the reader's team has charted its star, and is grey before. A crate beside a world means there is something to carry or to buy. The creatures a survey is
  after stand on their world, those not surveyed yet only as shadows.
- Click a world or its name, scroll or use the arrow keys; pressing the picked one again shows its next job. "Show on the map" opens the galaxy map there.

### The Lab's bench

"Study a creature" (`StudyScreen`, `Labs`): the creatures lifted aboard stand in the dark room, three at a time and one of each species, with a light round the one
picked. Over the bench hangs the world it is from, and under that everything that lives there: shadows are species neither surveyed nor aboard.

- A study takes 30 seconds within 3 blocks of the bench, with the screen open or closed. Walking off stops it, and so does setting the creature down. It opens the
  "likes" and "hates" of the species' Journal page, as befriending one does. It pays no DNA and surveys nothing.
- Only wild creatures of other planets can be studied. A tamed one, or one from home, is shown and says why not.

### The Greenhouse

One plant from the hold, put in a bed, is 8 a day later and waits in the bed until it is picked, back into the hold. It feeds the Galley's meals and makes other worlds
live, whose levels each want 8 of a small plant, a bush and a tree (`FoodWeb`).

- A day is 24,000 ticks of the world's clock (`GrowBeds`), so it passes wherever the ship is, loaded or not. Sleeping does not shorten it. One planting gives one harvest.
- What grows: whatever counts for a living world, a tree as its sapling, and the items of the tag `primordia:ship_bed_crops`.
- Whoever has the Hold right plants and picks. A plant in the hand goes straight into an empty bed.
- Four blocks along a wall are three beds: the first of the middle two holds a bed that stands over both. A Greenhouse with a way out on every side has its three beds in corners.
- The bed's block keeps what grows and since when (`Beds.BedEntity`), as a table keeps what lies on it. A ship with something growing isn't scrapped. A refit that moves a bed takes
  the plant along, and its day starts again; one that was ripe stays ripe.
- "What shall grow?" (`GrowScreen`): the hold's plants hang over the picked bed, the ones a world of yours wants first, with the picked one standing in the bed as a shadow. The
  world it is for hangs beside it with what grows there already. Scroll or the arrow keys to choose, up and down for another bed.
- The plants are the game's own (`BedPlants`): a few at first, all of them once ripe, and a sapling as a small tree. Beds, lamps and what hangs there: `tools/art/make_ship_greenhouse.py`.

These screens stand on `LitScreen`: the room is seen from before the piece (`ChartShots.look`), nearer and with everything smaller in a small room, and what hangs there
is drawn after the room and over it, so no wall cuts it off. Creatures in the Lab stand in the room itself. The light is drawn with the galaxy map's own pens
(`ChartGlow`, `MapBodies`). A player who is hurt is back in their own eyes at once.

### Add-ons

Seven working rooms take three add-ons each (`AddOn`, `AddOns`): the Galley's are under "Meals". They are blocks a player crafts and puts up anywhere in the ship's rooms; each
counts once, and only while its room works. The others each take a mineral of the planets (`docs/minerals.md`). In the hand and in the world an add-on says what it does.
What stands in a ship is read from its blocks once, and again after any add-on is put up or taken down (`AddOns.in`), so nothing is saved for it.

| Room | Add-on | Mineral | What it does |
| --- | --- | --- | --- |
| Workshop | Mender | Moonpearl | the hull mends from the hold's iron with nobody at the bench, wherever the ship is loaded |
| Workshop | Parts Bin | Carnelite | an ingot mends 2% and not 1% |
| Workshop | Welding Arm | Cinderite | it mends up to 80% and not 60% (`Workshop.MOST_WELDED`); still never a crippled ship |
| Engine room | Coolant Tank | Rimeglass | knocked-out systems mend three times as fast and not twice (`RoomKind.COOLED_MENDS`) |
| Engine room | Fuse Box | Carnelite | fixing a burst panel by hand takes no iron. It takes as long |
| Engine room | Flywheel | Violite | the star drive charges in 80% of the time (`StarTravel.FLYWHEEL_PERCENT`) |
| Sick bay | Healing Lamp | Sunstone | everyone aboard mends 2 health at a time and not 1 |
| Sick bay | Herb Cabinet | Mossjade | what milk would cure goes, one ill a second, once the ship is 30 seconds unhit |
| Sick bay | Tide Cradle | Tidestone | its owner's fainted creatures are well in a third of the time and not half (`Recovery.CRADLED_SPEED`) |
| Lab | Recorder | Mossjade | wild creatures aboard are studied one after another, for everyone in the rooms, with nobody at the bench |
| Lab | Sample Fridge | Rimeglass | surveys pay 35% more DNA and not 25% (`SurveyRules.FRIDGE_MORE`) |
| Lab | Study Lens | Sunstone | a study takes 10 seconds and not 30 |
| Chart room | Watch Bell | Tidestone | a hostile ship within 96 blocks is called out once, as a Lookout of one pip does; a better Lookout still sees farther |
| Chart room | Star Glass | Moonpearl | the first time you reach a star, the nearest one you haven't charted is charted too, with no credit or pay for it |
| Chart room | Price Radio | Violite | the Chart Table shows today's prices of the places its reader has been to. Nothing is written down: without it the old ones are back |
| Gunnery | Aiming Scope | Violite | Seekers lock on in three quarters of the time, whatever else helps (`Combat.SCOPED`) |
| Gunnery | Range Finder | Moonpearl | turrets reach a quarter farther, 40 blocks for the plain one, never past 64 (`Combat.turretRange`) |
| Gunnery | Shell Hoist | Cinderite | a volley takes half the energy, rounded up |

### Comfort

What players put in the rooms makes them comfortable (`Comfort`, `Rested`). There are twelve kinds of furniture: a light, a rug, a plant, a seat, a table, a
bed, a picture, storage, books, a fire, a banner and music. Each kind counts once, however many of it there are, so it pays to furnish and never to
fill a room with one thing. What the ship itself comes with doesn't count. Block tags `primordia:comfort/<kind>` say what is what; paintings and item frames are pictures too.

| Kinds | Rested | Healing | Hunger |
| --- | --- | --- | --- |
| 3 | I | 10% more | 10% slower |
| 6 | II | 20% more | 20% slower |
| 9 | III | 30% more | 30% slower |

Sleeping a night, eating something or cooking a meal aboard leaves whoever did it Rested for half a day (10 minutes), wherever they go after. A ship's bunk says how many
kinds there are and names one that is missing. On a prize being boarded nobody rests.

### Shipmates

Two to six of a player's own creatures crew the ship (`CrewWork`, pure; `Berths`; `AboardBodies`): one to a bunk, up to 2, 4 or 6 by the
ship's class. They never fly, trade or explore, and a player at a station always takes the place of the creature there.

**The box at a ship** (`ShipBox`, Sky asked for it on 31 Dec 2026). Who comes aboard is chosen on the Nest's own Creatures tab (`CreaturesScreen`, `docs/nest.md`),
with "Aboard" in the place of "Living here". It opens from the Ship's Nest, from the Ship Display of any ship, and with a Bone Whistle used on a landed ship from outside.

- "Bring aboard" needs a free bunk. Every ship can put the party into the box and let them out again where it lands, so companions travel on a ship without Quarters too.
- From inside, the party beside the landed ship (16 blocks) is listed as well, so nobody has to be walked in. Walking in with them works as before.
- Whoever has the Crew right may use it, for their own creatures. A friend's stand aboard with them and can't be moved from here.
- Nobody comes out of the box in a fight (`NestTravels.fights`), because a ship goes everywhere and a Nest doesn't. Going in is always allowed. Inside, one too big for the
  doorways stays in the box. Nobody is let go into the wild from a ship.
- The tab names a place by a block position. A ship's is its plot at a height no world has. The server works out from that and the player whether they are inside or beside it.
- `ShipmateGameTests.theBoxAtAShipLosesAndDoublesNobody` moves them every way.

**The crew's screen** (`ShipmatesScreen`, "Crew" beside the box while inside) is the ship's own rooms with small words over them and no
panel. Sky picked it from drawings (27 Dec 2026). It uses the Totem's camera (`CampView`, `docs/tribe-screens.md`).

| Page | What it looks at | What is there to do |
| --- | --- | --- |
| Crew | everyone at the longest table, or where the floor is widest | pick one, see it work, send it home, turn to the box |
| Each of the six jobs | whoever does it, where it is done; what the ship lacks if it can't be done | choose one, or another |
| Choosing | the four best for the job of the rest of the crew and of your own ashore step up; Others brings the next four | pick one. The words say what becomes of whoever had the job (`CrewWork.change`): they trade, it rests, or it goes home for the bunk |

`CrewShots` (pure) finds the view: always from a floor somebody could stand on, with everybody in plain sight, as `ShipyardTests.shipmates`
checks for every starter ship. The server sends the floors once, as the screen opens. The likenesses and the pack are left out of the picture,
and one too large for the rooms is shown as large as they take. `-Pshots=mates` takes every page, also in the smallest window.

**How it is saved.** One that comes aboard goes into its owner's storage (`CreatureStorage`) as at any Nest and stays there. The ship keeps
only a note (`RoomStore.Berth`): which creature, whose, its job and the day it last ate. A note counts only while that creature is in that
storage. So a ship can't lose, hurt or double one, and an old save has no notes and nobody aboard.

| Job | Skill it takes | Where | What it does with one, two and three pips |
| --- | --- | --- | --- |
| Engineer | Builder | Engine Board, else the Engine Console or the reactor | what is knocked out mends 1.5, 2 and 2.5 times as fast; a player at the engine station does better and takes its place. From two pips a shield also refills after 3 quiet seconds instead of 6 |
| Gunner | the better of Guard and Hunter | Gunner's Desk, else the Dashboard | with a pilot, no player at the guns and nothing marked, the turrets fire back at whoever is after the ship or its pilot, waiting 2 and 1.5 times as long between volleys as a player's, and no longer than one with three pips. It never fires first |
| Loader | Hauler | Ship Hold | 1, 2 and 4 stacks a second of what a player with the Hold right throws down within 6 blocks of the landed ship go into the hold |
| Cook | Gatherer | Stove; needs a Galley | keeps 16 plain meals in the Larder from the hold, if its owner has the Hold right, and food eaten aboard fills 5, 10 and 15% more |
| Lookout | Scout | Chart Table, else the Dashboard | the scanner reads 1.15, 1.3 and 1.5 times as far, and a hostile ship within 96, 128 and 160 blocks is called out once |
| Medic | Healer | Medic's Station; needs a Sick bay | the Sick bay mends 1.25, 1.5 and 1.75 health at a time |

One creature has each job. A creature is as good at it as at the same work at a Nest, long service there included (`docs/nest.md`).
Each eats one plain meal from the Larder on a day someone is aboard, and one that has just come too. A hungry one works as if it had one pip, and nothing worse.

**Leading** (`CrewWork.works`): the best of the players aboard, the heroes with them and the heroes who crew the ship counts. From 100 a hungry shipmate loses one pip instead of
all but one; from 200 each who has eaten works one pip better, three at the most. Each shipmate who eats teaches everybody aboard 100 of Leading, and heroes among the crew half, 600 a day at the most.

**What walks the rooms** is a likeness, there only while a player is inside. It is never saved, can't be hurt, led, pushed or carried, and Use
says who it is. In the morning they stand at the stove, by day at their stations, in the evening by a bench, a table or a window, at night by
their bunks. For 20 seconds after the ship is hit they run to their stations, and the engineer to a burst panel. `CrewPaths` finds
the way over decks, stairs and ladders, round what players have put there, and nobody stops right before the bay door.
Asleep, each lies on a round red rug with its mug or an open book beside it (`LivedIn`). The rug is drawn with the sleeper and is gone when it gets up.

| What happens | The shipmates |
| --- | --- |
| the ship is crippled, towed, swapped into the hangar | their notes wait with the ship; they are in storage |
| it is scrapped | the notes go with it; they don't keep it from being scrapped |
| a refit leaves fewer bunks, or no Galley or Sick bay | the last to come go home; whoever had that room's job is off duty |
| one is taken out of storage at a Nest, let go, or brought aboard another ship | it is off this ship |
| the right to bring creatures aboard is taken back, or its owner leaves the team | it goes home |
| nobody is aboard | nothing is eaten and nobody works |

`ShipmateGameTests` checks these, and `ShipyardTests.shipmates` walks every starter ship.

### Who may furnish, and storage aboard

The crew screen in the Shipyard (`ShipCrewScreen`) sets five rights for each ship, each Only me, Team or Named. The owner always
may do all five.

| Right | At first | What it lets someone do |
| --- | --- | --- |
| Fly | only me | sit at the helm and fly |
| Rebuild | only me | change the ship in the Shipyard |
| Furnish | team | place and break in the rooms' free space, open chests placed there, open a Locker, use the Larder, lay things on tables |
| Hold | only me | open the ship's hold, at its block, at a locker on the wall or from outside |
| Crew | team | berth creatures of their own aboard and set the crew's jobs |

Ships from before these rights were saved get Team for Furnish and Crew. **Lock furnishing** turns furnishing off for everyone
but the owner, whatever Furnish says. It leaves the Hold right as it is. Someone without the right who tries is told so once for each ship. The last 200 blocks placed
or broken aboard are kept with the ship (who, what, when) for the ship's tab that comes later.

- **Locker** (crafted from a chest in a ring of iron): every player has 18 slots of their own on each ship, the same in every
  Locker of it, kept with the ship and not in the block. Nobody sees or takes another's. Placed outside a ship it is only furniture.
- **Lockers on the walls** (`Holds`) keep nothing of their own: each is a door to the ship's hold, so nothing can be in two places
  or be lost in a refit. In a room with a job it opens on what is used there: food in the Galley, ores, ingots and tools in the
  Workshop, and so on (item tags `primordia:locker/galley`, `workshop`, `lab`, `sick_bay`, which a pack can change). If the hold has
  none of that, it opens on everything.
- **The hold's screen** (`HoldScreen`, `HoldMenu`, `Racks`) is the same at the hold, at a locker and from outside: an open locker before
  the eye, drawn with a view of its own over the dimmed room, so it stands alike wherever it is opened.
  - Each kind of thing stands on the boards once with its total. Things that differ in a name, damage or enchantment are kinds of their
    own. Four rows of nine; the wheel shows the rest. A kind that is all taken leaves its place empty until the boards are laid out
    afresh, so nothing moves under the pointer.
  - Typing leaves only what is called that. "Most first" or "By name". The groups on the left are Everything and the four rooms' own.
  - A click chooses, a second takes a stack, Shift-click takes one at once and a right click takes a single one; arrows and Enter do the same.
    The drawer is the player's pack and belt, and works as in any chest: Shift-click puts a stack away, and so does a click on the
    boards with something carried. The inventory key shuts it unless the box to search in is being typed in.
  - The slots are the hold's own and the game keeps them up to date, so two players see one hold. What is taken is asked for by a slot
    that has it, and the server gathers it from all of them, the last first; what the pack has no room for never leaves its slot. How much
    the hold carries and how it is saved are as they were. Nothing is made from here; the Fitter's Bench does that.
- **Tables and counters** (`Tops`) keep the one thing laid on them, saved with the ship's rooms. When a refit takes the table away the
  thing lies by the door, as a player's blocks do.
- **Benches** (`Perch`) seat one body each. The seat is not saved: whoever logs out on one stands beside it on coming back.
- **Larder**: the Galley's Larder keeps 9 slots of food for the ship; anything else put in comes back on closing.
- A ship isn't scrapped while a Locker or the Larder holds anything, as it isn't while blocks are left aboard.
- When the Furnish right is taken from someone, their locker comes back to their pockets if they are aboard, or else lies at the
  owner's feet (at the pad, where rights are changed) with their name on it, for them alone to pick up. It doesn't despawn.
- Ship goods (spice, job freight, relics) live in the Hold or in pockets only: a chest or Locker aboard hands them back on closing.

### Damage inside

While a hit keeps power out of a system (`docs/shipyard.md`, "Fighting"), a wall panel stands burst in the room nearest that system
(`Bursts`, pure, for where; `BurstPanels` on the server). Sparks and smoke come from it, it says so to everyone inside, and the rooms
turn a slow, dim red until all power is back.

- **Fixing it**: anyone inside holds Use on the panel for 3 seconds. It takes 1 iron ingot, their own first and then the hold's, and
  gives that system all its power back at once. Letting go starts it again, and nothing is spent until it is done.
- **It is never needed.** The power comes back in its own time, as it does on a ship with nobody inside, and the panel closes.
- Panels are only on walls, at eye height, where nothing of a player's stands before them, and never over a screen. One system has one
  panel, however much power it lost. With no wall free there is none.
- A panel is only how its wall looks. Nothing of it is saved, and the ship alone knows what is out. A prize being boarded has none.

![A burst panel](ship-room-burst.png)

## In and out

- **In**: use the bay door, or press I in a seat, also in flight. Sneaking in a seat high up does the same. Whoever may board may go in, also when every seat is taken.
- **Out**: use the door. Before the door if the ship stands or is being built, or beside it if that is blocked. From a ship that
  hovers within 6 blocks of the ground you step down onto it. Between the stars, with nobody at the helm, you float out. Otherwise the
  door stays shut and says to land first. The door never puts anyone in a seat: the helm and the console do that.
- Sneak and use the door to come out at the pad of the ship's owner instead, so there always is a way out.
- **The doorway** (`core/voyage/ShipDoor`, `voyage/Doorways`, `client/DoorView`): a bay door is 2 blocks wide and 2.6 high, the
  same on the hull and in the wall. While it stands open you see through it and walk through it: the land or the dock from
  inside, the rooms from outside, with no dark screen. Using the door works as before, and so does sneak and use.
  - `ShipDoor.state` is the one rule for when it stands open: a player's ship with a bay door, on the ground and landed, at
    rest, its ramp all the way down, not docked, not crippled, not in space, not in the dry dock's hands, and with nothing
    standing in the doorway. Otherwise it gives the first reason that holds; the door is drawn shut, the display reads the reason and
    the player is told it on walking up. It is worked out from the ship each time and never saved.
  - **What is sent.** Only to players within 12 blocks of an open doorway who may board (dropped past 16): the chunks round the
    other doorway (5 by 5 outside, the ship's own rooms inside) as the game's own chunk packets, two a tick and never more than
    eight unread, then every block and light change in them, and up to 24 bodies within 32 blocks, the ship itself always first. The
    server keeps the far chunks loaded while anyone watches. Nothing is sent for a shut door.
  - **What is drawn.** The client keeps the other side in a small world of its own, builds it on one worker thread and draws it
    only inside the doorway. That world's clock follows this one's (a boost is timed by it), and the ship seen in it gets its
    ramp and moving parts from `ShipEntity.seen`. The door's blocks are three high and the doorway 2.6: while it is open
    `DoorLintel` draws a beam over it in place of the highest ones. Beyond the sent land the far land of `FarLand` is drawn when it is at hand.
  - **Stepping through.** The server decides: when a watcher crosses the frame it moves them to the same spot of the other
    doorway, keeping speed and look, and their companions follow. The client already holds the chunks, so nothing is waited for.
    Riders and passengers of something are not taken through; they are told to get off first. A step straight back
    waits half a second, as each step is a change of world; a doorway that won't take someone says so to their client at once.
  - **The plain door.** `shipDoors` in the client's config: `AUTO` (see-through, also with a shader pack on),
    `SEE_THROUGH`, `SIMPLE`. Plain shows the door shut; walking into it takes you through with the dark screen. If drawing
    ever fails, the view turns itself off for the session and says so in the log.
  - **The same light on both sides.** Blocks, people and things over there are lit by a light map of their own
    (`DoorView.lightmap`, `DoorLightMixin`), worked out as the game does for whoever stands there: the rooms by `RideSky.lamps`,
    the land by its own world's effects. Change how the rooms are lit in `RideSky.lamps` and both follow. Whoever comes in is
    told what is outside at once (`Rides.tell`), so the first picture has the right day.
  - **With a shader pack on** the other side is drawn into a picture of its own in the game's own colours, and laid into the doorway after
    the pack is done (`DoorView.beside`, `PackPicture`). `docs/shader-packs.md` says how and why.
  - **Behind the doorway is only the ship.** The other side fills the whole picture only for an eye right in the doorway or for
    someone who walked through and waits (`ShipDoor.fills`). Anyone else behind it stands on the roof and sees the roof.
  - **Left out for now.** Your own body is not seen through the doorway in third person; other ships and the ship's own hull
    are not drawn through it from inside; things beyond 32 blocks are not shown; land past the sent chunks can fill in a
    moment after you step out; with nobody outside, creatures more than a chunk from the ship stand still in the doorway.

## How it feels to be aboard

- **What Use does, on the look card.** Looking at a piece of a ship's rooms puts one line under its name on the look
  card: what Use does there, with the key (`PieceHints` for the words, `PieceLook` for the client side). A seat set
  before a Helm, Dashboard or Engine Console reads as that station. Pieces where Use does nothing stay quiet.
- **The Gunner's Desk has a display like the cockpit's.** It is a panel as the Helm is (`Interiors.PanelBlock`, drawn by
  `PanelRenderer.guns`): a sight with the ships near this one, nose up, how far off the nearest is, and the hull.
  It reads what the client already has of the ride, so nothing new is sent.
- **The Larder shows its food on its door.** A smaller display of the same kind, flat in the door: how many slots are in
  use, the four foods there are most of, and a bar of how full it is. The server tells each player inside a ship what
  that ship's Larder holds (`LarderShown`, packet `ship_larder`): names and counts only (`LarderShelf`), to those inside
  that ship, checked once a second and sent only when it has changed.

- **Wall screens** (`ShipBoards`, drawn by `PanelRenderer`): each live screen is on a ship once, in the room it is about. By the bay
  door: the world outside, its dangers, and which of them your body or suit keeps off. In the hold: what there is most of and how
  full it is. In the Quarters: the days aboard and the last worlds the ship was at. The Ship Display is one of them too: the ship
  on the ground, in the air or in space, the place, the course (`Deep.bound`, `Warps.bound`), hull and energy. The server sends them once a second, only when
  something has changed, to those inside. The other walls have gauges, shelves and pictures, which show nothing to read.

![A galley table with things on it](ship-room-table.png)

![What is outside, by the bay door](ship-room-outside.png)

![The Deep through the cockpit windscreen](ship-window-deep.png)

![Hills by the sea from the same place](ship-window-land.png)

![The same in a turn](ship-window-banking.png)

The rooms are a world apart, but it should not show (step 5b; how a ship's flight reaches its rooms is `Rides` on the server,
`RideClient` on the client and `RideRules`, pure, for the numbers). All of it is what a client draws and plays: no rule on this
page depends on it, and nothing of it is saved.

- **Doors**: a shut bay door or hatch, the helm and the console go dark over 6 ticks, take you through and clear again, with the
  sound of a door. The game's loading screen never shows on the way in or out (`RideClient.Dark` stands in its place, and is
  black for as long as the rooms take to arrive). A door that is shut says so and stays light.
- You go on looking the way you did: into the ship as you came to its door, and away from it as you step out before it. From a
  seat you stand up a step behind it, turned to the rest of the ship, or come in by the door where there is no room for you.
- **It moves evenly**: the server says where the ship is every 4 ticks, and `RideTrack` smooths the way between, for this ship and those
  near it, so a late message doesn't make the sky stop and jump.
- **It leans**: the whole view outside tips as the ship turns (up to 14 degrees), climbs and dives (up to 12), and comes back level bit by
  bit (`RideRules.lean`). The client works it out from how the ship moves. `shipLeans = false` in `primordia-client.toml` turns it off.
  Only what is outside tips. The ship's own hull, with the frames round the windows, stays put with the rooms (`RideOutside.ownHull`).
- **The screens** (`PanelRenderer`) are drawn by each client from what it is told of the flight and, for the map, from the land below.
- **What those inside are told**: where the ship is, the name of that place and which way it points, its hull, its energy, its full speed, whether it stands, is in space,
  docked, boosting or has a pilot, how far a warp has charged, hits on its hull, and the rain and thunder there. One small
  message (`VoyagePayloads.Ride`) every 4 ticks and on each hit, only to players in those rooms. The client smooths between.
- **What you hear and feel**: the engines, louder and higher the faster it flies, fading out on a long burn as at the helm; wind in the air; rain and thunder on the hull;
  a shake on a boost, a growing one as a warp charges, and one for each hit, when the lamps blink too. The shake and the blink
  follow the Screen shake setting and the game's Damage Tilt.
- **What the windows show** (`RideSky`): the sky of the place the ship is in, turned as the ship points, so that it swings past as
  the pilot turns. In the Deep that is the Deep's own sky from there, with a warp's streaks; over a planet it is the game's sky in
  that planet's colours, for its time and weather, with its clouds. Away from the
  lamps the rooms are darker when it is night outside, and in the Deep.
- **The land below** (`Land` and `LandShape`, pure; `Outlook` on the server; `FarLand` on the client): a model of the land, not
  its blocks, made to look like them. Small floating islands and overhangs can be missing from it. The server takes the height of the ground, the
  water over it, the blocks it is made of and the tree on it every 4 blocks round the ship, every 16 farther out and every 64 out to
  the haze, in tiles, each sent once and again when it has changed. The client makes steps of that: columns 1, 4 and 32 blocks wide in the
  three rings, 1, 2 and 4 blocks high, with the blocks' own pictures and their biome's colours (a planet's own where it has some), level water, and trees where there are any. It
  is lit as open ground out there is, and the haze thickens bit by bit. Soil on the steps gets greener with distance, as the tufts on real grass make it. It lies where the
  real land does, seen from the place on the hull that the window has, so a ship that stands has the ground at its feet.
  Where chunks are loaded their surface is read; elsewhere the planet's terrain function is asked, on another thread, and the land gets the
  blocks and trees that its biome mostly had where it was seen, or likely ones (`shipFarLand` in the server's settings turns that off, for world generation
  that can't be asked from another thread; then there is haze past the loaded land). No chunk is ever loaded for it. It fills in from the ship outwards in a few seconds.
- **What the land costs to draw**: tiles are laid out on other threads and only those in view are drawn, without the sides that look away. On a machine with
  no graphics card a frame took about as long as one standing outside with 10 chunks in view, and about twice as long as with the flat land it replaced, at full and at half width.
- **Real blocks before it**: `FarLand.draw` takes a square to leave out. Draw it from the eye the real blocks are drawn from, clear depth, then draw them.
- **The player's own ship**, in its paint: whatever of it sticks out past the window, and round the glass a painted frame, with
  a nose ahead of the helm (`ShipMesh.windows`). The frame is drawn only for those inside; nobody sees it from outside.

  ![The paint of the ship round the cockpit's glass](ship-window-paint.png)
- **Other ships** within 128 blocks, the 8 nearest, also hulks and Corsairs, from their designs at their places, and the tube to the
  ship you are docked to. Players, creatures, shots and fire outside aren't seen from the rooms: for those, take a seat.
- **What it may cost**: 16 kB a second for each player inside, and 1 ms of the server's tick for all of them together
  (`Land.Purse`, `Land.Turn`), never on the tick that tells of the flight. `shipOutlook = false` in the client's
  `primordia-client.toml` turns the land and the ships off, and then the server doesn't work them out or send them.
- **The crew**: whoever sits at the helm, beside the pilot or at the engine station is seen there from inside, as their creature
  (`Rides.crew`, `RideCrew`). They sit in the ship outside, so it is a likeness: it can't be touched. Anyone aboard can walk
  up to the pilot in flight and use the helm to take the next free seat; the pilot goes on flying. Those in other seats aren't seen.
- Clocks work inside. Over a planet whose sun stands still they show the time of the worlds that turn.

## Docking

`Docking`: a docking collar (one a ship) that can be walked to from the bay door has a hatch.

- Two ships dock when their collars are within 24 blocks and both hold still, in the Deep or on the ground. One pilot
  presses the key (O), the other presses it within 30 seconds to agree. A ship with nobody at the helm can be docked to by
  someone its owner lets fly it.
- Each pilot must be allowed aboard the other's ship, and whoever uses the hatch aboard the one they go to. There is no
  boarding by force between players' ships: only an adrift AI ship is ever boarded (below).
- **They are joined.** The ship that asked is drawn in over 1 to 4 seconds, turning as it comes, until the two collars face
  each other as near as both hulls allow (`core/voyage/DockRules`, checked for every pair of starter hulls: at most a block apart),
  and a short sleeve closes the rest. A ship that others dock to with nobody at its helm is the one that stays. On the
  ground, or with land in the way, they stay where they are and the sleeve is as long as it has to be. A docked ship is moved by the
  server alone, so its pilot's client follows it in.
- **You walk across.** Once they are joined the two hatches are one open doorway, 2 wide and 2.6 high, seen and walked through
  like an open bay door (above). Whoever may not go over sees a shut hatch and is sent nothing of the other ship. Using the hatch still
  takes you over too, and with `shipDoors = SIMPLE` the hatch stays shut and walking into it goes dark for a moment.
- **Why a doorway and not one room.** Every ship's rooms already stand in one world, each in a plot that is saved with what its
  owner built, so two ships' rooms can't be set side by side without moving somebody's blocks. A doorway leaves both where
  they are, keeps each plot's own rules (a prize's is hostile, a player's never), and is the same for a berth in another world.
- Neither ship moves, warps, hops or is refitted while docked.
- Either pilot undocks with the same key. It also happens by itself when one ship is gone, in the dry dock or farther off.
- Nothing of it is saved. After a restart the ships are apart, and a guest leaves the ship they are in by its bay door.
- **Berths.** `Docking.dockAt(player, berth)` docks the ship a player flies at a `Docking.Berth`: a doorway in a station's
  wall, in any world, that faces the ship. It gives back why not, as a message, or nothing. The ship is drawn in the same way,
  and its hatch opens onto the berth's floor. The berth says who may dock and come in. One ship a berth, and nothing is saved.
  A docked ship whose chunk isn't loaded lies there still, and is fetched back while anyone is inside.
- **How it is made.** `Doorways.Pass` is any open way that isn't a landed ship's bay door: two frames, the world on the
  other side, what stands open on each, and the step that takes someone over with its own bookkeeping (`Docking.pass`,
  `Boarding.pass`). It is worked out anew every tick from the same rules as using the hatch, so it shuts the tick they stop
  holding. Between two ships' rooms the world stays the same, so the client puts the player over as the server says so
  (`DoorView.arrive`), with the blocks it has already seen.

![Two ships docked](ship-docked.png)

### Boarding an adrift AI ship (boarding brief B2)

`Boarding` (memory-only, beside the ship entity). An AI ship that is adrift (`docs/shipyard.md`, "Adrift and terms") can
be boarded by the team that holds its claim. Hold use on it: 6 seconds at its bay door once it has settled on the ground,
8 seconds by hand in the Deep or the air, or 4 seconds by collar (below). The action bar counts it up, and letting go starts it again. Then its rooms are
drawn from its design by the same `Rooms.of`, in a plot of their own flagged **hostile**, from a range of plots players'
ships never take (`BoardRules.FIRST_PLOT`). The rest of the claiming team goes in by using the ship too.

- A player's ship, crippled or not, is never boarded, and its plot is never hostile. The flag is set only on a boarding's
  plot, and nothing in it is in the saved plots.
- While a boarding is on, nobody can hit the prize and its adrift clock waits. No player can hurt the ship of a pilot who is
  inside a prize.
- The party: 4 players in a class A ship, 6 in B, 8 in C, all of the team that opened it. Another team can't come in.
- Companions cross with their boarder: up to 2 of theirs that travel with them and are within 16 blocks, 4 in the whole
  party. One too big for a doorway (2 wide, 3 high) stays behind, and the boarder is told. Berthed crew never cross.
  Companions go back out with their owner, and when the boarding ends every one is brought out, as it is (a downed one
  stays downed); none is ever cleared away. One that loads into a prize's rooms with no boarding open (after a crash, or
  an owner who left some other way) is sent to its owner, else where they came in, else spawn. A companion left outside
  never teleports in after its owner.
- Aboard a prize nobody places or breaks a block and nothing opens. Players never hurt players there.
- A boarder who would fall is thrown out at half health, with all they carry: into their own ship's rooms if it is near,
  else where they came in. Each may go back once, and once more while a medic is at work aboard the ship whose collar is
  joined (`BoardRules.returns`). Logging out puts them out too.
- Its door leads back out. With nobody of the party inside for 10 seconds, or after 10 to 20 minutes by the ship's class, the boarding is repelled:
  the ship mends and gets away, and that team can't board it again. Its plot is cleared a minute later, and at once when
  the server stops. At most 4 boardings are on at once (server option `boardings`); another prize's hatch is sealed.
- **By collar.** A pilot whose ship has a docking collar holds within 10 blocks of an adrift prize, at under a fifth of its
  speed, for 4 seconds: the ship is drawn in as in docking and its collar joins the prize's hatch, or its bay door if it has
  none (AI ships have no collar of their own). Its crew walk across through the open hatch and back the same way, and only
  the team that opened the prize sees it open. The ship holds still until its pilot presses the dock key: then everyone aboard the prize is
  put back in it first, and the same key joins it again. While it is joined the prize may stand empty for 60 seconds, not 10. If the ship is lost
  or torn away, the collar breaks and those aboard leave by the prize's door.
- As the server starts, any boarding plot a stop it didn't live through left drawn is cleared, so no walkable prize outlasts
  its boarding.

#### Its crew

`CrewPlan` (pure) says who they are, how strong and where they stand; `PrizeCrew` runs them. They are the owning empire's own
people, and a few wild kinds of the home world for Corsairs, shrunk where a body wouldn't pass a doorway. They come to their
places as the first boarder goes in. Before that, whoever starts to force the way is told how many are aboard and how the
party near the ship stands against the captain ("Outmatched", "Even", "Strong", by Might).

| Crew | Class A, B, C | What it does |
| --- | --- | --- |
| Deckhand | 2, 2, 3 | comes at whoever it sees or hears; falls back a room once, at half health |
| Bulwark | 0, 1, 2 | stands in a doorway on the way to the helm, and leaves it only for whoever hurts it from out of reach |
| Marksman | 0, 1, 2 | aims for three quarters of a second and shoots from up to 16 blocks; gives way a room when closed with |
| Engineer | 1, 1, 1 | has the engines back in 60, 90 or 120 seconds of work, and then the ship gets away; runs from a boarder within 5 blocks, shutting up to 2 doorways behind it |
| Honour guard | 0, 0, 2 | by the captain |
| Captain | 1, 1, 1 | a champion (`ChampionRules.Kind.CAPTAIN`) at the helm. Only someone within 7 blocks of it can start the fight; after that it reaches 13, as every champion's ring does. At half health a class A or B captain calls the crew, and those who can walk there run to the helm and hold it. Class C's has two phases, as a city's chief |

- **Nobody dies.** One of the crew with no health left sits down, can't be hurt and does nothing more. The captain yields at
  a quarter of its health. That wins the ship: three seconds on the boarders are out, and it lies there as a hulk to claim or
  strip.
- **How strong.** Health and attack grow with the owners' strength step, up to 1.6 times (`CrewPlan.grown`; the hull grows
  eightfold). Never with the number of boarders, but for the captain, who has the champions' co-op scaling.
- **Holding a place.** A player within 3 blocks of the engines or the Core for 5 seconds, with none of the crew in sight within
  7, holds it. The engines held, the engineer's clock is over. The Core held, every shut door opens and marksmen lose 4 blocks of reach.
- **A shut door** is a copper grate over the doorway. Holding use on it for 5 seconds opens it. None is ever shut on someone in it.
- **The engineer's clock** runs only while its body is at the engines, with no boarder within 5 blocks in its sight and somebody aboard.
- **Shot from afar**, a deckhand, bulwark or honour guard goes for whoever did it for 4 seconds after each hit, or steps out of sight
  if there is a ladder between them. Fire and poison hurt the crew for 10 seconds after a boarder's own blow, and not otherwise.
- **Going out and in again.** The crew keep their health and places. With nobody aboard for 15 seconds the captain is whole again.
- **How long.** At most 10, 15 or 20 minutes by class, with a warning a minute before. From the moment the captain kneels nothing
  takes the ship away again. If none of them is online by then, it goes to scrappers at once and the money is theirs.
- **Steam.** Once, as a player comes to the engines, a line of up to 4 blocks along one side of that room glows red for 2 seconds,
  and then a pipe bursts along it (5 damage).
- **Close quarters** (`CloseRules`, `docs/pack-tactics.md`) hold only in these rooms, not aboard an adventure's wreck.
- `./gradlew boardTests` checks where the crew stand in every ship that is flown, and how long taking one lasts: about 1 to 1.5
  minutes for class A, 2 for B and 4 for C with two companions, not counting the time a party stops to eat or look round.
  It models no damage taken, so whether a boarding is too hard is for play to say.
- If the server stops, the crew are gone with the boarding: none that loads from disk is let in (`PrimordiaPrizeCrew`).

#### What it gives

`PrizeRules` (pure) has the numbers, `Prizes` gives them out. It saves nothing but two marks a player, so that the first ship is explained once (`board:met`, `board:first`).

- **At once**: the strongbox (`DropRules.strongbox`, three times what the same ship drops when it is shot down), split between everyone who
  was aboard when the captain yielded, online or not; its whole cargo in cases, stolen goods for the team they were stolen from first. A pirate's ship counts as one beaten,
  and twice for an empire's job that wants pirates beaten at that star.
- **The ship** lies there as a hulk for 5 minutes, for whoever led the boarding and those who were aboard at the end, not the rest of their team. It isn't saved, so it is lost to a party that flies off. Sell, claim or strip (`docs/shipyard.md`, hulks).
- **Selling.** The best offer of the yard that holds that star and those of the town's allies. A quarter of a new ship's price, half of that for the wreck and
  half by the hull it had left; an empire at war with the owner pays a quarter more. Never the owner's yard, its ally's, the Gloam's or one at war with the seller, and one
  a day at each. Scrappers give half. Every prize a town sold in the last 7 days takes a fifth off the next, down to 40%. Split as the strongbox is. A
  server that stops forgets what was sold.
- **Stripping** teaches each of them who is online one module they can't build yet. A Gloam ship teaches one of the Gloam's own modules first, which no yard sells.
- **What empires make of it.** An empire's ship taken outside a war is remembered (`ship_taken`), and its allies feel `ally_ship_downed`. At war a flagship counts as a war
  party beaten. Whoever holds a star likes a pirate taken there (`corsair_taken`).
  A Gloam interceptor taken at a stop keeps the stop clear for three dawns (`GloamStops.taken`).
- `./gradlew boardTests` keeps two prizes a day between half of what flown spice pays and all of it, in the second beat and the last.
- **The first time** a player is near a ship they could board they are told how, by whether their ship has a collar, and what for (`Prizes.meets`).

## When things go wrong

| What happens | People inside | Blocks and things inside |
| --- | --- | --- |
| The ship is crippled | everyone stays, in a seat or inside | everything stays |
| It is towed | everyone goes with it | everything stays |
| Two docked ships come apart | guests who came by the hatch are put back in their own collar; if their own ship is gone they stay as guests | |
| A pad calls a docked ship away | guests are put back in their own collar | |
| It would go to the hangar | refused while anyone is inside | stay |
| It is scrapped | refused | refused while a block, a creature or a thing is left inside |
| It is refitted | redrawn round them; put by the door if their room is gone | go with their room, or into a crate by the door |
| Every seat is taken in flight | the door says so; wait, or go to the pad | |
| The body isn't loaded | the door loads where it was last seen and waits 5 seconds, then the owner's pad | |
| They log in and the ship is in the hangar or gone | the owner's pad, else home | stay with the ship |
| They get outside the walls | put back by the door within a second | |
| The owner logs out at the helm | the owner gets off first, so the ship stays | |
| The pilot goes inside in flight | the ship stops and stays in the air where it is, while anyone who may fly it is in a seat or inside | |
| Only guests are left aboard in flight | the ship comes down gently, so nobody is stuck up there; between the stars it hangs still | |

While anyone is inside, the place the ship is in stays loaded, and so does its planet. The inside is loaded only while
someone is in it, so machines stop when the last one leaves.
