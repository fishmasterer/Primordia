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
| The screen at the Vehicle Workshop | `client/VehicleEditorScreen`, on top of the Shipyard's `ShipEditorScreen` |
| Refits, holds, upkeep and the questions sieges ask | `VehicleRules` |

`./gradlew vehicleFrameTests vehicleTests` checks the rules. The game tests are in `VehicleGameTests`.

## The editor

The Vehicle Workshop opens the Shipyard's own editor (`docs/shipyard.md`): the same snapping, mirror, undo, groups, check,
paint, share codes and controller buttons. `VehicleEditorScreen` overrides what is about vehicles:

- **Lists.** Five tabs (Start, Frame, Move, Job, Looks), each with a button for each of its lists: `VehicleEditorScreen.Tab`. Starters are
  the vehicle parked by the Workshop, the town's blueprint book and the starters. A list is cut into headed sections by
  `core/civ/vehicle/PartSection`, by what a part does. A row gives its main numbers by name, and the card under the list what
  the part under the mouse does, weighs and costs. "What is it for?" lays out a starter for the job while nothing is built,
  and else opens the parts that help. `VehicleFrameTests` checks that every section has words and parts.
- **Hull by kind.** Spore gives a sea vehicle 200 health, one on land 150 and one in the air 100. So a hull counts a third more on the
  water and a third less in the air. Propellers are twice as fast as wheels, as there. How far its parts change that is ours.
- **Numbers.** `numbers()`: weight, speed, what it holds up, hull, cargo, seats and minutes to build. Under the name are what
  it is for and Spore's three bars.
- **Check.** `check()` turns `VehicleCheck`'s lines into the screen's.
- **Build, Save, Refit parked.** The Workshop's own messages (`WorkshopPayloads`). The player pays from what they carry.
- **Words.** `word("voyage.editor.x")` says `vehicle.editor.x` where there is one, so a line about ships needs a line of the
  same name for vehicles. `VehicleFrameTests` checks that none of them says "ship".

- **Look.** `kit()` and the hooks after it in `ShipEditorScreen` say what the screen is made of. The Workshop's is a medieval
  wheelwright's shop: `Theme.WORKSHOP`, and `VehicleWorkshopLook` for the wall, the banners in the player's colours and the plank floor.

A vehicle has no glow, no tool belt, no hangar, no guide and no Walk mode; those are switched off by the same kind of hook.
`./gradlew runClient -Pshots=vehicle` takes its pictures.

## Designs

`VehicleDesign.framed(layout)` is a design from parts. It saves and travels as one line, `v3|` and the layout's own code.
A design from before, a chassis with parts on its mounts, is a `v1` or `v2` line. It has no `frame()`, and **stays as it
was built**: same numbers, same look, same code. `layout()` gives either as parts; for an old one that is
`LegacyVehicles.convert`, which keeps its parts' hull, seats, hold and armour, and its speed within half a block a second. So an
old vehicle becomes one of parts only when its owner refits it, and pays only for what is new.

The rest of the game asks a design in the old terms, and a design of parts answers them: `chassis()` is Cart or Wagon on
land and Skiff or Barge at sea, by whether it is heavy (over 30 weight); `has(RAM)` is true of any part whose file says
`"is": "ram"`; plates count for a side only if there are enough there to shield it.

## What the new jobs do

- **A Banner mast** brings 3 loyalty a day to cities within 64 blocks of where it is parked, once a day for each town and city.
- **Horns, drums, harps and stages** preach: see `docs/preaching.md`. With a weapon aboard they are silent.
- **A tap rig** parked within 12 blocks of your town's Claim Post adds a quarter to what the post pays that day, at least 1.
  At a wellspring it fetches what is in the store instead (`docs/wellsprings.md`).
  A post counts one rig, and a rig works one post.

A mast and a rig count only while the vehicle is loaded, not knocked out, and nobody drives it.

## What a vehicle is for, and how many

`FleetRules.purpose` says what any design is for, old ones too: a weapon makes it Military, else a mast, horn or stage Missionary,
else a tap rig Harvester, else a crate Trader.

