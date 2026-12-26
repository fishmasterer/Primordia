# Squads

Up to eight trained citizens who serve together. A player's town and a rival city keep their garrisons as the same thing, after
Mount & Blade II: Bannerlord. So far there are only the rules: nothing in the game uses them yet.

Rules: `core/civ/war/Squad` and `SquadRules`, tested by `./gradlew civTests`. Saved with `neoforge/civ/war/SquadNbt`. Numbers:
the `squads` section of `civ_tuning.json`, all ours and none playtested.

| Rank | Strength | Wage a day, each | How it gets there |
| --- | --- | --- | --- |
| Levy | 0.7 | 5 | where a squad starts |
| Guard | 1 | 10 | 3 days of drill, or a fight won |
| Veteran | 1.25 | 20 | 3 fights won as Guards; never by drill |

- **Kind.** How its members fight, one of `GuardRules.Kit`. Their body decides it at any rank; nobody picks. It may be empty: not worked out yet, and they fight as Brawlers.
- **Strength** is shared between health and damage: each is multiplied by its square root (`Rank.body`).
- **Wounds.** Who falls is hurt for 2 days, or 1 with a healer. When the fight is lost, a quarter of the fallen are gone for good.
- **Filling up.** One joins a day. At most a quarter of a town's citizens serve.
- **Pay.** After 3 days without, a squad stands down.
- **Militia** are citizens, not squads: a tenth of them at Order 50, twice that at 100, none at 0, each worth half a Guard.
- **Days** are whatever the owner counts by: a town's online days, a rival city's server days.
- **Species and home** stay with a squad when another side takes it in. Home says whether it is a rival city or a player's town.
