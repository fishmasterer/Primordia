# Ties to vanilla Minecraft

Each of these adds a Minecraft way in beside what Primordia already has, and none removes or weakens a Spore mechanic
(Minecraft feel audit, finding 4; Sky's direction of 24 Dec 2026).

| Tie | Where |
| --- | --- |
| `menuSkin` client setting (on by default): off, the title screen and vanilla menus stay vanilla. The widget sprites live in the built-in pack `resourcepacks/menu_skin`, present only while the setting is on (F3+T or a restart after changing it) | `MenuSkin.on()`, `MenuSkinPack` |
| Shared tags: `c:gems`, `c:gems/<mineral>`, `c:ores`, `c:ores/<mineral>` (items and blocks) for the 8 minerals and their seams | `data/c/tags` |
| Smelting and blasting a seam gives its mineral | `data/primordia/recipe/<mineral>_from_smelting.json`, `_from_blasting.json` |
| Redstone at an Alarm Drum calls the tribe to it. The drum gives a full signal while the tribe is called to it and a one-second pulse on any blow; a comparator reads 15 from every drum while the tribe is at arms (`docs/drum-posts.md`) | `AlarmDrumBlock`, `DrumPosts` |
| Egg thieves take a Turtle Egg or Sniffer Egg that is nearer than yours, and a comparator beside an egg goes out as it is taken (`docs/hatchery.md`) | `EggThieves`, tag `thief_decoys` |
| Each of the eight kinds of world makes one Minecraft job four times as fast near a colony, and has one hardship until it is Settled (`docs/world-gifts.md`) | `WorldGifts`, `GiftedWorlds` |
| A Signal Post gives a 1.5-second pulse when rung and when someone arrives at it | `SignalPostBlock.pulse` |
| Genetic Samples in Minecraft's chests: already there, by a part's `loot` unlock (`PartSampleLootModifier`). That stays the one way | `data/primordia/parts` |
| The Waymark Rubbing, found in some structure chests: read, it names a story planet whose Waymark still holds a relic for your team, and keeps it written on it | `vanilla/VanillaTies`, `loot_modifiers/vanilla_rubbings.json`, `RelicHunt.waymarksLeft` |
| The wandering trader sells a Waymark Rubbing (6 emeralds), and rarely a Genetic Sample of a part found in chests (14 emeralds) | `VanillaTies.trades` |
| On a ship, double-tapping forward (Minecraft's sprint gesture) boosts beside the boost key; sneak already gets you out on the ground or inside in the air. Sprint stays as sink | `HelmClient` |

Game tests: `VanillaTieGameTests`.

## Other mods

| Tie | Where |
| --- | --- |
| Jade (optional, compile-only from Modrinth's Maven): looking at a Nest shows its owner, level, residents and food; a Totem its tribe, chief and kin; a Town Hall its town, leader, level and citizens; a villager or a pillager its standing with you. Each can be turned off in Jade's plugin settings | `compat/jade/PrimordiaJade` |
