# Skills

What a player or a hero has learnt by doing it, kept on one sheet each. The plan for all of it (what each point gives, levels, talents,
the page) is Sky's and is built in steps; this page says what is in the game. For what heroes do with theirs see [heroes](heroes.md).

## The sheet

`core/skill/Sheet`: fifteen skills (`Skill`), three to each of five attributes, 0 to 300 as in Bannerlord. A skill is kept as how far it
has come, with the way to the next point as the fraction, and **not** as the experience it took, so the pace of learning can change without
changing what anybody knows. Beside it is what today taught, for the most a day may teach.

- A player's is in the world data `primordia_skills` (`SkillsData`, `SaveFormats.SKILLS`), by player. `Skills` is the only way to it: `value` reads,
  `change` is the one that changes it, and tells the player, who alone gets it, of each whole point (`SkillsPayload`, `ClientSkills`). It is never pooled with a team.
- A hero's is in their own record in `primordia_heroes`, as `Sheet`. Heroes learn six so far, and the three ways of fighting count as one: the
  best of them (`Hero.value`). They learn the one their body is made for (`SkillParts`): tail, horns or tusks, a shot, or else claws and jaws.

| Skill | What counts on it now |
| --- | --- |
| Claws and jaws (player) | 0.15% more damage and 0.07% faster plain blows a point |
| Tail and horns (player) | 0.16% more damage, and Heavy moves that wind up and recharge 0.06% faster |
| Shooting (player) | 0.11% more damage and 0.09% less stray |
| Running (player) | 0.05% faster on foot, and 0.05% of a push stood up to |
| Evading (player) | A step, hop or brace costs 0.1% less stamina |
| Trading (player) | Their trade rank, one for each 75 points ([city prices](city-prices.md)) |
| Carving (player) | The odds of good work and the stamina for it ([weapons](weapon-parts.md)) |
| Leading, a way of fighting, Trading, Providing, Healing, Scouting (heroes) | [Heroes](heroes.md), "Skills" |

## Learning by doing

`core/skill/SkillRules` has the numbers and `neoforge/skill/Learning` does it: whatever teaches calls `Learning.teach`, and once a second all of it goes on the
sheet as one change. The numbers are Bannerlord's where it has them; the rest are ours, and none has been playtested.

- The first point takes 30 experience, and each after it 10 and its number more than the last: 219,000 in all for 100, 4.97 million for 300. Until
  attributes and focus are in, everything counts 5.25 times.
- A day of the world teaches 3,000 of a skill before that, and what anybody can do in Minecraft without the mod fills at most half of it (`Sheet.Today`).
- A skill that is not open yet learns and gives nothing (`Learning.open`), and neither does one whose part the body lacks (`SkillParts.has`): Tail and horns
  needs a tail slam, a charge or a gore, and Shooting a shot. What was learnt waits for the next body that can use it.
- The client compares each sheet with the last and shows a line for each point on the HUD (`ClientSkills`). Nothing else interrupts.

| Skill | Learnt by the mod's own acts | By Minecraft's |
| --- | --- | --- |
| The three ways of fighting | 4 for each point of health taken; a shot from 64 blocks counts double | The same, on Minecraft's mobs |
| Running | 2 a block run, swum, climbed or glided with something after you | 0.5 a block without |
| Evading | A sidestep that a blow missed by 40, a brace 25, a parry 60 | The same, against Minecraft's mobs |

**What is no lesson** (`BodySkills.teaches`): cattle and all else that doesn't fight back, whatever a spawner made, a blow with a sword or bow, and any player with
everything of theirs, so that friends can't train on each other. The last does count in the Colosseum and in a siege between their two towns.

**Against other players**, their packs, heroes, tribes and troops, a skill adds at most 20% damage, and 40% while their towns are at war (`TownWars.between`).

## Worlds from before the sheet

Everybody keeps what they had, on the new scale.

- **Heroes** (`heroes` v3): 0 to 100 is 0 to 300. Governing is Providing. Fighting waits as `Fought` until the hero's body is seen and then goes to the
  way they fight (`Heroes.settle`); until then it counts as it did. Talents stay, those of 50 and 100 being those of 150 and 250.
- **Trade rank** (`city_markets` v3): the profit made is Trading, with the ranks at 75, 150, 225 and 300. What is over 12,000 no longer counts.
- **Carving** (`weapons` v2): 20 to 100 is 0 to 300, so everybody starts at 0 with the hand they had (`CarvingRules.hand`).

The last two cross from one file to another, which an upgrade step can't do. It parks them in their own file (`Trading`, `Carving`), and
`Skills.adopt` brings them in when the server has started. They are cleared only at a later start, when `primordia_skills` was read back with them in it
(`Adopted`), so a crash between two files being saved loses nothing. An old file put back from a backup is brought in the same way:
whoever knows more by then keeps that.
