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
