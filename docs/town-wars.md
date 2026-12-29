# Players as a side in a war

A town of players is a side in the wars of rival civilizations (`docs/wars.md`), as a player's kingdom is in Bannerlord. Rivals weigh
war on it by the same sum as on each other, with no mercy for being players. What spares players who are new, away or peaceful is ours.
Code: `core/civ/rival/TownWarRules`, `Wars.Towns`, `neoforge/civ/war/TownSides`. Server setting `townWars` (needs `realmWars`).

## The side

- A side is a town **with the towns allied to it**: war on one is war on all, and their land and strength add up. The town with the
  lowest id names the side. A city a town holds fights on its side, not on its old civilization's.
- For the sums a town is 2 of land, and each city it holds its own worth (1 at level 1 to 1.5 at level 5). Its strength is everyone
  who would stand guard (its garrison, its citizens who guard, the troops at home in its cities), which counts as behind walls, and
  its parties in the field with players and captains, which count whole.
- It borders a rival whose city lies within reach of its Hall or of a city it holds.

## Rivals declare war

At dawn a rival side weighs one neighbour as always. Players can be that neighbour only while all of this holds:

- one of the side's players is on,
- a town of theirs has met that ruler's city,
- every town of the side has stood 3 days,
- not every town of the side is spared: Peaceful and disliked for nothing it did, under a treaty, or having paid tribute. One
  spared town shields no ally: protection is for towns that all keep the peace,
- the server allows hostile rivals (not Peaceful difficulty).

Decided, not started: a Peaceful town that is in the conquest is to be able to lose places too (`ROADMAP.md`, "Decided, not started").

What the ruler thinks of the town counts as the dislike in the sum, and being that ruler's nemesis adds 25 of 100. So the nemesis is the
side most likely to choose you, not a clock of its own.

A war declared on players **begins a dawn later**. Until then nothing moves. The town is told at once, with the first reason that
holds: the rival is half again as strong, most of what lies next to it is yours, or else it wants your land.

## Players declare war

Only the town's leader, at any chief of that side: Be hard on it, Declare war, and once more to confirm. Not under a truce (the 5 days
after a peace) and not while a town of the side has a treaty with that city or its ruler. It begins at once.

**A siege or a dawn raid is a war.** Planting a War Banner before a city of a side the town is at peace with, or ordering a raid on
it at dawn, declares war on that side, as declared by the players. Only the leader or the Marshal may, never under a truce, and they
are asked twice: the first time they are told whom it is war with. Against a side already at war with the town any member who may
plant a banner goes ahead as before.

## A war stands still

Once every player of the side has been off for 10 minutes the war stands still: it is no war for lords, raiders or sieges, its days
are not counted (so nobody tires of it and no peace is weighed), and it goes on where it stopped when one of them is back. This does
not hold in the first day after the players declared it themselves, so that nobody declares war and logs off.

## Peace

- A rival that wants peace (by the sum) **offers** it, and the war goes on until the town's leader answers at a chief of that side.
  Unanswered after a dawn with the leader on, the offer lapses.
- The leader can ask for peace. The rival grants it by the same rule as between rivals: it must be worth it to them, and in the
  first days a side that is far ahead refuses. After a no the town can't ask again for 2 dawns.
- Peace is followed by the same truce as any.

## What a war means for now

Rival cities raid a town and the cities it holds **only in a war that goes on**. The old raids for dislike alone are gone, and so is
the nemesis's raid outside a war. Everything else that bounds a raid still does (`docs/rivals-act.md`).

What happens in such a war counts for it as between rivals: raiders who fall at a town, a raid that gets through to a town or a city,
and a city the town's siege takes. A war that stands still weighs on nobody: it holds its rival back from no other war.

**Lords besiege the cities a town holds** in such a war, as they do a rival's (`docs/sieges.md`): the camp against the city's
garrison, with nobody of the old civilization coming to help. A lord counts the players' and captains' parties near the city
against themselves, and still needs twice that to begin. The holder is told when the camp is set, and can break the siege by bringing
troops into the garrison (the Party screen in the city): a garrison that is strong enough comes out and beats the besiegers off.
Players can't fight the besiegers themselves yet. A town's only city is not
spared, since the town itself remains. When the war stands still the siege is over as at a peace, and the lord goes. A city that
falls leaves the town and joins the lord's side. Lords raid a held city and its tribes in the same war.

