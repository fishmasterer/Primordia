# A town's big moments

What the big moments of the Civilization stage share, so that they read as one stage. The design Sky approved is
`civ-remaster/moments/moments.md` in the project files.

**A banner's colour says whose the town is. The light's colour says how it was won.** Red is Force, green Influence, blue Trade, gold a
tribe that becomes a city. No moment uses the first three for anything else.

## The ring of light

`core/moment/LightRing` is where the ring is at each second: `radius`, `strength`, and `passed(x, z, t)` for whatever changes as it goes
over. `LightRing.seconds(far)` is how long it should run.

- **A moment with a view of its own** (a `Moment` played by `MomentPlayer`) calls `RingLight.draw` in its own drawing of light, between
  `GrantLight.begin` and `end`, with its own seconds, and `RingLight.sound(light, volume)` when the ring sets out.
- **A moment that leaves the player the controls** calls `RingPayload.run(level, x, y, z, far, light, trail)` on the server. The ring runs
  through the streets round everyone near, with its sound. `trail` is the colour that follows it, or -1.

It lies on streets and roofs alike and has a curtain of light standing on it, which the houses hide.

## The card

`client/moment/MomentCard(kick, name, line, colour)`: one word in the moment's colour, a name, one line. `draw(g, comes, ends, t)` puts it
over a moment's lower bar. `MomentCard.show(card)` puts the same card up over play for five seconds, for a moment that leaves the controls
alone, or for a player who turned staged moments off.

## A tribe becomes a city

`core/moment/Founding` (times, views, the outline of a building), `client/moment/FoundingMoment` and `neoforge/civ/FoundingScene`. Ten seconds, once for each town:

| Second | |
| --- | --- |
| 0 | The view rises over the camp. The Totem's flame swells, and its people turn to it |
| 2 | The flame leaps to the Town Hall |
| 4 | It lands. A gold ring runs out, and lines of light draw the Hall and the first street. The people run there |
| 7.5 | The card. The lines fade, and the building starts |

- The lines are the outline of the plan the citizens build from (`TownDress.hall`): the edges with nothing beside them, at most 600.
- The members of the tribe within 64 blocks see it together. Nobody is moved, and nobody who watches can be hurt until it ends. Others near hear the bell.
- The view tries 32 places and takes the first with nothing in between, or the best of them.
- The town is founded before it starts. Skipping it, or having staged moments off, still shows the card.

## Sounds

`tools/sounds/moments.py`: one rush of air for every ring, over a low drum (Force), a choir (Influence) or a bell (Trade). It draws in for half
a second before the ring sets out (`LightRing.LEADS`). Gold has no sound of its own, because the town's bell rings with it. The file also makes
the sounds of the founding, the grand acts and a riot, which have no events until those moments use them.

## Winning a city

`civ/rival/CityMoments` listens to `CityEvent.Joined`. The city is won and saved before anything is sent, and nothing a player does with
the scene changes that.

- Each member within 64 blocks of the city sees it. One who is away gets the usual message only.
- The way comes from how it was won (`HeldKind`): by Force, by Influence or by Trade. A castle, and a city that came along with its
  neighbours or by charter, has no scene.
- Cities that join in one tick make one scene. Each member sees the city they are in, and one who is in none sees the light run out over
  the land, with one card.
- The player's game waits up to 20 seconds for a quiet moment. Then the ring and the card come over play instead.
- The first of each way is 8 seconds. After that it is the last 3. Holding Jump skips it. With staged moments off, the card and the ring
  come over play.
- Nothing hurts a player while they watch. The server allows that only once for each scene it offered, for 9 seconds at most.

`core/moment/CityBeats` has the times, the places and the views, `core/anim/CityPoses` the poses, `core/fx/CityFx` the flags, the table and
the coins, and `client/moment/CityMoment` plays them. The people are drawn by the player's own game and are not in the world. It puts the view
where the stalls round the square leave the picture clear.

The banners change as the ring passes them. The server has changed the blocks by then, so `client/moment/BannerTurn` keeps the old colour on
the screen until the light is there, for 15 seconds at most.

## Losing a city

`CityMoments` listens to `CityEvent.Left`. Only a city that somebody took (`takenBy`, and `bar` for the way) is seen to fall, by everyone within
96 blocks. One that rebelled or was let go is not. Members of a town that took it see that they won instead. The player keeps the controls: the ring runs through the
streets, the rival's colour comes up behind it, the town's anthem goes out under the sound of a string that snaps, one low bell is left, and the rival's cart stands at the south gate.

## The end of the stage

`civ/Spire.ended` ends the stage and saves how (`core/civ/Ending`: every city, a last act, a union) in `primordia_spire`. `civ/Endings` then tells the
members, and `Endings.of(server, town)` answers which it was. `Endings.old` is true for a town that finished before this was kept: whether it used a
last act tells its ending, and nothing is given to it late.

- **Within 64 blocks of the Spire Stone, or of the Hall's block:** a scene of 14 seconds (`core/moment/EndingBeats`, `client/moment/EndingMoment`). Whoever
  raised the banner, called the act or made the union stands at its foot for everybody.
- **In a city that a last act takes:** the player keeps the controls, and the act's ring runs through those streets. `CityMoments.quiet` keeps the cities' own
  scenes from playing too. A town that loses a city by it still sees it fall.
- **Elsewhere on that world:** a column of light where the Spire lies, for 10 seconds. **On another world:** the card.
- **Away when it ended:** the card at the next login, once.

In a union every ally stays an ally, with its ruler and its colour. Its banner hangs on the Spire with the rest.

