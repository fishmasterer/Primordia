# Sieges

Winning a rival city by Force. The rules are in `core/civ/war/AssaultRules`, `CampWork`, `BlockadeRules` and `HeldRules`, with what every siege shares in `SiegeRules`,
`GuardRules` and `EngineRules`, tested by `./gradlew civTests`. The world side is `neoforge/civ/war`: `Sieges` runs a siege, `Storm` the
assault, `Assault` how it is fought out, `Blockade` what the camp does day by day, `SiegeCamp` the camp and its screen, `Stormers` your party in the assault, `CityTroops` the
garrison, `HeldCities` a city you took, `Climbs` who climbs the wall, `Charges` who rams a gate, `Limbs` what a body can do of both. Game tests: `SiegeGameTests`. Numbers: `civ_tuning.json`, section `sieges`.

This is a siege on a rival city no other town holds. Raids on your town and wars between towns (`docs/player-wars.md`) keep the older
rules: they are fought at night, a gate has a meter that fills with time, and the square is held until a meter is full. `Storm.on` says which.

## The road to a city

1. **Declare.** Plant a War Banner by day within 64 blocks of a gate.
2. **Camp.** Build engines, and duel with the city's own. Then assault it at once, or first let hunger, your catapults and a beaten sally wear it down.
3. **Assault.** The leader or a steward sounds it at the banner, day or night. It has no time limit.
4. **The wall.** Creatures that ram break a gate, those that climb go over. Or ride a siege tower to the winch, or walk in through a breach.
5. **Beat its defenders.** Once every one of them is down or has run, the walls are yours. There is no square to hold.
6. **The Hall's doors.** Break them. In a place with no wall there are none.
7. **The hall.** If enough of them ran, their governor leads them in a last fight there. Win it and the city joins as Occupied.
8. **What becomes of it.** See "When you win".

If the assault fails the siege goes back to camp. Whoever fell is missing next time, and the damage to walls and gates stays. The camp gathers for 2 minutes before
the next one. If the banner is broken the siege is over.

## Machines and people

Machines break what is built, people take what is held, and each is weak without the other. The rules are in `core/civ/war/MachineRules`, `ForceDoor` and
`MachineTuning`, the world side in `neoforge/civ/war`: `Machines` (people on foot about a vehicle), `Carriers` (who rides), `EngineCrews` (who works an engine), `HallDoors`. The
numbers are the section `siege_machines` of `civ_tuning.json`. All of them are ours and none has been playtested. Tests: `MachineTests`, `MachineGameTests`.

**What they are worth.** The first machine makes your soldiers count for 20% more, the second 15, the third 10, the fourth 5. Only those that have something to break count: none at a
village, 2 at a palisade, 4 at stone. With no soldiers they count for nothing. The city's card says how many soldiers to bring with the machines you have, and without. Who drives never changes it.

**What people on foot do about a vehicle**, on both sides alike and only in sieges and raids:

| They | When |
| --- | --- |
| step aside | a vehicle comes at them and is within 3 blocks |
| are pinned for 8 seconds | an engine that shoots or throws aims at them: they keep down, nothing it throws reaches them, and they neither shoot nor hold the line |
| climb on, up to 3 at once | an enemy vehicle has fewer than 4 of its own on foot within 6 blocks. They bring down each of its crew in 6 seconds, a cabin doubles that and plates add a quarter, and wreck it in 10 more. With 4 beside it again they jump off |

**Riding to the wall.** A war vehicle with seats and no engine on it takes a squad of 5 in beside its driver at the camp, stops 4 blocks from the way in and lets one out a second.
A player at the wheel can do the same with any that has room. What is shot at them on the way hits the vehicle. If it is knocked out with them aboard they are thrown off and lose a quarter of their health.

**Rolling in.** Bolt throwers drive in through a way that people hold: 8 of yours inside, 4 at the gate and fewer than 4 guards there. Until then they wait outside.

**Knocked out.** At home it mends for nothing where it lies. In your siege it is towed home after the fight, as ever. But if the War Banner falls, what lies knocked out at the wall becomes a wreck; the question before the assault says so.
A machine told to pull back to its plot is mended there in a minute.

**At home.** Each crewed war vehicle in your town adds 4 to its Defenders, 3 of them at the most. Raiders climb on them by the same rule, so keep people beside them.

### The Hall's doors

Once every defender is down or has run, the doors of the Hall are left, with 400 health. One who rams charges them as it does a gate, a catapult's stone does 40, your own blow and a soldier's a quarter of its damage, with
8 at once. They can't be hurt earlier. Force shows how it goes: it begins at the share the city's tribes gave you, rises to 60 as the defenders fall, and
the rest of the way as the doors break. It never falls during an assault. Beaten off or called off, it goes back to the tribes' share, and the doors are whole for the next.
What is broken is kept only for the time of the assault, so nothing of this is saved.

## The camp

Use the War Banner. The camp has four plots. Each holds one thing the leader or a steward orders, one war vehicle from your
blueprints, or one you brought.

| Order | From the town's stockpile | From whoever orders it | Time |
| --- | --- | --- | --- |
| Siege tower | 76 | 10 iron, 4 sticks, 8 ladders | 4 minutes |
| Catapult | 36 | 12 sticks, 8 redstone, 6 string | 4 minutes |

