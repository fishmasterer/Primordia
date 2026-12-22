# The Shipyard: ships built from modules

A ship is a grid of modules: cockpit, reactor, drive, engines, holds and so on. The Shipyard is the screen the Launch
Pad opens to build it. The design is https://claude.ai/artifact/LNmsbNXS6V5q6TzSxsTiEG; this is its step 1.

![The Shipyard](shipyard-build.png)

| Part | Where |
| --- | --- |
| The grid, share codes, old designs as modules | `core/voyage/ship/ShipLayout`, `Starters` |
| A module's data | `ModuleVariant`, `Modules`; files in `data/<ns>/ship_modules/` |
| Numbers | `ShipStats.of` |
| What is wrong with a ship | `FlightCheck.of` |
| Where a module can go, Mirror | `Snap` |
| Items to pay and items given back | `ShipCost` |
| Drawing | `ShipMesh.of(layout)`, `ModuleSkin`, `client/ShipClient` |
| The screen | `client/ShipEditorScreen`, `ShipModuleList`, `ShipPreview` |
| Refit on the server | `Voyage.refit` |

## The grid

- 5 wide, 3 high, 7 long, one block a cell. Cells count from the left, bottom, back corner; the nose points along z.
  Everything that measures a cell asks `ShipLayout.PIXELS`.
- Two modules are joined when each lets the other's side snap (`join` in both files). Everything has to be joined, by
  some chain, to the cockpit.
- `open` is the side that must stay clear: behind an engine, in front of a hardpoint, outside a bay door.
- The body's collision box is still the entity's own and does not change with the layout.

## Numbers

| Number | How |
| --- | --- |
| Speed | 25 + thrust - mass / 10, from 6 to 26 blocks a second |
| Turn | 80 degrees a second plus what modules add, less 1 for each 4 mass over 130 + 100 an engine; 30 to 120 |
| Reach | the drive's range, shorter in proportion once mass passes 480. Hops, warps and the galaxy map all go by it; home is always open, and so is a planet the ship is beside |
| Hull, cargo, seats, energy, belt | added up; at most 300, 54 slots, 8, 12 and 9 |
| Power | made by the reactor against wanted by everything. Being short is a warning for now |

More mass never makes anything better, and a test checks it. The scale is set so that a Dart, Hauler or Ark, with any
of the old parts, has exactly the hull, speed, cargo, seats and energy it had before modules.

## The flight check

`FlightCheck.of(layout, found, now, aboard)` runs live in the screen and again on the server.

- **Errors stop a refit**: no cockpit, reactor, drive, cell, engine, bay door or gear; two of something a ship has one
  of; a loose module; a module outside the box; gear that can't carry the mass; too little energy for the drive's
  longest hop; a module or tool you haven't found; more tools than belt slots.
- **Warnings don't**: short of power, too few seats, a blocked engine, hardpoint or door, no shield, cargo that won't fit.
- What a ship already has is never locked, so nobody is stuck with a ship they can't change.
- "Fix it" goes to the first line: it shows the module at fault, or opens the group that has the one missing.

The server also refuses a refit that leaves a rider without a seat, or cargo or specimens without a slot. It says so and
drops nothing.

## Paying

`ShipCost.refit(saved, wanted)` nets the two ships item by item: you pay for what is added and get back, in full, what is
taken off. The server works it out from the layout it saved, never from the client. Paint, the name and moving modules
are free. A wrecked ship is made again for half its worth, as before.
Its record then keeps the half nobody paid (`ShipRecord.owed`), and modules that come off settle that before anything is
given back. Without it, wrecking and stripping a ship over and over would make items.

## Adding a module

A datapack or mod file, `data/<ns>/ship_modules/<name>.json`:

```json
{"kind": "engine", "name": "Ember engine", "description": "...", "class": "A", "mass": 30, "power": 1,
 "gives": {"thrust": 6, "hull": 4}, "cost": {"minecraft:iron_ingot": 1}, "unlock": "", "limit": 0,
 "join": ["front", "left", "right", "up", "down"], "open": "back",
 "boxes": [[2, 2, 0, 14, 14, 16, "ENGINE"]]}
```

`gives` takes `thrust turn seats cargo pens hull energy make ring belt carry shield`. `unlock` is a find, such as
`ring2`, `corsair` or `rank4`. `boxes` are pixels inside the cell, then a `ShipMesh.Mat`. A file that is wrong is
skipped with the reason in the log. A ship with a module nobody has any more keeps it: the flight check names it.

The ids of modules that were ship parts before are the old ids (`tank`, `fuel_scoop`), because the rest of the game
still asks for a `ShipPart`.

## Saves and share codes

`ShipLayout.encode()` is one line, on the ship's record, on its body and in Copy:
`m1|name|hull paint,trim paint|tool,tool|module=cells;module=cells`. `decode` also reads every design from before modules.
`primordia_voyage` is at version 4: the step from 3 turns each record's hull and design into a layout. The conversion
gives the same ship every time, so a body in an unloaded chunk and its record agree.

## Later

Reactor classes that limit the ship, power shared out in flight, an engine station, modules of two cells and gear that
moves are step 2. Building from nearby chests, Ship Plans and several ships are step 3. Empire lines and salvage are
step 4, rooms and docking step 5. None of them are approved yet.
