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
| Refits, holds, upkeep and the questions sieges ask | `VehicleRules` |

`./gradlew vehicleFrameTests vehicleTests` checks the rules. The game tests are in `VehicleGameTests`.

## Designs

`VehicleDesign.framed(layout)` is a design from parts. It saves and travels as one line, `v3|` and the layout's own code.
A design from before, a chassis with parts on its mounts, is a `v1` or `v2` line. It has no `frame()`, and **stays as it
was built**: same numbers, same look, same code. `layout()` gives either as parts; for an old one that is
`LegacyVehicles.convert`, which keeps its hull, seats, hold and armour, and its speed within half a block a second. So an
old vehicle becomes one of parts only when its owner refits it, and pays only for what is new.

The rest of the game asks a design in the old terms, and a design of parts answers them: `chassis()` is Cart or Wagon on
land and Skiff or Barge at sea, by whether it is heavy (over 30 weight); `has(RAM)` is true of any part whose file says
`"is": "ram"`; plates count for a side only if there are enough there to shield it.

## What the new jobs do

- **Horns, drums, harps and stages** bring 1 or 2 loyalty a day to cities within 64 blocks of where the vehicle is parked,
  on top of a Banner mast's 3, or alone. With a weapon aboard they bring none. A city hears one vehicle of a town a day,
  the one that brings the most.
- **A tap rig** parked within 12 blocks of your town's Claim Post adds a quarter to what the post pays that day, at least 1.
  A post counts one rig, and a rig works one post.

Both count only while the vehicle is loaded, not knocked out, and nobody drives it.

## In the world

The entity's box is the vehicle's body, 1.4 to 2.6 blocks wide (`FrameStats.box`), so that it fits a gate; what sticks out
is looks. Riders sit on the seat parts, and the front bench drives (`FrameStats.seats`). It is drawn as a ship is, by
`ShipClient.ShipRenderer`, at half the size, and its wheels, oars, arms and rudders move by the ship's channels
(`ShipAnim`): SPEED for what rolls, DRIFT for a stroke or a step, SPOOL for a catapult's arm, a ram and a tower's ramp, TURN
for rudders, AIM for a bolt thrower.
