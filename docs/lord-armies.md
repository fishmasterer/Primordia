# Rival lords gather an army

A lord at war who could take an enemy city with the other lords of their side calls them, waits for them at a city of their own,
and they march on it as one. Armies of players are another thing (`docs/squads.md`); a player can't call rival lords yet.

Rules: `core/civ/war/ArmyRules` and `LordArmy`, tested by `WarTests` in `./gradlew civTests`. In the world:
`neoforge/civ/war/LordArmies`, saved in `primordia_lord_armies`, tested by `RoamGameTests.lordsGatherAnArmy`. It needs `realmWars`.
None of the numbers is playtested.

How Bannerlord does it, and we follow: lords gather **only to besiege**. Defending and raiding are always weighed alone, and helpers
come one by one. The leader alone decides; the called can't refuse; an army lives on its cohesion and ends when nothing is worth its
while.

## Who gathers, and when

A lord weighs it four times a day, when they are in no army, not besieging or running, more than six tenths full, with 2 days of
food or more, and their side is at war.

- They weigh the siege of every enemy city they may besiege (`docs/sieges.md`, "Lords who besiege") **twice**: with their own
  strength, and with that of everyone they could call. The sum is the usual one, so an army wins by strength only: a lone lord
  without twice what stands there scores nothing.
- An army is gathered for the best such siege if it is worth more than **0.2** with everyone, no less than alone, and then by a
  chance of what it is worth, certain from 1.
- **Whom they call:** lords of their side who are on the roads, in no army, not besieging or running, more than six tenths full, with
  4 days of food, within 8 usual gaps between cities. Up to seven tenths of the side's lords, rounded up, which
  with 2 or 3 lords is all of them.

## What it costs

Calling lords takes **sway** (`docs/clans.md`). A lord with 100 or less gathers no army.

- Each lord called costs `13 × size × fullness × distance × luck`: size is 0.5 and a hundredth of their strength; fullness 1.5 for a party
  six tenths full down to 0.5 for a full one; distance 1 for one beside the leader up to 2 across the map (taken as 10 usual gaps); luck 0.75
  to 1.25, always the same for one lord.
- Those worth most for their price are called first.
- Under half cohesion the leader may pay to have it whole again, for up to a quarter of what calling them all costs now. The chance is weighed each
  hour: greater the more sway they have for it, and twice that before a city they besiege.

## Gathering

- **Where:** the city of their side nearest the target that is at least two thirds of a usual gap from it, else the leader's own.
- The **called** follow before all else: it is worth 20 to them, where everything else is worth about 1, or 10 once they have run
  short of troops or food, so that hunger then comes first. Within 24 blocks of the leader they have **joined**.
- One who has joined has no will of their own. They stand behind the leader, are about what the leader is about, and eat from the
  leader's food. So a siege, a fight or a flight counts them as it counts any lords side by side.
- The **wait** begins when the leader is at the place. For 3 days they set out only with more than nine tenths of the called
  strength beside them; after that with three quarters, and a hundredth less for each further hour, so with whoever is there after
  about 6 days. While gathering the leader changes their mind for nothing.
- The towns that know either side hear that an army gathers, where and against whom, and when it marches.

## Marching

- The leader weighs only **sieges, defences of a city and food**. An army never raids, patrols or hunts, and defends nothing
  smaller than a city. A siege is weighed with the strength of everyone called, those still on the way too.
- **Cohesion** starts at 100. Each day takes off 2, and a quarter for each lord who joined, plus a little more if some starve or are
  down to 10 troops: 2.6 a day with one lord joined, 2.9 with two, so about 25 days.
- Under 40 its sieges and defences are worth less to it, by cohesion over 40; at 10 nothing is.

## How it ends

| When | |
| --- | --- |
| Nothing is worth a thirtieth to it | The commonest end: its city is taken, or too strong for it now |
| Cohesion under 30 | Not while it stands before a city it besieges; there only when nearly none is left |
| More than half of its parties starve | |
| Its side is at war with nobody | |
| Its leader is beaten off the roads, goes home, or falls | |
| Nobody who was called is left | |

Its lords then think for themselves again at once. The towns that know its side hear that it has broken up.

## Ours, not Bannerlord's

- **3 days of rest.** Theirs has only the price of an army to keep one from following another. Here a lord whose army ended gathers no
  other for 3 days either.
- **No likes and dislikes** between lords, which there make a call half or twice as dear.
- **Food.** Their parties carry weeks of food, ours 7 days. So an army waiting at its gathering place is fed from that city, and
  those who joined eat from the leader's food. Their rules of 12 and 15 days of food are 4 days here.
- **The least strength of 1,000** is left out: needing twice what stands in the city does that work.
- **The ruler may be called.** Theirs never is; a side of 2 or 3 lords would have nobody to call.
- With 3 lords or more, one stays behind while an enemy lord is making for a city of theirs.
- "48 idle hours" is left out: an army here has nothing idle it may do.
- An army goes at its leader's pace. Theirs moves as one big party, slower than its leader alone.
- An army on the march is noticed, and run from, from further off than a single lord: a quarter more for each lord who has joined, up to twice as far, 144 blocks (`PartyWits.looms`). Only another army doesn't mind one sooner than it minds a lord.
  It marches past anybody of less than half its strength, robbers too, unless they are about to raid or besiege somebody. A called lord on the way runs from a stronger enemy as any lord.

## Trying it

Test menu, "Rival lords gather an army": `test roam army`, `test roam join` (`docs/test-tools.md`).
