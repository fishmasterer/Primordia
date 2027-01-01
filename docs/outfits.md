# Tribe outfits

Spore's tribal outfits, built on Minecraft's own systems. Code: `core/tribe/OutfitRules` (numbers, core-tested by
`./gradlew outfitTests`) and `neoforge/tribe/Outfits` (items, recipe, attributes, effects); game tests in
`OutfitGameTests` (batch `outfits`).

## Pieces
Hide Headdress, Hide Mantle, Hide Kilt and Hide Wraps are `ArmorItem`s of the `primordia:hide` armour material:
leather's armour points, repaired with leather, in the vanilla armour slots. They are in `#minecraft:dyeable` (any
dye, vanilla's dye recipe), and in `#minecraft:head_armor` etc. so armour enchantments apply. The creature renderer
draws them like any armour ([creature-armour.md](creature-armour.md)): fringed hide in its dye, with beads and feathers in the overlay's colours.

## Beads (the Smithing Table)
Any armour worn on a head, chest, legs or feet takes a bead (`Outfits.takesBead`), Minecraft's, ours or another mod's, the way
armour trims do; Hide is the cheap early piece. A trim and a bead can share one piece, and a netherite upgrade keeps the bead.
A Fang, Feather, Seed or Stone Bead goes in the template slot, the armour in the base slot, and copper, gold or an
emerald (`#primordia:bead_grade_1..3`) in the addition slot. The result is the same piece (dye, enchantments and
damage kept) with an `primordia:outfit_bead` component: its stat and grade. One recipe, `primordia:outfit_bead`.

## Stats
Four attributes of our own, `primordia:prowess`, `primordia:charisma`, `primordia:gathering`, `primordia:hardiness`, on players and
creatures. A beaded piece adds its grade as points while worn (`Outfits.points`, on `ItemAttributeModifierEvent`), so the
tooltip shows them like armour. Each point is 2.5%.

| Stat | Bead | Path | Effect |
| --- | --- | --- | --- |
| Prowess | Fang | Aggressive | Damage dealt (`LivingIncomingDamageEvent`, any attacker). Members: hunter and guard skill. |
| Charisma | Feather | Peaceful | The chief's deeds with rivals (gifts, music, deliveries) warm the relation more, rounded up; gifts keep their cap. Members: trader skill. |
| Gathering | Seed | Middle | Each item from a fully grown crop, cocoa, berry bush or nether wart has that chance of one more (global loot modifier `outfit_gathering`, block tag `#primordia:gathered`). Members: gatherer, builder and miner skill. |
| Hardiness | Stone | none | Most health: a beaded piece also carries a max health modifier of its points' share. No job skill. |

## Dressing members and companions
Only Hide pieces go on kin and companions; a town's guards wear a helmet and chestplate (`GuardGearing`), and a bead on those counts too.
Use a piece on a tribe member you may command, or your own companion, to put it on (a piece in that slot comes back).
Shears take every outfit piece off. Dressed pieces always drop when the creature dies.

Captain's gear (`docs/captains-gear.md`) is worn beside all of this, in three slots of its own.

## Matched outfit
Four pieces with the same bead, whatever each is made of: the kin following the wearer (`Party.of`) get half its points, as a transient
modifier refreshed every 2 s.
