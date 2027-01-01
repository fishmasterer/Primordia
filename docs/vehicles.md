# Vehicles

A Civilization vehicle is parts on a grid, like a ship: a `ShipLayout` whose parts' ids start with `v_`. Its build
space is 5 wide, 4 high and 7 long, and a cell is one block (a ship's is two). What the parts add up to is what it is:
land or sea, how fast, how much it carries, and what it is for.

## Where things are

| What | Where |
| --- | --- |
| The parts: look, weight, cost, joins and what each does | `data/primordia/vehicle_parts/v_*.json`, written by `tools/vehicle-parts/make.py` |
| Reading them; datapacks may add more | `VehicleParts`, `VehiclePartSpec` |
| A vehicle's numbers | `FrameStats` |
| What stops a build, and the fix offered | `VehicleCheck` |
| Numbers that belong to no part | `VehicleTuning` |
| A design: its name, code and parts | `VehicleDesign` |
| What the editor has to start from | `VehicleStarter` |
| The Yard, which the Vehicle Workshop opens, and its editor | `client/YardScreen`; `client/VehicleEditorScreen`, on top of the Shipyard's `ShipEditorScreen` |
| The camera beside the pad while either is open | `PadCamera`, `client/YardView` |
| Who works at a pad | `civ/vehicle/Benches` |
| The pad's shape, a build's stages and who pays | `VehiclePad`, `VehicleStages`, `VehiclePay` |
| The pad in the world, tows and trials | `civ/vehicle/Pads`, `Tows`, `Trials` |
| Refits, holds, upkeep and the questions sieges ask | `VehicleRules` |
| Where each seat is, how high its cushion and how much room is over it | `FrameStats.seats` |
| How a body sits | `core/anim/Seated` |

`./gradlew vehicleFrameTests vehicleTests seatedTests` checks the rules. The game tests are in `VehicleGameTests`.

## The two screens

The Vehicle Workshop opens the **Yard**, where the player picks what to do, and the Yard opens the **editor**, where parts are changed.
Both are in the thin style (`docs/ui-kit.md`) over the pad itself: `YardView` puts the camera beside it, hides what stands there and
draws what is on the screen in its place. The player stays where they are. A pad that isn't loaded, as from the Planner, has no such
view, and the screens draw the vehicle by itself.

**The Yard** has one row of pictures (`ui/CardRow`) with four lists: Vehicles, Designs, Lost and Starters. A town with nothing yet starts on
Starters, where one press builds a cart. What is picked stands on the pad, see-through where it isn't there. The bone button is the
likeliest thing to do with it, and the words under it are the rest; what can't be taken back takes two presses.

| Card | The button | The words |
| --- | --- | --- |
| A vehicle on the pad | Change it | Try it, Share code, Scrap it |
| A vehicle elsewhere | Tow home | Try it, Share code |
| A design | Build | Try it, Change it first, Share code, Share with the town, Delete it; the leader locks what is on the shelf |
| A share code that was pasted | Build | Try it, Change it first, Share code, Keep it, Forget it |
| A lost vehicle | Build again | Change it first, Share code, Forget it |
| A starter | Build | Try it, Change it first |

**One player at a time.** An open editor says so every two seconds (`Action.EDIT`, with the design when it changed) and `Benches` keeps
the pad for it until it leaves or is silent for five. Whoever else opens the Workshop sees the name and the design as it changes (`WorkshopPayloads.Bench`) and
can't build, change, scrap or tow there meanwhile. Nothing of this is saved.

## The editor

`VehicleEditorScreen` has the Shipyard's snapping, mirror, undo, groups, paint and layout (`docs/shipyard.md`). What is its own:

- **The shelf.** Four lists (Frame, Move, Job, Looks) of part pictures, under headings by `VehiclePartSpec.Group` and in the order of `PartSection`.
  The part under the mouse, in the hand or picked says its name and what it does beside the lists' names. "Search all parts" (Ctrl+F) looks
  through all four. A part the town can't use yet is grey and says what opens it.
- **The bars.** Speed, Health and Power, with a gold bit for what the part that is told about would add at its best place. Tab shows all
  the numbers (`numbers()`, `fine()`).
- **The pin.** The first line of `VehicleCheck` stands at the place it is about, with what mends it. F does that: it puts the missing part
  where it is shown see-through, makes the change, or turns to the part at fault.
- **Keys.** With a part picked or in the hand a line says them: R turns, F flips, G takes another, Del takes off. M is the mirror. The arrow keys
  and Enter place a part without the mouse.
- **On a controller.** Bumpers change the list. The stick goes along the shelf and A takes a part up. Up or down on the d-pad goes
  between the shelf and the vehicle, where the stick goes from part to part. X does what the pin offers, or else undoes; Y undoes.
- **The first vehicle.** For a town that has none, and a player who has not done that lesson (`CivLessons`), the Workshop opens the editor with a guide (`FirstVehicle`), not the Yard. It offers three
  ready frames: a stage wagon, a trade cart and a war cart. Then it offers what moves it, where the driver sits and the part that gives it its job,
  each see-through in its place with the shelf open at it, and last the price. What is next is read off the design, so parts fitted any other way
  count too, and the pick locks nothing. The price says how much iron there is still to smelt, and a design left there is there again until the
  game is closed. Leave goes to the Yard, which has everything as ever. A Field Workshop has no guide.
- **Leave** goes back to the Yard. With changes that aren't kept it takes a second press, and "Keep design" saves them.
- **Half a screen.** Under 400 fine pixels across, the part's line stands over the lists' names and the search is one word.

And of what is under it:

- **Hull by kind.** Spore gives a sea vehicle 200 health, one on land 150 and one in the air 100. So a hull counts a third more on the
  water and a third less in the air. Propellers are twice as fast as wheels, as there. How far its parts change that is ours.
- **What is sent.** The Workshop's own messages (`WorkshopPayloads`). The server answers a Save, Share, Delete or Lock with the lists as they are now and a line to show. Who pays is under "The pad".
- **Saved designs.** `DesignEntry` is one: an id, its name, its line, who saved it, when, and whether it is locked. Each player has a
  garage (`VehicleRules.GARAGE_SIZE`, 60) and each town a shelf (`SHELF_SIZE`, 200); both keep to `VehicleBook`'s rules. Every build,
  refit, siege engine and Save goes to the player's garage; Share puts one on the shelf. None goes unless it is told to:
  saving under a name that another design has asks to replace it or keep both ("Cart 2"), a full garage takes no more, and
  Delete takes two presses. The server never replaces one without an id to replace (`Action.REPLACE`, `SWAP`). On the shelf, whoever
  shared a design or a steward changes it, and nobody a locked one until the leader unlocks it.
  The line is kept as it was written: one the game can't read is greyed in the list and stays in the save.
- **Which design a vehicle is.** The town's fleet has the saved design's id for each vehicle, so a renamed design still counts what was
  built from it. A vehicle from before that got the design of its name when the save was upgraded, which is only a guess: when it is next
  loaded it gets the one on the shelf that is the same vehicle, or puts its own there (`VehicleSavedData.adopt`).
- **Lost vehicles.** A wreck leaves a `LostVehicle` with its town: its design's line, its plate, where, how and when, and what it carried
  most of. 20 are remembered. Build again is a build at full cost that names the lost one; the new vehicle gets its plate
  (`VehiclePlate`) and it is no longer lost. Selling one leaves no record. `where` names
  the nearest rival city within 250 blocks, or else the place; Forget it takes one off the list (`Action.FORGET`).
- **Your vehicles.** `WorkshopPayloads.Mine` is one row: every vehicle the town has, and what stops it from being changed, if
  anything (`Can`: someone aboard, in work, knocked out, flying, on its way home, or not on the pad). The Yard opens with the one on
  the pad. Save changes pays for what is new, by its id.
- **Words.** `word("voyage.editor.x")` says `vehicle.editor.x` where there is one, so a line about ships needs a line of the
  same name for vehicles. `VehicleFrameTests` checks that none of them says "ship".

A vehicle has no glow, no tool belt, no hangar, no guide and no Walk mode; those are switched off by the same kind of hook.
`./gradlew runClient -Pshots=pad` takes the pictures: a vehicle at each stage, the outline, both screens at three sizes, and a wreck.
`-Pshots=seats` takes those of bodies aboard new and old vehicles, and of the list of your vehicles.

## Wrecks

A town's vehicle that is beaten outside a siege or a raid is a wreck (in one it is only knocked out, `docs/knock-outs.md`). The wreck lies where
it was, on the ground or the water under it, with all its cargo and half of what it was made of.

- **Where it is kept.** A `Wreck` is in `VehicleSavedData` with its things, and nowhere else. `WreckEntity` only shows it: it is never
  saved, and `Wrecks.look` makes it again once a second wherever a wreck's place is loaded. So a wreck can't be there twice or go
  with a chunk, and one that nobody is near still runs out.
- **Taking from it.** Using it opens it like a chest that nothing goes into (`Wrecks.Hold`). Its owners may at once, a town at war with
  them after 10 minutes, nobody else. It shows 54 stacks; more move up when it is opened again. Empty, it is gone.
- **How long.** 7 days of game time (`WreckRules.STAYS`). Then what is left goes to the chests that touch its home pad, and what they have
  no room for is set down there, or by the Hall if the Workshop is gone or its land is another town's, where it doesn't vanish. A town has 20 at most: the oldest goes home early.
  Over a bottomless pit it goes home at once.
  Where a town is no more, its wrecks fall apart and their things lie there for anyone.
- **Finding it.** The Atlas has a mark for each. With a compass in the hand the compass strip shows those in this world, on a planet always.
  Its Lost card in the Yard says how many days it stays.
- Forgetting a lost vehicle or building it again does nothing to its wreck. A vehicle of no town still drops its things.

## The plate

`VehiclePlate` is what is remembered of the vehicle itself: the day it was built, how far it went, loads, fights and rebuilds. A load counts when
the hold is emptied 32 blocks or more after it was filled; a tow adds nothing. Blows within 5 minutes of each other are one fight. It is on the Yard's card, and
a mallet used on a whole vehicle reads it. It gives nothing.

## Who may do what

`WreckRules.hurts` has the rules and `Guard` asks it.

| Who strikes | Parked on its town's land | Parked elsewhere | With riders |
| --- | --- | --- | --- |
| A player of another town, or their creature | no | at war | at war, but not on its town's land |
| Its own town | no | yes | yes |
| Any other creature | no | no | yes |
| Fire, lava, an explosion | no | while its town is at war | yes |

In a siege or a raid of its town everyone counts but a player who isn't at war with it.

- **A mallet** mends a tenth of the hull a use, a second apart, for some of what the vehicle is made of most; all of it comes to about a quarter
  of its cost, as at the Workshop. Not while they fight there.
- **In the way.** A vehicle that stands empty on another town's pad or in its gate for 10 minutes is towed home.

## Vehicles of your own

A **Field Workshop** (`Vehicles.FIELD_WORKSHOP`, the Vehicle Workshop's block and block entity over again) builds vehicles that are a
player's and no town's. It asks for the Civilization stage or a town, stands anywhere the player may build, and needs its pad clear.

`Owners` answers whose a vehicle is. A **keeper** is a town's id or a player's: `VehicleEntity.keeper` is the town, else the
`owner`, and `VehicleSavedData` keeps fleets, wrecks, lost vehicles and tows by it, with a mark (`own`) on those that are players. So `town()` is
null for a player's own, and whatever asks for a town's vehicles (upkeep, the town's limit, sieges, preaching, wellsprings, crews sent on errands) passes them by.

| What | Who |
| --- | --- |
| Drive it, open its hold | its owner, the members of the town they live in, their team |
| Change, scrap, tow or rebuild it | its owner |
| Its wreck | its owner; an enemy at war after 10 minutes, as for a town's |
| Strike it | its owner off their own land; a player whose town is at war with the owner's town, not on the owner's or their town's land. The rest is as in the table above, by the owner's town |

- **Limit.** 2, those being built counted; the server setting `personalVehicles` (0 turns Field Workshops off, and what stands stays).
- **No weapons** (`VehicleRules.armed`), by a build or a change. No upkeep, and no held city makes them cheaper.
- **On somebody else's land** (a player's, a team's or a town's where the owner is neither member nor ally) it is towed home after 10 minutes with nobody
  aboard and its owner not within 48 blocks. If its home is a stranger's land too, it is moved off to the nearest that isn't. Nobody can break it, so nobody has to live with it.
- **A siege or raid** of the owner's town counts for it as for the town's own, but it is wrecked there, not knocked out.
- **Leaving a town** changes nothing: the vehicle goes with its owner.
- **Paying from chests** by a pad takes only from those the player could open by hand, at either Workshop (`Pads.open`).

## Loading posts

A **Loading Post** (`LoadingPostBlock`, `LoadingPosts`; the numbers are in `PostRules`) moves a stack every half second between the chests that touch it, on the same
land as it, and the hold of a vehicle that stands within 7 blocks of it.

- **By hand**, for whoever may open chests there: an empty hand turns it from emptying holds to filling them and back, an item joins or leaves the
  9 it can be told to keep to, and sneaking with empty hands it moves anything again. A line says what it does then; there is no screen. The arrow on it is only looks (`FILLS`).
- **Whose vehicles.** Those that whoever set it down may use (`Owners.uses`), wherever they are now. A stranger's post by a parked vehicle does nothing.
- **Two posts at one spot** work together: what one takes out there, the other never puts in. So goods can go both ways.
- What each does is kept in `VehicleSavedData` (`Posts`), not in the block, so that a crew far off can be offered it. A post named on an anvil is listed by that name.

A crew runs between two of them: `docs/vehicle-orders.md`, "Between two posts".

## The pad

A Vehicle Workshop has a pad before it, on the side it faces: 9 blocks wide, 11 long and 7 high (`VehiclePad`). It is ground, not
blocks: nothing is placed for it but by a town's builders. Vehicles are built, changed, mended and scrapped there and nowhere else.

- **Placing one.** Holding a Workshop shows the outline, with what is in the way in red (`client/PadPreview`). The pad has to be clear and
  level, give or take a block. On the town's own land it may be rough: the builders fell trees, dig, fill up to 3 deep and lay
  dirt path, a few blocks at a time (`Pads.clearNext`). A field or a garden of the citizens is cleared like the land itself, its water
  too. They never touch what somebody built.
- **On a ward.** The citizens plant nothing in a ward that a pad reaches into, or where builders are at work on anybody's plan
  (`TownGardenLayer`).
- **Over water** it is a slip: it takes boats and what flies, not what rolls.
- **Going up.** A build shows on the pad in four stages of a quarter each: frame, what moves it, its job, paint (`VehicleStages`). The
  server sends the stage; `client/WorkshopRenderer` draws the vehicle so far, the corner posts and the crane arm.
- **Blocked.** A blocked pad starts no build, and names what is in the way. A build that ends on one waits, paid for, until it is clear.
  A build from before Workshops had pads ends the way it did then.
- **Breaking a Workshop** that is building gives back what the build cost (a town's, three quarters, which is the least it can have cost).
- **Paying.** First the player's pockets, then chests that touch the pad or the Workshop, then, for a player with the Build right, logs and planks from the
  town's stockpile at 4 and 1 materials each (`VehiclePay`). All of a cost is there or nothing is taken.
- **Tow home.** A vehicle that is idle and empty is called to the pad: it takes as long as a walk from where it is, 10 seconds at
  least, and 5 minutes from another world. It is free. While the pad is taken it waits. A tow is saved.
- **Try it.** Drives a copy of the design for 60 seconds, within 48 blocks of the Workshop (`Trials`). It costs nothing, holds nothing, can't
  be hurt or used for work, and is never saved. At the end the player is back where they stood and the design is back on the screen.

## Designs

`VehicleDesign.framed(layout)` is a design from parts. It saves and travels as one line, `v3|` and the layout's own code.
A design from before, a chassis with parts on its mounts, is a `v1` or `v2` line. It has no `frame()`, and **stays as it
was built**: same numbers, same look, same code. `layout()` gives either as parts; for an old one that is
`LegacyVehicles.convert`, which keeps its parts' hull, seats, hold and armour, and its speed within half a block a second. So an
old vehicle becomes one of parts only when its owner refits it, and pays only for what is new.

The rest of the game asks a design in the old terms, and a design of parts answers them: `chassis()` is Cart or Wagon on
land and Skiff or Barge at sea, by whether it is heavy (over 30 weight); `has(RAM)` is true of any part whose file says
`"is": "ram"`; plates count for a side only if there are enough there to shield it.

## Sitting

A rider is drawn sitting: `CreatureRenderer` asks `VehicleFeel.seated`, which hands the seat and the body to `Seated.sit`. It works
from the body's spine and legs, so any number of legs will do: the rump goes on the cushion, the back up, the hind legs over the front
edge, and a body too big for its seat is drawn smaller (never under 0.35 of its size). Only the look changes, not the hitbox. The
heights are read from the part's own boxes, so a new seat in a datapack needs nothing more. `v_stirrup` is for standing.
`FrameStats.seats(VehicleDesign)` gives the seats of designs from before parts too. `SeatedPreview` draws a sheet of bodies on seats.

## Built around your body

Any body may use any seat. What changes is how well it does (`core/craft/CraftRules`, `Rider`, `SeatFit`; the game's side is `Riders` and
`VehicleEntity.measure`).

- **Seats come in sizes.** Pod (small bodies, weight 1), the plain seats, Broad seat, Great seat and Great cabin. `Rider.share` is how much of its size a
  body keeps on a seat, by the same `Seated.share` it is drawn with. Under 0.78 it is **cramped**: a driver turns up to 30% slower, a crew member loads weapons
  that much slower, and both see soft dark edges in first person. Nothing else changes, so a vehicle from before keeps working. A perch to stand on holds anybody.
- **The editor** shows you in the driver's seat and your Workers' body in the others, at true size (`VehicleEditorScreen.pilot`). `VehicleCheck` adds a warning with
  what it costs, and F swaps in the lightest seat that fits. A seat's card says "fits you" or "too small for you".
- **Arms.** One pair works one station. Each arm past that works another, a long one or a tentacle two (`CraftRules.jobs`). The best hands aboard load the
  bolt thrower or catapult; a driver with both hands on the bar, or none, is slower at it than somebody in another seat.
- **The harness** (`v_harness`) goes on the front of a land vehicle. Whoever is in it walks and pulls: 14, by their height from half to half as much again. Empty it gives
  nothing. It never steers while there is a seat. Any weight can be driven by anybody with one.
- **A closed cabin** keeps a planet's air and heat off whoever sits in it (`Planets.second`), and what their own body stands needs no cabin at all.
- **When it breaks up** (`Riders.escape`) everybody floats down from the air as before. A body that glides is thrown clear, one that swims gets its breath and speed under water, and
  one that digs is out of sight for 8 seconds and whatever hunted it forgets it.
- **Each people's own.** `PeopleCraft` lays out a cart or a boat for a way of life (`docs/peoples.md`) and a body: `CityCraft` gives them to a city's road parties, its harbour's
  patrol and a planet's traders and war parties. A captured one keeps the seats it was made with. The war wagon that comes out of a walled city, and the rams of a planet's war party, are still the old designs.

## Over rough ground

- **A step is a block.** Whatever goes on wheels, tracks or legs drives up one block (`VehicleEntity.CLIMBS`), as a horse does, whoever drives. A fence still stops it, and so does a wall of two but for the climbers below. Before, wheels went up 0.6 of a block and stood still at the first step in natural land.
- **Up a bank.** What is big or long climbs higher (`climb` in a part's file, `Terrain.climbs`): great wheels, tracks and legs 2 blocks, the jointed and the spring leg 3. The least of its
  wheels counts, and a vehicle over 1.6 times the weight it pulls climbs no more than a step. It goes up bit by bit (`Climbing`), 2 to 3 blocks a second.
- **Wild ground only.** Banks are the blocks of the tag `wheels_climb`, not on the land of anyone but its keeper and not on a siege's ground (`Climbing.wild`; the server says, as only it knows whose land it is). So a
  wall of two that somebody built stops every vehicle, as before. Its wheels scrape at it and the driver reads why.
- **Leaves.** It drives through the leaves of wild trees, slower, and nothing breaks (`VehicleLeavesMixin`). Leaves that somebody placed are a hedge and stop it, and trunks stop it. A planet's own trees
  have placed leaves too, so there it drives through all leaves but on the land of others.
- **Gaps.** A vehicle is held by either side of a gap: by its box, or a long one by its first and last wheels (`Terrain.reach`). Speed carries it further, a heavy one less (`Terrain.leap`). On the land of others it
  gets over no more than its box is wide, so a moat holds. A wider gap it falls into.
- **Trees.** A heavy vehicle over 3.5 blocks a second snaps a tree of up to 7 logs (`Works.snap`), by the saw's rules for what is a tree and where it may be felled. A bigger one takes a saw.
- **Crews** plan with the same limits (`Footing.Ground.up`, `bank`, `CrewGround.spanned`): round a bank or a wall they can't climb, straight over a gap they can.
- **The editor** says how high a design climbs, how wide a gap it rolls over, and whether it snaps thin trees.
- **Its body rides on its wheels** (`Suspension`). Each wheel, leg or track of the design feels for the ground under it. The body lies on the plane nearest to them all, and each
  wheel goes up or down by itself to stay on the ground. Where one is up as far as it goes, the body is lifted (`Suspension.sunk`), so none is in the ground. So it is right for any design. The height is sprung in the world (`Handling.Body.ride`), so a step of
  a block is a rise and not a jump, for the riders and the camera too.
- **Speed.** Wheels are slower uphill and a little faster downhill (`Suspension.pull`); legs go the same. A driver who lets go rolls on for a moment. Scraping along a wall or a tree
  costs little; running straight into one stops it.
- Only the look tips. The box that moves is level, `getY` is where it stands, and the server knows nothing of the lean. Someone walking its decks finds them level, and
  "Ship leans" off keeps the driver's view level.
- What stands on a low body has a dark base under it (`ShipMesh.necks`), or the sky would show between the two as soon as the vehicle tips.

`./gradlew drivePreview` draws a recorded drive (`DrivePreview`). The game tests `aCartDrivesOverRoughGround` and `aCoachDrivesOverRoughGround` drive one.

## What the new jobs do

- **A Banner mast** brings 3 loyalty a day to cities within 64 blocks of where it is parked, once a day for each town and city.
- **Horns, drums, harps and stages** preach: see `docs/preaching.md`. With a weapon aboard they are silent.
- **A tap rig** parked within 12 blocks of your town's Claim Post adds a quarter to what the post pays that day, at least 1.
  At a wellspring it fetches what is in the store instead (`docs/wellsprings.md`).
  A post counts one rig, and a rig works one post.

A mast and a rig count only while the vehicle is loaded, not knocked out, and nobody drives it.

## What a vehicle is for, and how many

`FleetRules.purpose` says what any design is for, old ones too: a weapon makes it Military, else a mast, horn or stage Missionary,
else a tap rig, bore head, reaper, drill, saw or net Harvester, else a crate or a pen Trader.

- **Limit.** Land, sea and air vehicles each have a limit of their own [ours]. For each city a town holds, its own counted, that is 1 [Spore's
  code], 5 more for the hall [a wiki on Spore] and 1 for each finished house [ours; the wiki has 3]. The three kinds together never pass 36 [ours].
  Harvesters are counted apart, whatever they go on, 2 a city [Spore's code]. What its Workshops and siege camps are building counts.
  A town over a limit keeps what it has, all of it works, and it builds no more of that kind until it is under. `Vehicles.limits` gives how many a
  town has and may have of each kind (none in the air until it can build there), `Vehicles.fleet` the totals and `Vehicles.full` why there is no
  room; the server setting `vehicleLimits` turns it off. The numbers are in `civ_tuning.json`, section `vehicles`.
- **Old worlds.** A vehicle saved before this counts by the design it was built from, else as a land vehicle, until it loads and shows its own.
- **Price.** A new vehicle takes money as well as its items [Spore's]: 1,000 for land, 1,500 for sea and 3,000 for air, before `money_scale`
  (`price_land`, `price_sea`, `price_air`; `FleetRules.price`). A harvester costs what its kind does. The town's fund pays when the build starts,
  or the player's purse where they may not spend the fund or it holds too little; at a Field Workshop always the purse. A Workshop broken
  during a build gives the money back to whoever paid, and a build from before this gives none. Changes, sieges' camps and mending take no money.
- **What a held city is best at.** Martial: Military. Devout: Missionary. Merchant: Trader. Builder: Harvester. Hermit: nothing. New
  vehicles of that kind cost a quarter less at the Workshop, in items and in money, and a Devout city also makes the town's preachers a step better.
  Refits and siege camps cost the same as ever.

The numbers are in `civ_tuning.json`, section `vehicles` (`FleetTuning`).

## Mending

A damaged vehicle mends by itself on its town's land, in a city the town holds and by its own Workshop: from nothing to whole in 5 minutes
(`mend_seconds`), for no cost. It starts 10 seconds after the last hit, and not while a siege or raid is fought there. Spore's vehicles heal in
their city too; the rate is ours. A knocked-out vehicle still has to be mended at a Workshop, for a quarter of its cost: it is towed on to the pad, or beside it where that is taken, and winched on to it to be mended. The server setting
`vehicleMending` turns it off.

A crew can be sent places on its own: `docs/vehicle-orders.md`.

## In the world

A cell is a block and a half a side (`VehicleTuning.BIG`, `FrameStats.size`), for old designs too. One with rail wheels or a bore head
is a block to a cell, because rails and bored tunnels are. The entity's box is the vehicle's body, 1.4 to 2.8 blocks wide
(`FrameStats.box`), so that it fits a gate 3 wide; what sticks out is looks and may reach into a wall. A Workshop builds in 20
seconds, 40 for a heavy vehicle and 60 for one that flies; a siege camp still takes 2 or 4 minutes (`VehicleRules.campTicks`). Riders sit on the seat parts, and the front bench drives (`FrameStats.seats`). It is drawn as a ship is, by
`ShipClient.ShipRenderer`, at its own size, and its wheels, oars, arms and rudders move by the ship's channels
(`ShipAnim`): SPEED for what rolls, DRIFT for a stroke or a step, SPOOL for a catapult's arm, a ram and a tower's ramp, TURN
for rudders, AIM for a bolt thrower.

## How it handles

`Handling` (pure) holds the numbers. Boats are modelled on the mod Small Ships and what flies on Immersive Aircraft; there is
no block physics. The box a vehicle moves as always stays level: how its body lies is looks only.

- **The helm** (`helm`, `bite`) goes over a little at a time, slower on a heavy vehicle, and a vehicle turns best at speed.
  Standing still it has a quarter to a third of its turn, a balloon more, and one on legs all of it. The pilot's own game
  turns it; the server hears its heading from there.
- **Roads** (the tag `vehicle_roads`) add 2 to what wheels and tracks do (`VehicleRules.ROAD_BONUS`) and rough ground takes its share of the rest: a quarter at most (`VehicleTuning.OFF_ROAD`), less for a part that is good on it. Crates hold a
  land vehicle to 10 on a road and 6 off one before that share, boats and what flies to 6. Legs take no notice of a road.
- **Sails** (`Handling.Sails`) have 4 settings that stay put. Forward and back set one more or one less, and one again every 8
  ticks held; jump furls or raises them all. Furled, forward rows: 75% of its speed with oars or an engine, 35% without. The
  server sets them from the driver's keys (`VehicleEntity.trim`) and tells everyone. A crew sails under full, and with nobody at the
  helm they are furled. Full sail is the speed the editor shows. A furled sail gathers on its yard by the channel GEAR.
- **A boat** runs on when its sails come in and slides a little through a turn, but only with a player at the helm: crews steer as before.
- **A plane** makes 88% of its speed in a climb and 115% in a dive, and a dive carries it with the engine idle.
- **The body** (`Handling.air`, `Handling.sea`, `VehicleEntity.lieDown`): a plane banks up to 32 degrees and tips its nose up
  to 24, a balloon sways, and a boat rocks on waves, more on open sea and in storms, lifts its bow with speed and leans out of
  its turns. Each player's game works it out from how the vehicle goes, so nothing is sent. Under anyone who walks its decks it
  hardly tips.
- **Riders, the view and wakes** are `client/VehicleFeel`. The client setting `shipLeans` off keeps the vehicle you sit in level.

## On rails

A vehicle with **rail trucks** (`rail` in a part's file) runs on the game's own rails: 9 blocks a second with any load, and 2 anywhere else. The rules
are `RailRules`: where it is on a rail, where it comes to after some blocks along the track, and which way a crew sets out.

- The rails steer it. Forward goes the way it faces, back goes backwards. Standing still it can be turned, to go the other way or to drive off across the rails.
- At the end of a track it drives on over the ground, slowly.
- On rails it moves as a box as small as a minecart's and a little off the ground, so slopes and curves are no wall to it. Whether it does is read
  from the rail under it (`VehicleEntity.makeBoundingBox`), so the server and its driver's game agree. Its body is wider than that box: dig tunnels 3 wide,
  and 4 high on slopes, or it goes through the corners.
- A crew looks up to 1,024 rails along the track each way, as far as the world is loaded, and takes the way that comes nearest to where it is going. Where
  the track leads no nearer it leaves it.

## Digging

A **bore head** (`bore` in a part's file) digs a tunnel while its driver holds the jump key: 3 wide, 3 high (4 on slopes), a block every 3 seconds, straight along
the compass. The shape is `BoreRules`; what it may dig is `Boring`.

- Looking more than 25 degrees up or down slopes it half a block for each block, with slabs so that wheels can climb. It turns or levels out only on a whole block.
- It burns a coal for 8 blocks, puts ore in the hold (what doesn't fit is dropped) and destroys the rest. With rails in the hold it lays them down the middle. After a turn
  the few at the corner are left to you. With torches in the hold it hangs one on a wall every 8 blocks.
- It is a harvester: 2 for each city, and it carries a harvester's load. It doesn't raise what a Claim Post pays.

Each of these stops it before anything is touched, and `aBoringWagonDigsOnlyWhereItMay` tests each:

| Limit | |
| --- | --- |
| Who | whoever may use the vehicle at the helm, a town's or a player's own; crews never dig |
| Where | anywhere the driver could dig by hand |
| Land | 8 blocks short of any claim but the vehicle's owner's, at any depth, even with `landClaims` off |
| What | natural ground (`primordia:spice_root_digs` and `primordia:bore_digs`; terracotta only in the badlands), ore and the walls of the town's own spice caves |
| Built things | 3 blocks short of any other block |
| Water, lava, drops | stops beside them |
| Other mods | every block is asked for with the game's break event first |
| `tunnelBoring` off | digs nothing |

## Farm and animals

A part's `work` says what it does in the world as the vehicle goes (`Work`; what it may touch is `Works`, and the pen is `Pens`). A vehicle has one
work part, a bore head counted, but a reaper and a seed drill are one farming set (`ONE_WORK`).

| Part | What it does |
| --- | --- |
| Reaper | cuts ripe crops in a strip 3 wide ahead, plants each again from what it cut or the hold, and keeps the rest |
| Seed drill | tills grass and dirt in a strip 3 wide behind and sows the first seeds in the hold. With no seeds it tills nothing, and it leaves paths alone |
| Saw | fells the whole tree it is driven against in 1 to 5 seconds, its own leaves with it, and plants up to 4 saplings from the hold, of the same kind if it can |
| Trawl net | a catch of fish for each 120 blocks sailed over water 2 deep. Never treasure or junk |
| Pen | 4 animals or villagers |
| Paver | a road; see "Roads" |

- **The key.** The driver taps jump to turn a reaper, drill or saw on and off, and to open a pen while it stands. A net is always out, as jump sets a boat's sails.
- **Who.** Only with a driver, or a crew under orders, at the helm. What a driver turned on stays on for the crew. A crew works as its owner, or as its town's leader.
- **Where.** Nobody's land or the owner's own (`Owners.free`), where the driver could build, and never the ground of a siege. Each block goes through the game's break and place events.
- **The hold.** All it uses and all it gathers. When something doesn't fit, nothing is touched and it stops; a crew's town is told.
- **What is a tree.** Logs that touch, at most 256 and no more than 6 blocks to the side, standing on earth, with 5 leaves of their own that nobody placed, and with no boards, glass, wool, doors or the like against them.
- **Who may be penned.** The game's own animals and villagers up to 1.5 blocks wide, within 4 blocks; not a creature of this mod, and not one somebody else has tamed or holds on a lead.
- **Nobody is lost.** Those in a pen are kept in the vehicle's own save as the game saves them, and drawn from what `Pens.show` sends. A wreck, a sale or a
  refit without the pen lets them out first.
- **Settings.** `vehicleFarming`, `vehicleSaws`, `vehicleTrawling`, `vehiclePens`.

All but the pen make a vehicle a Harvester, with that limit.

## Roads

A **paver** (`work: pave`) lays a road 3 wide ahead of the wheels while its driver or crew has it on, under the same rules as the other work parts.

- It lays whole blocks of `vehicle_roads` from the hold, but no planks, in the place of natural ground, and follows the ground a block up or down. What was dug goes in the hold if it fits.
- Paths, fields, ore and anything built stay as they are.
- Where the ground is more than 2 lower, or is water, it lays planks from the hold at the height it stands on, if there is ground again within 8 blocks (`Work.GAP`), counted from the
  edge. Over a wider gap it lays nothing and says so.
- Setting: `vehiclePaving`.

## Comfort

A part's `comfort` says what it does for those aboard (`Comfort`; `Aboard` does it). The power key opens a small wheel of what there is, or does the one thing there is; the action wheel has the same.

| Part | What it does |
| --- | --- |
| Bunk | 2 riders sleep through the night by a bed's rules (`NestBlock.mayRest`). They stay riders, so the vehicle may go on, and their respawn isn't touched. Setting: `vehicleBunks` |
| Galley | a crafting table, and a furnace (`Galley`) that cooks under way and is saved with the vehicle. What is in it goes the way of the hold: to the wreck, the seller, or the ground when a refit takes it off |
| Closed cabin | the iron cabins but the hooded one. What a mob does with its body or throws hits the vehicle and not the rider. Explosions and what goes through armour still get in, and so does everything while the vehicle is knocked out |

## In the air

A town that holds 4 cities, its own counted (`VehicleTuning.AIR_CITIES`), may build what flies, unless the server has the
option `civ.air` off; then the parts aren't shown, and what was built stays and flies. `Vehicles.air` says which it is.

`AirRules` (pure) holds the numbers. Jump climbs and sprint sinks. The pilot's own game moves the vehicle
(`VehicleEntity.fly`), and the server holds each of its messages to what the vehicle can do (`VehicleEntity.mayFly`, asked by
`VehicleSpeedMixin`): how far it goes, its ceiling and the shut skies.

| | Balloon | Plane |
| --- | --- | --- |
| Takes off | from anywhere | at 5 blocks a second, so from a road, or from water on floats |
| Goes | 4, or 6 with a propeller; stands still in the air | 12, or 10.6 climbing and 13.8 diving; under 5 it sinks 2 a second |
| Climbs, sinks | 1.5, 1.5 | 2, 3 |
| Ceiling over the ground | 40 | 64 |
| Nobody at the helm | sinks 1 a second | glides down at 2 |

- **Never to space.** Only a ship leaves a world by climbing (`Jumps.piloting`). A plane over y 320 is still in its world.
- **Landing** on a road or water costs nothing. Elsewhere, faster than 4.5 a second, it costs a tenth of the hull, and never
  the last tenth.
- **Shut skies** (`Skies`): nobody flies inside the wall of a city or town that isn't theirs, at any height, nor within 20
  blocks outside it unless their own town is fighting a siege of it. The pilot's game is told of the skies within 72 blocks
  once a second and slides along their edge.
- **Storms**: nothing takes off, and balloons come down.
- **On the ground only**: opening the hold, trade, preaching, banners and refits. A crew flies and takes orders in the air: `docs/vehicle-orders.md`.
- **Beaten** in a siege, it sinks with its riders and lies knocked out where it lands. Elsewhere it breaks up as any vehicle
  does, and its riders fall slowly.

## Walking on one

Every vehicle is solid to players on foot, and carries them while someone else drives. It works as on a ship: `FrameStats.solid` gives the boxes, a
block to a cell and without the soft parts (wheels, wings, sails, bags), and for one from before parts its body up to the deck, `HullWalk` does the steps, and the walker's own game does the walking
(`OnHull`, for any entity that is `Decked`). The server only lets them be off the ground (`VehicleEntity.holdWalkers`).

Walkers are no crew and take no seat. The vehicle still moves as its one box: where a deck meets the land, the land takes
the walker off. One that is knocked out holds nobody. Citizens, creatures and items are not carried.