**Their garrison is held, not lost.** Whoever of a fallen city's garrison is left is kept in the lord's home city
(`CityCaptives`, world data `primordia_city_captives`). The town buys them back at that city's chief for what as many recruits would
cost to hire, paid from the town's fund by whoever may spend it into that city's market. A peace sends them home for nothing. So does
the keeper's fall to their own town, or its end. After 20 days the city lets them go, hurt for 2 days, and the town is reminded 5
days before. They come home to the town's garrison, over its limit if need be. Those of a town that is no more are forgotten.

Not yet: peace terms on the bargaining table.

## Different from Bannerlord

- There a player's kingdom is at war whether the player is there or not. The 10 minutes, the 3 days, Peaceful, treaties and the
  day's warning are ours.
- There the clans vote on war and peace. Here the ruler's sum decides for rivals and the leader for a town.
- Allied towns are one side here. There a kingdom is one side with its clans.

## Castles

A castle a town holds stands with its side like a held city. It counts half a city's land, with its garrison, as a castle does for a rival realm.

## Money for peace

A peace can carry money (`WarPayments`, rules in `WarPayRules`, world data `primordia_war_payments`: From, To, Daily, Left, Missed).

- **Buying it.** When a town is behind in the war and the other side would not grant peace for nothing, its chief names a price: a sum
  a day for 25 days. Only the leader can agree, on a second page that shows the sum, the total and what a miss means. The sum is fixed
  there and never worked out again.
- **Being paid.** A side that offers peace while it is behind pays the town whose leader accepts, out of its cities' market purses.
  On a dawn when the purses hold less, the town gets what there is. Nothing is minted.
- **Where it goes.** What a town pays goes into that side's market purses, shared between its cities, so it can be traded back.
- **Days played.** A dawn with nobody of the town's side here is no day of it: nothing falls due and nothing is missed.
- **Missing.** A dawn with a member here and too little in the fund is a miss; the day's sum stays owed. The town is told the day
  before when the fund will not cover the next one. After 2 misses the truce of that peace is over. That is no war by itself.
- **Paying off.** Whoever may spend the fund can pay the rest at once at the chief.
- **Allies.** The town whose leader agreed pays; its allies are told. Nothing is ever taken from a town whose leader did not agree.
- **The sum.** 5, 10 or 15 percent of what the town takes in a day from trade and works (never counted lower than the smallest city's
  purse), by how far behind it is in the war's tally, times 0.35.

Not yet: money between two sides of players.

## A lord at the town itself

In a war that goes, a rival lord may fall on the town itself (`TownRaids.lord`, rules in `LordRaidRules`). Ours: a town is no fief in
Bannerlord, so it is fought as a raid on the town with the lord's own troops.

- **When.** Only with a member of the town on and home, at night, in a town past its first 3 days, and never while the war stands still.
- **The fight.** His troops come 18 at a time, others taking the place of those who fall, and make for the square. Everything else is
  the town raid: members and guards go down and don't die, blocks are never broken, and it is over at dawn.
- **Beaten off.** Every one of his troops fallen, or the square held till dawn. His dead count for the war.
- **Lost.** What any lost raid takes: a fifth of each good, of the fund up to the raid's most, and of the food, less from a safe town.
  It goes to his city's stores. The Hall, buildings, chests and land are never touched. It counts as a raid in the war.
- **After.** A town he took from is safe from every lord for 3 days played. His side's lords stay away for 7, whoever won.

- **Going there.** A lord out in the war weighs the town like an enemy city to raid (`Roamers.wants`, goal RAID with the town as its
  target): only with at least twice the strength that stands guard in it. He stops 90 blocks from the Hall on his own side, the town is
  told who stands there and with how many, and he falls on it at night with a member home. Afterwards he goes home with whoever is
  left. A lord who walks with bodies near players and his raiders in the town are two things for now.

The ruler of a side, the lord of its seat, does more than raid: he camps a day and his assault can take the town. See `docs/held-towns.md`.

## A town in a ruler's service

A town that has sworn to a ruler decides none of this for itself: it is at war with whomever he is, and at peace when he is
(`docs/serving-a-ruler.md`).

## When the rulers have an ally

A side that players attack may have an ally, who comes a dawn later if it may go to war with that town at all. A ruler's talk and the
"sure?" line at a siege say so before. Its war is over when the one it came for makes peace (`docs/alliances.md`).
