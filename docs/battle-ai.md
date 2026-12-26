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
| `Melee` | When a soldier winds up a blow, guards, or waits for an opening, and what comes of a blow |
| `Fear` | Each soldier's own Nerve: who runs before the rest, and who comes back |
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

A group has 0 to 100: it is what a side's bar shows. It loses three quarters of the share of its health it loses, 1.6 times that when struck from
the side or behind, 15 when its captain falls, 20 when the leader does, and 10 when a group breaks near by. At 0, or when one runs and only 40% are
left in their places, it runs, with a little under half of it still in place (`battleTests` measures it), and can stand again once.

Each soldier has their own Nerve too (`Fear`), better tiers a little more and no two the same. It falls when they are hit, when a friend within 7
blocks falls, and when one runs; it rises when an enemy close by falls. Within 8 blocks of their captain friends' falls and flights count half.
At 0 they run alone, which costs their group a little. So a line comes apart where it is worst off, some seconds before the whole of it
goes. Whoever gets clear steadies and comes back, once.

An army breaks when groups that held half of the fighters who came are broken. (The design counts groups; this way a big line isn't lost for two small ones.) Someone knocked out is out of
the fight as someone dead is.

## Close fighting

- **Wind-up.** A blow takes 12 ticks to land, 8 at the end of a run and 7 when hitting back. Then the striker rests about a second.
- **Guard.** Whoever a blow is meant for may see it, if it comes from the front: a better tier and a held line see more, one who is off balance or busy
  fewer. A guard stops one blow, so two at once get through. In even battles about a third are turned aside.
- **Opening.** One whose blow was turned aside, or met nobody, is off balance for 16 ticks, and whoever turned it hits back at once. In
  a held line a soldier waits up to 24 ticks for a foe to be off balance, busy or looking elsewhere; in an advance 14; in a charge not at all.
- **Stepping back.** The badly hurt back away with their face to the foe, and so do those with three on them, from tier II, if they are not charging.
- **Ranks.** When someone in front falls, the one behind steps up and nobody else in the front rank moves. Twice a second whoever in
  front is under 40% health changes places with someone fresh behind.

A player's own blows and guard are theirs (`Fighter.played`): a troop's blow they stop or step away from leaves the troop off balance. The game shows
a wind-up with the pose of a creature's own bite, and the glint before it lands on a player.

`Army.timed` makes a side fight as it did before this, for comparing. With 128 battles of each kind on four grounds, before and after: a first group
breaks 15 and 24 seconds after the lines meet at 24 a side, 10 and 13 at 48 a side; an army 29 and 44, and 28 and 33. Of the badly hurt in a
fighting group 90% and 60% are striking at 24 a side, 87% and 61% at 48. New against old, 24 a side is about even and 48 slightly favours the old: it is a
better looking fight, not a stronger army.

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
`lookZ`, `foe`, `shoots`, `lands`). Report blows with `struck` after health is set, every shot with `loosed`, and `fell` once. When `lands` is
set, call `land` and do what it says: deal the damage, or put the charger down. Set `downUntil` on whoever is knocked over. For a player, set `played`
and the place. Call `foiled` when a blow came to nothing for a reason of the game's own. `over`, `won` and `notes` tell how it went.

## Testing it

- `./gradlew battleTests` fights about eighty battles in `BattleSim`, which stands in for the game. The same troops, led this way, must beat as many who
  each run at the nearest. When this was written they won 21 of its 32 battles.
- `./gradlew battleReplay -Pout=battle.mp4` films three of them from above (needs ffmpeg). `-Pfight=close` films two lines meeting,
  before and after `Melee` and `Fear`.
- The minds cost about 0.05 ms a tick for 48 a side on a cloud build machine, against the 8 ms a battle may take ([field-bench.md](field-bench.md)).
  Moving the bodies is the game's cost and not in this number.
- `BattleSim`'s blows are simpler than a creature's own. It shows how armies move, not how strong a troop is.

## Not built yet

A player's keys for orders, `USE_MOVE` (it holds, for now), troops who wait off the field for room, and vehicles.
