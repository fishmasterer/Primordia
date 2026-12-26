# How big a field battle can be

Timings for the field battles design, taken on 26 Dec 2026 with `FieldBench`. No battle is in the game yet: this is only the
test that sets the army sizes.

## The answer

- **The server can carry about 100 fighters a side**, in one battle or shared between two. That is right at the design's budget of
  8 ms a tick on average and 15 ms at the one-in-a-hundred tick: in forest three runs gave 7.2, 7.8 and 8.5 ms on average, and 14.1 ms
  at the worst one-in-a-hundred tick. A server has 50 ms for each tick.
- **200 a side ran too**, at 12 ms on average and 18 ms at the one-in-a-hundred tick: over the budget, far from lagging.
- **The server is not what limits a battle first.** What a player's own computer can draw, and how many updates it is sent, has
  not been tested with a real client. Until it is, 48 a side is safe on the server and 64 is reasonable to try.

## The machine

A cloud build machine: 4 cores of an Intel Xeon at 2.1 GHz, 15 GB of memory with 4 GB given to the game, a headless test server.
Most of a tick runs on one core, and recent desktop and Mac cores are usually faster than this one, so the server's share
should be no worse there. That is an expectation, not a measurement. In single player the same computer also draws the game.

## A tick, by army size

Milliseconds, four players watching, over 1,200 ticks (a minute) each. "1 in 100" is the tick that 99 of 100 stay under.

| A side | Grass, mean | Grass, 1 in 100 | Forest, mean | Forest, 1 in 100 |
| --- | --- | --- | --- | --- |
| nobody | 1.6 | 2.6 | | |
| 16 | 2.5 | 3.8 | 2.8 | 4.8 |
| 32 | 3.3 | 4.9 | 3.6 | 5.9 |
| 48 | 4.0 | 6.0 | 4.2 | 6.3 |
| 64 | 4.6 | 7.1 | 5.1 | 7.9 |
| 100 | 6.4 | 9.0 | 7.2 | 10.9 |
| 150 | 8.7 | 12.9 | 9.4 | 12.9 |
| 200 | 10.2 | 15.0 | 12.0 | 17.5 |

With one player:

| A side | Grass, mean | Grass, 1 in 100 | Forest, mean | Forest, 1 in 100 |
| --- | --- | --- | --- | --- |
| nobody | 1.5 | 2.5 | | |
| 16 | 2.6 | 5.0 | 3.0 | 5.7 |
| 32 | 3.2 | 6.0 | 3.6 | 6.1 |
| 48 | 3.8 | 6.4 | 4.9 | 8.1 |
| 64 | 4.3 | 7.6 | 4.8 | 8.7 |
| 100 | 5.9 | 9.4 | 6.5 | 11.2 |

- Four players cost about the same as one: under 1 ms more, and often no more than the difference between two runs of the same battle.
- The same battle run again came out up to 2.7 ms higher on average (0.8 of that from one autosave, below) and 5 ms higher at the one-in-a-hundred tick. The highest
  seen in forest with four players: 32 a side 3.9 and 5.6, 48 a side 6.9 and 11.1, 64 a side 5.5 and 8.0, 100 a side 8.5 and 14.1.
- At 100 a side a fighter costs about 0.03 ms. Where the time went there, by samples: the ground itself 29%, the rest of a creature's
  own tick 23%, walking and bumping into blocks 20%, telling players 8%, path searches 4%. The battle minds were 2%.

## Two battles at once

Forest, two players in each battle:

| | Mean | 1 in 100 |
| --- | --- | --- |
| One battle, 32 a side | 4.0 to 5.0 | 7.3 to 9.4 |
| Two, in one world | 6.5 to 7.0 | 10.8 to 11.9 |
| Two, each in its own world | 6.3 | 9.7 |
| Two of 48 a side, each in its own world | 7.5 | 12.6 |

A second battle adds about 2 to 2.5 ms, whether or not it has its own world. A cap on fighters across the whole server matters
more than a cap on battles: about 200.

## The ground

| Battlefield | Made new | Trees for a full wood | Loaded again from disk |
| --- | --- | --- | --- |
| 192 by 192 | 2.6 s | 1.1 s | 0.6 s |
| 256 by 256 | 3.9 s | 1.1 s | 0.6 s |
| 320 by 320 | 5.3 s | 1.7 s | 0.9 s |
| 320 by 320 and all that can be seen past it (640 by 640) | 16.4 s | 4.9 s | 3.0 s |

- Making ground is done beside the game. The longest tick meanwhile was 15 ms for the battlefields themselves, 82 ms for the widest.
- The trees were set by the test on the server's main thread, all at once. A real battlefield should grow them as its ground is made.
- Opening a new battle world takes 26 to 30 ms.
- Reading a battlefield's walkable ground, once, takes 10 to 54 ms on the main thread.
- Bringing 64 troops onto the field takes 13 to 56 ms in one tick, and about 140 ms the first time after a start. Bring them in a few at a time.
- Moving players to a field took up to 840 ms when the land they landed on was not loaded yet, and next to nothing when it was.

## The one real stall

A few single ticks took 0.3 to 1 second. The one that was traced fell on the server's five-minute autosave, and the others seem to fit its
timing. It is worst when a lot of new land is waiting to be written. A battle world's land never changes, so it should be written out
before the horn, or left out of the autosave.

## Whole minds and battle minds

A creature's whole mind, sent at the enemy as town raiders are, cost 4.5 ms against 3.2 to 3.8 at 32 a side on grass, and 7.8 against 4.8 at 64 a
side in forest. So battle minds save something between a sixth and two fifths, but the plain way would have fitted too.

## Drawing

`./gradlew scaleBench` on the same machine, for one species within 22 blocks: 64 creatures 1.7 ms a frame, 96 1.8 ms and 128 2.0 ms with the
crowd's detail budget; 3.6, 5.4 and 7.6 ms without it. That is the processor's share only. A player is sent about 1,400 updates a second at 32 a
side, 2,300 at 48, 3,200 at 64 and 5,100 at 100. Neither the graphics card nor a real connection was tested.

## What the test does

- Each side is one species in up to four formations. One in four shoots, from 32 a side up. A formation picks the nearest enemy
  formation and shares one way to it; a troop looks for the nearest foe every half second and searches for its own way only when it
  is stuck.
- The fallen are replaced from the back, 8 at a time, so a battle stays at its size. About four troops in ten are within 4 blocks of their foe at any moment.
- Ticks are 50 ms apart. The players are stand-ins that watch and don't move or fight.
- Left out: companions, vehicles, Nerve, orders, shapes, and everything else a real world does at the same time.

## Running it

`./gradlew runGameTestServer -PfieldBench=ground,forest/48/4,forest/32/2/b2/w2` — the runs are explained in `FieldBench`.
Each takes about 80 seconds. Put a run first that only warms the machine up.
