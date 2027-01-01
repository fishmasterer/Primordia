# Civilizations at war

Rival sides go to war with each other and make peace again, by themselves, and their lords fight the war on the roads. A **side** is a
civilization, or a city that belongs to none. Lords gather armies to besiege (`docs/lord-armies.md`). A town of players is a side too
(`docs/town-wars.md`).
Peace terms on the bargaining table come next.

Rules: `core/civ/rival/WarRules` (the sums) and `Wars` (a dawn for every side), tested by `WarTests` in `./gradlew civTests`. In the
world: `neoforge/civ/war/RealmWars`, saved in `primordia_realm_wars`; the lords' part is in `Roamers` (`docs/roaming-parties.md`),
tested by `RoamGameTests`. The server setting `realmWars` turns it off; it also needs `roamingParties`. None of the numbers is playtested.

How Bannerlord does it, as far as we follow it: a side weighs one neighbour a day, not all of them; a war has to be worth a share of
what the other holds, weighed against what one could lose to them, with every war already on making a new one dearer; the weaker a
side is against its enemy and that enemy's other enemies, the less it risks; peace is the same sum turned round, with how tired the
war has made a side and how it is going. Sides that fear the same neighbour stand together: `docs/alliances.md`. What we leave out: clans voting.

## What a side is worth

