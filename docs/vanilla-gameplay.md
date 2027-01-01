# Vanilla gameplay ties (second audit)

Ties from the second vanilla integration audit, each built with its balance guard. Every one adds a Minecraft way in
beside what Primordia already has, and none removes or weakens a Spore mechanic. The first audit's ties are in
`docs/vanilla-ties.md`, and the third audit's, borrowed from other mods, in `docs/vanilla-bridges.md`.

## Data ties

| Tie | Where | Balance guard |
| --- | --- | --- |
| Newer and other-dimension mobs teach parts (breeze, shulker, piglins, wither skeleton, drowned, illagers, golems, horses and more) | `core/progress/MobParts` | Same 15% chance, only for parts you lack |
| Some mobs have a part of their own, which nothing else teaches (goat: Goat horns; axolotl: Axolotl gills; warden: Warden horns and Glowing chest) | the part's `unlock` of type `mob`, naming the mob, and `MobParts` | Its hint on the Parts page names the mob |
| A Minecraft mob's own part is never on a wild creature, on any world, and no creature or species that wears one teaches it, another player's included. The Snuffler snout and the Dragon wings count as the mob's; plain insect, feathered and skin wings do not | `MobParts.isMobs`, `Progression.bodiesTeach`, `PlayerDesigns.wildPart`, `CreatureEntity.dropMobParts` | Each player earns it from the mob; what goes wild loses it |
| Six of those parts carry the mob's own trick: Fuse, Swap, Rod Ring, Shed, Play Dead and Whirl ([mob-powers.md](mob-powers.md)) | `core/companion/MobPower`, `neoforge/mobpower` | One button and one wait of 30 to 45 s for all; 8 damage to one foe at most, half to bosses, no block broken and no other player hurt |
| The Ender Dragon, the Wither and the Warden always leave a sample the first time | `MobParts.BOSSES`, `Progression.mobSample`, journal tally `boss_sample:<mob>` | Once per boss per player |
| Breeding two sniffers teaches the Snuffler snout | `MobParts.bred`, `Progression.bred`, `mixin/SnifferBreedMixin` | Only while you lack it; its upgrades are found as any other's |
| Mending a hurt iron golem with an iron ingot teaches the Golem fists | `MobParts.mended`, `Progression.onMended` | Only while you lack them |
| Fishing can bring up a sea part's sample | `core/progress/FishingParts`, `Progression.onFished` | 3% a catch, only for sea parts you lack |
| Nether and End goods in a Town Chest: quartz, blackstone, end stone, purpur, blaze rods, ghast tears, shulker shells, netherite scrap | `data/primordia/data_maps/item/town_goods.json` | Priced at or below iron and gold for the effort; the Town Chest's daily caps still apply |

## Town hooks

| Tie | Where | Balance guard |
| --- | --- | --- |
| Iron golems players built and snow golems within 48 blocks of the Hall are counted as the town's | `vanilla/TownTies.golems` | Counted while the town is loaded. They gave the mood safety until December 2026; they are to count among the town's Defenders |
| A pillager raid that reaches the Hall sounds the town's alarm; winning or losing it counts as a raid beaten or lost | `vanilla/TownTies.watch` | The same as a Primordia raid, never DNA or a rival won |
| A comparator beside the Town Hall reads the town's mood (0 to 15); beside the Totem it reads how full the food store is | `TownHallBlock`, `TotemBlock.foodSignal` | Only values the player can already see |
| A banner used on the Town Hall by the leader sets the town's colour to the banner's | `vanilla/TownTies.banner` | Pays the usual price of a new colour; only the eight town colours |

Guards already fight pillagers, as they fight any monster but creepers.

## Body and world

