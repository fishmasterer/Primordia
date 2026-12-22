# Inside a ship

Shipyard step 5 (`docs/shipyard.md`). So far: one room behind the bay door of every ship, safe in every case below. Rooms
for each module, consoles and docking come next.

![The room, furnished](ship-room.png)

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

## The shell

`ship_wall`, `ship_lamp` and `ship_door` can't be broken, pushed or blown up, not even in creative, and have no items. The
shell is 6 by 5 by 6 blocks and lies in one chunk. Going in puts back whatever of it is missing and touches nothing else.
Players place and break ordinary blocks in the free space.

Not inside: a Town Hall, portals, and a place to wake up (beds and anchors work but set none). Players can't hurt each other.

## In and out

- **In**: use the bay door, or press I in a seat, also in flight. Whoever may board may go in, also when every seat is taken.
- **Out**: use the door. Beside the ship if it stands or is being built; into a free seat if it flies.
- Sneak and use the door to come out at the pad of the ship's owner instead, so there always is a way out.

## When things go wrong

| What happens | People inside | Blocks and things inside |
| --- | --- | --- |
| The ship is wrecked | put at the wreck, with slow falling over a planet | what containers held falls at the wreck; blocks stay and are there again when the ship is made again |
| It would go to the hangar | refused while anyone is inside | stay |
| It is scrapped | refused | refused while a block, a creature or a thing is left inside |
| Every seat is taken in flight | the door says so; wait, or go to the pad | |
| The body isn't loaded | the door loads where it was last seen and waits 5 seconds, then the owner's pad | |
| They log in and the ship is a wreck, in the hangar or gone | the owner's pad, else home | stay with the ship |
| They get outside the walls | put back by the door within a second | |
| The owner logs out at the helm | the owner gets off first, so the ship stays | |

While anyone is inside, the place the ship is in stays loaded, and so does its planet. The inside is loaded only while
someone is in it, so machines stop when the last one leaves.
