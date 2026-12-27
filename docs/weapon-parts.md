# Weapons made of pieces

Weapons for a creature's arms and tail, made the way Bannerlord's smithy makes them: four pieces, each with a tier and a size, learned by taking
other weapons apart. Design and numbers: https://claude.ai/artifact/9KcC42x6gFDszDSf3a1a7r. Built so far: step 1, claws in Tribe, step 2, the Tribe championship, and
of step 3 (Civilization) tiers III and IV and the rule for what a battle leaves, and tails. Jaws and shooters come next.

## The rules (`core/weapon`, no Minecraft)

| Class | Holds |
| --- | --- |
| `Piece` | 36 pieces for each `Family` (claws, tails): 12 blades (cut, pierce, blunt), 8 knuckles, 8 bones, 8 spurs ("no spur" is one). A tail's are called tip, collar, tail and root. Nine of tier I of each are known from the start |
| `Design` | One of each, all of one family, and their sizes, 90 to 110%. `code()` is how it is saved and sent, `parse` refuses anything else |
| `TailStats` | What a tail makes of the tail slam: damage, recharge, reach, arc, push. `Heft` is what both kinds share |
| `WeaponStats` | What claws do: kind, blows a second, reach, damage, seconds before a dodge |
| `Quality` | Poor to Legendary, with the odds for a carving skill and a design |
| `CarvingRules` | Costs, stamina, what is learned and what a prize is |
| `WeaponBook` | One player's weapons, designs, learned pieces, skill and stamina. Every change is a method that returns a new book |
| `Armoury` | Every player's book, and the rival chiefs who have paid a weapon already |

- Claws count only with an **empty main hand**. They set the plain blow's rate, reach and kind. The body's other moves stay as they are.
- A weapon is on one body: the player's, or one of their own companions'. A player wears one for each way of attacking (`Piece.Way`: claws for the
  plain blow, a tail for the Heavy key), a companion one in all. Claws need arms, and a tail any part that gives the tail slam (`Weapons.fits`).
- **A tail** changes only the tail slam, whatever is in the hand. Damage over time stays within 1.15 of the plain slam's and the ground it covers
  within 1.3, over every combination. Cut sweeps widest, Pierce ignores a fifth of armour and slows for 1.5 s, and Blunt pushes and knocks out one
  troop a slam. A companion's only pushes. For someone whose mouth is still warm from shooting a slam costs a quarter of full heat, is refused
  while overheated, and slows nobody.
- Once a collar, tail or root is fully learned, the piece like it of the other family takes half as much to learn, and so the other way (`WeaponBook.needed`). Tips and blades don't.
- **Between players** a weapon counts as tier II at most unless `townWar` is on. Each better piece counts as the tier II one of its place and
  kind (`Design.heldTo`, `Weapon.heldStats`), so blow, rate, reach, the wait before a dodge and the Crusher's push are all held. The striker's own
  game refuses a blow from too far (`ClientWeapons`), and the server does a block later, for a slow connection.
- Tribe opens tiers I and II, living in a town III, and a city that town holds IV (`CarvingRules.openTier`). Whoever has learned a piece of a tier
  keeps that tier, whatever becomes of the town. `Weapons` looks every ten seconds and tells the player.
- Making, wearing and taking apart are done at a Nest. Taking off works anywhere, so nothing can hold on to a weapon.

## Where they come from

- **Made** in the Shape view, for materials, a charcoal and stamina that comes back at a Nest.
- **A raid beaten off** gives the tribe's chief one of tier I.
- **A rival chief** beaten for the first time gives one of tier II, once for each rival (`Armoury.chiefs`).
- **A championship** gives the one weapon it has on show (`docs/championships.md`).
- **A battle** (not wired up yet): `CarvingRules.spoils(beaten, fits, known, random)` takes the tier of each troop beaten and gives designs with qualities,
  one for each 8 and 6 at most. Troops of tier I and II leave tier I, III and IV leave II, V and VI leave III. It changes no book: the after-battle
  screen deals them out by share, gives each with `Weapons.win(server, player, design, quality, from)`, and draws them with `WeaponDrawing`.

Three prizes in four are of a family the winner's body can wear. A prize has pieces the winner doesn't know yet, so that taking it apart teaches something.

## In the game (`neoforge/weapon`)

- `Weapons` is the only way in: `act` for what a player asks (checked again there, whatever the screen allowed), `win` and `chiefBeaten` for prizes.
- `WeaponsData` saves the `Armoury` as `primordia_weapons` (`SaveFormats.WEAPONS`).
- `WeaponBlows` does the fighting: damage, armour, sweep, stun and the wait before a dodge.
- A copy that fights for someone, such as a hero on a battlefield, calls `CreatureEntity.standFor(original, owner)`. It then has the original's
  weapon, `knownAs()` gives the original's id, and its end takes nothing off the original.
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
