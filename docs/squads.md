# Troops, garrisons and parties

Trained troops who eat from their town's store in place of a wage. The rest is as in Mount & Blade II: Bannerlord. A stack (`core/civ/war/Squad`) is any number of one troop of
one species. A player's garrison and party are each a `Roster` of stacks. A rival city's garrison is still kept in squads of up to
eight, with the same `Squad`.

Troops are numbers, not citizens: nobody in a stack has a name, a House, a job or a place in the town's head count. Whoever has a name,
a companion or kin, is never in one: they are heroes (`docs/heroes.md`). The Party screen has them stand by the way between the two sides, and lists keep them apart as navy cards and cream rows (`client/PartyKit`).

Rules: `core/civ/war/Squad` and `SquadRules`, tested by `./gradlew civTests`. Saved with `neoforge/civ/war/SquadNbt`. Numbers:
the `squads` section of `civ_tuning.json` (`SquadTuning`). Prices and experience follow Bannerlord's figures; drill, the
strengths, a Levy's wage and price and what weak foes teach are ours. Wages and prices rise by tier by Bannerlord's steps, so from tier III a troop costs more than it is
worth in a fight (`docs/battle-ai.md`): what it saves is room and food. None is playtested.
**Army cost.** `army_cost` in the same section multiplies wages, recruit prices and better parts, and so whatever follows them. It is 1. It was 3 while a party was 16 at most: parties of 30 to 170
cost enough by themselves beside a Works that earns 400 a day for each House by it (`docs/town-income.md`): 100 Levies are 500 a day, 100 Veterans 1,250. Food and experience don't follow it. A recruit costs 25, 62.5, 125, 250, 500 and 750 by tier. Better parts
cost half of the difference between two tiers.

| Tier | Rank | Strength | Wage a day, each | Better parts, each | Experience to the next, each |
| --- | --- | --- | --- | --- | --- |
| I | Levy | 0.6 | 5 | | 300 |
| II | Guard | 1 | 7.5 | 18.75 | 550 |
| III | Veteran | 1.5 | 12.5 | 31.25 | 900 |
| IV | Elite | 2.25 | 20 | 62.5 | 1,300 |
| V | Champion | 3.2 | 30 | 125 | 1,700 |
| VI | Paragon | 4.5 | 42.5 | 125 | |