- An engine costs what it does at a Vehicle Workshop, with its wood taken from the stockpile. It needs a Workshop, paid upkeep and room
  under the town's vehicle limit.
- **The camp first, then one thing after another**, in the order they were given. The camp stands after 2 minutes.
- **More troops build faster.** The times are for 40. The pace is the square root of the besiegers' fit troops in the camp / 40, players counted as one each, so 160
  are twice as fast. It never falls under a half, or a leader alone would wait 25 minutes for a tower.
- Work goes on only while a member of the town, or a party of its, is within 32 blocks. That holds for blueprints too.
- A frame grows on each plot. The city's engines shoot at it when they have no vehicle to aim at; each hit costs a quarter of the work.
- The assault can be sounded once a vehicle is ready, after 1 minute of camp with at least 2 troops that ram or 4 that climb, or after 2 minutes to go on foot.
- The camp makes no ladders and no rams. A vehicle that only rams does nothing to a city's gate, so the camp refuses its blueprint.
- If the siege is called off, what was unfinished is paid back. "Lift the siege" on the screen calls it off, with the gold button. The banner drops.

### The siege screen

`client/SiegeCampScreen`, opened at the War Banner. It is no panel: you stand in your camp, seen from behind it, and look at the real gate (`core/civ/war/CampGround`
has where everything is and where the viewer stands, and `YardTests` checks it).

- The four plots lie in a row 4 blocks before the banner, on the side of the gate. Your troops stand round a fire behind it.
- The walls, the gate, those inside and each plot have their name over them, with how they stand. A click says more.
- What a plot shows in the world comes from `CampModels`: a tower or catapult goes up piece by piece. A vehicle of your own design shows four poles and a deck.
- Each free plot says Build. A click looks at that plot from nearer by, with a catapult or a tower standing on it as you choose, and what it takes.
- Assault, Starve them, Meet them outside and Lift the siege are words along the bottom. Each says how it stands, and nothing happens before the gold button.
- Under your troops it says how many climb, ram or do neither, by species as you point at it, and about how long those who ram need for the gate in front of you.

## While the camp stands

Numbers: `BlockadeRules` and `SiegeTuning`.

| What | Number |
| --- | --- |
| A catapult at the camp, finished | throws a stone every minute while a member of the town is near. They go at the nearest gate and the walls in turn |
| Health of a palisade wall, a stone wall | 400, 800. A stone does 40 |
| A breach | with nothing left of the walls, a stretch 5 wide falls beside that gate, 12 blocks from its middle on the camp's side. It is a way in like an open gate, and the first of the gates' guards stand behind it |
| A second breach | on the gate's other side, once the walls have taken half their health again. From then on your troops go in by the two gaps and by nothing else, and nobody rams, climbs or works a tower |
| Mending | none while the siege is on. As it ends every breach closes, block by block as it was, but the walls stay weak and get back 4% a day. Gates are whole again. The city's dead stay dead |
| Food | 4 days, and up to 1 more for each level with a full store: 4 for a village, 8 for a great city |
| Shut in | a day counts when somebody was at the camp for half of it or more. The city eats a day, earns nothing, builds nothing and hires nobody. Any other day gives one back |
| Food is gone | a tenth of the whole garrison, the hurt counted, falls out each dawn, the least trained first and at least one, so nobody is left after about ten. Nobody who is hurt gets up before there is food again: two days after the siege ends or carts get in. The gates stay shut, so an assault still has to end it, even with nobody left |
| A sally | the city looks at the camp every 200 seconds (4 hours of its day), once the camp has stood for 2 minutes, and every 10 seconds while friends of it fight there. All of the garrison comes out when it and its friends within 64 blocks are more than 2 times as strong as everyone in the camp at that moment, allies of the town included, or 1.5 times while those friends are fighting. Otherwise nobody does. A player counts as one Guard, and it only comes if somebody with troops is there to meet it |

### What it eats

What a city's people live on is known from their bodies (`Larder`), and the camp's screen says it under "Starve them":

| People | Their food |
| --- | --- |
| Plant-eaters on land that isn't cold | pasture inside the walls: half as many days again, so 6 to 12 |
| Meat-eaters | six tenths of the days, at least 2: 2 to 5 |
| Burrowers, whatever they eat | a tunnel: only every second day shut in costs them food, and the first costs nothing, which is how you notice. Once somebody who digs has been in the camp for a quarter of a day it is found and brought down for good. That can be you, a companion, or any fit troop whose body digs or who is a digger |
| All others | the days in the table above |

Without anybody who digs such a city still starves, in twice the time.

**In the dark.** A people of the night comes out at night once it is 1.4 times as strong as the camp, and by day, when it should be asleep, only from 2.5 times. At dusk and dawn it is 2, as for all. A camp of such a city is best strongest at night.

Cities that rival lords besiege still eat from their real stores. None of these numbers has been playtested.

A sally is fought at the banner. If it breaks the banner the siege is over. Beaten off, those who fell are gone from the garrison.

## The assault

