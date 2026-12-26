# Squads

Up to eight trained citizens who serve together. A player's town and a rival city keep their garrisons as the same thing, after
Mount & Blade II: Bannerlord. A player's town has squads now (below); rival cities' garrisons still use their old guards.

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

## In a player's town

`neoforge/civ/war/Garrisons`, saved in `primordia_garrisons`; `core/civ/war/TownSquad` adds who the members are.

- **One Barracks, one squad.** A finished Barracks gets a squad of Levies. When the Barracks goes, its squad stands down.
- **Who serves.** Families only. At dawn of each online day one citizen joins each squad with room: a guard in no squad first, then
  someone with nothing to do, never one pinned to a job. A member's job is held at Guard (`Garrisons.pins`).
- **Leader.** A befriended creature, kept as the crew leader of the group `squad/<id>`. A good one drills the squad faster, as does
  a level 2 Barracks. It can be wounded, never lost.
- **Dawn** (`Garrisons.dawn`): wages from the town fund, wounds, drill, then one new member. The Hall's "Needs you" list names
  squads that went unpaid and squads whose kind nobody has picked.
- **At its post** (`GuardPosts.man`): squads take the Guard Posts before other guards, each post first by a squad of the kind it
  asks for. Who has a post holds it; the rest patrol. A siege engine's post always makes its crew Watchers. Guards in no squad, and
  squads with no kind yet, still fight as the post's token says.
- **Veterans** (`SquadMoves`): Wardens within 3 blocks of each other take half damage from arrows, Watchers' arrows burn,
  and a Brawler's first blow knocks down, once in 10 seconds.
- **Falls.** The first fall of a night is a 40 second rest, as before. The next takes the member out of the fight. When the raid is
  over the fallen are hurt, and if it was lost a quarter of them are gone.
- **Nobody home.** The town holds if its strength is at least half the number of raiders, and its strength decides how many fall
  (`SquadRules.fallenUnseen`).
- **Militia.** While the alarm lasts, the grown citizens nearest the Hall arm and stand before it. They go down, and never die.
- **Old saves.** The first time a town is seen, its guards fill its Barracks as squads of Guards. Guards who find no room go on as
  before and fill the next Barracks.
- **Army page** (`client/TownArmyPage`, `TownArmyPayload`), beside the Citizens page: the leader and stewards pick a kind, choose a
  leader, stand a squad down or raise a new one (`TotemActionPayload.ARMY`).
- **Order wheel.** The first four squads each have a wedge, with the guards' orders and two of their own: Close up and Spread out.
  On the town's own land a whole squad obeys; past its edge only a war party follows.
- **Sieges** are as they were: a siege still counts and fields the town's guards by number.
- **No weapons.** Troops carry no weapons or shields: their parts are their weapons. A shooter with no shot of its own fires what its
  troop's parts do. They take nothing from a weapon rack, and no sword from a player.
- **Your own species** is dressed like any other as troops. The player and their citizens keep the design.
- **Looks** (`core/anim/SquadMarks`): a cloth in the town's colour, the banner on one member, a crest on Veterans.

Tests: `GarrisonGameTests`.
