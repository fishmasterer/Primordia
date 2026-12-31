# Empires' headquarters

Every empire but the Gloam has one headquarters, at its home star: a city on its home world or a station in the Deep beside
it, by its temperament (`core/voyage/headquarters/HqKind`). The design is `space-remaster/headquarters.md` in the project's
files. Built so far: stations, with a plain stand-in for every model.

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