The defenders are the city's real troops: every one who goes down is one the garrison no longer has. Each dies by the chance of its tier (`docs/knock-outs.md`), and the rest are hurt for a day.
Citizens and militia never die. Your party comes with you. Who falls of yours is
settled as on a battlefield, and a player counts as 6 troops in what the screen promises.

What used to come at dusk comes at the signal: the alarm, people going indoors, a Martial city's sally at your banner, and the war wagon.

Nobody appears at the gate to help. Help is the lords of the city's side: they set out for a siege of yours while your party is there, as for a rival lord's (`LordSiegeRules.RELIEF`), and fight you at the camp.
Those within 64 blocks count with the garrison when it looks at your camp, and while you fight one it comes out at 1.5 times your strength. Only in a war between towns do a city's allies still send guards to its gate (`Relief`).

### Forming up

If you come with troops both sides first take their places, for up to a minute (`Assault.form`). Yours stand in ranks before the wall by sort: those who fight hand to hand in
front, those who shoot behind. The defenders man the walls, and nobody and no engine shoots. Hold the orders key and press B for the horn, which begins the assault at once; it also
begins when somebody comes within 12 blocks of the wall. Only whoever sounded the assault can blow it. Without troops there is nothing to wait for and it begins right away.

### Orders

The leader of a party orders its troops with the keys of a battlefield (`docs/battlefields.md`): hold the orders key, pick a sort of troop or everyone, and
say what they do (`civ/war/StormOrders`). Until you say something they go about it by themselves, as below, and G hands them back.

| Order | What they do |
| --- | --- |
| Go there | hold that spot, in the shape you chose. Point within 4 blocks of a gate, a place where they climb, a tower or a breach and they go in by it, whatever the others do |
| Follow me | stay behind you |
| Charge | go in now, by their own way, and for whoever is nearest. Point at a defender to have them go for that one |
| Hold | stay where they are |
| Fall back | wait 30 blocks from the wall |
| Machines go | towers and squads' vehicles set out now |
| Unload | whoever rides gets out where they are |
| Pull back | every machine goes to a free plot in the camp, and is mended there |
| Hold fire, shoot | whether those who can shoot do |
| Retreat, F for a second | your party leaves the assault |

Whoever is under orders to stand still fights only those who come at them. Courage is still their own: orders don't stop one who has had enough.
There are no plans, captains or battle map in a siege.

### Engine crews

Your troops work the engines (`civ/war/EngineCrews`). Nobody of yours has to drive one, but take the driver's seat whenever you like: they get off for you.
From a held gate an engine finds its way block by block at the height it stands at (`core/civ/war/EngineWay`): along the streets, under the Hall's arch and up to its
doors. It is lifted over nothing on that way. Only where no street is wide enough does it go by the way round that it takes outside.

- **A siege tower** has four: one drives and the others walk behind. When the driver falls or runs the next takes over. It goes to the wall 9 blocks beside
  a gate (16 where there is only one), on a side that has no other tower. Two or more can push one that is too heavy for one small driver, and lift it over a block.
- **A catapult or a bolt thrower** has two, the least trained.
- A crew takes an engine over a step of one block without stopping. Where it is held up they lift it higher, a block more every 3 seconds, up to 3 blocks.
- After 10 seconds at one spot they take it round what is in the way, such as a cliff.
- An engine that hasn't come nearer for 60 seconds, nor got on along its way round, is stuck, and its crew leaves it. After 3 minutes without coming nearer they leave it anyway. Troops under orders aren't taken for a crew.

### How it ends

The rules are in `core/civ/war/AssaultEnd`, as in Bannerlord. Nobody holds a square, rings a bell or runs out of time.

| What happens | The assault |
| --- | --- |
| Every defender is down or has run | goes on until the Hall's doors are broken, where there is a wall |
| The doors are broken, and few ran | is won: the city is yours |
| The same, and a tenth of the garrison ran (at least 4, at most 20) | goes on in the hall |
| You have no troops left, and no player of the town is there for 30 seconds | is lost |
| No player of the town is in the city or the camp for 2 minutes, or nobody falls on either side for 5 | is called off |
| The leader, a steward or the Marshal uses the War Banner twice within 10 seconds | is called off, once your troops have got away or after 20 seconds |

- **The hall.** 10 seconds after the doors are broken up to 11 of you go in: players and companions first, then the best of your troops. Against you stand those who ran, up to 16
  with the governor, up to 12 of them shooting. The governor yields when beaten. Beat all of them and the city is yours. With all of you down, or no blow for a minute, the assault is lost.
  It is fought in the great hall of a city's keep or a castle (`civ/war/HallSpots`), and on the ground before the Hall of a place that has none.
- **Nobody is left out.** A defender who has struck nobody for a minute while you are inside goes to look for you. One who can't get to you gives up their place and counts as having run.
- **A Devout city** rings its second bell once a third of its defenders are gone: all who stand take heart. A **Merchant city** offers to pay you off at half.
- The bar at the top says how many on each side still fight, those who wait counted.
- All of this is for the time it is fought. If the world closes during an assault, it is called off.

### Courage

