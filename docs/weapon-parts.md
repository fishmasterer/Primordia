# Weapons made of pieces

Weapons for a creature's arms, mouth, tail and the part it shoots from, made the way Bannerlord's smithy makes them: four pieces, each with a tier and a size, learned by taking
other weapons apart. Design and numbers: https://claude.ai/artifact/9KcC42x6gFDszDSf3a1a7r. Built so far: step 1, claws in Tribe, step 2, championships (`docs/championships.md`), and
of step 3 (Civilization) tiers III and IV and the rule for what a battle leaves, and tails, jaws and shooters. Cities order weapons and troops learn from them. Horns are still to come. A giant's bone makes a rare blade of each family: `docs/giant-bone.md`.

## The rules (`core/weapon`, no Minecraft)

| Class | Holds |
| --- | --- |
| `Piece` | 36 pieces for each `Family` (claws, tails, jaws, shooters): 12 blades (cut, pierce, blunt), 8 knuckles, 8 bones, 8 spurs ("no spur" is one). A tail's are called tip, collar, tail and root, and those of jaws teeth, brow, jaw bone and hinge, and a shooter's dart, muzzle, barrel and sac. Nine of tier I of each are known from the start |
| `Design` | One of each, all of one family, and their sizes, 90 to 110%. `code()` is how it is saved and sent, `parse` refuses anything else |
| `TailStats` | What a tail makes of the tail slam: damage, recharge, reach, arc, push. `Heft` is what every kind shares |
| `ShooterStats` | What a shooter makes of the body's shot: its own `FireRule`, how many darts, their fan, and a lump's splash |
| `WeaponStats` | What claws and jaws do: kind, blows a second, reach, damage, seconds before a dodge |
| `Quality` | Poor to Legendary, with the odds for how sure a hand is (`CarvingRules.hand`, by the maker's [Carving](skills.md)) and a design |
| `CarvingRules` | Costs, stamina, what is learned and what a prize is |
| `WeaponBook` | One player's weapons, designs, learned pieces and stamina. Their Carving is on their sheet. Every change is a method that returns a new book |
| `Armoury` | Every player's book, and the rival chiefs who have paid a weapon already |

- Where a design needs Netherite scrap, two planet [minerals](minerals.md) of any kinds stand in for each one missing.
- Claws and jaws count only with an **empty main hand**. They set the plain blow's rate, reach and kind. The body's other moves stay as they are.
- A weapon is on one body: the player's, or one of their own companions'. A player wears one for each way of attacking (`Piece.Way`: claws or jaws
  for the plain blow, a tail for the Heavy key, a shooter for shots), a companion one in all. Claws need arms, jaws a mouth that doesn't shoot, and a tail any part that gives the tail slam (`Weapons.fits`).
- **Jaws** bite slower and harder than claws and come to as much over time, with no extra reach. A full bite, one made when the blow is ready, holds what it
  hits for half a second (`Stuns.hold`), a companion's every time. Another player is held only in a war, for a quarter of a second. Holds, the slow of a
  piercing tail and that of a stun share one wait of 10 s on whoever is hit, and giants, champions and bosses shrug all of them off.
- **A tail** changes only the tail slam, whatever is in the hand. Damage over time stays within 1.15 of the plain slam's and the ground it covers
  within 1.3, over every combination. Cut sweeps widest, Pierce ignores a fifth of armour and slows for 1.5 s, and Blunt pushes and knocks out one
  troop a slam. A companion's only pushes. For someone whose mouth is still warm from shooting a slam costs a quarter of full heat, is refused
  while overheated, and slows nobody.
- **A shooter** takes the place of a spitter mouth's, quill back's or acid sac's own shot, poison and pool included, and never of a Space part's
  (`WeaponLook.place`). Cut scatters 3 to 5 splinters and reaches 20 to 28 blocks. Pierce is one dart that reaches 30 to 40, ignores a fifth of armour
  and does less. Blunt lobs a lump 20 to 26 blocks that hurts what stands round it for 40%, and knocks out one troop if it flew 8 blocks or fewer.
  The muzzle sets how straight, the barrel how far, and the sac how many shots before it overheats. Over every combination damage while firing stays
  within 1.73 attacks a second, a burst within 8.3 attacks, and a burst with its cooling within 0.56 a second, each about 15% over the best plain
  part. A big burst takes as much longer to cool. A companion keeps the pace of the part it shoots from, and its lump knocks nobody out. All of a
  player's shots still share the limit of 6 damage to another player in 5 seconds.
- Once a collar, tail or root is fully learned, the piece like it of the other family takes half as much to learn, and so the other way (`WeaponBook.needed`). Tips and blades don't.
- **Between players** a weapon counts as tier II at most unless `townWar` is on. Each better piece counts as the tier II one of its place and
  kind (`Design.heldTo`, `Weapon.heldStats`), so blow, rate, reach, the wait before a dodge and the Crusher's push are all held. The striker's own
  game refuses a blow from too far (`ClientWeapons`), and the server does a block later, for a slow connection.
- Tribe opens tiers I and II, living in a town III, and a city that town holds IV (`CarvingRules.openTier`). Whoever has learned a piece of a tier
  keeps that tier, whatever becomes of the town. `Weapons` looks every ten seconds and tells the player.
- Making, wearing and taking apart are done at a Nest, or at the forge of a rival city whose smith you spoke to and stand by (`Weapons.atForge`). Taking off works anywhere, so nothing can hold on to a weapon.

## The body's blow and what is held

Minecraft is the world and your hands. Your blow is your body's, everywhere and in every stage (Sky, 28 Dec 2026).

- **Whoever has a creature's body** strikes with it, whatever they hold. Before there is one, and as a Spawnling, nothing changes.
- **A blow** is (1 + the body's attack + what is held) x the made weapon x what is learnt. The body's attack is `CombatRules.playerBodyAttack`: it starts at 2, so a new
  creature isn't lost without a sword, reaches 4 at a set of fangs, then counts at half up to 7.
- **Something held adds** a tenth of what it would add to a bare hand, enchantments and a mace's fall with it, and 0.5 at most (`CombatRules.held`). With a made weapon
  on it adds nothing. It strikes at the body's pace. Looting, Fire Aspect, Knockback, shields and tools work as ever. `HeldThings` and `Forms.applyGear` see to it.
- **A made weapon and the Claws skill count** whatever is in hand, and Claws learns from every such blow.
- **Bosses** (`FightModel`): with that a tribe's chief has at least 600 health, a city's 950 and an apex 370. All that is learnt and worn comes to 60% at most there
  (`Learnt`). An arrow, or whatever else Minecraft shoots or throws, does half to a chief, gets nothing from an opening and fills no stagger bar.
- Players are told once (`HeldThings.tell`), and the Journal has it under Your blow and your weapons.

## Books (`Enchant`, `WeaponBooks`)

Sneak and use an enchanted book on an anvil with the weapon on. It costs the book, 5 experience levels for each level that counts, and now and then the anvil.

| Book | Most | On | Does |
|---|---|---|---|
| Sharpness; Power | III | claws, jaws, tails; shooters | 2% a level |
| Smite, Bane of Arthropods | III | claws, jaws, tails | 5% a level, against what Minecraft has them for |
| Knockback | I | claws, tails | a push |
| Fire Aspect; Flame | I | claws, jaws, tails; shooters | burns for 3 seconds |

Two on a weapon, and only one that adds damage. None counts against another player or what is theirs, unless the server is at war, and a boss is neither pushed nor
burned. They stay when a weapon changes hands and are gone when it is taken apart. A weapon saved without any reads as before.

## Where they come from

- **Made** in the Shape view, for materials, a charcoal and stamina that comes back at a Nest.
- **A raid beaten off** gives the tribe's chief one of tier I.
- **A rival chief** beaten for the first time gives one of tier II, once for each rival (`Armoury.chiefs`).
- **A championship** gives the one weapon it has on show (`docs/championships.md`).
- **Troops** (`ArmScreen`, from Give weapons on the Party screen) learn as much from a weapon as it is worth, which uses it up: a plain one of tier II is
  half a Levy's upgrade, one of tier IV about one Elite's. At home, in a city the town holds, or in camp. It is a step of the screen's draft
  (`PartyDraft.What.ARM`), settled by Done.
- **A battle** (`docs/loot.md`): `CarvingRules.spoils(beaten, fits, known, random)` takes the tier of each troop beaten and gives designs with qualities,
  one for each 8 and 6 at most. Troops of tier I and II leave tier I, III and IV leave II, V and VI leave III. It changes no book: the leader
  chooses from them on the won field, and `Weapons.take` gives each. A market buys them (`MarketDesk`), and pays more for one its city ordered (`docs/city-prices.md`).

Three prizes in four are of a family the winner's body can wear. A prize has pieces the winner doesn't know yet, so that taking it apart teaches something.

## In the game (`neoforge/weapon`)

- `Weapons` is the only way in: `act` for what a player asks (checked again there, whatever the screen allowed), `win` and `chiefBeaten` for prizes.
- `WeaponsData` saves the `Armoury` as `primordia_weapons` (`SaveFormats.WEAPONS`).
- `WeaponBlows` does the fighting: damage, armour, sweep, stun and the wait before a dodge. A shot is `PlayerShots` or `CreatureMoves`, and flies as a `SpitGlob` that knows its weapon.
- A copy that fights for someone, such as a hero on a battlefield, calls `CreatureEntity.standFor(original, owner)`. It then has the original's
  weapon, `knownAs()` gives the original's id, and its end takes nothing off the original.
- Sent: `WeaponActPayload` up, `WeaponBookPayload` down to its owner only. Others see the worn design in `SyncFormPayload` and in a creature's synched data.

## How one is drawn

`core/look/WeaponLook` puts a weapon in place of the body's first arms **in the picture only**: the drawn genome has a part id
`primordia:weapon/<code>` (`weapon/mouth/<code>` for a shooter on a mouth), which only the wrapped lookups know, so it can't be saved, sent or grown. The four pieces' art
(`tools/art/redesign/weapons.py`, folders `weapon_<piece>`) is joined into one part. Bones of the same name become one.

`./gradlew weaponSheet -Pout=/tmp/weapons.png` draws every piece without the game, `-Pdesigns=<code>,<code>` some designs.

## The Shape view (`client/editor/ShapeScreen`)

Opened from the editor with Shape weapon. The weapon is held up at dusk (`EditorStage.held`, `WeaponDrawing`), each number is tied to
the piece that sets it, and the pieces lie in pockets of a hide roll. Costs show only after Make, and what can be learned only after
pressing a piece that isn't known. Under 430 by 236 pixels the numbers stand in a row and the pockets show pictures alone.
On a controller (`ShapeScreenProcessor`) the bumpers change the piece, X the kind, Y tries it and the right stick sizes it.
Pictures: `-Pshots=shape`.

It only makes weapons and takes them apart. Put it on goes back to the creature editor with the weapon on the body there.

## Made parts (`client/editor/EditorScreen`, `Shelf`)

The last tab of the creature editor's shelf has every weapon the player owns, won or made. A click puts one on the limb it fits, and dragging it out puts
it on that very limb. The weapons on the draft are a `core/weapon/Dressing`, which Undo goes through together with the body, and Save sends the body first
and then what is to go on and come off. A weapon is always on the first limb that fits (`WeaponLook.place`), so choosing another moves that limb to the front of the
body's list. The body saved never knows about weapons.