- **Experience.** A stack has one pool of points (`Squad.xp`), the only thing about its learning that is saved. Every blow that lands
  teaches the stack that struck it, won or lost: 0.4 x (its own power + 0.5) x (the foe's power + 0.5) x the hundredths of its health it took, and a hundred
  more for felling it, where a tier's power is (2 + tier) x (10 + tier) x 0.02 (`SquadRules.lesson`). A fight nobody sees gives 0.9 of that. A fight against foes less than half as strong,
  or a skirmish without a raid, gives a quarter. Points are added when the fight is over.
- **Drill** at the Barracks gives each fit member 100 a day as a Levy, 30 as a Guard or Veteran, and nothing above. A better
  Barracks and a good leader multiply it.
- **Upgrading** is the player's to do, one troop at a time: each takes the experience of one, a body that can be it, a part of that
  sort and tier found, a level 3 Barracks from tier IV, and the price. A stack can be split over the ways its line forks.
- **Troop.** What its members are (`Troop`, from `data/primordia/troops.json`): a tree of names for each kind, each tier with its own.
  Their body decides which lines they can start on. The kind's traits say who
  beats whom (`SquadRules.edge`).
- **Braces from behind.** Every brace (the horn line of each land) grows its horn again over the hips from tier III: one, then two,
  then three (`troop_rump_3..5` on the `hips` seat), so that it can be told from behind. The art is the same for every species.
- **Grown, not stuck on.** A part of a troop's line is settled on the body it is drawn on (`CreatureLook.settle`): the middle of its
  root is moved into the skin of that species, and if the part hides an eye from ahead, from the side or from between the two, it is
  moved a little on the body and only then drawn smaller, until the eye shows. It is worked out once for a look and kept. `TroopSeats`
  (tests) checks every land's troops on every wild species: no piece of a part may hang clear of the body, and no part may hide an
  eye. `java dev.primordia.core.TroopSeats <land> <worlds>` prints the table by part with the worst cases.
- **Land troops.** A town raises its land's own twenty troops (Desert, Swamp, Snow, Plains, Forest, Badlands, Savanna, Jungle, Coast, Hills): that land's own twenty troops, five of them elites, instead
  of the common ones. The Snow has guards, jaw chargers, runners with a white wind crest, tusk rammers with a grey shoulder hump, and
  elites that are both. The Plains have guards, maulers, grapplers with red pincers and a row of hooked spines down the
  back, braces, and elites that guard and brace. A forest has guards, maulers, the Swamp's two kinds of spitter, and elites that
  spit from far off. The Badlands have guards, braces, jaw chargers, runners, and elites with jaws behind a shield. The Swamp has guards, braces, two lines of spitters (fast at 16 blocks, slow at 24) and elites that spit from
  behind a shield. The Savanna has runners, running
  quill throwers, braces, standing quill throwers and elites that throw on the run; throwers grow an orange fan of quills over the hips
  (`troop_quill_3..5`). The Jungle has runners, running maulers, guards, jaw chargers and fast elites with jaws. The Coast has guards,
  maulers, braces, pincers and elites with pincers behind a shield. The Hills have guards, maulers, rams, quill shooters at 24 blocks
  and elites that shoot and brace. Every land now has its own troops; the common ones serve only where no land is known.
- **Strength** is shared between health and damage: each is multiplied by its square root (`Rank.body`).
- **Wounds.** Whoever falls dies by the chance of its tier, won or lost (`docs/knock-outs.md`). The rest are hurt: at home 15 mend each
  dawn (`RosterRules.beds`), on the road 5 whatever the party's size, 10 with a healer in the town. None while they are hungry.
- **Captives** are beaten foes a party or a Jail holds beside its troops, never among them: `docs/captives.md`.
- **Militia** are citizens, not troops: a tenth of them at Order 50, twice that at 100, none at 0, each worth half a Guard.
- **Days** are whatever the owner counts by: a town's online days, a rival city's server days.
- **Species and home** stay with a squad when another side takes it in. Home says whether it is a rival city or a player's town.

## Your tribe's fighters

What the Tribe stage taught goes on in the town.

- **The first soldiers** (`core/civ/folk/FirstSoldiers`, `Garrisons.founded`). The day a town is founded its guards become its first troops, and its
  hunters after them while there is room in the free guard. The last hunter goes on hunting. Heroes, the young and companions stay as they are.
  Each has learnt enough in the tribe for one upgrade.
- **The fighter body.** A town's own people wear the body their leader shaped for fighters (`docs/job-bodies.md`), as troops too, and change as soon as it does (`Garrisons.look`).
- **Houses raise them.** A town can have the free guard and 4 of its citizens for each House under arms, more for a raised House (`RosterRules.raises`, `per_house`).
  Troops hired elsewhere don't count. When there are too many nobody leaves, and nobody else can join.
- **They eat in place of pay.** A town's first 6 soldiers, the free guard, eat nothing wherever they are (`RosterRules.free`, `free_guard`):
  those on the road count first, party by party, then those at home, so an army split into small parties eats no less. At home each other eats 3 a day, as a citizen
  of a large town does (`eatsHome`). On the road they eat as so many citizens: 6 each for 20 and 3 for each past them (`Armies.eats`). `eats` in `civ_tuning.json` multiplies both.
- **Hunger** never makes anybody leave. From the first day without food they are a quarter slower (`hungry_pace`). From the second a garrison won't set out with a party.
  From the third some fall ill each dawn and nobody mends. One full meal ends it.
- **Wages** are what a troop is worth: a held city's limit, a lord's oath and what a party asks on the road still count in them. `town_wages` says how
  many times that a town pays, which is 0. With 1 all that is said below about pay is as it was.

The numbers are ours, from the pacing plan of the Civilization remaster, and not playtested.

## The garrison

`neoforge/civ/war/Garrisons`, saved in `primordia_garrisons`: one `Roster` for each town.

- **Room** is 6 at the Hall, the free guard, and 50 for each level of each Barracks (`RosterRules.garrison`). A full one takes nobody else. If a Barracks goes, those who are there stay.
- **A citizen can join** (Recruit a citizen on the Party screen, `Garrisons.call`): the town has one citizen fewer and pays nothing. One a day for
  every 7 citizens, at least one (`RosterRules.calls`).
- **Leader.** A befriended creature, kept as the crew leader of the group `Garrisons.group`. A good one makes them learn faster. It is never lost.
- **Dawn** (`Garrisons.dawn`): food from the town's store, wages from the town fund where a town pays any, wounds, drill. It has
  morale of its own (`Garrison.spirit`), as a party does. Where wages are paid and any of it isn't, 5 more leave each dawn. The day
  before the fund can't pay all wages of the next dawn, with what comes in first, the town says so once (`Payroll`). From the third hungry dawn a tenth of the healthy fall ill.
- **Those who stand there** (`Muster`) are made from the numbers while the town is loaded and never saved: 8 to 16 by the number of Guard Posts, up
  to 24 while the alarm lasts. When one falls another takes its place while the garrison has any.
- **At its post** (`GuardPosts.man`): troops take the Guard Posts before other guards, those who shoot first on the high ones. Who has a post holds it; the rest patrol. A siege engine's post always makes its crew Watchers. A guard with no troop
  fights as a Brawler. A post only says where a guard stands: it takes siege engines but no weapons, and a shield or bow hung on it before
  26 Dec 2026 goes back to the first of the town to come within 8 blocks.
- **Traits** (`SquadMoves`): the shielded take half from shots in front, the shock troops hit shields and spears harder, spears and
  shields stop a charge, a charge's first blow knocks down, and anyone struck from behind takes more.
- **Falls.** Whoever falls is out of the fight, and `Garrisons.fought` settles it when the raid is over.
  Nobody has a second chance, and most of the fallen die, so raids cost a town that wins them: 3 dead at most by the numbers, against 1 citizen in 20 who can be called up a day.
  A town that calls up 1 a day and draws the largest raid every 3 days just breaks even. Mind that when tuning raids.
- **Nobody home.** The town holds if its strength is at least half the number of raiders, and its strength decides how many fall
  (`SquadRules.fallenUnseen`).
- **Militia.** While the alarm lasts, the grown citizens nearest the Hall arm and stand before it. They go down, and never die.
- **Order wheel.** The garrison has a wedge with the guards' orders. On the town's own land all of it obeys; past its edge only a war party follows.
- **Sieges** are as they were: a siege still counts and fields the town's guards by number.
- **No weapons.** Troops carry no weapons or shields: their parts are their weapons. A shooter with no shot of its own fires what its
  troop's parts do. They take nothing from a weapon rack, and no sword from a player.
- **Your own species** is dressed like any other as troops. The player and their citizens keep the design.
- **Looks.** A cloth in the town's colour and the banner on one member (`core/anim/SquadMarks`). Land troops also grow the parts of
  their line (`core/look/TroopParts`, art only, `parts/troop_<name>`): shield, horn, jaws or tail club, in one of three bone styles
  by species, or a spitter's throat sac or trunk and the glands or stack on its shoulders, and the Snow's crest, tusks and hump, which are the same for all, and a mantle with shoulder horns on elites. `TroopLook` and `TroopBody` draw the body younger or older and bigger
  with the tier, 0.8 to 1.35 of its species' size; the hitbox stays the same.

## The party

`neoforge/civ/war/Armies`, saved in `primordia_armies`; `core/civ/war/Party` and `PartyRules`.

- **A party is a record** with a `Roster` of its own. Troops are in it or in the garrison, never in both.
- **Size.** 30 in a town of level 1, 25 more for each level above that, and 20 more with a Marshal in the town; with a hero who leads, 170 at most. More may come along: morale falls by the square root of how many are over, and a quarter of those, one at least, leave each dawn.
- **Goods.** What its leader gives it to carry, and what too much of it does to its pace: `docs/party-goods.md`.
- **What they ask.** Now and then they have something to ask on the road, and every answer has its price: `docs/march-events.md`.
- **Food.** It packs 3 days' food from the store as it sets out, and eats as so many citizens would. When that is gone they eat from its goods what isn't marked Kept.
- **Morale** (`RosterRules.reasons`) begins at 50, by Bannerlord's sums. Recent events (`Party.spirit`) add to it, and a tenth of them wears off each dawn:
  a loss takes 20, a win gives half its renown (1 or 2 for an even fight of 16, more against the odds, and a fifth more at a town that is raided or raids), a dawn unpaid takes 3 and 3 more as it begins.
  While unpaid it is 20 lower, for a part of their wages a part of that, and while hungry 30, which makes nobody leave. From the third hungry dawn a quarter of the healthy fall ill each dawn. Under 10 for any other reason some leave each dawn, tier I soonest (`RosterRules.leaves`), from the last stack on.
  Kinds of food don't count yet. It sets the Nerve fighters start a battle with, 10 more or less at the ends.
- **Seen as a column.** One banner bearer and up to 8 more, one for each stack first, walk behind the player. None is saved or can be hurt. Its flag
  (`core/anim/ArmyFlag`) shows how many march. In camp they stand in a ring. Using one of them opens the Party screen.
- **In a city or a town** the banner bearer walks alone: the column is put away inside the edge and is there again outside it (`Armies.built`).
- **Never on a roof.** While its leader is on a roof or flies over one, the column waits in the street by it, and one that ends up on a roof is put back
  down within a few seconds (`Grounds.roof`, `Footing.perched`). A roof is ground that nobody can walk to from around it, with a drop at its rim and a room under it.
- **Pace.** As fast as the slowest troop, and slower the more there are (100 troops: 15% slower; `PartyRules.crowd`), a third faster while its leader is ahead. With no player near, the record walks a straight
  line. It never changes dimension: it waits for its leader. Within 64 blocks it is with them (`Armies.with`).
- **Orders** on the Party screen, or the order wheel off the town's land: follow, camp, go home.
- **Leader gone.** It waits 5 minutes for a leader who left the game, then goes home.
- **For a battle:** `units`, `fighter` (a new creature for the field), `fell` and `learnt` as they happen, so a battle that never ends loses nothing
  but its ending, and `fought` at the end: a beaten party goes home.

## Recruits

`neoforge/civ/war/Recruits`, saved in `primordia_recruits`; `core/civ/war/Offers`; `client/RecruitsScreen`. From a city's or a tribe's chief: Recruits.

- **Who offers.** A city's four voices, a village's chief and captain, a tribe's chief. Their offers are kept by `Voice.Role`'s names. Each opens
  places by what they think of the town themselves (`docs/city-folk.md`); a tribe's chief thinks as the tribe does.
- **Places.** Three each, and three of a troop wait in each (`Offers.BAND`): they are hired together. The first is open unless the city is hostile (-50), the second at 10, the third at 30. Each morning the best troops move to the last.
  Everybody is offered the same troops, so whoever comes first has them. The place's own garrison takes from them too (`docs/city-sheet.md`), so a city
  that has just lost troops has little to offer.
- **Dawn.** One new recruit for each who has a place free, one in ten of a rare line. After 3 days unhired a troop is a tier better, up to III, or IV
  where a ruler sits. This is worked out when somebody looks, for 12 dawns at most.
- **Troops** are of the place's own species, on the tree of the land it stands in, and keep that place as their home.
- **Price** by tier, before the money scale: 25, 62.5, 125, 250, 500, 750 (`*_price`). Half in a held city that wasn't taken by force, and in a tribe won in peace.
- **Hiring** is all or nothing. The town's fund pays (`FUND`), the party must have room and be with the player, and each recruit brings food for 3 days.
- **By force.** For 3 days after the town took a village or conquered a tribe, it gives that town everybody it has for nothing, as far as there is room, once
  a day. A city never does. That takes 15 from the standing
  with it, and 5 from that with the city its civilization is ruled from.

**On the screen** (`RecruitsScreen`, a `TroopYardScreen` like the Party screen). They stand on open ground round the player (`MusterYard`, below): up to three who offer
troops at the back with their recruits beside them, a city's governor in front on the left, the player in front on the right (`core/civ/war/SquareRanks`, `./gradlew yardTests`).
One body stands for three troops. A click chooses, a second click or the button takes them along, and they walk over. After Hire they stay there with the player until the
screen closes. Those whose place is locked or empty aren't there: the name over who offers them says when there is more. Everybody who really is there is left out of the picture, name tags and all, as on every page with a line-up: townspeople and guards look like the troops, and whoever offers troops would be there twice (`PlaceScreen.others`). So is the smoke of fires. Whoever offers troops can never be hired: they stand a little apart from theirs, with what they are and "Offers these troops" over them.

## A troop's page

`client/TroopScreen`, from About them on the Party screen, Troops or a right-click on the Recruits screen, and the Journal's pages about troops. It is laid out as Bannerlord's
is: the troop itself large at the left, where the player stands, and beside it the tree as portraits joined by lines (`core/civ/war/TroopPage`, `./gradlew yardTests`). It shows the
tree of a land (`core/civ/war/TroopTree`), and of the picked troop its numbers, traits, and the groups it does more to and that do more to it (`SquadRules.edge`).

## The Party screen

`client/PartyScreen`, opened by its key, the action wheel or a troop of the column; `PartyPayload`, `PartyActionPayload`, `PartyOrders`.

- It is a place, a `PlaceScreen` as the Totem's and the Nest's pages are (`docs/tribe-screens.md`): the town's yard, with the garrison on the left and
  the party on the right. `PartyPayload.Yard` says what they stand before, the first Barracks or else the Hall. In a held city, beside a captain and
  on the road it is where the player is.
- **Where a line-up stands** (`client/MusterYard`, `core/civ/war/YardSearch`, `YardTests`): flat, dry ground for the whole width of the line, up to 54 blocks
  off, with nothing among them or before them, such as a bell, and open ground behind them, and one of 13 views (`YardRanks.views`) from which everybody is seen. What is hidden at one end counts as much as the line as a whole, and leaves and
  roofs that fill the picture count too. In a crowded city that can be outside the wall. Party, Recruits, Other towns, the hero line, a taken city and the market use it. Empty air is never floor: for whoever flies, falls or stands on a roof or a cliff the ground below is tried as well, whoever swims gets the shore, or else the water's surface, and whoever dives the sea floor (`CampView.under`).
- **Who stands there** (`core/civ/war/YardRanks`, `YardTests`): three kinds of a side at once and up to four with a name by the way
  between the sides, in two straight lines, the best in front. The sides are turned a little to each other. More have further pages. A kind has 8 bodies at most, and the number over it is how many there are. Large bodies are drawn two blocks large.
- A click on a troop, its name, or the wheel chooses a kind. The buttons at the bottom are for it, and do it to 1, 5 or all. Those who change sides
  walk across (`CampView.Walk`). With all of a kind gone the next on that side is chosen, never the same kind on the other side.
- Recruit a citizen says why it isn't possible: no Barracks, no room, nobody left today, or changes that aren't settled.
- The garrison is on the left while the player and the party are within 96 blocks of the Hall. Away from it the left side is the party's orders.
- In a city the town holds the left side is that city's garrison, with its wage limit (`docs/city-sheet.md`).
- It is no page of the Hall's menu. The lines under "Needs you" that are about troops open it.
- What the player changes is a `PartyDraft`: a list of steps, each a move, a raise or a dismissal. Done sends the steps, and the server
  does them again from what is true there. Nothing is trusted but the steps, and either all of them count or none.
- Give weapons gives the chosen troops crafted weapons to learn from (`ArmScreen`, `docs/weapon-parts.md`), at home or in camp.
- Leaders and stewards may move the garrison (`WAR_BANNER`) and spend the fund (`FUND`).

## Old worlds

Before 0.41 squads were citizens. As such a world opens (`OldSquads`), everyone who served becomes a troop of the same rank, line and
species in the garrison, or in the party they marched with, with their share of what the squad had learnt. They leave the town's head count.
Citizens who served in none stay as they are.

## Rival armies

`neoforge/civ/war/RivalArmies`; `core/civ/rival/CityArmy`, kept by its city in `primordia_rival_cities`.

- **Raids walk.** On the day of a raid the city sends some of its garrison, about as many as the raid needs. It sets out
  early enough to be there by dusk. The raid begins at dusk, or in the night, once it stands outside the town, with no more
  raiders than it has left. From another dimension a raid comes as it did before.
- **The city misses them.** Those who are out don't count in `RivalCity.guards`. With two squads or more, one stays. A hurt soldier serves
  again after 2 days, and the city's voices fill a dead one's place (`docs/city-sheet.md`).
- **On its way** it goes as fast as a troop walks, round the land of every town but the one it is after. For 40 seconds at most it goes
  for someone of that town within 48 blocks who is on nobody's land and leads no bigger army. Then it leaves them alone for 2 minutes, and after a talk or a battle for 5.
- **It turns back** when it is beaten or gives way (`docs/battlefields.md`), when the raid is barred (a truce, a treaty, a siege of its city), when nobody
  from the town is on, and when raids are switched off. Beaten, there is no raid. After a draw it goes on.
- **One banner bearer** in its city's colour carries the number, as with a player's army.
- **For a meeting or a battle:** `near`, `units`, `bearer`, `hold`, `fell`, `fought`, `giveWay`.

Tests: `GarrisonGameTests`, `CivTests`.
