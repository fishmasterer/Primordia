# Mob powers

Some parts bred from a Minecraft mob carry that mob's own trick. Six have theirs; the other eighteen are designed and not built. Designs: https://claude.ai/artifact/YMAbeoSwtpT5Z64K9jF9x8.

| Power | Part | What it does | Wait |
| --- | --- | --- | --- |
| Fuse | Creeper pods | Hold to swell, let go to burst. 4 to 8 damage in the middle and half at the rim, 2.5 to 4 blocks round, and up you go by as much as 6 blocks. Held too long it bursts by itself; let go at once and nothing happens | 40 s |
| Swap | Ender arms | You and what you look at, within 16 blocks, trade places | 45 s |
| Rod Ring | Blaze rods | Four rods circle you for 10 s: 1 damage a second within 2 blocks, and each press throws one for 2 | 40 s |
| Shed | Woolly fleece | A decoy with 8 health stands where you stood for 6 s, and what hunted you goes for it | 35 s |
| Play Dead | Axolotl gills | You lie still for 4 s and heal 6, and foes forget you until 1 s after you get up | 45 s |
| Whirl | Breeze coil | For 2 s what is shot at you flies back to whoever shot it, 8 shots at most | 30 s |

- **Numbers and pure rules**: `core/companion/MobPower`, all of them. **What all share**: `neoforge/mobpower/MobPowers`. **Each one**: `Fuse`, `Swap`, `RodRing` and `ThrownRod`, `Shed` and `Decoy`, `PlayDead`, `Whirl`. **Seen**: `client/MobPowerClient`, `MobPowerRenderers`, `MobPowerScreen`.
- **One button** (`mob_power`, M). A tap uses the one that is ready. Holding it while it rests, or crouching and pressing it, opens the ring of those the body has; so does Change power on the action wheel. Fuse is held, and from the wheel it bursts when it is full.
- **One wait for all**, counted from the power's end and saved with the player, over death too (`primordia:mob_powers`). Changing which is ready doesn't shorten it, and it can't be changed in a fight.
- **Nothing else meanwhile.** An apex's move and a mob's power never run at once.
- **Who has one.** Whoever wears the part, in any stage in which they have a body. What the part did before stays as it was.
- **Blows.** One use does 8 to one foe at most, before armour. No skill, talent, ambush, soft side or opening adds to it. Alphas, giants, apexes and bosses take half, and are never thrown, traded, fooled by a decoy or by lying dead.
- **No stacking.** Whoever a power or an apex's move has thrown, held or moved can't be again for 10 seconds.
- **Whom.** Monsters, the wild, rivals and raiders. Never another player or what is theirs. Whirl alone may send a player's own arrow back, where players can fight, for 6 damage in all in 5 s, as weapons do; a trident of theirs is let be, for it is theirs.
- **Blocks.** None is broken, lit or left behind.
- **Swap** also takes an item on the ground or a pack creature of your own. It refuses a place within 2 blocks of lava, fire or a drop of more than 3, in water, without room, or on land where you may not build, and looks again as it happens.
- **A fleece** is back after 60 s. Eating grass with an empty hand brings it back sooner, never before 20 s. Grass stays as it is.
- **Creeper pods and blaze rods** are off the body until the wait ends.
- **A boss's shot** and one with an explosion in it are only flung aside by Whirl, and a fireball sent back breaks no block.

- **A better part** does more: its tier adds damage and a shorter wait, and a longer Whirl (`docs/move-power.md`). The numbers above are tier I's.

To add one: an entry in `MobPower`, a class that extends `MobPowers.Run`, a case in `MobPowers.press`, words under `primordia.ui.mob_power.*`, and a picture in `tools/art/make_apex_moves.py`.

Tests: `MobPowerGameTests`, and `MobBalanceTests` for the numbers. Pictures: `-Pshots=powers`. By hand: `/primordia test powers`.
