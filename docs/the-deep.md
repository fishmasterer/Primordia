# The Deep: flying through space

Phase 4 of the Galaxy. Ships fly in one shared space dimension, `primordia:deep`: up out of a planet's sky, across to
another planet of the same star, or by warp to another star.

The rules are tested by core and game tests, and the sky, the strip and the warp were seen in screenshots drawn from the
title screen (`-Pshots=deep`). The pictures here are from `./gradlew deepPreview`.

![The home planet and its sun](deep-1-orbit.png)
![A black hole](deep-5-black-hole.png)

## How it plays

- Climb past y 320 on any planet or at home and you come out beside that planet, facing away from it.
- A Dart cruises at 60 blocks a second in the Deep. Each point of speed a ship has over or under a Dart's 16 is worth 3,
  and none goes slower than 40. There is no gravity and the pilot's look steers it.
- The strip along the top shows which way each planet, the sun and any other ship is. Your course is the gold one.
- Fly into a planet's air and you are over its land at y 300. Where you come in decides where you come down: round the
  ball is east and west, up it is north. At home that is the 4,096 blocks round your Launch Pad. You come down there over
  sea too; the Landing Beacon then goes to the nearest landing zone.
- As you come near a planet, a mark on it shows the spot you are flying to, and a line under the strip says what is there:
  gold for land, blue for sea, lava or the open sky between floating islands.
- The air closes round the ship in the last second of the way in, hides the change to the sky below, and clears again. It
  does the same as you climb out. Where there is no air it is grey dust.
- **M** opens the galaxy map from the pilot's seat (also on the action wheel, for controllers). A planet of this star
  becomes your course. Another star is a warp: the hop's range and energy, the drive's spool, the trip, and you come out
  at the edge of that system. If the pilot leaves the helm while it spools the warp stops and costs nothing. Going home
  is free from anywhere. Star travel's rules are in "Star travel" below.
- **Z** has the ship fly itself to its course while you walk about inside ([autopilot.md](autopilot.md)).
- Out of the ship there is no air. Jump and sneak push you up and down.
- Near the sun the heat gets through the hull and hurts whoever is aboard. The ship itself takes no damage.
- A black hole throws a ship with a Wormhole Key in its drive slot to the hole's pair. Without the key it holds you off.
- About four stars in ten, and every young star, have a belt of asteroids: real blocks of stone, ore and ice.

**Nobody is lost.** Falling out of the Deep, dying in it, or being out of reach of a ship for a minute puts you back in
your own ship, else a ship of your team's that is flying there, else home. A friend who dies flying your ship
goes home too, and the ship stays out there for the pad to fetch. A ship left alone in the Deep stays where it
is. The pad calls it back with its cargo, a moment later than usual if nobody was near it.

**The switch.** `spaceFlight` in the server config, on by default. Off, everything is as in 0.27.0: the map opens above
the clouds and ships jump. Turning it off brings home whoever is out there.

## How it looks

Everything is drawn in the game's own squares, as the planets' skies are ([planet-sky.md](planet-sky.md)).

- **Planets** are balls of blocks: stepped land, seas paler at the shore, ice at the poles and turning cloud. Lava seas
  shine on the night side. A ball is cut finer as you come nearer, and keeps its coasts.
- **A made planet's land is its real land.** `BallMap` samples its ground, seas and blocks from edge to edge (128 by 64
  spots, about 12 KB), and the ball is drawn from that, laid out as ships land on it (`SystemLayout.ground`). So a canyon,
  crater, escarpment or chain of peaks seen from space is the one you come down beside. Specks and
  small bumps are smoothed out of it and the sun lights its slopes gently, so it stays in broad, calm patches of colour.
  Things as narrow as single towers, pits and slots only roughen it. The map's two ends are blended where they meet, and the poles are rounded off.
- **So is home's and the story planets'.** `Globes.survey` asks those worlds' own generators how high the land is and what
  biome it has, one column for every four spots (`BallSurvey`), as they were before anyone built there. Home's is laid
  round your Launch Pad. That takes 2 to 4 seconds of one processor core for each world, on other threads and a row at a
  time so chunks are made in between. It starts when you fly a ship under that sky or charge a warp there, so a globe seen
  too soon has made-up land in the same colours until it is done. The Kiln is one flat floor and keeps its made-up look.
- **Cities** are roofs by day and lit windows by night, where they stand on the ground, and bigger as they grow
  (`CityLight`). Amber is a planet's own people (at home, the rival cities), violet an empire, teal your own town, its
  colonies and the cities it has taken, and red another player's. An empire's cities show before anyone has landed there.
  `Globes` works out the ground and an empire's cities on other threads as a ship charges its warp.
- **Light** comes from the system's own sun in its own colour. Planets have a night side, a glow of air on their day side
  and a shadow that falls across their rings and moons.
- **Suns** boil, with dark spots, three flat steps of glow as on a planet's sky, and short rays that come and go.
- **A black hole** has a whirling disc, white hot inside and violet outside, brighter where it comes toward you.
- **Belts** can be seen from anywhere in the system. The far rocks are the very lumps a ship finds there, with rubble between.
- **Behind it all** is the galaxy from inside: a band of light with dark lanes, and clouds of gas in one of eight pairs of
  colours, by the star. It is painted once for each star and comes up out of the dark on arrival.
- **Dust** close to the ship streams past as it flies, and is not there when it stands still.