`core/battle/Nerves`: everyone on both sides feels fear for themselves, by the sums of a battlefield (`docs/battlefields.md`). A fall takes heart from a few comrades and gives
some to a few foes, those at the same way in first, and trained soldiers feel it less. What is lost weighs 1.5 times as much as on a field, since few see any one fall. One whose
courage is gone runs for good: a defender to the hall, one of yours to the camp. A runner can still be cut down. A garrison comes with a morale of 50, less 10 for each day without food, and half of the difference counts.

Worked out, not playtested:

| Yours against theirs | Of theirs, how many run | The first of them runs |
| --- | --- | --- |
| 12 against 30 | 1 | with 79% gone |
| 60 against 40 | 6 | |
| 60 against 90 | 18 | with 43% gone |
| 200 against 170 | 15 | |

Each soldier of either side also holds as their people do, by the figures of a battlefield (`docs/battle-ai.md`, "Bodies, ground and hour"). `Hearts` tells `Nerves` whose people each is of,
what is under and over them, and the hour. What differs at a siege:

- A herd of the city's own never runs, for it is at home. A tank never runs on either side; under 45% of its courage its blows do 0.65.
- A hidden hunter has surprise for the first 20 seconds after the first fall. It doesn't slip away and come back.
- A pack tires when 45 seconds after the first fall both sides have lost about the same share, but only those with a foe within 6 blocks.
- Wings are pinned under any roof or tree, or with two foes within 3 blocks. Burrowers hold better on earth than on stone, and a school in water.
- Everyone out of their own hours feels each loss up to 20% more. Night eyes don't help with that.
- There is no lord or captain whose fall sends a herd running.

Fought out by numbers alone, 60 on the walls against 75 (`CivTests.assaultHearts`), not playtested. Without any of this the walls hold 20% of the time:

| People | They hold the walls | They take the walls |
| --- | --- | --- |
| Herd | 62% | 62% |
| Pack | 33% | 80% |
| Hidden hunter | 20% | 67% |
| Tank | 30% | 93% |
| Wing, under open sky | 38% | 83% |
| Burrower, on earth | 38% | 80% |
| Scrounger | 17% | 68% |
| School, on land | 13% | 63% |

### Sending your troops in

`SentStorm`, as in Bannerlord: at the War Banner, **Send your troops** stands beside Assault, for the same people and as soon as an assault could be sounded. The party with
the player, and the captains who go along, storm the city while their leader stays in the camp, and it is over at once.

- It goes by the rule rival lords storm by (`LordSiegeRules.sent`): rounds of blows in which the walls give the defenders more, though not as many as against a lord (0.4 for each of their share, and 0.7). The besiegers' strength is as in any
  fight they are sent to (`docs/battlefields.md`, "Sending your troops"). Against them stands the whole garrison at home, and the militia at half a Guard each.
- **The walls** make 5 or, of stone, 6 of the defenders' share of the blows. Every tower and catapult at the camp that isn't knocked out takes some of it off, and so does each 4 of the party that ram and each 8 that climb, two of either at the most, and a broken wall or a gate that is down most of what
  stone adds. A place without a wall
  is fought for as a field is when nobody sees it (`UnseenFight`).
- The screen says how it looks and about how many would fall, from 40 tries (`LordSiegeRules.forecast`).
- Worked out for 60 defenders, not playtested. The share of yours that falls when they take it:

| Your strength over theirs | 1.5 | 2 | 3 | 5 |
| --- | --- | --- | --- | --- |
| Stone, nothing built | hopeless | 89%, taken 2 times in 5 | 70% | 42% |
| Stone, 4 who ram and a tower | 88%, taken half the time | 75% | 50% | 30% |
| Broken stone, 4 who ram, a tower, 2 catapults | 81% | 63% | 42% | 25% |

- **Taken**, all behind its walls are down and the city falls as after a fought assault: go there before the next dawn to say what becomes of it.
- **Beaten off** when their odds are down to four tenths of what they were: the siege stands and its camp starts over, as after an assault that failed. The city's fallen stay lost, and the party stays with you.
- While its garrison is out against the camp nobody can be sent.

### Reserves

Up to 100 bodies fight at once, both sides together (`AssaultEnd.places`). They are shared by how many each side has, and neither gets more than 75; places one side can't fill go
to the other. The rest wait as numbers. Every 10 seconds a sixth of those who wait, at least one, step in where there is room, the best trained first. Yours come from the camp's side
of the wall, theirs from inside to the lines that are short. The fallen are carried off: they are out of this assault and count with the dead and the hurt after it. The militia is 20 at the most, and none
of it goes to the hall.

### How both sides fight

The rules are in `AssaultLanes`, by Bannerlord's source (`bannerlord-rules/6d-assault-ai-exact.md` in the project's files). A way in is a gate, a breach, a
siege tower, or the places on one side of the city where they climb. Each is worth something to both sides: 60 if it is open to walk through, 25 at a gate that somebody rams, 20 for a tower and 8 for each place.

**Your troops**

