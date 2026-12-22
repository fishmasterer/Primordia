# Inside a ship

Shipyard step 5 (`docs/shipyard.md`). Every ship has rooms behind its bay door that follow its design, safe in every case below.
Docking comes next.

![A cabin, furnished](ship-room.png)

![The cockpit and its helm](ship-cockpit-room.png)

## The rule above all

Nobody is ever stuck or lost inside a ship, and nothing left inside goes without the wreck saying so. Every way a ship can
go from round someone has a line in the table below and a check in `InteriorGameTests`.

## Where it is

- One world, `primordia:aboard`, holds the insides of all ships. `Interiors` opens it in code as the server starts, as the
  Deep is, so old worlds have it too. It is empty, always lit, and nothing spawns there.
- A ship gets a plot when someone first goes in: a number on its record (`ShipRecord.plot`), kept in the hangar and through
  a wreck, and never used again. Plots lie 1024 blocks apart (`Rooms`, pure), so nobody keeps another ship's inside loaded.
- `primordia_voyage` keeps the last number given out and, for each plot, the ship's owner and where the ship was last seen.
- People inside aren't in the world outside, so nothing has to move them when the ship flies, lands or warps.

## The rooms

`Rooms.of` (pure) turns a design into its rooms.

- Cockpits, cabins, bay doors, holds, pens, reactors and engine stations are rooms. Every other module is solid.
- A cell is 5 by 4 by 5 blocks and shares its walls with its neighbours, so 4 by 3 by 4 are free. Neighbours of one kind are
  one open room. Others have a doorway two wide and two high, and a ladder leads to a room above.
- Only rooms that can be walked to from a bay door are there. `ShipyardTests.rooms` walks through every starter and every
  ship an empire sells.

| Piece | Where | Use it to |
| --- | --- | --- |
| Bay Door | bay door | go out |
| Ship Display | beside the door | read where the ship is. It also says so by itself when the ship lands, lifts off or gets somewhere new |
| Helm | cockpit | sit down at the helm, if you may fly the ship |
| Engine Console | engine station | sit down as the engineer |
| Ship Hold | each hold | open the ship's own bay, for its owner |
| Reactor Core, windows, lamps | | look at. The windows don't show the outside |

The pieces and walls can't be broken, pushed or blown up, not even in creative, and have no items. Going in puts back
whatever of them is missing. Players place and break ordinary blocks in the free space. Sleeping in a ship passes the night
outside it if nobody is awake out there.

**A refit** redraws the rooms the next time someone goes in, or within a second for someone inside. The Shipyard refuses a
design that puts a wall, or nothing, where something of a player's is. What is put down while the dry dock works is taken up
with all it holds and lies by the door.

Not inside: a Town Hall, portals, and a place to wake up (beds and anchors work but set none). Players can't hurt each other.

## In and out

- **In**: use the bay door, or press I in a seat, also in flight. Whoever may board may go in, also when every seat is taken.
- **Out**: use the door. Beside the ship if it stands or is being built; into a free seat if it flies.
- Sneak and use the door to come out at the pad of the ship's owner instead, so there always is a way out.

## When things go wrong

| What happens | People inside | Blocks and things inside |
| --- | --- | --- |
| The ship is wrecked | put at the wreck, with slow falling over a planet | what containers held falls at the wreck; blocks stay and are there again when the ship is made again. Item frames, armour stands and chest carts keep what they hold |
| It would go to the hangar | refused while anyone is inside | stay |
| It is scrapped | refused | refused while a block, a creature or a thing is left inside |
| It is refitted | redrawn round them; put by the door if their room is gone | refused if the change would touch them |
| Every seat is taken in flight | the door says so; wait, or go to the pad | |
| The body isn't loaded | the door loads where it was last seen and waits 5 seconds, then the owner's pad | |
| They log in and the ship is a wreck, in the hangar or gone | the owner's pad, else home | stay with the ship |
| They get outside the walls | put back by the door within a second | |
| The owner logs out at the helm | the owner gets off first, so the ship stays | |
| The pilot goes inside in flight | the ship comes down gently, or hangs still between the stars | |

While anyone is inside, the place the ship is in stays loaded, and so does its planet. The inside is loaded only while
someone is in it, so machines stop when the last one leaves.
