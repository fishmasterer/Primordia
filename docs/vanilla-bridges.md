# Vanilla bridges borrowed from other mods (third audit)

Bridges between Primordia and vanilla Minecraft, each taken from a well-loved mod and built with its balance guard
(audit of 24 Dec 2026, approved by Sky). Every one adds a Minecraft way in beside what Primordia has, and none
removes or weakens a Spore mechanic. The earlier ties are in `docs/vanilla-ties.md` and `docs/vanilla-gameplay.md`.

## Wild life

| Tie | From | Where | Balance guard |
| --- | --- | --- | --- |
| Wild meat-eaters also stalk wild vanilla cows, pigs, sheep, chickens and rabbits, with the same stalk and chase | Alex's Mobs | `wild/FoodChains.pickPrey`, `vanillaPrey` | Hunger stays once a day. Never an animal that is tamed, named or leashed, one on claimed land, or one that would take its kind under the breeding floor tribes' hunters keep |
| Wild wolves and foxes hunt small wild plant-eaters, and a herd bitten by one calls the alarm | Alex's Mobs | `wild/VanillaHunters` | Only free wildlife that eats only plants and is no bigger than the wolf or fox; never pets, meat-eaters or giants |
| A grazing herd crops short grass, and a grass block under it to dirt, as sheep do | Alex's Mobs | `VanillaHunters.graze` | Only with `mobGriefing` on, never on claimed land |
| The snowy, swamp, desert and plains habitats also match the shared `c:` biome tags, so biomes from other mods get their wildlife | Biomes O' Plenty | `data/primordia/habitats` | A habitat naming a biome still wins over a tag. Vanilla biomes keep their habitats (the snowy beach is pinned to the river and beach habitat). `more_snowy` takes no tag, so the snowy beach gets no extra niches |

All three wild life ties follow the server setting `wildVanillaLife` (on by default).

Game tests: `VanillaLifeGameTests`.

## Species Cards

| Tie | From | Where | Balance guard |
| --- | --- | --- | --- |
| A recorded Species Card in an item frame shows a small figure of its creature | Supplementaries | `client/SpeciesCardDisplays.frame` | Looks only |
| A recorded card used on an armour stand goes on its head, and the stand shows the creature full size (half on a small stand). An empty hand at the stand's head takes it back, and a broken stand drops it, as vanilla does with any hat | Supplementaries | `vanilla/CardDisplays.onStand`, `SpeciesCardDisplays.stand` | Looks only: no stats, no AI, no orders. Only on a stand with nothing on its head, and only where the player may build |
| One recorded card and blank cards in a crafting grid make that many copies more, as written books are copied | Vanilla book copying | `CardDisplays.Copying`, `recipe/species_card_copying.json` | A blank card costs paper and an ink sac, as before. Loading a copied design at a Nest still costs DNA and needs the parts unlocked |

The stand shows the creature standing still and does not take the stand's poses.

Game tests: `CardDisplayGameTests`. The drawing is client-only and is checked in the release's client run.

## Dispensers, Way Signs and the Seam Pick

| Tie | From | Where | Balance guard |
| --- | --- | --- | --- |
| A dispenser sets a creature egg down in front of it. It hatches to the nearest player within 16 blocks who may build there | Quark | `vanilla/VanillaDispensers.placeEgg` | Nobody near, nothing happens; the hatchling teaches its parts only to that player, as a hand-set egg does |
| A dispenser with food feeds a hurt tame creature in front of it, if it eats that food; otherwise the food is thrown out as before | Quark | `VanillaDispensers.feed` | Heal and growing only: no DNA, no bond, no courting. Never a wild creature, so befriending stays by hand |
| A dispenser with a Bone Whistle calls the pack of the nearest player who may build there to it, within 16 blocks | Ars Nouveau (spell turret) | `VanillaDispensers.whistle` | No order is changed; a sitting creature stays; wild creatures are never called |
| A compass used on a sign writes how far and which way your Nest, Totem and town lie, then the nearest rival camps and cities you have met | Supplementaries (Way Sign) | `vanilla/WaySigns`, `core/vanilla/WayLines` | Only places already met. Never an apex lair, fossil or unmet place. No travel. The compass is not used up; using it again brings the sign up to date. Not on a waxed sign, and only where you may build |
| The Seam Pick (iron ingot, stick and any mineral) tapped on stone names the nearest mineral seam within 32 blocks and its way, and marks it on a map held in the other hand | Immersive Engineering (core sample drill) | `vanilla/SeamPickItem` | 32 blocks, 30 seconds between taps, 64 taps before it breaks. It reads only the world you stand on. Seams are still mined by hand |