- A party that begins with more than 25 takes up to three ways in, the best first, in equal groups. A smaller one takes the best of those that are open, the wall among them for those who climb, and while none is, the best that will be. Where the wall is broken nobody climbs.
- They wait 20 blocks out, and those who can shoot do, while those who ram, or a tower with somebody on it, are on their way. When the first are at the wall, a quarter of them climb or a gate is open, all go in at once. With nothing on its way they go at once.
- On the way in they fight only who stands in it. They climb one behind another, and ride a tower that has docked over the wall. Inside, the three nearest to a winch open that gate and fight only who is in their way, while the others go for the defenders. Once there is a way in they keep up with their leader.
- With nobody to lead them for a minute they may give up as a whole. They do when their strength against the defenders' has fallen too far from what it was: under 1 - (groups inside + 0.7 for each other way that is open + 0.4 for each that is shut) / the most ways they had. So 60% with every way shut, and never with a group inside by each. The militia counts from the start, and guards who get up again or come from an ally don't count against them. A way that a hero of the town leads, on foot within 16 blocks of those who take it, counts as one with its group inside. One hero leads one way. While a player of the town is there they never do: each runs only when their own courage is gone.

**The defenders**

- The gates' guards go to the ways you use. 4 are set aside for each that is quiet, and the rest go by worth. When a way has too many by more than a fifth of all of them, and another too few, one moves every 5 seconds.
- An open way with 8 or more of you on that side, 4 of them right there, and fewer than 4 guards is lost, until 4 guards stand there again. They take back one at a time, the nearest to a way they still hold: they gather there for up to 10 seconds, then go together. With 8 of you inside they stop taking ways back, and the largest group at a quiet way in comes down on you.
- Guards on the wall come down for good when those on foot are under a third of both, or when a way within 16 blocks of them is lost.
- At a way in they stand in lines across it, each with room for their size, and only where they can walk to. When one falls, the nearest from behind steps up (`GuardLines`).
- A gate that was opened at its winch is shut again by a guard who stands there for 10 seconds with none of you within 8 blocks.

**Alike on both sides**

- A garrison's soldier has a soldier's health (`Armies.ownHealth`), as your troops have. It had a wild creature's before, more than twice that. Captains and chiefs still have more.
- Both sides' blows do 1.4 times their own (`GuardRules.SIEGE_BLOW`), both go round behind a foe who is held by a comrade, both hit every foe in a wide blow, and neither runs off for being hurt, only for want of courage.
- Your troops spread out over the defenders instead of all going for the nearest.
- In a test of 2 minutes with the same species on both sides, 40 of a party of 170 against 60 of a garrison of 190, each side did about as much harm as the other.

### Gates

| What | Number |
| --- | --- |
| Health of a palisade gate, a stone gate | 200, 400 |
| A creature that rams | 16 a charge, one every 4 seconds, 4 creatures at once |
| A ram on wheels | nothing. It still breaks a harbour's chain from a boat, and hurts whoever it hits |
| A catapult's stone on it | 40, once the engines standing over it are knocked out |
| Any other blow | a quarter of its damage, 4 creatures at once with those who ram counted |
| The winch inside | opens it in 10 seconds, whatever its health |

The bar at the top shows the weakest gate. Its bars crack as it weakens. A gate that was beaten down stays down in the next assault;
one opened at the winch is shut again. A Builder city's inner gates have the health of a stone gate too, but only blows count there,
and they are whole again for each assault.

### Climbers and rammers

There are no siege ladders, and no rams on wheels at a city's gate. What opens a city is what your creatures are. `core/part/SiegeBody` says it from a body's parts, so it is an
ability like any other: the editor shows it, and a better tier of the part does it better.

| | Climbs | Rams |
| --- | --- | --- |
| By a part | grasping, clawed, ape, monkey, raptor, scythe and tentacle arms, and clawed, ape, monkey, insect, crawling and tentacle legs | horns, antlers, tusks, a tail club, a dome, a casque, and the heavy arms |
| By its build | six legs or more, if it isn't heavy | a heavy body: its greatest half width squared, times its length, is 0.4 or more (`SiegeBody.weight`) |
| Not | | a very light one (under 0.06), whatever it wears |

Of 480 wild species about two in five climb, half ram, one in six does both, and three in ten do neither (`SiegeBodyTests`).

**Climbing** (`Climbs`). Troops that climb choose bare stretches of the wall on the side where their leader is, at least 6 blocks apart: one place, and one more for every 8 of
them, up to 4. They choose none once the wall is broken, and a party of 25 or fewer none while a gate is open. They go up at 2 blocks a second, half a block more for each level of the part, and a heavy body at
six tenths of that. Inside they open the gate for everyone else.

- **You** hold on to any bare stretch of the wall before you while the assault is on, if the body you wear climbs. Walk into it to go up. It works away from gates and towers.
- **A companion** that climbs comes up after you once you are on the wall or over it.
- **A guard** on the wall within 24 blocks comes to a place where somebody climbs, and throws down everybody who is on the way up there in 6 seconds. Anyone at the top, or fighting that guard,
  stops it. Who is thrown down falls as from any height, and can start again at once; a player after 2 seconds.

What holds a player are blocks that aren't seen (`ClimbBlock`, still saved as `primordia:siege_ladder`). Only a player whose body climbs can hold on to them. They go 2 seconds after they were last used, as the assault
ends and as the world closes. One that no siege knows takes itself away within 3 seconds of its chunk ticking.

