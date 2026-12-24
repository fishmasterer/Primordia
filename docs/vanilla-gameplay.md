# Vanilla gameplay ties (second audit)

Ties from the second vanilla integration audit, each built with its balance guard. Every one adds a Minecraft way in
beside what Primordia already has, and none removes or weakens a Spore mechanic. The first audit's ties are in
`docs/vanilla-ties.md`.

## Data ties

| Tie | Where | Balance guard |
| --- | --- | --- |
| Newer and other-dimension mobs teach parts (breeze, shulker, piglins, wither skeleton, drowned, illagers, golems, horses and more) | `core/progress/MobParts` | Same 15% chance, only for parts you lack |
| The Ender Dragon and the Wither always leave a sample the first time | `MobParts.BOSSES`, `Progression.mobSample`, journal tally `boss_sample:<mob>` | Once per boss per player |
| Fishing can bring up a sea part's sample | `core/progress/FishingParts`, `Progression.onFished` | 3% a catch, only for sea parts you lack |
| Nether and End goods in a Town Chest: quartz, blackstone, end stone, purpur, blaze rods, ghast tears, shulker shells, netherite scrap | `data/primordia/data_maps/item/town_goods.json` | Priced at or below iron and gold for the effort; the Town Chest's daily caps still apply |

## Town hooks

| Tie | Where | Balance guard |
| --- | --- | --- |
| Iron golems players built and snow golems within 48 blocks of the Hall add safety to the town's mood | `vanilla/TownTies.golems`, `TownMood.golemSafety` | One each, three at most (walls give 3); counted while the town is loaded |
| A pillager raid that reaches the Hall sounds the town's alarm; winning or losing it counts as a raid beaten or lost | `vanilla/TownTies.watch` | The same mood as a Primordia raid, never DNA or a rival won |
| A comparator beside the Town Hall reads the town's mood (0 to 15); beside the Totem it reads how full the food store is | `TownHallBlock`, `TotemBlock.foodSignal` | Only values the player can already see |
| A banner used on the Town Hall by the leader sets the town's colour to the banner's | `vanilla/TownTies.banner` | Pays the usual price of a new colour; only the eight town colours |

Guards already fight pillagers, as they fight any monster but creepers.