Game tests: `VanillaBridgeGameTests`. Pure rules: `vanillaBridgeTests`.

## The paleontologist and pack rations

- **Fossil Bench** (bone block, brush, two planks; axe). It is the work site of a new villager, the
  **Paleontologist**. Trades, all in emeralds: buys 22 bones (novice) and 8 bone blocks (journeyman); sells 2 blank
  Species Cards (novice), a brush (apprentice), the Seam Pick (expert) and one **Lair Rumour** (master, 20 emeralds).
  Nothing sold carries DNA, samples, parts or levels, so the fossil and sample loops stay the only source of those.
- **Lair Rumour**: read it and it becomes the same apex lair map a fossil gives, through `Goals.giveLairMap`, under
  the same gate (`StageGoals.LAIR_MAP_LEVEL`, no lair known, apex not dealt with). Too early, it stays in hand.
- **Pack rations** (shapeless raw meat or fish + bone meal + a crop makes 2 Ration Mash; smoke or campfire-cook a
  mash into a Pack Ration). Used on your own hurt tame creature that isn't downed or knocked out, it heals 4 hearts,
  with a 1 second cooldown. No buff, no growth, no bond, no DNA. A buff waits for a playthrough.
- Code: `vanilla/Paleontology.java`, `vanilla/PackRations.java`. Tests: `VillageBridgeGameTests`.

## Guard gear and the earth throw (after a Fable review, 24 Dec 2026)

- **Guard gear** (after MineColonies). Sneak and use a helmet or chestplate on a guard at a post of your own
  town: it puts it on and hands back what it wore. It is drawn on the body, saved, and dropped if the guard dies.
  Numbers (`core/civ/war/GuardGear`): helmet and chestplate points summed and capped at iron's 8, counted against the
  body's defence as a player's armour is (`CombatRules.bodyBonusWithGear`, half the smaller); 3 durability per blow taken. No weapons: a guard fights with its
  own parts (Sky, 26 Dec 2026), and a sword given before then goes back to the first of its town to come within 8 blocks. Gear counts for nothing against a player or a
  creature, so town wars and fights with neighbours are unchanged (stricter than the review's "during a town war").
  Rival city guards never get gear; tribe outfits keep their own rules. Vanilla's own item modifiers are cancelled
  by ours (`vanilla/GuardGearing`).
- **Earth throw** (after Mowzie's Mobs). The clawed arm grants `primordia:earth_throw`. With no shooting part, the
  Spit key tears up the ground underfoot and lobs it (`core/companion/EarthThrow`): 0.7 of attack to everyone within
  1.5 blocks of where it lands, knockback 0.5, one every 30 ticks, 3 throws to overheat, 220 ticks to cool, 14 blocks
  of reach, only from solid ground (not swimming or flying). A shooting part always comes first. It is not a `Shot`,
  so creatures never throw it: no wild clawed creature gains a ranged attack. If it crowds the spitter in play,
  raise the clawed arm's cost from 70 to 80.
- Tests: `TownGameTests.guardsWearGivenGear`, `EarthThrowGameTests`, `VanillaBridgeTests` (rules).
