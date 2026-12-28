# Your troops ask you something

Now and then a player's party has something to ask on the road, and every answer has its price.
Rules: `core/civ/war/MarchEvent` and `MarchLog`, tested by `MarchTests` in `./gradlew civTests`; world side: `neoforge/civ/war/MarchTalk`, saved in `primordia_march_events`,
tested by `MarchGameTests`. None of the numbers is playtested.

## When

- A player's own party of 8 troops or more, away from its town, with its banner bearer in sight of its leader, and no fight or meeting going on.
- 2 to 4 of the town's online days after the last one, and the same one not again for 12. From then on one look in four, every 30 seconds, brings one up. Right after a victory (5 minutes) it is about
  that, and at the next look.
- Only what has a cause comes up. A party that is well has nothing to ask.

A line says that they want a word and what about. Nothing opens by itself. Right-click any of the troops to hear them; when there is nothing to ask, that opens the Party screen as always. They wait a
day. Then they settle it themselves, by the last answer or, for old food and a sleeping sentry, the middle one. **Silence costs no standing, no deed, no money and no worse chance than the middle answer**, since
a player who builds or fights will miss some of these. A trader nobody answers goes home with nothing. The last answer of each costs neither money nor food, so there is always one to give.

## What

Money is a share of what the troops are paid a day, from the player's purse. Food is a share of what they eat a day, from Rations. The hurt are a share of all troops, one at least, never the last who
is well, and nobody dies.

| About | Cause | Answers |
| --- | --- | --- |
| The fallen | A victory | Bury them: morale -2, merciful. Take what they carry: 1.5 days' pay, harsh. Leave them: nothing |
| A share of the loot | A victory | A day's pay: morale +7. A drink, 0.4: +3. No: -4 |
| One wants to go home | A victory, 12 troops, one above Guard | With a purse, 0.2: one of the best leaves, morale +4, generous. Go: leaves, +1. Stay: half the time -7 |
| The wounded | 3 hurt, and one in ten | Salves, 0.6: half of them well, +2. Broth, half a day's food: a quarter well, +1. Go on: -3 |
| A quarrel | Two kinds of troops, morale below 70 | A meal, 0.3: +3. Fists: 4% hurt, and 60% for +6. Drill: they learn 5% of a rank, -4 |
| Old food | Five days of rations | Throw a day's away. Pick out half: 25% that 8% fall ill. Eat it: 50% that 15% do |
| Little left to eat | Less than two days, by day | Hunt: a day and a half of food, 35% that 6% are hurt. Berries: half a day. No: -2 |
| Asleep on watch | Night, a day of food | Drill for all: 4% of a rank, -3. Two on watch: -1. Let it go: +2, 35% that a day's food is stolen |
| A trader wants money | A city at peace within 600 blocks | Pay, 0.5: standing +2, morale +3. Hand them over: one of the least leaves, standing +3, -5. Refuse: standing -4, +1 |
| People on the road | Such a city at war with somebody else | Food, 0.6: standing +2, generous. Money, 0.4: the same. Send them on: greedy |

Point at an answer to read what it costs and does, chances too. One that can't be paid for is grey.

## What it touches

- **Morale** goes into recent events, which wear off by a tenth each dawn, as after a fight.
- **Deeds** are told to `TownNames.did`: what people say of the town (`docs/town-name.md`) and what heroes think of it (`docs/hero-hearts.md`). New ones: foes buried (mercy 3, once a day), foes stripped
  (mercy -4), people turned away (giving -4).
- **Standing** goes on the city's card as "your troops on the road".
- **Wounds** mend as any do, sooner with a healer.
- The purse is that of the party's own leader, and nobody else can answer.

**Balance check, December 2026:** morale by 7 at most is felt beside a varied table (10) and a lost fight (-20) and outweighs neither. The deeds can't be farmed, as each needs its cause and 12 days between.
Taking from the fallen was raised to 1.5 days' pay, to be a real temptation, and silence made mild.

**From Bannerlord:** that small events with a price come up on the march, after battles and near towns, with a rest between them (8 to 15 of its short days), and that the price is shown beforehand.
**Ours:** the ten events and their numbers; each has a cause in how the party is; they ask and wait, where Bannerlord's window stops the game; saying nothing is an answer.
**Left out:** those about one's own towns, workshops, sieges and prisoners. Parties led by heroes and rival lords have none, so a run without a player is the same with and without this.
