# Skills

What a player or a hero has learnt by doing it, kept on one sheet each. The plan for all of it (what each point gives, levels, talents,
the page) is Sky's and is built in steps; this page says what is in the game. For what heroes do with theirs see [heroes](heroes.md).

## The sheet

`core/skill/Sheet`: fifteen skills (`Skill`), three to each of five attributes, 0 to 300 as in Bannerlord. A skill is kept as how far it
has come, with the way to the next point as the fraction, and **not** as the experience it took, so the pace of learning can change without
changing what anybody knows. Beside it is what the day played has taught, for the most one may teach.

- A player's is in the world data `primordia_skills` (`SkillsData`, `SaveFormats.SKILLS`), by player. `Skills` is the only way to it: `value` reads,
  `change` is the one that changes it, and tells the player, who alone gets it, of each whole point (`SkillsPayload`, `ClientSkills`). It is never pooled with a team.
- A hero's is in their own record in `primordia_heroes`, as `Sheet`. Heroes learn ten (all but Running, Evading and Carving), and the three ways of fighting count as one: the
  best of them (`Hero.value`). They learn the one their body is made for (`SkillParts`): tail, horns or tusks, a shot, or else claws and jaws.

| Skill | What counts on it now |
| --- | --- |
| Claws and jaws (player) | 0.15% more damage and 0.07% faster plain blows a point |
| Tail and horns (player) | 0.16% more damage, and Heavy moves that wind up and recharge 0.06% faster |
| Shooting (player) | 0.11% more damage and 0.09% less stray |
| Running (player) | 0.05% faster on foot, and 0.05% of a push stood up to |
| Evading (player) | A step, hop or brace costs 0.1% less stamina |
| Befriending | 0.5% more standing from each deed that pleases a species, a tribe or a city |
| Leading | 0.1 morale a point, and one more troop for each 4 points, 170 at most |
| Scouting | Their party sees 0.48 blocks and hears 0.24 blocks further a point, finds tracks by eye or by nose and reads more from them, sooner with the sense for it. How far it sees to begin with, and what it hears and smells, comes from the bodies in it ([scouting](scouting.md)) |
| Tactics | A party's troops hit 0.03% harder on a battlefield, and a party led by a hero, or sent to fight without its player, does 0.13% better |
| Looting | 0.25% more money, food and goods after a won fight |
| Providing | Food goes 0.1% further on the road; loyalty and income in the place a hero governs, or in a player's own town while nobody else governs it |
| Healing | 1% more of a party's hurt mend each dawn, and heroes recover 0.5% faster |
| Building | A tribe's or town's builders work 0.25% faster (by its leader's), a siege camp 0.1%, and the player digs 0.03% faster |
| Trading | The keeper's cut, 6% down to 3.75%, and for a player their trade rank, one for each 75 points ([city prices](city-prices.md)) |
| Carving (player) | The odds of good work and the stamina for it ([weapons](weapon-parts.md)) |
| Leading, a way of fighting, Trading, Providing, Healing (heroes) | [Heroes](heroes.md), "Skills" |

## Learning by doing

`core/skill/SkillRules` has the numbers and `neoforge/skill/Learning` does it: whatever teaches calls `Learning.teach`, and once a second all of it goes on the
sheet as one change. The numbers are Bannerlord's where it has them; the rest are ours, and none has been playtested.

- The first point takes 30 experience, and each after it 10 and its number more than the last: 219,000 in all for 100, 4.97 million for 300. How
  much of it an act is worth depends on attributes and focus ("Growing").
- A day of time played (`WorldClock.playedDay`: 20 minutes, which sleeping does not move on) teaches 3,000 raw experience of a skill, and what anybody can do in Minecraft without the mod fills at most half of it (`Sheet.Today`).
- Seven skills open in Creature: the three ways of fighting, Running, Evading, Befriending and Building. Tribe adds Carving, Leading, Providing and Healing, and
  Civilization Scouting, Tactics, Looting and Trading (`Skill.opens`). Scouting opened in Creature up to 0.43.0, where it rose with nothing yet to see; points from then are kept.
- A skill that is not open yet learns and gives nothing (`Learning.open`), and neither does one whose part the body lacks (`SkillParts.has`): Tail and horns
  needs a tail slam, a charge or a gore, and Shooting a shot. What was learnt waits for the next body that can use it.
- The client compares each sheet with the last and shows a line for each point on the HUD (`ClientSkills`). A new level is a toast and a sound.

| Skill | Learnt by the mod's own acts | By Minecraft's |
| --- | --- | --- |
| The three ways of fighting | 4 for each point of health taken; a shot from 64 blocks counts double | The same, on Minecraft's mobs |
| Running | 2 a block run, swum, climbed or glided with something after you | 0.5 a block without |
| Evading | A sidestep that a blow missed by 40, a brace 25, a parry 60 | The same, against Minecraft's mobs |
| Befriending | 40 for each point of standing won | Taming an animal, 200; curing a villager, 750 |
| Scouting | Tracks and hideouts found, by whichever sense, an hour on the road with a party, a city met ([scouting](scouting.md)) | Land nobody has lived near, 10 a chunk; a structure on it, 100; an empty map used, 50 |
| Leading | A dawn on the road, 2,400 with 16 troops; each shipmate who eats aboard, 100, up to 600 a day; a fight won, 500; each recruit and each troop made better, 40 | None: it needs followers |
| Tactics | A fight of a party of theirs won, 1,000, or not, 500 | A pillager raid beaten, 1,000 |
| Looting | Each credit found after a fight, 1; each captive taken or sold, 40 | A structure's chest nobody had opened, 150 |
| Providing | An evening on which their whole tribe ate, 250 and 25 for each | A ripe plant, 8; animals bred, 60; each thing cooked, 8 |
| Healing | 150 for each hurt troop at dawn; one of theirs who recovered from a knock-out, 250 | A hurt pet of theirs fed, 25; healing potions, 150 a stand |
| Building | A building finished, 750; an engine at a siege, 500; a city's wall broken, 1,000 | Ore that gives experience, 20; plain stone, 1; a block placed on their own land, 2 |
| Trading | 12 for each credit of profit in cities and on spice at Trade Posts, before the world's money scale (`Markets.learned`) | A villager's or wandering trader's deal, 75 |
| Carving | 120 for each point learned of a piece, so 2,280 for an iron weapon taken apart (`Weapons.learn`) | Each piece of a mineral out of a furnace, 30 |

**The nine that count for everybody** (`PartySkills`): Scouting, Tactics, Looting, Befriending, Leading, Trading, Building, Providing and Healing. The best of the
player and the heroes with them counts, never the sum. A tribe's builders go by its leader's Building, also while they are away.

**Your own hands only** (`MinecraftActs`): each of Minecraft's ways is an event that names a player, which nothing a hopper, dispenser or piston does. A place
that was built on teaches once a day, ore taken home with silk touch nothing, and potions no faster than a stand can brew them.

**What is no lesson** (`BodySkills.teaches`): cattle and all else that doesn't fight back, whatever a spawner made, an arrow, and any player with
everything of theirs, so that friends can't train on each other. The last does count in the Colosseum and in a siege between their two towns.

**At bosses** (`Learnt`): skills, talents, Prowess and the books on a weapon together add 60% at most against a rival chief, a giant or an apex.

**Against other players**, their packs, heroes, tribes and troops, a skill adds at most 20% damage, and 40% while their towns are at war (`TownWars.between`).

## Growing

`core/skill/Growth`, kept on the sheet: raw experience, attributes, focus, and what of somebody's past has given its points. The sums are Bannerlord's, for players and heroes alike.

- **How fast** a skill is learnt is 3.5 x (1 + 0.4 x attribute + focus): 6.3 at first, 35 at the most. The 3.5 (`Growth.PACE`) is ours, Bannerlord has 1.25. **The limit** is 10 for each attribute point over the first and 30 for each
  of focus. Past it that sum loses 1, and 0.1 more with each point, until it is nothing. With 2 and no focus a skill stops at 18; only 10 and 5 comes to 300.
- **Level.** All raw experience counts, also of a skill that stands still. Level 2 takes 1,000, and each step a fifth and 1,000 more than the last. Ours: it counts 15 times (`COUNTS`),
  and 50 is the top, for a level near 30 at the end of Civilization. 
- **The pace is tested** (`SkillPaceSim`, by `civTests`): three people who care for different things play 51 days, 24 of Creature, 9 of Tribe and 18 of Civilization (`ROADMAP.md`). They end near level 29 with
  their best two or three skills between 155 and 245 and four to six more near 100, and choose their first talent within the first days. What they do on a day is a guess, not a measurement.
- **Points.** Everybody starts with 2 in each attribute and one focus to place. Each level brings a focus point and every fourth an attribute point; 10 and 5 are the most. What is left to
  place is never saved, only worked out, so it can't come apart from the level.
- **The past** (`skill/Past`): each stage behind a player gives an attribute point and a focus point by the path they took in it (`Growth.past`), the way Bannerlord asks about a childhood. A
  skipped stage gives both to place. It is looked at each second and given once, so worlds already under way get theirs at the next login, along with the level that what they know is worth.

| Stage | Peaceful | Middle | Aggressive |
| --- | --- | --- | --- |
| Tide Pool | Wits, Providing | Charm, Scouting | Strength, Claws and jaws |
| Creature | Charm, Befriending | Toughness, Running | Strength, the way your body fights |
| Tribe | Wits, Healing | Toughness, Carving | Charm, Leading |
| Civilization | Charm, Befriending | Charm, Trading | Cunning, Tactics |

The Tide Pool's attribute helps a Creature on every path: Wits with Building, Charm with Befriending, Strength with fighting. The focus in Providing waits for Tribe and that in
Scouting for Civilization. Up to 0.43.0 the middle path gave Cunning, which has no skill open before Civilization; whoever got it keeps it.

- **Heroes** have four points of each from before they had a name, the first in Strength and the way they fight. They place all of theirs themselves, toward what they know best but not all in
  one skill (`Growth.placed`). Their player can take that over on the page, and hand it back.
- **Server owners** have `learningSpeed` (0.1 to 10): skills and levels come that much faster, and the day's ceiling with them.
- Nobody learns while they are away: a workshop or caravan that earns meanwhile teaches no Trading.

## Talents

`core/skill/Talent`: a skill offers one of two at 50, 100, 150, 200 and 250, and one last at 300, for good. The first of two is for whoever takes it, the second for their people. Each is a row of data, one
`Boon` and one number, and never code of its own; `Boon` has the most each may ever add up to. They are kept on the sheet, so a player and a hero have the same. Numbers follow Bannerlord's where a talent has
its like there; names and the rest are ours, and none has been playtested.

- **In the game**: eleven for each of the fifteen skills, 165 in all.
- **Ways of fighting**: more damage counts only for blows of the skill it is a talent of; all the rest counts whole. A hero has one way where a player has three, so what they chose of one way
  stands for another when their body changes (`TalentRules.chosen`).
- **Your own creatures** (`PACK`, `COVER`): those that follow you, within 64 blocks. They hit no harder at another player or what is theirs.
- **Whom it counts for** (`Boon.Reach`): `BODY` only whoever has it; `PARTY` the player and their party, the best of the player and the heroes beside them and never the sum, so a hero with Green fingers helps with your harvest;
  `LED` the tribe or town its leader leads; `GOVERNED` the place a hero governs. A town given to nobody is its leader's own to govern, so it still has one Providing and no more. A held city needs somebody there.
- **Where it acts**: each boon is asked for in one place, mostly where the skill of the same thing is, by `PartySkills.gift`. Those of a player's own body and hands are in `neoforge/skill/Talents`.
- "With your troops near" is a battlefield, or a party on the road within 64 blocks (`Talents.led`).
- Against other players talents and skill together stay under the same 20%, or 40% in a war. No talent does anything only to another player.
- A talent of a skill that is closed for now, such as after starting over as a Spawnling, waits with it.

## With others

- A sheet is one player's own and never adds to another's. Two friends side by side are two parties, and a town has only its governor's Providing and its leader's Building.
- Skill and talents together: at most 20% more damage against another player and what is theirs, 40% in a declared war (`BodySkills.more`). A carved weapon's talent counts for nothing there.
- The team menu tells teammates somebody's level and three best skills, on hover (`TeamInfoPayload`). Nobody else sees any of a sheet.
- `learningSpeed` in the server's settings makes everything teach faster or slower.

## The page

The Skills key (I) asks the server (`HeroDesk.skills`) for the sheets of the player and all their heroes, and `client/SkillScreen` shows them. The creature stands where its
stage is at home: in its Nest, at its tribe's camp or before a town's Hall (`EditorStage.Scene`, built in `core/diorama/StageSet`), always at dusk. It works anywhere,
for the place is a picture and not the player's own.

- The skills of the body are tied to the part they use, and where one is missing the page says what is needed.
- The others hang as cords from the bone of their attribute, with a bead for every 25 points: a carved one where a talent was chosen, and a gold one that glows where one waits. Skills of later stages are not shown.
- A knot marks the limit, five pips the focus, and the bone the attribute, with a gold plus when there is a point for it. Points are placed with the button at the bottom right, never by the first press.
- What a skill gives comes first in a sentence, then how it trains, and a bar to the next point.
- A skill's talents have a view of their own, behind the button beside Add focus: one cord, with the two of each level to its sides. A press picks one to read about, and only the button takes it.
- It is laid out in units of whole screen dots, at least 700 by 400 of them. A smaller window has a plain list.

Pictures: `./gradlew runClient -Pshots=skills`.

## Worlds from before the sheet

Everybody keeps what they had, on the new scale.

- **Heroes** (`heroes` v3): 0 to 100 is 0 to 300. Governing is Providing. Fighting waits as `Fought` until the hero's body is seen and then goes to the
  way they fight (`Heroes.settle`); until then it counts as it did. Talents stay, those of 50 and 100 being those of 150 and 250, and move from `Perks` onto the sheet in `heroes` v4. Hard hitter, Champion, Thick hide and Unbroken give 10 and 15 in a hundred where they gave 15 and 25, now that players have them too. Drillmaster is offered at 200 now, so whoever has it may choose at 150 again.
- **Trade rank** (`city_markets` v3): the profit made is Trading, with the ranks at 75, 150, 225 and 300. What is over 12,000 no longer counts.
- **Carving** (`weapons` v2): 20 to 100 is 0 to 300, so everybody starts at 0 with the hand they had (`CarvingRules.hand`).

The last two cross from one file to another, which an upgrade step can't do. It parks them in their own file (`Trading`, `Carving`), and
`Skills.adopt` brings them in when the server has started. They are cleared only at a later start, when `primordia_skills` was read back with them in it
(`Adopted`), so a crash between two files being saved loses nothing. An old file put back from a backup is brought in the same way:
whoever knows more by then keeps that.
