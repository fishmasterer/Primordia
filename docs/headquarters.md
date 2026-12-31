# Empires' headquarters

Every empire but the Gloam has one headquarters, at its home star: a city on its home world or a station in the Deep beside
it, by its temperament (`core/voyage/headquarters/HqKind`). The design is `space-remaster/headquarters.md` in the project's
files. Built so far: stations, with a real model for the Trader and a plain stand-in for the rest.

## A model

`HqPlan` is what a model gives: blocks, named spots (berths, the leader, keepers, guns) and the boxes of the six places.
`problems()` says what is missing, and `headquartersTests` runs it on every model. `HqStandIn` is a small example. A real
model takes its kind's place with one line in `HqModels`; raise its version when its blocks change, and stations that stand
are laid again.

## A station in the world

`neoforge/voyage/headquarters/Stations`. The first time anyone is at an empire's home star, the first place in `HqSites`
where nobody has a block, a claim or a ship is taken and saved (`primordia_headquarters`), so an old world gets its stations
without touching a build. The blocks are laid a chunk at a time near players, and each chunk of the Deep remembers the
version it has (chunk attachment `station_chunk`). The room a station keeps (`HqPlan.STATION`) is held: nobody builds or
breaks there. In its boxes of air one breathes and has weight. The strip along the top of the screen shows where it is.

## The Trader's station, the Port

`core/voyage/headquarters/station`. A merchant's balance: `PortStation` builds the hub, beam, docks and halls on a `Canvas`,
`PortRooms` furnishes them and marks who stands where. The empire's colour is only on cloth (`station_band`, tinted by the
client); brass and pale hull are the same for every Trader. The blocks are `neoforge/voyage/headquarters/StationBlocks`, and
their pictures come from `tools/art/make_station.py`.

`neoforge/client/StationView` draws what isn't blocks, so none of it costs the server anything:

- **From far off**, the same plan in cells of two blocks (`FarStation`), for each column whose own blocks haven't come yet.
- **What moves** (`StationMoves`): the ring of weights, the needles, two dishes and four guns, turned by the clock.
- **Its light**: the Deep lights everything evenly, so within 220 blocks that is dimmed and the lamps show.
