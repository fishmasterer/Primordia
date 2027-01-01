# Better parts, better moves

A player's Heavy move and mob power depend on the part that gives them: on its tier, and for arms on whether there is one or a pair. One cheap part still gives the move; a good one makes it worth more.

**Numbers and pure rules**: `core/part/MovePower`, all of them. **Used by**: `neoforge/form/PlayerHeavy` and `neoforge/mobpower/MobPowers`.

## Heavy moves

The best part that gives the move sets its tier.

| Tier | Damage | Recharge | Reach | A charge runs |
| --- | --- | --- | --- | --- |
| I | 1x | 8 s | as it was | 1x |
| II | 1.1x | 7.2 s | +0.15 blocks | 1.1x |
| III | 1.2x | 6.4 s | +0.3 blocks | 1.2x |
| IV | 1.3x | 5.6 s | +0.45 blocks | 1.3x |

A charge gets the longer run instead of the reach. The Tail skill makes the recharge quicker on top of this.

**One arm or a pair.** It counts only for the moves arms make: Double swipe, Cleave, Hammer and Stun jab. A mirrored arm is a pair, and so are two single ones.

- **Double swipe:** each arm makes one swipe, for 0.55 times your attack and its own tier's damage. One claw swipes once. A pair swipes twice, 10 ticks apart along the same aim. The second is lost if you go down in between.
- **Cleave, Hammer, Stun jab:** one blow. A pair does 1.25 times as much, by the tier of its weaker arm, and never less than the better arm alone.

Times your attack, in all:

| Arms | Double swipe | Cleave |
| --- | --- | --- |
| One, tier I | 0.55 | 1.75 |
| Pair, tier I | 1.1 | 2.19 |
| Pair, tier III | 1.32 | 2.63 |
| Pair, tier IV | 1.43 | 2.84 |
| Tier IV and tier I | 1.27 | 2.28 |

**A giant's bone** works on both swipes of a pair and is spent once. It knocks each foe down once.

## Mob powers

By the tier of the power's part. How many of the part there are makes no difference.

| Tier | Damage, and the most one use does to one foe | Wait | Whirl lasts |
| --- | --- | --- | --- |
| I | 1x | 1x | 2 s |
| II | 1.1x | 0.9x | 2.2 s |
| III | 1.2x | 0.8x | 2.4 s |
| IV | 1.3x | 0.7x | 2.6 s |

Only Creeper pods, Blaze rods and the Breeze coil have tiers, so the other powers stay at tier I. The short waits after a Swap that fizzles or a Play Dead that is spoilt don't change.

## What stays as it was

- Lunge, Roar, Dash and shots keep `PartTiers.power` and `cooldownShare`.
- Wild creatures and companions keep their moves, whatever their parts' tiers.
- A Tail slam with a crafted tail keeps that tail's own numbers.

## For the Moves page

Shown by `client/Moves.worth`: the tier and the recharge, and under them what a second arm or else the next tier would add.

- `grade(genome, parts, kind or power)`: the tiers and the number of the parts that give it.
- `sheet(kind, grade)`: tier, number of parts, whether a second arm is missing, damage as times your attack, recharge in ticks, reach in blocks, swipes. Don't show the reach for a charge; show `run(tier)`.
- `next(genome, parts, kind)`: the same with every part that gives it one tier better. Empty when the best has no better tier.
- `mobSheet(power, grade)` and `mobNext(genome, parts, power)`: the same for a mob power. Only Whirl uses `lasts`, and only Fuse and Rod Ring do damage.

Tests: `MovePowerTests`, which also holds what a tier adds to a small share of a grown creature's plain blows, so that fights with the apexes stay as they were set; `CreatureGameTests` and `MobPowerGameTests` in the game.
