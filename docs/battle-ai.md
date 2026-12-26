# How armies fight

Two armies on a [battlefield](battlefields.md) fight as armies, not as a crowd that each runs at the nearest enemy. The design is
"Field battles in Civilization" (https://claude.ai/artifact/KjBs5akL6wt41fKrqgrQiQ). It is pure code in `core/battle`, with no
Minecraft in it. **It moves nobody and deals no blows**: it says what each fighter wants, and whoever runs the battle does it.

```
Commander ── a Plan ──> GroupMind ── a Job, as an Order ──> Drill ── places ──> SoldierMind ──> Fighter: go, look, foe, shoots
   every 5 s              every 1 s                          the shape moves       every tick
```

| Piece | What it does |
|---|---|
| `Ground` | The battlefield as the AI reads it: height, water, wood, solid things, ways round. Making it takes a moment: do it off the server's thread |
| `Commander` | Scores the plans it knows, picks one, and says where the line stands and where each group's post is |
| `GroupMind` | Finds its group's own part in the plan: hold, help a neighbour, go round, pull back, chase |
| `Order` | What a group is told. A player's keys and the AI make the same ones, so the AI can do nothing a player can't |
| `Drill` | Carries an order out: moves the shape over the ground and gives each member a place in it |
| `SoldierMind` | Keeps one soldier in its place, picks whom to strike, and runs when the group breaks |
| `Sight` | What a side has seen: 96 blocks in the open, 48 through wood, nothing over a ridge. A sighting is kept for 20 seconds |
| `Blows` | What a body part does against another on a battlefield, for whoever deals the blows |

## Plans

| Plan | When it scores well |
|---|---|
| Wall and shoot | Defending, more shooters than they have |
| Take the hill | High ground near the middle that can be had first |
| Hold the crossing | A ford or a road over a marsh on their way |
| Stand in a ring | Riders all round, few shots |
| Push together | A strong line, or being shot at more than shooting |
| Hammer and anvil | A line to hold them and runners to hit them from behind |
| Riders first | Many runners against shooters |
| Wear them down | Many more shooters, and room to give ground |
| All forward | Rash, or much stronger |
| Leave together | Much weaker. Whoever crosses the home edge has got away |

A plan is looked at every 5 seconds and kept for 90, unless a group breaks, a side is turned or Nerve is low. A new one must be
a fifth better. The longer nobody strikes, the more an attacker wants to go forward. A commander's skill (`Plan.Nature`) is which plans it
knows and how well it judges them. Its troops are never better for it. If nothing it knows can be done,
such as a herd too small for a ring, they stand close where they are.

**Known:** Take the hill is the weakest plan when tried against a crowd, and is scored a little lower for it.

## Nerve

A group has 0 to 100. It loses as much of it as it loses health, twice that when struck from the side or behind, 15 when its captain falls, 20 when the
leader does, and 10 when a group breaks near by. At 0 it runs, with about half of it still standing (`battleTests` measures it), and can stand again once. An army breaks when groups that held half of
the fighters who came are broken. (The design counts groups; this way a big line isn't lost for two small ones.) Someone knocked out is out of
the fight as someone dead is.

## Running one

```java
Ground ground = Ground.of(plan, size);                     // off the server's thread
Battle battle = new Battle(ground, size, seed);
Army ours = battle.army(FieldSide.SOUTH, true, nature);    // the first is side 0
battle.group(ours, troop, count, body, captain);           // each squad
Fighter us = battle.leader(ours, body);                    // a player, or a rival leader
battle.deploy();                                           // fighters' places say where to make the creatures
```

Each tick: set every fighter's place, facing and health, call `tick()`, then do what each now wants (`goX`, `goZ`, `pace`, `lookX`,
`lookZ`, `foe`, `shoots`). Report blows with `struck` after health is set, every shot with `loosed`, and `fell` once. Whether one can strike
is `reaches`. After a charging blow call `spend`, and set `downUntil` on whoever is knocked over. For a player, set the place and ignore
the wants. `over`, `won` and `notes` tell how it went.

## Testing it

- `./gradlew battleTests` fights about eighty battles in `BattleSim`, which stands in for the game. The same troops, led this way, must beat as many who
  each run at the nearest. When this was written they won 23 of its 32 battles.
- `./gradlew battleReplay -Pout=battle.mp4` films three of them from above (needs ffmpeg).
- The minds cost about 0.05 ms a tick for 48 a side on a cloud build machine, against the 8 ms a battle may take ([field-bench.md](field-bench.md)).
  Moving the bodies is the game's cost and not in this number.
- `BattleSim`'s blows are simpler than a creature's own. It shows how armies move, not how strong a troop is.

## Not built yet

A player's keys for orders, `USE_MOVE` (it holds, for now), troops who wait off the field for room, and vehicles.