**Ramming** (`Charges`). With 2 or more who ram, 4 of them go to the gate nearest to their leader, up to 8 in a large party, and the next step up as they fall. Each draws back, runs in and strikes every 4 seconds: 16, more with a better
tier, and half as much again for a heavy body that also has something to ram with. One that was struck or shot in the last 2 seconds starts its charge over, so guards at the gate matter.
Nobody in their way, 4 of them take a palisade gate in 16 seconds and a stone one in 28. Four have room at once, other blows counted. At the Hall's doors it is 8.

- **You** do it by sprinting at the gate and striking, once in 4 seconds, if the body you wear rams.

**If your party does neither,** no city is out of reach: a siege tower takes anybody over the wall, catapults break gates and walls, hunger weakens the garrison, and plain blows still bring a gate down slowly.

All of these numbers are in `civ_tuning.json`, section `sieges`. They are ours, and none has been playtested.

### Over the wall and under it

Troops of the flier and digger lines ([battle-ai.md](battle-ai.md), "Fliers, diggers and swimmers") need no place at the wall. Once the troops are sent in, and at once if they are a quarter of them, each goes
by itself from within 34 blocks (`Crossers`, rules in `WallCross`), and inside opens the gate for the others as climbers do. They count as climbers on the siege screen and in a lord's sums.

- **Fliers** cross 5 blocks over whatever is below and come down behind the gate. They don't take off in rain.
- **Diggers** take 12 seconds to get down, and come up behind the gate. Nobody sees or strikes them on the way. They need earth all the way, 2 blocks down: a seam of rock, a cellar or a moat stops them. They try again after 20 seconds.

What a city does about wings goes by its people's way of life:

| People | Against wings | Against diggers |
| --- | --- | --- |
| Wing | Its guards within 12 blocks fly up and strike, each once in 6 seconds | |
| Burrower | Roofs over its streets: fliers come down on the wall, beat the guards there and only then get in | Feel them: every guard within 12 blocks goes for the one who comes up |
| All others | Each guard on the wall throws a net up to 10 blocks, once in 6 seconds. Whoever it holds falls where they are and is slow for 4 seconds | |

Nets and winged guards do nothing while the city's watch is dark.

**You** may fly in on your body's own wings while the assault is on, and meet the same answer: a net shuts your wings for 4 seconds, and roofs push you back out. An elytra never opens there, and outside an assault your own wings don't either.

The numbers `dig_seconds`, `net_seconds` and `net_reach` are in the same section. None has been playtested.

### How a defender fights

- Up close a defender fights as a wild creature does. It winds up every blow, uses the moves its parts give it, and only two at a time
  strike at one of you while the rest circle or go round behind. It gets out of the way of a companion's signature move, or braces for
  it, at most once in 8 seconds. Guards with a post stay at it: they never charge, lunge or pounce away.
- Those blows land less often than the old ones, so each does 1.4 times the species' own (`GuardRules.SIEGE_BLOW`), and none does a
  player more than 10 before armour. In test sieges of 2 minutes, besiegers who never dodge took about a fifth less damage than
  before, and guards stayed on their feet about a fifth longer.
- At most three guards go for one of you, and at most two engines aim at one person, as before.
- They carry no weapons: a guard on the wall shoots with its own parts, and one whose species can't holds its place as a Warden and strikes
  whoever comes up. Whoever gets close to one that shoots is struck too.

## When you win

A city's stores are left alone until its new holder has said what becomes of it. The one who took it is asked at once (`CityTakenScreen`), or as they open the
Party screen there. Whoever hasn't said by the next dawn has shown mercy. You face its governor in the square before the Hall, between your troops and
your banners (`TakenSquare`), and what each choice would take stands there in crates.

| | Of its stockpile | Its market keeper's purse | Loyalty | What it thinks of you | Level |
| --- | --- | --- | --- | --- | --- |
| Mercy | nothing | no | no change | no change | no change |
| Pillage | a fifth | all | -15 | -15 | no change |
| Devastate | two fifths | all | -30 | -30 | one lower |

It is for whoever led the siege to say, and for nobody else in the town: whoever sounded the last assault, or planted the banner. It is asked only of a rival city, never of
another player's town. A Hermit city's stores can't be found, so only its purse can. The money goes to the town's fund, the rest to its stockpile.

Then the Party screen, opened in the city, shows its garrison on the left. That day the city's own troops can be made captives (as many as the party can guard) or let
go. The assault itself takes no captives: those of the beaten who live are still in the roster, so all of them can be chosen here. Whoever is left there is your garrison, and you may move your own troops in. After that day troops move both ways. How a held
city's garrison is paid and grows: `docs/city-sheet.md`, "The garrison of a city you hold".

Castles are besieged the same way, with a few differences: `docs/castles.md`.

## The locked ground

From the banner going up until the siege ends, the city's ground and 24 blocks round it, at every height, stay as they were,
for the besiegers, for whoever holds the city and for anyone else (`core/civ/war/SiegeLock`, `neoforge/civ/war/SiegeGround`):

