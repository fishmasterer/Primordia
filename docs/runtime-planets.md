# Planets made while the server runs

Phase 1 of the Galaxy: can a running server gain a planet that is in no data pack, build it from a recipe, fly a ship
there, and let it go again?

**True runtime dimensions: yes.** The fallback (spare dimensions declared in the data pack) was not needed and is not
built. It takes no mixins, no new library and one access transformer (two fields of `MinecraftServer`).

One thing is not proven yet: no real game client has visited one. What a client sees, below, is from reading the
game's code and from mock players.

## What was built

| Piece | Where | What it does |
|---|---|---|
| `PlanetId`, `PlanetRecipe` | `core/galaxy` | A planet's address and everything it is made from. No Minecraft imports |
| `TestPlanets.MOON` | `core/galaxy` | The one hand-written recipe: a cratered moon |
| `PlanetGround` | `neoforge/worldgen` | Builds the generator (noise settings, biome source, surface) in code from a recipe |
| `PlanetLevel` | `neoforge/worldgen` | A `ServerLevel` whose seed is its recipe's, not the world's |
| `RuntimePlanets` | `neoforge/worldgen` | `make`, `open`, `unload`, `prune`, `drop`, and `level` |
| `PlanetFiles` | `neoforge/worldgen` | Prune and delete, on a closed planet's files |
| `RuntimePlanetData` | world data `primordia_runtime_planets` | Every planet's whole recipe |

Two things differ from the brief. `PlanetRecipe` also holds a name and the shape of the plain ground (height, swell,
hills, roughness), since the generator needs both. And prune also keeps a chunk that holds an entity, so a parked ship
or a pet is never thrown away.

**Commands** (op): `/primordia space planet test` makes the test planet and takes you there, by the ordinary jump if you
are at the helm of your ship and on foot if not. From the console it only opens the planet. `... unload`, `... prune`
and `... drop` do the rest.

## How it works

- **Opening.** The level is constructed as `MinecraftServer.createLevels` does it, put in the server's level map
  (`forgeGetWorldMap`, then `markWorldsDirty`, both NeoForge's own), tied to the overworld's border, and announced
  with `LevelEvent.Load`.
- **The seed.** Every noise must be a registered one, and a registry can't be added to on a running server. So planets
  share Hush's four noises, and `PlanetLevel.getSeed` gives the recipe's seed. That one number makes the ground differ.
- **Closing.** After 30 seconds with nobody there, the planet lets go of its chunks, waits for them to finish and
  save, then closes. Force-loaded chunks keep it open, unless it is told to close.
- **Restart.** A planet stays closed until someone needs it. A player whose save says they are on one has it opened
  as they log in, before the game places them. If the planet has been dropped, they are sent home.
- **Prune.** Works on the closed planet's region files, off the server thread. It removes chunks with no time spent in
  them, no block entity, no entity and no claim. If none are kept the folder goes; the recipe stays.
- **Drop.** Sends everyone home, forgets the recipe and deletes the folder. Refused while anyone has a claim there.

Code that may name a closed planet must ask `RuntimePlanets.level(server, key)`, not `server.getLevel(key)`. `Jumps`
and the Landing Beacon's respawn do.

## The rule prune puts on later phases

**A planet's biome may only place features that stay inside their own chunk.** Vanilla ores and geodes spill into the
chunks next door. If a chunk is pruned and its neighbour kept, the neighbour's spill does not come back, so the ground
would differ. The test moon places only `stamp_paint`, and gets its ores from the game's noise-placed veins (copper and
iron). Phase 3 needs ore and plant features that hold to this rule before it adds more.

## What each side sees

- **Dedicated server.** One more dimension: it ticks, saves and shows in `/execute in` like any other. Its files are in
  `dimensions/primordia/galaxy/<star>/<index>/`. Saving and stopping need nothing special.
- **A client with Primordia.** No relog, from the code: the game sends a dimension's key, type and seed with every
  change of dimension, and the client builds its world from those. The type and biome must already be known to the
  client, so they come from the data pack, one of each per archetype. A small message (`PlanetListed`) keeps the
  client's list of dimensions right for command suggestions.
- **A client without Primordia.** It can't join a Primordia server at all, because of the mod's blocks and items.
  Nothing about runtime planets needs the mod on the client beyond that.

## Measured

`./gradlew runGameTestServer -PplanetProbe`, on the cloud container (Java 21, 22 December 2026), four planets at once:

