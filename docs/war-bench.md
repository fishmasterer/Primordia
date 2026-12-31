# What battles, sieges and wars cost a server

Timings taken on 28 Dec 2026 with `WarBench`, on natural land with five stand-in players far apart. The drawing on a player's own
computer is not in here. [field-bench.md](field-bench.md) has a battle by itself, by army size.

## The answer

- **Battles, sieges and wars are not what makes a server slow.** With the ordinary world around five players taking 35 to 40 ms of
  a tick on this slow machine, a battle of 300 a side, a siege, eight empires at war and a second battle add too little to tell from
  the difference between one run and the next. By themselves, with no wild animals and little land loaded, they took it from 4 to
  16 ms.
- **What players would have felt were freezes**, and four causes of those or of steady waste were found and mended.
- **What is left is mostly the game itself**: about half of a tick is animals, monsters and people thinking and moving, and about
  a quarter to a third is looking after loaded chunks and putting new creatures in them.

## The machine

A cloud build machine: 4 cores of an Intel Xeon at 2.1 GHz with 4 GB given to the game. Most of a tick runs on one core, and
recent desktop cores are usually faster. A tick has 50 ms.

## A tick, step by step

Milliseconds over 1,200 ticks (a minute), or 600 for the siege and the dawn. Each step keeps what the ones before it brought.
"1 in 100" is the tick that 99 of 100 stay under. One run each: a difference of a few ms on average means nothing.

| Step | Before: mean | 1 in 100 | longest | After: mean | 1 in 100 | longest | Lithium, before the fixes: mean | 1 in 100 | longest |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Five players on wild land | 38.2 | 77 | 921 | 37.3 | 81 | 103 | 34.1 | 79 | 710 |
| One of them rides | 43.4 | 80 | 608 | 41.4 | 78 | 99 | 36.7 | 77 | 311 |
| 8 empires at war, 6 lords near a player | 50.4 | 178 | 429 | 47.2 | 146 | 408 | 43.8 | 138 | 853 |
| One of them in a city, its people out | 41.7 | 71 | 229 | 38.5 | 71 | 174 | 34.2 | 62 | 211 |
| A battle of 300 a side | 41.9 | 72 | 996 | 40.5 | 73 | 92 | 34.4 | 68 | 794 |
| A siege | 37.3 | 71 | 104 | 43.5 | 69 | 103 | 33.1 | 55 | 94 |
| A second battle | 41.0 | 68 | 170 | 40.6 | 75 | 111 | 35.1 | 70 | 337 |
| Over a dawn | 39.9 | 79 | 421 | 38.0 | 75 | 127 | 35.2 | 65 | 323 |

The third step's ticks are dear in every run because it starts right after a set-up that holds the server for half a minute.

## What was mended

| What | Before | After |
| --- | --- | --- |
| The base game waits for a chunk that is still being made when a trial chamber's vault or spawner at the edge of loaded land tells its neighbours of a change (`OutputSignalMixin`) | up to 1.0 s, again and again | gone |
| Both plans of a city drawn on the server's thread when it changes its look at dawn (`CityLooks`) | 0.42 s | drawn on another thread |
| Places for the rival cities of a town that was just founded, looked for in one tick (`RingSearch`; timed on 31 Dec 2026) | 3.2 s | read on another thread, a spot at a time; the longest turn of a test ring took 26 ms |
| Places for wild tribes' camps and a city's villages, looked for in the same way (`LandReads`) | 0.45 s, again and again | read on another thread, none seen |
| Every 5 seconds each player's town compared with every one of thousands of empires (`Deeds.catchUp`) | 13% of all server time in a light run | none seen |
| A battlefield's 2,683 empty chunks looked through every tick (`FieldLevel.still`, `FieldSavingMixin`) | 5.5% of a tick with two battles, about 2 ms | 1%, about 0.4 ms |

## What still shows

- The game's own save every five minutes took 0.17 to 0.23 s in one tick. The mod's and the world's own files are 7 to 17 ms of that,
  and the rest is land, creatures and players.
- Chunks being saved as a player rides away from them: up to 0.3 s in the worst tick.
- Memory in use stayed between 0.84 and 0.99 GB through all of it.

## Lithium

[Lithium](https://modrinth.com/mod/lithium) 0.15.4 for NeoForge 1.21.1 was put beside the mod for one whole run. Nothing broke, and a tick took
11 to 18% less on average. Players don't need it, only the server. It doesn't mend the freezes above.

It is under the LGPL 3.0, and none of its code is in this mod.

## Run it

`./gradlew runServer -PwarBench=1` takes about 13 minutes. It wants a new world: move `run/world` away first, put `level-seed=20261228`
in `run/server.properties`, and move the world away again afterwards, because the in-game tests would run in it.
