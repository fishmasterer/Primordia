# The full conquest map: what it costs

`./gradlew runGameTestServer -PrealmBench=30` writes down 53 cities, 67 castles, their tribes and 8 empires, runs 30 days of the world
clock as fast as it can with nobody near any of it, and logs what each job took (`RealmBench`). `-PrealmBench=30/53/67/8/4500` also says
how many cities, castles and empires, and how far out they lie. Development only: nothing of it runs in a game.

Limits: under 2 ms a tick on average, and no tick over 10 ms once Java has warmed up. A tick in which Java cleared its memory is left out.

What it doesn't measure: bodies near players, building in loaded chunks, and choosing the places (the test world is flat).

What keeps it cheap:

- A new day is many small jobs, 2 ms of them each tick (`WorldClock.spread`), in the order they always had. They are finished before the server stops.
- Lords think again every ten seconds, but not all at the same step.
- One caravan chooses its next city in a step, and one lord weighs gathering an army.
- Which civilization a city is in is looked up, not searched for.

## The search in real land

`JAVA_TOOL_OPTIONS=-Dprimordia.realmBench=plan ./gradlew runServer` plans the conquest (`docs/conquest.md`) for two towns 20,000 blocks apart and
opens the second, then stops. It needs `eula=true` in `run/eula.txt`, a normal `level-type` and `max-tick-time=-1` in `run/server.properties`,
and a new world. In a world with a town whose Civilization stage is over it opens the conquest for that town, and run again it says what still stands. `plan/30` then plays 30 days of it.
Game tests are played in a flat world, where every spot is dry.
