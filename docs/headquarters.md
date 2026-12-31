# Empires' headquarters

Every empire but the Gloam has one headquarters, at its home star: a city on its home world or a station in the Deep beside
it, by its temperament (`core/voyage/headquarters/HqKind`). The design is `space-remaster/headquarters.md` in the project's
files. Built so far: stations and cities, with a real model for the Trader's station and a plain stand-in for every model that
isn't there yet.

## A model

`HqPlan` is what a model gives: blocks, named spots (berths, the leader, keepers, guns) and the boxes of the six places.
`problems()` says what is missing, and `headquartersTests` runs it on every model. `HqStandIn` is a small example. A real
model takes its kind's place with one line in `HqModels`; raise its version when its blocks change, and stations that stand
are laid again.

## The other three stations

All four share `station/Kit` (gates, guns, stalls, halls, doors). `LensStation` is the Scholar's: a great eye turned on their
world, with a tower of books behind it. `WorksStation` is the Builder's: a scaffold round a half-built ship you walk in through.
`RoundStation` is the Envoy's: a garden ring round a round table, eight equal arms in eight colours, and guns under white caps.

`HqModels.plan(kind, dress, other, state, gunsOut)` is a station as things stand (`HqState`): attacked (red `station_alarm`
lights, doors shut on the way to the Seat, a smoking wreck for each gun that is out; once all four are, the doors open and the
lights by the leader's window burn white), conquered (the winner's colour, their own place dark) or partnered (cloth of both by
turns). Spots and boxes never change. `StationMoves.of` takes the same state for what the client draws. Who stands about, and
which ships wait, is for the server to say.

## A station in the world

`neoforge/voyage/headquarters/Stations`. The first time anyone is at an empire's home star, the first place in `HqSites`
where nobody has a block, a claim or a ship is taken and saved (`primordia_headquarters`), so an old world gets its stations
without touching a build. The blocks are laid a chunk at a time near players, and each chunk of the Deep remembers the
version it has (chunk attachment `station_chunk`). The room a station keeps (`HqPlan.STATION`) is held: nobody builds or
breaks there. In its boxes of air one breathes and has weight. The strip along the top of the screen shows where it is.

**Berths** (`HqBerths`): a pilot whose collar is within 24 blocks of a free berth is told so once, and the key that docks with
ships docks there, by `Docking.dockAt`. The hatch then leads onto the Dock and back. At war the Dock is shut to them. Without a
collar one flies up and walks in by an open berth.

## A city in the world

`neoforge/voyage/people/Capitals`. The first city of the empire's home world, on its kind's plan. Its record is still that
city's (`planet_peoples`), so guns, sieges, white flags and tribute work as at any empire's city. Its place, turn and room are
in `primordia_headquarters`.

- **A world nobody has been to**: `CapitalSites.best` picks the most level of 600 places for it, and the other cities are put
  round that.
- **An old world**: the common city grows where it stands, turned whichever way the land is most level. It stays as it is, for
  good, if a town owns it, if it is a ruin, or if there is a claim or anything built on the ground it would take. A chunk
  counts as built on by its mark (`PlanetChanges`). The city marks its own chunks, so
  those that reach past its ground are held against the same chunk made again by the planet's generator (`FreshGround`): any
  block built or dug there counts, plain dirt and stone too. An armor stand, picture, boat or minecart left there counts as
  well. In doubt the common city stays.
- It is laid a chunk at a time, nearest to a player first, never over a player, a ship, a vehicle or a pet. The land is graded
  24 blocks round it. A destroyed one is laid again as a ruin, and its ground is free once all of that has come down.
- Its people stand at the model's spots. The leader and the Exchange's keeper talk as a city's chief and keeper do.

## Being a guest

`neoforge/voyage/headquarters/HqVisits`, for cities and stations alike.

- **Doors** (`HqRules`): at war nothing is open. Below 0 Standing the Dock and the Exchange are. From 0 the Yard, Envoys' Row and
  the leader's hall open too, from 40 the kind's own place, and to an ally everything. A place that isn't open can't be walked
  into: who tries is back where they last stood by right, told what it opens at. It goes by the model's box for the place, not
  by its doors, so each player meets their own. While a white flag is up over a capital, or once its empire has lost it, nothing is shut.
- **Being received**: the first of a town to speak to the leader is received for all of it (`Received` in
  `primordia_headquarters`, by town and empire). `Since` is the day the world got headquarters. A town that had met the empire
  before that day counts as received while its Standing is 0 or more. Then the leader deals as an envoy does (`Empires.open`).
- **Who is in a station** (`HqPeople`): each at their spot while a player is within 56 blocks, never saved. The keepers of the
  Exchange and the Yard deal as an envoy does. The Row has an envoy of each written empire the host isn't at war with, as far as its doors go.

## The Trader's station, the Port

`core/voyage/headquarters/station`. A merchant's balance: `PortStation` builds the hub, beam, docks and halls on a `Canvas`,
`PortRooms` furnishes them and marks who stands where. The empire's colour is only on cloth (`station_band`, tinted by the
client); brass and pale hull are the same for every Trader. The blocks are `neoforge/voyage/headquarters/StationBlocks`, and
their pictures come from `tools/art/make_station.py`.

`neoforge/client/StationView` draws what isn't blocks, so none of it costs the server anything:

- **From far off**, the same plan in cells of two blocks (`FarStation`), for each column whose own blocks haven't come yet.
- **What moves** (`StationMoves`): the ring of weights, the needles, two dishes and four guns, turned by the clock.
- **Its light**: the Deep lights everything evenly, so within 220 blocks that is dimmed and the lamps show.
