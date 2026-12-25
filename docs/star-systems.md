# Star systems

What goes round each star: planets, gas giants, moons, belts, comets. The goal is as much as a star of Spore's.
Rules in `core/galaxy/StarSystem`, places in the Deep in `SystemLayout`, the map in `GalaxyMapScreen`.

| | Spore | Primordia, 42,372 stars |
|---|---|---|
| Worlds to land on, a star | [up to 5](https://spore.fandom.com/wiki/Spore_Galaxy) | up to 5 |
| In all | about 120,000 | about 123,000 |
| Gas giants, a star | up to 3 | up to 3 |
| In all | about 30,000 | about 31,000 |
| Moons to land on | [mostly round giants, a few round planets](https://spore.fandom.com/wiki/Moon) | about 26,000, all round giants |
| Home | a moon, and a gas giant with none | Hush, and a gas giant with none |
| Binary stars | not common | about 1 in 12 |
| Asteroids, comets | in many systems | a belt round 4 stars in 10, a comet at 1 in 3 |
| Nothing round it | | black holes, young stars still in their dust, the galaxy's centre |

- **Nobody lands on a gas giant.** A ship slides along its clouds and is told to try its moons.
- **Names.** Planets are numbered (Vega II), giants have a letter (Vega A), and a moon is its giant's (Vega A1).
- **A moon is a planet** in every rule: it is landed on, claimed, scanned and kept the same way. Its giant fills its sky,
  in the colours it has in space.
- **Most moons are bare**, as in Spore, where most are T0. Four in five have no air and no life: a black sky, low gravity
  (0.15 to 0.5) and craters, or black ice far from the sun. One in five has air, life and a gravity of 0.5 to 0.85.
  (`PlanetLives.moonLives`, `PlanetRoller.moon`)
- **No two alike, nearly.** The first planets of each star still differ from their neighbours by the measure of `PlanetVarietyTest`.
  With the added worlds, fewer than one near pair in 100 falls short of it.
- **A comet** is only a light in the sky of the Deep.

## On the galaxy map

The map draws a star the way the Deep does: the same balls, looks, rings, belt and nebulae, from `core/galaxy/deep`,
through a true lens (`MapCamera`). Only the sizes and distances are its own, so that all of a system fits in one view.

| Piece | Where | What it does |
|---|---|---|
| `GalaxyMapScreen` | `neoforge/client` | The map: what is picked, where things go, names, the side panel |
| `MapSky` | `neoforge/client` | What lies behind and on the disc: a star's nebulae, the spiral, empires' space, sunlight |
| `MapBodies` | `core/galaxy/deep` | Suns, planets, giants, rings and belts as the map wants them, a rough cut first and a fine one after |
| `GalaxyPaint` | `core/galaxy/deep` | The spiral: arms, dust lanes, the bright middle, and the arms of the Reach |
| `EmpireSpace` | `core/galaxy` | Whose space a place is in, its tint and its border |

All that is painted is made on background threads when the map opens and fades in. The spiral is kept until the game closes;
a star's nebulae are made again when another star is opened. `-Pshots=galaxy` takes the pictures.

**Pins.** Your own places are marked on the globes where they are, the same on the map and in flight: your Launch Pad, your
town, your outposts, and the finds you have been to. A globe shows those on the side turned to you, and the panel counts
them all. A find you haven't been to is never marked: it stays one of the scan's signals. `GlobePin` holds where a pin goes,
`Pins` on the server says which are yours, and `PinMarks` draws them. In flight they are sent on arrival at a star.

![Your home star](galaxy-star.png)
![Among the stars](galaxy-map.png)

## Old worlds

Nothing here is saved; it is worked out from the star each time. The planets a star already had come first, with the numbers,
names, places and ground they had. Empires, peoples, hunts and the decks that deal characters still count only those
(`Star.planets`), so what an old world has made of its stars stays. The rest is added after them (`StarSystem.of`). A planet
whose sky always had a giant now has that giant beside it.

Changing the numbers in `StarSystem`, the sizes and orbits in `SystemLayout`, `DeepRules.HOT` or the giants dealt to skies
changes which moons and later planets there are, and a place someone has built on could go missing from its star. A core test
holds a print of all of them (`DeepTests.PRINT`): once a release has them, that number must stay.

## Not yet

- Moons round rocky planets are only in the sky, as before.
- Empires don't settle moons, and no people live on the worlds that were added.

## Broken planets

The World breaker takes added planets and moons as it takes the rest. A planet's rubble goes round the sun as a belt where there
was none, if that ring runs into nothing; what goes round a giant leaves no belt.
