# The full conquest map: what it costs

`./gradlew runGameTestServer -PrealmBench=30` writes down 53 cities, 67 castles, their tribes and 8 empires, runs 30 days of the world
clock as fast as it can with nobody near any of it, and logs what each job took (`RealmBench`). `-PrealmBench=30/53/67/8/4500` also says
how many cities, castles and empires, and how far out they lie. With 20 cities or fewer (`30/7/3/3/1450` is about the map of the Civilization stage) that stage's limits hold for how many are on the roads. Development only: nothing of it runs in a game.

`-PbenchSeed=1` as well plays the same 30 days every time, to the last fight: a change that should change nothing can be checked against main line by line.
Once a change makes one lord choose otherwise, the rest of the run goes its own way, so compare several seeds for how often something happens. Without
a seed lords choose as in a game. With one, a new day's jobs run 4 a tick instead of 2 ms of them, so measure cost without.

It logs for each day who is hungry and why, markets under the half of what they settle at, and all troops at home.

Limits: under 2 ms a tick on average, and no tick over 10 ms once Java has warmed up. A tick in which Java cleared its memory is left out.

What it doesn't measure: bodies near players, building in loaded chunks, and choosing the places (the test world is flat).

What keeps it cheap:

- A new day is many small jobs, 2 ms of them each tick (`WorldClock.spread`), in the order they always had. They are finished before the server stops.
- Lords think again every ten seconds, but not all at the same step.
- One caravan chooses its next city in a step, and one lord weighs gathering an army.
- Which civilization a city is in is looked up, not searched for.
- Ground for a castle is read off the server's thread, one spot at a time (`Castles.look`). A lord with no room round them is asked again only after 10 days.

## Saving

It isn't spread out, and needn't be. The world is saved every 5 minutes, all of it in one tick, so that no two files are from different moments.
The first save after a start takes about 90 ms, as Java meets that code for the first time. Those after it take 5 to 20 ms (`RealmBench saves`),
and a compressed file is written on another thread.

## The search in real land

`JAVA_TOOL_OPTIONS=-Dprimordia.realmBench=plan ./gradlew runServer` plans the conquest (`docs/conquest.md`) for two towns 20,000 blocks apart and
opens the second, then stops. It needs `eula=true` in `run/eula.txt`, a normal `level-type` and `max-tick-time=-1` in `run/server.properties`,
and a new world. In a world with a town whose Civilization stage is over it opens the conquest for that town, and run again it says what still stands. `plan/30` then plays 30 days of it. In 12 days the longest ticks
were 18 to 43 ms from the third day on, with 1 to 52 ticks of a day's 24,000 over 10 ms, most of them lords choosing where to go. A tick has 50 ms.
Game tests are played in a flat world, where every spot is dry.

`far/30` in place of `plan` founds a town at 0, 0, finds its ring, far cities and castles in that land, says who stands with whom and plays 30 days; `far/30/ring` does it
without the far cities. `-Dprimordia.benchSeed=1` gives the same luck each time, for a world of one `level-seed`.