`./gradlew deepPreview` draws all of it to `build/deep-preview` with no game running, by the same code
(`DeepScene` draws with a `Pen`; the client's is in `DeepSky`). Planets and backdrops are made on other threads.

![Land forms from space](deep-6-landforms.png)
![City lights](deep-7-cities.png)
![Home and the story's planets](deep-8-story-globes.png)
![The way down](deep-9-descent.png)

## How it is built

| Piece | Where | What it does |
|---|---|---|
| `SystemLayout` | `core/galaxy` | Where everything round a star is: 8,192-block cells by address, orbits, balls, belts. Pure, never saved |
| `StarDrift` | `core/galaxy` | Faint stars in three layers that drift by as a ship flies, the near ones faster |
| `DeepRules` | `core/galaxy` | Speeds, heat, and the steering that keeps ships out of balls and inside a system |
| `Asteroids` | `core/galaxy` | One lump of rock or none for each chunk of a belt |
| `DeepScene`, `BallMesh`, `BallLook`, `Backdrop` | `core/galaxy/deep` | What the sky looks like (above). Pure |
| `Deep` | `neoforge/voyage/space` | The dimension, going up and coming down, who is at which star, bringing people back |
| `Warps` | `neoforge/voyage/space` | What picking something on the map does; warps and black holes |
| `Grounds` | `neoforge/voyage/space` | Where a generated planet's level comes from. `Landings` sets it at start-up ([runtime-planets.md](runtime-planets.md)) |
| `DeepChunks` | `neoforge/voyage/space` | The chunk generator: nothing but asteroids |
| `Descent` | `core/galaxy/deep` | Where a ship will touch a planet, and the air on the way in and out. Pure |
| `DeepSky`, `DeepClient`, `DescentClient` | `neoforge/client` | The sky; the strip, the map's key and moving about outside; the air in place of the loading screen |

The dimension is opened in code as the server starts, so worlds from before it have it too. Its type and biome are in
the data pack (`dimension_type/deep.json`, `worldgen/biome/deep.json`). A planet in the Deep is no block and no entity:
the server sends each arrival the layout, the client draws it, and both sides measure distances to the same balls.

Two things are saved: the dimension's own chunks (`dimensions/primordia/deep`), which only hold what players changed or
passed through, and where each pilot's ship was last flown (`primordia_deep`), so the pad can find it. Courses and warps
under way are kept in memory.

A pilot's own game moves their ship, so the server checks it: only a warp or a black hole takes a ship to another star,
and one that crosses over by itself is put back.

**For other features:** `Deep.systemOf(player)`, `Deep.systemOf(level, pos)`, `Deep.bodies(server, star)`, and
`SystemEvent.Arrived` / `Left` ([events.md](events.md)).

## Known limits

- The tank doesn't fill from daylight in the Deep, which has no sky light. A Fuel scoop fills it, and going home is free.
- If the place a ship was left in doesn't load within 30 seconds, the pad says so and makes a new ship the next time it
  is used, without the old one's cargo.
- The server refuses a ship that moves far more in one tick than it should. At these speeds a client that freezes for a
  moment may be pulled back a little when it catches up.
- Balls are drawn behind blocks and entities, always. An asteroid in front of a planet is right; a planet in front of an
  asteroid can't happen, as belts lie between the orbits.

## Star travel

Spore's energy bar with the jump fed by the ship's parts (`core/voyage/ship/StarTravel`, `core/galaxy/Routes`,
`neoforge/voyage/space/Warps`; design: project file `handoff/shipyard-parts/parts-and-flight.md`, section 2).

| Rule | What Spore does | What we do | Difference |
| --- | --- | --- | --- |
| Reach | one greatest travel distance, worked out again after every trade | drive range, less over 480 mass (`ShipStats.reach`), worked out when the ship changes | none |
| Energy comes back | a wait after the last spend, then a steady refill | after 30 s with nothing spent, the reactor fills the tank at its output / 200 units a second (class A: a unit in 20 s); a Star scoop up high doubles it | the rate comes from the reactor |
| Refilling at once | buying energy costs base x (max - current) / max | free at your pad, colonies, outposts, allies and friendly posts; any other post you trade with sells a fill on the hail screen's yard at 600 credits a class x missing share; refused at war | none |
| Out of energy | travelling hurts the ship (from play) | a hop the tank can't pay still goes; each unit short costs 10% of the hull, and a hop that would leave under 10% is refused | nobody is wrecked or stranded |
| Spool | none | 8 s with the DRIVE system at what it wants, 14 with nothing, 5 with both boost pips; twice that crippled. A hit that gets through the shield loses half the charge. The pilot leaving the helm stops it for nothing | ours (from Starfield's grav drive) |
| Trip | time = distance / warp speed | 2 s plus 1 for each 15 of distance, at most 7; the ship can't be hurt and the hop is paid for | none |
| Routes | none | a star past reach plots the cheapest chain of hops through known stars (the map draws it and its cost); each hop spools in turn, once the tank pays for it | ours |
| Multiplayer | single player | only the pilot starts a warp; crew at the engine station move pips into DRIVE; a warp waits while anyone near or aboard is halfway through a door | ours |

Not yet: Corsairs and empire ships don't spool to run from a fight, the jump is picked on the map rather than by
holding a key, a black hole still throws a keyed ship at once, and with space flight off the old instant hop keeps its
old rules.