- **Limit.** For each city a town holds, its own counted, it may have 1 vehicle [Spore], 5 more for the hall [Spore, from its
  wiki] and 1 for each finished house [ours; Spore 3], up to 24 in all [ours]. It may have 2 harvesters a city, counted apart [Spore]. What its
  Workshops and siege camps are building counts. A town over its limit keeps what it has and builds no more. `Vehicles.fleet` and
  `Vehicles.full` answer for the world; the server setting `vehicleLimits` turns it off.
- **What a held city is best at.** Martial: Military. Devout: Missionary. Merchant: Trader. Builder: Harvester. Hermit: nothing. New
  vehicles of that kind cost a quarter less at the Workshop, and a Devout city also makes the town's preachers a step better.
  Refits and siege camps cost the same as ever.

The numbers are in `civ_tuning.json`, section `vehicles` (`FleetTuning`).

A crew can be sent places on its own: `docs/vehicle-orders.md`.

## In the world

The entity's box is the vehicle's body, 1.4 to 2.6 blocks wide (`FrameStats.box`), so that it fits a gate; what sticks out
is looks. Riders sit on the seat parts, and the front bench drives (`FrameStats.seats`). It is drawn as a ship is, by
`ShipClient.ShipRenderer`, at half the size, and its wheels, oars, arms and rudders move by the ship's channels
(`ShipAnim`): SPEED for what rolls, DRIFT for a stroke or a step, SPOOL for a catapult's arm, a ram and a tower's ramp, TURN
for rudders, AIM for a bolt thrower.

## In the air

A town that holds 4 cities, its own counted (`VehicleTuning.AIR_CITIES`), may build what flies, unless the server has the
option `civ.air` off; then the parts aren't shown, and what was built stays and flies. `Vehicles.air` says which it is.

`AirRules` (pure) holds the numbers. Jump climbs and sprint sinks. The pilot's own game moves the vehicle
(`VehicleEntity.fly`), and the server holds each of its messages to what the vehicle can do (`VehicleEntity.mayFly`, asked by
`VehicleSpeedMixin`): how far it goes, its ceiling and the shut skies.

| | Balloon | Plane |
| --- | --- | --- |
| Takes off | from anywhere | at 5 blocks a second, so from a road, or from water on floats |
| Goes | 4, or 6 with a propeller; stands still in the air | 12; under 5 it sinks 2 a second |
| Climbs, sinks | 1.5, 1.5 | 2, 3 |
| Ceiling over the ground | 40 | 64 |
| Nobody at the helm | sinks 1 a second | glides down at 2 |

- **Landing** on a road or water costs nothing. Elsewhere, faster than 4.5 a second, it costs a tenth of the hull, and never
  the last tenth.
- **Shut skies** (`Skies`): nobody flies inside the wall of a city or town that isn't theirs, at any height, nor within 20
  blocks outside it unless their own town is fighting a siege of it. The pilot's game is told of the skies within 72 blocks
  once a second and slides along their edge.
- **Storms**: nothing takes off, and balloons come down.
- **On the ground only**: opening the hold, trade, preaching, banners, refits and crew orders.
- **Beaten** in a siege, it sinks with its riders and lies knocked out where it lands. Elsewhere it breaks up as any vehicle
  does, and its riders fall slowly.

## Walking on one

A vehicle with 4 or more Deck parts (`VehicleTuning.WALK_DECKS`; any part whose file says `"deck": true`) is solid to
players on foot, and carries them while someone else drives. It works as on a ship: `FrameStats.solid` gives the boxes, a
block to a cell and without the soft parts, `HullWalk` does the steps, and the walker's own game does the walking
(`OnHull`, for any entity that is `Decked`). The server only lets them be off the ground (`VehicleEntity.holdWalkers`).

Walkers are no crew and take no seat. The vehicle still moves as its one box: where a deck meets the land, the land takes
the walker off. One that is knocked out holds nobody. Citizens, creatures and items are not carried.