| Tie | Where | Balance guard |
| --- | --- | --- |
| Tamed wolves, cats and parrots hear the Bone Whistle's Stay, Follow and Hunt, and come through Nether portals with the pack | `vanilla/VanillaGameplay.orderPets`, `nether/NetherLife` | Never pack members: no pack size, no field skills |
| Walking on stealth feet makes no vibration, so sculk sensors and shriekers stay quiet | `VanillaGameplay.quietFeet` | Only walking and swimming: running, landing, fighting and breaking blocks still set sculk off |
| A vanilla brush uncovers a Fossil | `VanillaGameplay.brushing`, `DnaRewards.BRUSHED_FOSSIL_PART_CHANCE` | 4 seconds of brushing (about three times mining); part chance 50% instead of 35%, never sure |
| A filled map used on your Totem marks it and the rival camps; on your Town Hall, it and the rival cities you have met | `VanillaGameplay.markMap`, `TotemBlock`, `TownHallBlock` | Only places already met; vanilla leaves off what is past the map's edge |

## The approved calls

| Tie | Where | Balance guard |
| --- | --- | --- |
| Twelve vanilla advancements (Acquire Hardware, Diamonds!, We Need to Go Deeper, The End?, A Terrible Fortress, Monster Hunter, Sweet Dreams, What a Deal!, Hero of the Village, The Parrots and the Bats, Best Friends Forever, Smells Interesting) pay a DNA first | `core/progress/VanillaMilestones`, `vanilla/CallsTies.milestone` | 15 DNA each, once, Creature stage only: 180 DNA at most, under 4% of the 4,950 to level 5 |
| Beds of a vanilla village on your town's land count as homes | `CallsTies.villageHomes`, `Moods.needs` | Ten at most, counted while the land is loaded; never a win route, and only on your own land |
| A trade with a villager on your town's land pays the town | `CallsTies.trade` | 2 money a trade, 20 a day played (an emerald in a Town Chest is 50) |
| A goat horn answers a Tusk Horn call in a rival's performance; a note block (bass drum or flute) plays a drum or flute note for the player beside it | `CallsTies.goatHorn`, `CallsTies.noteBlock` | One player's note, never the band bonus; the goat horn's own 7-second cooldown keeps the Tusk Horn better |
| The Ender Dragon's first fall pays DNA and charts the nearest star the team hasn't charted | `CallsTies.dragon`, `Galaxies.revealNearest` | 40 DNA and one star, once per player, no first-charter credit |

Two calls were not built because they would break rules already in place:

- **Enchanting Primordia gear (finding 14).** Since then seven enchanted books go onto weapons made of pieces ([weapon-parts.md](weapon-parts.md), "Books"). For the rest it stands: No Primordia tool or weapon a player uses wears out: the tribe weapons are members' rack tools, and Captain's gear grows by tiers. Outfits already take armour enchantments. There is nothing for Unbreaking or Mending to work on.
- **Potions against planet hazards (finding 15).** `core/voyage/Hazard` keeps anti-grind rule 3: there is never a consumable to carry for a hazard. A potion is one.

## Gameplay ties, the Cobblemon way

Riding your own creature with a saddle was built here and then taken out: you are a creature yourself, so the pack walks beside you and nobody rides it. A saddle on a pack creature does nothing. It was never stored on the creature, so no world holds one to give back. A player saved on their own creature's back in an older world gets down when they log in (`CallsTies.offOwnCreature`). Planet giants still carry riders (`docs/generated-planets.md`).

| Tie | Where | Balance guard |
| --- | --- | --- |
| A Gatherer walking with you harvests ripe crops near you on your land, replants them and hands you the harvest | `nest/PackSkills.farm` | Land you may break on only, ripe crops only, one every 2 seconds, the yield of picking by hand less the seed replanted |
| A Builder walking with you helps you mine stone and ores | `PackSkills.digging`, `FieldSkills.MINE` | 10% faster, under Haste I's 20%, and nothing while you have Haste |
| A body with a glowing part (Glow Eyes, Lithic Lantern, Lantern Eyes, Mycel Lures) lights the dark air at its head | `VanillaGameplay.glow` | Light 10, under a torch's 14; one light block a player, taken up as they move, leave, change world or the server stops; only where they may build |
| A Scout walking with you marks a creeper that is after you, with a glow and a growl | `PackSkills.creeper` | Marks only, never fights it; once in 10 seconds |
