# Championships

A contest for one weapon that is on show from the start, so a player can fight for a certain prize where raids and chiefs give a chance one.
Part of the weapons' design: https://claude.ai/artifact/9KcC42x6gFDszDSf3a1a7r. Built so far: step 2, in Tribe. City championships are step 4.

## How one goes

- The first is announced a day after a tribe is founded, and the next three days after the last one ended. Each chief has their own.
- It waits for its chief. The prize, the fighters and the draw are settled at the announcement and saved, so nothing that anyone does can change them.
- The prize is of tier II and at least plain, or one time in four of tier I and at least fine. If it can, it has a piece the chief doesn't know.
- Seven fighters come from the rival tribes near. The chief meets one of grade 1, then one of grade 2, then whoever comes through the other half of the draw.
- The chief enters from the Totem, within 12 blocks of it, and fights in their own body with their own weapon and armour. Their health is full at the start of each bout.
- Whoever would be left with 30% of their health yields. After 90 seconds the chief wins with the greater share of health, if the rival has lost half of theirs.
- A rival who can't reach the chief for 10 seconds is put beside them, on a pillar too. The weapon a rival carries is only for show.
- Nobody else can hurt a fighter, and a fighter hurts nobody but the chief. Other players can't hurt the chief meanwhile. Hitting a fighter costs no standing.
- Nobody enters in creative mode, or without room for the prize.
- There is one try. Yielding, going 24 blocks away, being knocked out by something else and logging out all lose it. After a crash it is still open.

## Where it is

| Place | Holds |
| --- | --- |
| `core/contest/ContestRules` | Days, distances, the four grades' strength, the draw, the prize |
| `core/contest/Contest` | One championship: who is left in each round, who the player meets, who wins without them |
| `core/contest/Contests` | Every chief's: the open one or the day of the next. Saved as `primordia_contests` by `ContestsData` |
| `neoforge/contest/Championships` | Announcing, the ring, the bouts. A bout being fought is only in memory |
| `neoforge/contest/SparGoal` | How a rival fights, here and at the Games |
| `client/ContestScreen` | The prize, the draw and the next rival, opened from the Totem's Tribe tab |

A fighter has its species' body and speed, but its grade's health, attack and armour, so a tribe among giants meets no harder contest.
`ContestTests` plays them out with guesses at how people fight. Championships won: about 15% with bare hands, 28% with a first bone weapon and 90% in iron.

Pictures: the last ones of `-Pshots=shape`. Tests: `./gradlew contestTests`, `ChampionshipGameTests`.
