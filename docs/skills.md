# Skills

What a player or a hero has learnt by doing it, kept on one sheet each. The plan for all of it (what each point gives, levels, talents,
the page) is Sky's and is built in steps; this page says what is in the game. For what heroes do with theirs see [heroes](heroes.md).

## The sheet

`core/skill/Sheet`: fifteen skills (`Skill`), three to each of five attributes, 0 to 300 as in Bannerlord. A skill is kept as how far it
has come, with the way to the next point as the fraction, and **not** as the experience it took, so the pace of learning can change without
changing what anybody knows. Beside it is what today taught, for the most a day may teach.

- A player's is in the world data `primordia_skills` (`SkillsData`, `SaveFormats.SKILLS`), by player. `Skills` is the only way to it: `value` reads,
  `set` changes and tells the player, who alone gets it (`SkillsPayload`, `ClientSkills`). It is never pooled with a team.
- A hero's is in their own record in `primordia_heroes`, as `Sheet`. Heroes learn six so far, and the three ways of fighting count as one: the
  best of them (`Hero.value`). They learn the one their body is made for (`SkillParts`): tail, horns or tusks, a shot, or else claws and jaws.

| Skill | What counts on it now |
| --- | --- |
| Trading (player) | Their trade rank, one for each 75 points ([city prices](city-prices.md)) |
| Carving (player) | The odds of good work and the stamina for it ([weapons](weapon-parts.md)) |
| Leading, a way of fighting, Trading, Providing, Healing, Scouting (heroes) | [Heroes](heroes.md), "Skills" |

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
