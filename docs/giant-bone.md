# Giant's bone

What a felled giant is worth, in every stage (Sky, 31 Dec 2026): a blade that sleeps until its wearer fights well, and then makes one Heavy move a giant's. It adds no key and no
move. Rules: `core/weapon/GiantBone`, tested by `./gradlew weaponTests`. In the world: `neoforge/weapon/GiantBones`, and for a tribe's bone bearer `neoforge/tribe/GiantArms`. None of
the numbers has been playtested.

## The bone

- Everyone who fought a giant and is within 64 blocks when it falls gets one `giant_bone`. It says whose it was, and doesn't burn.
- It is the material (`Material.GIANT`) of four blades, one for each family (`Piece.giant`): Giant's claws (Cut), knuckle (Blunt, a tail), fangs (Pierce) and shot (Blunt). Everyone knows
  them from the start, so the Shape view shows what a giant is good for before there is one. No prize, order or lesson is ever one, since `Piece.of` and `Piece.blades` leave them out.
- **Never outgrown:** its tier is that of the best piece it is bound with (`Design.bladeTier`). So a creature can make one, and iron, diamond and netherite make it better later.
  Taking the weapon apart gives the bone back.

## Waking

| Deed | Worth |
| --- | --- |
| A parry | 1 |
| A sidestep that a blow missed | 1 |
| An alpha, giant, chief or apex knocked down, for each who fought it | 2 |

Three wake it. After 60 seconds with none it sleeps again. Plain blows never count, nor does anything that teaches no Evading (`BodySkills.teaches`). A body with no Heavy move can't use it.

## The move

The next Heavy move, whichever the body has, and then it sleeps:

- A slam, swipe, gore or stomp goes all the way round, 1 block further, for 1.5 times the damage, throws harder and knocks down whatever has no stagger bar for a second.
- A charge runs half as far again, straight through everyone but a boss.
- **Bosses** (`Stuns.boss`) take no more damage than from the plain move, so the 60% for all that is learnt and worn holds. 15% of the stagger bar is filled besides.
- **Another player** always gets the plain move, in a war too.
- No block changes. The ground thrown up is only seen.
- **A companion** who wears one makes every third of its own part moves a giant's.

## The bone bearer

In code the `Champion`; players never read that word here, since to them it is a rival chief who has been struck.

The chief uses a bone on a grown hunter or guard of a tribe with an Armoury. Whatever weapon their job takes is then of giant's bone (`giant_club`, `giant_axe`, `giant_war_spear`), and what
only it does takes in every foe within 3.5 blocks: the club's stun, the axe's second blow and the set spear. Never a player.

- One at a time (`TribeGear.champion`, saved as `Champion`). Another one gives the first one's bone back, and one who dies or leaves the tribe leaves it where they fell or at the Totem.
- It is told in their story (`KinStory.Kind.GIANT_WEAPON`).
- A town's guards fight with their parts and hold no weapon, so there only a hunter shows theirs.

Art: `tools/art/redesign/giant_weapons.py`, `GIANT` in `tools/art/make_tribe_tools.py`, and the icon in `tools/art/make_blocks_items.py`.