| What | Before this rule | Now |
| --- | --- | --- |
| Breaking and placing blocks, tools that change one, fire, bone meal | refused to outsiders on the city's own land only | refused to everyone, 24 blocks out too |
| Buckets, by hand | poured and filled anywhere: a claim never stopped them | refused. A claim refuses them too now, siege or not |
| Water and lava spreading, pistons | worked | nothing new flows, nothing is pushed |
| TNT, crystals, beds, anchors | went off, claimed blocks stood | don't go off. Other blasts leave every block standing |
| Elytra | flew over the wall | closes at the edge; a fall outside the wall doesn't hurt |
| A creature's own wings | flew over the wall | stay shut until the assault, and then meet the city's answer ("Over the wall and under it") |
| Balloons and planes | kept off the wall, but not the holder's own | can't enter the sky over the locked ground, whoever's they are; one inside may leave |
| A boring wagon | stopped at the city's land | stopped at the locked ground |
| Ender pearls, chorus fruit across the wall | crossed it | a pearl lands at the wall's foot on the side it came from, the fruit does nothing |
| Making a Wither, one that wanders in | worked, and it could fell the guards | can't be made; its blows don't touch the city's people |

Land someone else has claimed that reaches into those 24 blocks (a Nest, a Totem, an outpost, a town) stays theirs: whoever may build there
still may, and their water and pistons work. TNT and flight are stopped over it as well.

A breach is the siege's own and is put back (`Breaches`): what stood there is written to the disk before the first block goes. Nothing else of a wall or gate breaks. Whatever somebody in Creative set down in the gap is dropped with what it holds.
On a server the wear is the city's, not one town's: walls that one town breached stay weak for up to 25 days, and another town may use that. The War Banner keeps its own rules, and what the siege itself puts up (holds for climbers,
engines, gates) asks nobody. Doors, chests and bells work. Players in Creative are let be. A village has no wall, so a pearl works
there. A tribute siege of a town's Hall has no banner and no lock: that land is the defender's own.

## Lords who besiege

In a war (`docs/wars.md`) rival lords besiege each other's cities by themselves. Nobody has to be near: `LordSiegeRules` has
the sums, by Bannerlord's source, and `LordSieges` keeps the camps. Whoever is near sees it all (below). A siege there takes about eight days and here one and a half, so what grows with time grows 4 times as fast.

- **Beginning.** A lord needs twice what stands against them: the garrison and half its militia, a third more for a palisade and two thirds for stone, and lords of its side who are near. They stay while they have one and a half times that.
- **Camp.** It stands after 8 minutes. Then come a tower and a catapult, or two catapults, 16 minutes each, and one catapult more if fewer than 4 of its troops ram. Their troops that ram and climb count as yours do when you send them in. A catapult throws a stone a minute, and broken walls count for little.
- **The city meanwhile.** It is as shut in as by your siege (`Sieges.shut`): it makes and earns nothing, its tribes' goods stay away, its market is closed, no caravan or route gets in or out, nobody joins its garrison, and its lord doesn't set out. It eats from its store. All of the garrison comes out once it is twice as strong as the camp. A lord of its side can come and fight the besiegers, and to them that is worth nearly twice what defending a threatened city is.
- **The assault.** Every 10 seconds they weigh it: their strength against the garrison's, the walls, their engines and how long it has taken. It is fought out in rounds, one every 2 seconds, so a big one takes a minute or two and either side's losses come bit by bit. Once it has begun the lords think of nothing else. Beaten, they may try again. A restart ends the assault with whoever is left, and they weigh the next one.
- **Hunger.** The besiegers carry 7 days of food and a siege of theirs takes about two, so hunger seldom ends one. A city has at least three days of food when it is founded and is seldom starved out either, but one that was short already may be: at each dawn with an empty store, after at least half a day of siege, a tenth of its garrison is too weak to fight, as under your siege. They are up again two days after it ends.
- **Taken.** The city joins the lord's civilization; one that stood alone founds one with it. Its garrison is gone, and its own lord with it. Their own kind they spare. Otherwise it is mercy one time in five, pillage three, and devastation one; a Martial city's lord never shows mercy and devastates two times in five, and a Devout or Merchant one's shows mercy two times in five and never devastates. The lords leave a fair share of their troops and go home.
- The towns that have met either city hear of the siege as it begins, of an assault that failed, and of the end.
- **What you keep there.** Your standing with the city is with the city and stays, and so do its voices and what they offer you. Agreements were with its ruler: a treaty or pact with the city that ends with its old side is over, and what the new ruler has agreed with you holds there. A war with the new ruler's side is a war with it too.
- A camp ends when its last lord leaves or the city is no longer theirs to besiege. With nobody on the server everything stands still.

**What you see of it** (`LordCamps`, shapes in `CampModels`), within 96 blocks:

- The lord stops 14 blocks before the nearest gate they can reach, whatever the ground is like. Tents, a fire and a few troops stand 32 blocks out, and the engines go up piece by piece 22 blocks out as the work goes on.
- A bar at the top of the screen names the city and what is being built. In an assault it has both sides' numbers.
- Catapults throw their stones at the wall. They are for show: the wall's own damage is in the sums, and no block is broken.
- In an assault the tower rolls up, and up to 14 besiegers fight up to 9 defenders before the gate. They can't hurt each other or be hurt. Whoever falls in the sums falls there, one body for its share of them, so the fight always ends as the sums do.
- Those of them whose bodies climb go up the wall beside the gate at up to 2 places, 3 at each, and fight whoever holds the wall there (`LordClimbs`). In a round in which they lose no fewer than the city, some may be thrown down.
- Pop-ups say that the siege begins, that they storm the city, and how it ended: how many fell, and how many stay as the garrison. The Journal's News keeps them.
- Nothing of it is saved. It is built again when somebody comes near, and gone when the camp is.

Worked out over 1,000 sieges of a garrison of 12 behind a palisade: with twice what stands there 82% fall, after 1.7 days, and the besiegers lose three quarters. With three times, nearly all fall, and they lose half.

**What they never take:** a city a player's town besieges while they are at war with that town (one they are not at war with besieges it beside them: `docs/joining-battles.md`, "A siege"), or one it holds unless they are at war with that town and the war goes on (`docs/town-wars.md`), a free city, the last city of a side, or any city once their own side has half of all there are (at least 2). Those keep a world from ending with one ruler while nobody plays.

Ours, where Bannerlord does otherwise: it adds a share of the enemy realm's whole strength to what stands against a lord, which matters little with 7 cities. Its lords besiege only
places that border their own, and here any within 1,500 blocks, which a much larger world would have to change. The limits above are ours too.

Not built: lords who gather for one siege on purpose, and a part for players on the walls while lords storm them. A town can fight the besiegers in the field with the garrison beside it (`docs/joining-battles.md`, "Defending a city").

## Where the numbers come from

Spore's cities are taken by vehicles alone, and have no gates to break. The siege follows Mount & Blade II: Bannerlord, by its source
(`bannerlord-rules/2-garrisons-and-sieges.md` in the project's files). None of it has been playtested.

**Taken as they are:** when a garrison comes out and that all of it does, how often it looks, a tenth a day lost to hunger and gates that stay shut, camp first and one engine at a time, the square root
of the troops, the shares of a ram's work to a tower's and a catapult's (12, 16, 16), walls that can be breached and mend 4% a day, and the loyalty lost.

**Different, and why:**

| Theirs | Ours | Why |
| --- | --- | --- |
| A camp takes about 4 times a ram's work, and a siege about 8 days | 2 minutes, and minutes for an engine | a day is 20 minutes that somebody plays through |
| Ladders and rams | creatures that climb and ram | a city is opened by what you evolved |
| No least pace | half | so that a player without troops can besiege at all |
| Food for up to 300 of a store | 4 to 8 days | our cities store little |
| Whoever falls at tier 3 dies 7 times in 10 | 1 in 4 | our garrisons are at most 200, and one that is beaten has to come back |
| A breach for each section of wall | two, one on each side of the gate | a city block has one plain stretch a side of each gate, and what falls has to be put back |
| A lane is held in force from 30 attackers and lost to 15, and 15 are set aside for a quiet one | 8, 4 and 4 | 40 of yours are out at a time |
| Defenders with 3 times the strength go out and fight before the gate | they stay in | the garrison has had its chance to come out against the camp, and the guards inside are for those who get in |
| Everybody defends the ways in | a third do, a third hold the square and a third shoot | a player who gets in alone still finds somebody there |
| With enemies inside, the strongest free group hunts them | the guards inside do, and once 8 are in the largest group at a quiet way does too | nothing is held back for later |
| Beaten attackers end the assault | the players may go on | a player decides that |
| A destroyed engine costs its side 2 men | its crew mends it in a minute between assaults | a siege here is short, and the engines are part of how a city looks |

## Saves

`SaveFormats.SIEGES` v2 gives each vehicle a camp was assembling a plot. A gate's meter was a share from 0 to 1 and still is, now of its
health, so an old siege keeps the same share. v3 adds `Walls`, `Stood`, `Food` (days left, and how many it began with), `Empty`, `Bombard`, `SallyDay`, `Sally` and `Led`. v4 adds `Breach` (its gate, its middle and every block that stood there) and,
beside the sieges, `Worn`: what a city's walls lacked as its last siege ended, and the day. `SallyDay` is gone.
`primordia_lord_sieges` (`SaveFormats.LORD_SIEGES` v1) keeps the camps of rival lords: `City`, `By`, `Plan`, `Built`, `Work`, `Stood`, `Walls`.
Ladders and rams from before creatures did their work (0.51.0): ladders that stood at a wall or were being made, and rams that were being made, are paid back to the town as the siege is first
looked at (`SiegeCamp.settle`), and a lord's camp that was making a ram goes on with its next engine. A finished ram stays the town's vehicle. A siege ladder somebody still has comes apart into 3 ladders when used.
A siege from before begins with whole walls and full food. A siege saved in the middle of its night goes back to its camp.

## Not built yet

Towers and catapults that are creatures too. A player who digs under the wall: the locked ground holds for them. Wars between towns keep their rams on wheels.
A levy of citizens and agreeing on terms. A siege of a player's town that starves it, and a player's town that is taken, come later.
Troops of a city that is not yours can't be upgraded by you, and its governor is not one of your heroes.