From 6 cities, the town's own counted, `civ/EndingChoice` shows the three side by side (`client/EndingsScreen`): from the Spire Stone, from the Towns page, or
with `/town ending`. The leader may say which one the town works toward. That only sets its goal line.

At nightfall a few of the town come out at a time to look up, and the lamps within 96 blocks of the Spire burn at half for 30 seconds. Then the star crosses the sky for 3 seconds before it falls (`client/moment/FallingStar`). A line of blue light stands over its core for each member who has not taken it.

From then on the top of the Spire keeps a small light after dark, in the colour of the ending: the town's own, the way of its last act, or the pale gold of a union (`Endings.colour`, `client/moment/SpireLight`). In a city that a last act takes, the people near the street bow, cheer or nod for 5 seconds as the light goes by them (`EndingPoses.street`).

## What stands before a rival's gate

One look at a free rival city's great gate says what kind of a neighbour it is. `core/civ/rival/CityFront` reads the kind from the city's trait
and from what it leans to, and `core/fx/GateFx` draws it.

| Kind | Which cities | Before the gate |
|---|---|---|
| Raider | lean to war | two fires, spears, two drums, ranks that drill |
| Preacher | lean to faith | bells, streamers to two poles, a choir in half a ring |
| Trader | lean to trade | three stalls, crates, a lane of lamps, a keeper who waves |
| Builder | the trait, whatever it leans to | a crane, a scaffold, half a wall, and one thing of what it leans to |
| Hermit | the trait | thorns, one lamp, low mist, two gate leaves ajar, nobody, and a pair of eyes on the wall. The leaves open and the mist lifts for a town it thinks 25 or more of |

- `civ/rival/CityFronts` tells players within 112 blocks every three seconds, and `client/moment/GateScenes` draws it. **Nothing is placed in
  the world**, so nothing can be stolen or is left behind. One can walk through all of it.
- A village or a town whose great gate looks at a hillside or water has it before another gate, one with level ground.
- It keeps to level, dry ground within 14 blocks of the gate. What has no ground to stand on is left out.
- At most 12 people are out, and 6 on a phone or with minimal particles. By night only a Raider has anyone out.
- A city that changes its mind changes what stands there at the next dawn.
- A city that a town holds, a castle, an underwater city, ruins and a besieged city have nothing.

## What a rival does, seen

`core/civ/rival/RivalShow` says who stands where at each second, `GateFx` draws their things, `civ/rival/RivalShows` tells everyone near, member or
guest, and `client/moment/RivalScenes` shows it. `RivalShows` follows `RivalEvent.Moved` and asks `RivalPlans.against` every five seconds, for what
a rival still has at a place and for what stood before a restart. A move on the road is seen as its own party. `RivalEvent.NemesisChosen` brings the
ruler at the first dusk that finds one of the town's at home. `RivalEvent.Shored` and `RivalEvent.Offered` start and
end digging in and giving in.
Nothing of this is saved: a ruler still to come, or a banner that lies there, is forgotten with a restart.

| `What` | Seen | Until |
|---|---|---|
| `EYES` | two scouts and a small banner on a hill 60 to 90 blocks off the wall, and a glint. They run from whoever comes within 18 blocks, and bow first with an amount of 1 | said |
| `CHOSEN` | its banner before the gate, over crossed spears, a bell or a purse | said |
| `LEADING` | a camp outside the gate, or its singers or stalls on the square, one for each of `RivalShow.pieces` | said |
| `LAST_PUSH` | the same, with a thin ring that lies still round the place, a bell at dawn, and ranks before the gate at night for Force | said |
| `BEATEN` | people cheer, its cart turns, its walkers go | 14 seconds, then `BROKEN`: its banner lies there until the next dawn |
| `NEMESIS` | its ruler breaks one of the town's banners, plants its own and says what it thinks | 21 seconds, then `SCORNED`: both banners, until one of the town's walks up |
| `SHORED` | stakes and guards, lanterns and a dance, or carts, once or twice | said |
| `GIVES_IN` | a ruler kneels before the Hall with its banner laid down and its people behind it. The ruler is the real one, whom one can talk to | said |

Several can stand at one place. Before a free rival city they stand 14 blocks further out than its own front. A full square has room for fewer pieces.

A ruler one talks to bears itself as its kind does (`GatePoses.rules`): a Raider stands low and stamps, a Preacher opens up, a Trader nods, a
Builder points at its city, a Hermit stands half turned away. One whose city can't bear the player's town shows that instead.

## Pictures

The release run (`-Pshots=release`) wins a city in each way, loses it, and wins two at once: `won-*` and `lost-*`. Before that it shows each kind of
rival's gate, `front-*`, and what a rival does there, `rival-*`. It then ends the stage in each way: `ending-*`.

## What each ending gives the Voyage

The numbers are in `core/voyage/EndingGifts`, the world side in `neoforge/voyage/EndingGifts`, and what was given is kept with the ending (`Spire.Gifts`).

| Ending | Gift |
| --- | --- |
| Every city | each city sends a lot (4) of what it sells to the Launch Pad each dawn |
| A last act | the cities it took send half a lot, and after The Last March nothing until they are mended. Half of the pad's iron and obsidian comes back, once |
| Union | an ally sends a quarter of a lot. The first empire the town meets is 20 warmer (25 for one led by an envoy). An ally's ship comes along on each pilot's first 3 flights to another star |

All cities together send 6 lots a dawn at most, and nothing once the pad's depot is full. In every ending a city won one by one sends a whole lot. A town that finished before the game kept how gets half a lot from each city and nothing else.

A town that ended its stage in a release that kept the ending and not yet the gifts gets them at the next dawn: half of the pad it has already built, and its last act's cities are told by the day they came in on.