| | |
|---|---|
| An open planet with no chunks | 0.4 MB |
| With 441 chunks loaded round the landing (one player at view distance 10) | 109 MB |
| Making a chunk, one at a time | 23 ms |
| Closing all four, 441 chunks each | 139 ticks |
| Levels still in memory once closed | 0 of 4 |
| Kept by a prune after a landing where nobody touched anything | 140 chunks |
| The same after a quick flight of 320 blocks | 194 chunks |

So a planet costs what its chunks cost, and an empty one costs almost nothing. The same command run a second time
checks a real restart: the server was stopped with a planet open, and on the next start its recipe, a placed block and
the fingerprint of a whole chunk were the same.

**Prune keeps too much.** The game counts time in every ticking chunk within 128 blocks of a player, not only the ones
they stood in (`ServerChunkCache.tickChunks`), so one landing keeps up to about 200 chunks and a flight keeps a strip
about 256 blocks wide. The figures above are lower because that time is only written when a chunk is saved for some
other reason, and the test flight moved on as soon as the ground was made. Nothing a player built is lost, but little
is saved either. Before planets are pruned for real (phase 3), keep our own record of the chunks players changed, and
prune by that.

## Nether portals

The design says a portal lit on a planet leads to the Nether, and from there to the overworld. Half of that is wrong.

- **A portal can't be lit on a planet.** `BaseFireBlock.inPortalDimension` allows only the overworld and the Nether. A
  game test lights a good frame on a planet and gets only fire. This holds for the story planets too.
- **If one were there anyway,** `NetherPortalBlock.getPortalDestination` sends anything outside the Nether to the
  Nether, and anything in the Nether to the overworld. From code reading, not a test. So the design's route is right
  once a portal is lit, and it is one way: the Nether never leads back to the planet.

To have portals on planets we would have to light them ourselves. That is a design choice for a later phase.

## Libraries looked at

Our own code was chosen: it is small, it needs no mixins, and neither library offers prune.

| | Infiniverse | DynamicDimensions (Team Galacticraft) |
|---|---|---|
| Licence | MIT (its CurseForge page) | MIT (its `LICENSE` file) |
| Build for 1.21.1 | 2.0.1.0, published for 1.21 in June 2024; not tried on 1.21.1 | Its `minecraft/1.21` branch is version 0.10.0 for 1.21.1 and NeoForge 21.1; its Maven listing could not be read |
| After a restart | Kept in the level file and loaded at start | Left to the mod using it |
| Unload without deleting | Yes, but the dimension is then forgotten until it is made again | Yes |

Infiniverse's source was read: it opens a level by the same steps as ours, but always with the overworld's seed, which
would make every planet's noise the same. DynamicDimensions' source was not read. Nothing in our code is taken from
either.

## Known limits

- **Sky and fog colours are saved but not shown.** Colours belong to the biome, which a client only learns at login.
  Every planet of an archetype looks alike in the air until the client is sent each planet's colours and draws them.
- **One biome a planet.** Regions, as on the story planets, are not wired to recipes yet.
- **No life, and no landing reward.** Landing on one pays no DNA and tunes no drive, so an op can't farm it.
- **Outposts on a closed planet** are not opened for their daily work. Look at this before outposts are allowed there.
- **Time and weather are home's.** Every planet's level data is derived from the overworld's, so a planet can't have its
  own day length or weather yet.
- **A respawn point on a closed planet** is opened when its owner dies, but not when they leave the End by its exit
  portal. They come out at the overworld's spawn instead. The respawn point itself is kept. From code reading.
- **Opening a planet while it is being pruned** makes the server wait for the prune to finish. That is short on the
  test moon, but on a much-visited planet it could be felt as a stall.
- **Force-loaded chunks** hold a planet open but do not open it after a restart; a visit does.
- **An unknown block id** in a recipe becomes stone, as in the story planets' scripts.
- **A crash before the first save** can leave a new planet's folder with no recipe in the world data. A planet made at
  that address later picks those chunks up. That is right for a star that rolls the same recipe again, and it means a
  lost recipe file does not cost anyone their buildings.
- **A dropped planet's Landing Beacons** stay in the voyage records. They lead nowhere and do no harm.

## Also changed

`Jumps` tried once, three ticks after a jump, to seat the riders in the new ship, and gave up if the ground there was
still being made. On a planet nobody had visited that left the pilot falling beside their ship. It now keeps trying for
ten seconds. This applies to the story planets as well.

## Tests

`RuntimePlanetGameTests` (made from its recipe; closes and comes back; pruned chunks regrow the same),
`TownGameTests.aPilotJumpsToAPlanetMadeWhileTheServerRuns` (ship, pilot, passenger and cargo, there and back), and
`VoyageTests.generatedPlanets`.
