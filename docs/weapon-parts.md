# Weapons made of pieces

Weapons for a creature's arms, made the way Bannerlord's smithy makes them: four pieces, each with a tier and a size, learned by taking
other weapons apart. Design and numbers: https://claude.ai/artifact/9KcC42x6gFDszDSf3a1a7r. Built so far: step 1, claws in Tribe, and step 2, the Tribe championship.

## The rules (`core/weapon`, no Minecraft)

| Class | Holds |
| --- | --- |
| `Piece` | The 36 pieces: 12 blades (cut, pierce, blunt), 8 knuckles, 8 bones, 8 spurs ("no spur" is one). Nine of tier I are known from the start |
| `Design` | One of each and their sizes, 90 to 110%. `code()` is how it is saved and sent, `parse` refuses anything else |
| `WeaponStats` | What a design does: kind, blows a second, reach, damage, seconds before a dodge |
| `Quality` | Poor to Legendary, with the odds for a carving skill and a design |
| `CarvingRules` | Costs, stamina, what is learned and what a prize is |
| `WeaponBook` | One player's weapons, designs, learned pieces, skill and stamina. Every change is a method that returns a new book |
| `Armoury` | Every player's book, and the rival chiefs who have paid a weapon already |

- A weapon counts only with an **empty main hand**. It sets the plain blow's rate, reach and kind. The body's other moves stay as they are.
- A body wears one weapon and a weapon is on one body: the player's, or one of their own companions'. It needs arms.
- **Between players** a weapon counts as tier II at most unless `townWar` is on.
- Tribe opens tiers I and II. The later tiers come with a town.
- Making, wearing and taking apart are done at a Nest. Taking off works anywhere, so nothing can hold on to a weapon.

## Where they come from

- **Made** in the Shape view, for materials, a charcoal and stamina that comes back at a Nest.
- **A raid beaten off** gives the tribe's chief one of tier I.
- **A rival chief** beaten for the first time gives one of tier II, once for each rival (`Armoury.chiefs`).
- **A championship** gives the one weapon it has on show (`docs/championships.md`).

A prize has pieces the winner doesn't know yet, so that taking it apart teaches something.

## In the game (`neoforge/weapon`)

- `Weapons` is the only way in: `act` for what a player asks (checked again there, whatever the screen allowed), `win` and `chiefBeaten` for prizes.
- `WeaponsData` saves the `Armoury` as `primordia_weapons` (`SaveFormats.WEAPONS`).
- `WeaponBlows` does the fighting: damage, armour, sweep, stun and the wait before a dodge.
- Sent: `WeaponActPayload` up, `WeaponBookPayload` down to its owner only. Others see the worn design in `SyncFormPayload` and in a creature's synched data.

## How one is drawn

`core/look/WeaponLook` puts a weapon in place of the body's first arms **in the picture only**: the drawn genome has a part id
`primordia:weapon/<code>`, which only the wrapped lookups know, so it can't be saved, sent or grown. The four pieces' art
(`tools/art/redesign/weapons.py`, folders `weapon_<piece>`) is joined into one part. Bones of the same name become one.

`./gradlew weaponSheet -Pout=/tmp/weapons.png` draws every piece without the game, `-Pdesigns=<code>,<code>` some designs.

## The Shape view (`client/editor/ShapeScreen`)

Opened from the editor with Shape weapon. The weapon is held up at dusk (`EditorStage.held`, `WeaponDrawing`), each number is tied to
the piece that sets it, and the pieces lie in pockets of a hide roll. Costs show only after Make, and what can be learned only after
pressing a piece that isn't known. Under 430 by 236 pixels the numbers stand in a row and the pockets show pictures alone.
On a controller (`ShapeScreenProcessor`) the bumpers change the piece, X the kind, Y tries it and the right stick sizes it.
Pictures: `-Pshots=shape`.