- **Land**: each city counts 1 at level 1 up to 1.5 at level 5.
- **Strength**: its garrisons (`docs/garrisons.md`) and, for each lord it may have, that lord's party now or a full one at home.
- Only cities that stand in the world, act for themselves (not a player's vassal) and are awake count.

## Each dawn

Each side, 8 dawns in 10, picks **one neighbour by chance**: a side with a city within 1,500 blocks of one of its own, weighted by how
much of its border that side is. Not one it is at war with or has a truce with.

- The **pull** of a side against another is `1 / (1 + r²)`, held between 0.1 and 0.9, where `r` is their strength plus 1.1 times the
  strength of everyone else we are at war with, over ours.
- **War is worth** their land times our pull (a little more for a side whose capital was founded Martial, less for Builder), minus our
  land times their pull, plus a grudge for how much we dislike them.
  The food chain is part of that dislike ([peoples.md](peoples.md#the-food-chain)).
- It is **enough** at a sixth of their land, and then it goes ahead 85 times in 100.
- Worked: 3 cities against 2 of equal strength each, nobody else at war, comes to 0.88 against 0.33 needed: war. Equals come to 0.30
  and do not. The smaller of two never begins it.

Ours, not Bannerlord's: a side with more than half of all cities begins no war, and a side that made peace with anyone begins nothing
until that truce is over, so that there are quiet days. Without the second, some war was always on.

Measured over 400 made-up worlds of 3, 2 and 2 cities, 30 days each (`WarTests`, printed by `./gradlew civTests`):

| | Wars begun by day 10 | By day 30 | Over by then | Most at once |
| --- | --- | --- | --- | --- |
| Nobody dislikes anybody, no bodies | 1.00 | 3.00 | 2.45 | 1 |
| With the dislike the game gives a rival side, no bodies: as it was before | 1.99 | 5.72 | 4.26 | 2 |
| The same, each side with a people of its own: as it is now | 1.15 | 3.10 | 2.30 | 2 |
| The same, and nobody ever raids | 1.15 | 3.06 | 2.27 | 2 |

So there are about half as many wars as before, and 13 worlds in 100 see none in 30 days. The test fails under 0.7 by day 10 or 2 by day 30.

## By way of life

What a side's people are ([peoples.md](peoples.md)) decides who picks a fight. A civilization goes by the people of its capital. Rules: `core/people/WarWays`.

| Its people | Begin a war | Peace |
| --- | --- | --- |
| Hunting pack | when it pays. Neighbours who are at war already are twice as likely to be looked at, and against its prey 0.8 of the usual worth is enough | as anybody |
| Herd | only on who raided or besieged a place of theirs in the last 10 dawns, or on their hunter when they dislike it by more than 40 | in a war that cost them a city of their own they tire 0.7 as fast |
| School | as a Herd | as anybody |
| Tank | never | hears of none before the 20th dawn of a war, and neither does its enemy from it |
| Scrounger | never | as anybody |
| Hidden hunter | half as often as others | as anybody |
| Wing, Burrower | when it pays | as anybody |

- All else is weighed as above, and the same holds against towns of players. One who never begins a war still fights one, and still comes to help an ally.
- **A Tank and its enemy**: two sides that no longer border each other make peace at once all the same, and a town that is behind can still buy its peace. A leader who asks too early is told how many days are left.
- **Who raided whom** between rival sides is remembered until the server stops. What a town did is saved with its Standing.
- The war map says what a civilization's people are like in war, behind whom it is at war with.

Who began the wars, in the worlds measured above:

| Way of life | Of all sides | Of the wars begun |
| --- | --- | --- |
| Hunting pack | 26.8% | 51.0% |
| Wing | 9.8% | 18.6% |
| Herd | 18.8% | 13.9% |
| Burrower | 4.8% | 9.2% |
| Hidden hunter | 4.9% | 7.3% |
| Tank | 17.7% | 0% |
| Scrounger | 17.3% | 0% |
| School | 0%: on land there are none | 0% |

A land with a **trade agreement** (`docs/trade-agreements.md`) is a poorer prize: what there is to win from it counts 0.7. The war ends the
agreement, and the side attacked dislikes the other by 50 more for 84 days.

## A war

A war keeps what each side has lost: troops fallen, cities taken, raids.

- **How it goes**, 0 to 750 for each side, 75 being even: from troops killed against the troops both had at the start, cities taken
  and raids made.
- **Tired**: a little more each day the war lasts and with every troop lost.
- A side at war, 8 dawns in 10, weighs **peace** with one enemy: the war sum turned round, plus how tired it is, minus how well it is
  going. Peace when that reaches a sixth of its own land and the other side grants it. In the first 37 dawns of a war a side far ahead
  refuses. Weighing peace, an enemy's troops in garrisons count 0.7 of those in the field. Two sides that no longer border each
  other make peace as soon as either weighs it.
- After a peace the two have a **truce** of 5 dawns.
- The towns that have met a city of either side hear of the war and of the peace. The war map (`docs/player-wars.md`) begins a
  civilization's line with who it is at war with.
- A side whose last city is gone or a player's vassal is out of all its wars.

## Lords in a war

A lord's list (`docs/roaming-parties.md`) has more in it while their side is at war:

| Purpose | When | Worth |
| --- | --- | --- |
| Hunt a lord | An enemy lord within 128 blocks whom they would dare to fight, friends beside each counted: 6, less the nearer to even, down to half if slower. Given up after 90 seconds in sight, or 5 minutes of riding without a sight of them | |
| Defend | An enemy lord is on the way to raid a city of their ruler's and they can be there first: as for raiders | |
| Relieve | Players besiege a city of their ruler's and stand before it with their army: as a siege by a lord | |
| Stop an army | A player's army at war with their side stands within one usual gap of a city of theirs and of the lord: weighed as an enemy lord | |
| Help a tribe | An enemy lord raids a tribe of a city of their ruler's, or is within 64 blocks of it (nobody knows before where he is going; in Bannerlord a village calls for help when the raid begins), and they can be there before it is over: 1.28 / 1.75 of what a city counts for. One who is as strong as the raider walks no quiet road meanwhile | |
| Raid a tribe | A tribe (`docs/villages.md`) of an enemy city, not mending, within five usual gaps between cities, with a day's food left and three quarters of the strength of its people and the lords near it: up to 5, and half as much again for one who is at it | |
| Raid a city | Only one that has no tribes, within 1,500 blocks, not beaten today, with three quarters of the strength of its garrison and the lords beside it: up to 5 | |
| Besiege | An enemy city within 1,500 blocks, not beaten today, when the lord has twice what stands there with its walls counted: up to about 6, 1.3 times that on the way and 4 times once there, less as food runs out. Whoever dares to besiege a city doesn't raid the city itself; its tribes they still may (`docs/sieges.md`, "Lords who besiege") | |

- A lord goes for an enemy lord they can beat and catch, and **runs** from one who would beat them, to the nearest place of their side or a stronger friend
  (`docs/roaming-parties.md`, "Whom a lord goes for, and whom they run from"). The same holds for a player's army when their side is at war with that town.
- **Help is counted together** (`RoamRules.helps`). A lord counts everyone of their side who is on the way to the place as well: two who are too weak alone come
  together, worth a tenth less while they are still too weak. Once those who are nearer have 1.1 times the enemy's strength, the others stay away. At the place,
  whoever threatens it is what they came for. In 30 days of a conquest what stands at a besieged city is 0.94 of what it takes on average, and over 1.5 in 8 of 100 looks.
- Nobody breaks into an assault on a city: a lord nearby speaks to no player who is in one.
- Two enemy lords within 12 blocks of each other fight if the stronger dares, by `UnseenFight`, friends counted. With a player near whose town is at war with one of them, they wait half a minute first, and that player may fight beside the other on a battlefield: `docs/joining-battles.md`. The fallen are counted
  for the war. The loser runs for home; with fewer than 6 left they are off the roads and their city sends nobody for a day. The
  towns that know either city hear who beat whom.
- **Which place** (`TargetRules`, `Targets`). As in Bannerlord, what a raid or a siege is worth also goes by:
  - *Wealth.* A place is weighed against others of its kind on the map: a city and its tribes by `CityWorth`, a tribe by its people. From 0.6 to 1.5 times.
  - *The border*, for sieges: from three quarters for a place with none of the lord's side's among the five nearest to it, to 1.25 times with three of them.
    Bannerlord's lords never go for one deep in the enemy's land. Ours may, or two sides with a city each would never fight.
  - *Need*, for raids on tribes: a lord whose city has food for under 4 days goes up to half as readily again.
  - *Liking* whoever holds it, a ruler or a town of players: up to four fifths off a raid and two fifths off a siege. Disliking them adds up to a tenth.
  - *Character.* A Martial city's lord 1.15 times, a Merchant's or a Devout one's 0.9.
- A lord at war keeps the road to a city first that enemies stand within half the usual gap of, players' armies or lords who aren't about to raid or besiege it: up to 1.5 on top of what walking it is worth.
- A lord who reaches a tribe (`LordRaids`) fights its people first, by `UnseenFight`; each of them counts as militia. Beaten, the lord goes home. If not, they
  stay for as long as a player's raid takes: 4 to 5 minutes for 12 to 40 troops. Then the tribe has to mend for 8 days, their own city gets 2 crates of its good,
  they have food for the way, and it counts as a raid in the war. A raid broken off starts again from nothing, as does one the server stops in.
- A lord who reaches an enemy city without tribes raids it as a city's raiders do (`docs/rivals-act.md`): a fifth of its stock, and it cannot be
  raided again that day. Not past a lord of that city's ruler who stands there and would dare to fight. Then home.
- A city a player's town holds, and its tribes, are raided or besieged by a lord only in a war with that town that goes on, which it
  doesn't while its players are away (`docs/town-wars.md`).
- At peace, lords of different sides pass each other by.
- Ours: in Bannerlord a beaten party is gone and its lord captured or in hiding for days, poor lords raid more and those who like the owner less, and a
  side with fewer than two parties begins no war. Here a beaten lord with 6 or more left runs home, and a side of
  one city may begin a war.

## Trying it

Every Test menu setup begins with empty roads and no wars, so that one setup's war can't spoil the next.
Test menu, "Civilizations at war" (`docs/test-tools.md`): `test roam war`, `test roam peace`, `test roam enemy`, `test roam scores`. "Rival lords besiege a city": `test roam siege`, `test roam storm`. "Lords raid tribes": `test roam raid`.

## Money for peace

When two rival sides make peace, the one behind in the war's tally pays the one ahead for 25 dawns: 5, 10 or 15 percent of what its
cities' keepers have to spend each morning, by how far behind it is, times 0.35 (`WarPayRules`). A side that is level or ahead never pays; in an almost even war the one behind pays the least, 5 percent. The sum
is fixed at the peace (ours: in Bannerlord it is worked out again and runs on). It moves between market purses, as far as they hold
it, and stops if the two go to war again. For towns of players see `docs/town-wars.md`.
