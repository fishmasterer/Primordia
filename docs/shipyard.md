# The Shipyard: ships built from modules

A ship is a grid of modules: cockpit, reactor, drive, engines, holds and so on. The Shipyard is the screen the Launch
Pad opens to build it. The design is https://claude.ai/artifact/LNmsbNXS6V5q6TzSxsTiEG; these are its steps 1 and 2.

![A class C ship in the Shipyard](shipyard-class-c.png)

| Part | Where |
| --- | --- |
| The grid, share codes, old designs as modules | `core/voyage/ship/ShipLayout`, `Starters` |
| A module's data | `ModuleVariant`, `Modules`; files in `data/<ns>/ship_modules/` |
| Numbers | `ShipStats.of` |
| What is wrong with a ship | `FlightCheck.of` |
| Where a module can go, Mirror | `Snap` |
| Items to pay and items given back | `ShipCost` |
| Drawing | `ShipMesh.of(layout)`, `ModuleSkin`, `client/ShipClient` |
| Classes, the body, power | `ShipClass`, `ShipBody`, `PowerRules` |
| The screen | `client/ShipEditorScreen`, `ShipModuleList`, `ShipPreview` |
| Refit on the server | `Voyage.refit` |

## The grid

- A cell is two blocks. Everything that measures one asks `ShipLayout.PIXELS` (32). Cells count from the left, bottom, back
  corner of a class A ship; the nose points along z. Bigger classes also have cells at -1, which a share code writes as 9.
- The reactor sets the class (`ShipClass`), and the class sets the build space:

  | Class | Cells wide, high, long | Blocks | Reactor makes | Opens at rank |
  | --- | --- | --- | --- | --- |
  | A | 5 x 3 x 7 | 10 x 6 x 14 | 10 | 1 |
  | B | 5 x 4 x 9 | 10 x 8 x 18 | 16 | 4 |
  | C | 7 x 5 x 9 | 14 x 10 x 18 | 22 | 7 |

  Nothing else has a limit of its own for each class.
- Two modules are joined when each lets the other's side snap (`join` in both files). Everything has to be joined, by
  some chain, to the cockpit.
- `open` is the side that must stay clear: behind an engine, in front of a hardpoint, outside a bay door.

## Numbers

| Number | How |
| --- | --- |
| Speed | 25 + thrust - mass / 10, from 6 to 26 blocks a second |
| Turn | 80 degrees a second plus what modules add, less 1 for each 4 mass over 130 + 100 an engine; 30 to 120 |
| Reach | the drive's range, shorter in proportion once mass passes 480. Hops, warps and the galaxy map all go by it; home is always open, and so is a planet the ship is beside |
| Hull, cargo, seats, energy, belt | added up; at most 600, 54 slots, 12, 12 and 9 |
| Power | made by the reactor against wanted by everything. Being short is a warning: some system then runs slower |

More mass never makes anything better, and a test checks it. The scale is set so that a Dart, Hauler or Ark, with any
of the old parts, has exactly the hull, speed, cargo, seats and energy it had before modules.

## The flight check

`FlightCheck.of(layout, found, now, aboard)` runs live in the screen and again on the server.

- **Errors stop a refit**: no cockpit, reactor, drive, cell, engine, bay door or gear; two of something a ship has one
  of; a loose module; a module outside the class's box, or of a higher class than the reactor; gear that can't carry the mass; too little energy for the drive's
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
`ring2`, `corsair` or `rank4`. `boxes` are sixteenths of the cell, then a `ShipMesh.Mat`, then `gear` or `ramp` for one that moves. A file that is wrong is
skipped with the reason in the log. A ship with a module nobody has any more keeps it: the flight check names it.

The ids of modules that were ship parts before are the old ids (`tank`, `fuel_scoop`), because the rest of the game
still asks for a `ShipPart`.

## Saves and share codes

`ShipLayout.encode()` is one line, on the ship's record, on its body and in Copy:
`m1|name|hull paint,trim paint|tool,tool|module=cells;module=cells`. `decode` also reads every design from before modules.
`primordia_voyage` is at version 4: the step from 3 turns each record's hull and design into a layout. The conversion
gives the same ship every time, so a body in an unloaded chunk and its record agree.

## The body in the world

`ShipBody.of(layout)` works out two things from the modules:

- **One square box to move with**, as wide as the ship's narrower side (3 to 7 blocks) and as high as its hull (1.2 to 5).
  It never turns.
- **Up to 16 boxes to be hit and clicked by** (`ShipHitBox`, a NeoForge `PartEntity`), each round the modules in 2 by 2 by
  2 cells. They follow the ship round every tick. A hit or a click on one is one on the ship.

The biggest ship covers 14 by 18 blocks. A body that has come to stand in blocks (called to a roofed pad, refitted into
something bigger, loaded from an older save) goes straight up to the first free place, at most 24 blocks, and the owner is
told how much room to clear (`ShipEntity.settle`). It still counts as on the pad there, and the owner gets in with the Shipyard's Board button (`Voyage.board`). Nothing aboard is lost.

Boxes marked `gear` fold into the cell above once the ship is 6 blocks up, and those marked `ramp` lie down only when it
stands on the ground. Each client works that out for itself; it changes nothing but looks.

## Power in flight

`PowerRules` (pure) shares the reactor's pips between five systems. Each wants as many as its modules draw.

| System | Short of pips | Each pip past full, up to 2 |
| --- | --- | --- |
| Engines | speed and turning down to half | +8% |
| Drive | the wait before a warp up to twice as long | -20% |
| Shield | mends down to half as fast, drains up to twice as much | the same two, by 20% of the wait |
| Weapons | cooldowns up to twice as long | -10% |
| Tools | Lift beam and scanner reach down to half | +10% |

Power fills engines, drive, shield, tools and weapons in that order until someone changes it. No ship from before modules
wants more than its reactor makes, so by itself each flies exactly as it did; a test goes through every one. To keep that
true the fittings and tool mounts draw nothing, so the tools column only ever shows a boost.

Many old ships now have power to spare (a Dart makes 10 and wants about 5), and it is theirs for free: two pips past full on
the engines puts one 16% over the speed its numbers show, and past `ShipStats.MAX_SPEED` if it was near it. The numbers in
the Shipyard are the ship with every system just full, not a hard limit.

The sharing is one packed number on the body, synced and saved, and `Jumps.carry` and a recall copy it to the new body. The
arrow keys move it (`ShipPowerClient`, all rebindable). The server checks that whoever asks sits at the helm or at the
engine station.

![Power in flight](ship-power-hud.png)

## Seats

The owner has the helm. Everyone else gets the first free seat and can move on with B: the second seat is the gunner, the
third the operator, and the last is the engineer's on a ship with an engine station. The engineer has no tools.

## Later

Building from nearby chests, Ship Plans and several ships are step 3. Empire lines and salvage are step 4, rooms and docking
step 5. Sky approved all of them on 22 December 2026.
