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
| Claws and jaws (player) | Plain blows that come 0.07% faster a point (`SkillRules.blows`), a Lunge and every Heavy move but those of tail, horns and tusks ready again 0.21% faster (`SkillRules.rest`), and techniques. No damage: every blow of theirs does 9% more, whatever is known (`SkillRules.PRACTISED`) |
| Tail and horns (player) | Heavy moves of tail, horns and tusks that wind up 0.06% faster and are ready again 0.21% faster (`SkillRules.rest`: three fifths of the wait at 300), and techniques. No damage: every blow of theirs does 9% more, whatever is known (`SkillRules.PRACTISED`) |
| Shooting (player) | Shots that stray 0.09% less a point (`SkillRules.spread`), that wind up and are ready again 0.08% faster (`SkillRules.reload`: at 300 the wait is 19% shorter), though heat is what it was; and techniques. No damage: every shot does 9% more, whatever is known (`SkillRules.PRACTISED`) |
| Running (player) | 0.05% faster on foot, 0.05% of a push stood up to, and techniques |
| Evading (player) | A step, hop or brace costs 0.1% less stamina, and techniques |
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

**At bosses** (`Learnt`): skills, talents, Prowess and the books on a weapon together add 60% at most against a rival chief, a giant or an apex. The 9% that every blow and shot has counts in it;
techniques add nothing. A trip fills 15% of a boss's stagger bar, and so does a wrench or a shot that meets a move it winds up (Spoil).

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

- **In the game**: eleven for each of the fifteen skills, 165 in all. Those of the five skills of the body are techniques (below), and no numbers.
- **Ways of fighting**: a hero has one way where a player has three, so what they chose of one way stands for another when their body changes (`TalentRules.chosen`).
- **Your own creatures** (`COVER`): those that follow you, within 64 blocks.
- **Whom it counts for** (`Boon.Reach`): `BODY` only whoever has it; `PARTY` the player and their party, the best of the player and the heroes beside them and never the sum, so a hero with Green fingers helps with your harvest;
  `LED` the tribe or town its leader leads; `GOVERNED` the place a hero governs. A town given to nobody is its leader's own to govern, so it still has one Providing and no more. A held city needs somebody there.
- **Where it acts**: each boon is asked for in one place, mostly where the skill of the same thing is, by `PartySkills.gift`. Those of a player's own body and hands are in `neoforge/skill/Talents`.
- "With your troops near" is a battlefield, or a party on the road within 64 blocks (`Talents.led`).
- Against other players talents and skill together stay under the same 20%, or 40% in a war. No talent does anything only to another player.
- A talent of a skill that is closed for now, such as after starting over as a Spawnling, waits with it.

## Techniques

What a skill of the body offers in place of talents. Parts come in tiers and kinds already, so a skill that made them stronger would only say the same again. A technique is something the
creature has learnt to do with the part it has: it changes what a move does and **never how hard it hits**. All five skills of the body have them: Claws and jaws, Tail and horns, Shooting, Running and Evading.

- They are rows of `Talent` with a `Talent.Kind` and no number, so they are chosen, kept, shown and sent just as talents are: two at 50, 100, 150, 200 and 250, and one at 300. The first of two is for
  whoever takes it, the second is taught to their creatures. `Talent.techniques` says whether a skill has them, and every text goes by that.
- What they do without the game is `core/skill/TechniqueRules`, with all numbers. What they do in it is `neoforge/skill/Techniques` (trips, bracing, and all that Tail and horns teaches),
  `neoforge/skill/ClawTechniques` (Claws and jaws), `ShotTechniques`, `RunTechniques` and `EvadeTechniques` beside it, `neoforge/form/PlayerHeavy` (the player's own Heavy move) and `neoforge/form/WallCatches` with `client/WallFeel`. What a player's own game does of Running is `client/PounceFeel` and `client/LeapFeel`. All numbers are ours, and none has been playtested.
- **To add one**: a row in `Talent`, its name and `.does` in the lang file with no full stop at the end, and what it does where its move is made. `TechniqueTests` checks the rows.

| Kind | What it is |
| --- | --- |
| Twist | Changes a move the part already has, always |
| Link | One move follows another at once, on the second move's own key |
| Habit | Happens by itself in the right place |
| You teach (`TAUGHT`) | The player's own creatures near them do it |
| Mastery (`LAST`) | The last of a skill, at 300 |

**Claws and jaws**

| At | For you | Kind | You teach |
| --- | --- | --- | --- |
| 50 | **Hold on**: a Lunge that lands keeps its grip for 1.5 seconds. What falls by size is held where it is; anything else, bosses too, carries you along | Twist | **Join in**: the first time in a fight that a blow of yours hurts somebody, those who are after nobody, or after somebody who isn't hurt yet, go for the same one |
| 100 | **Rake**: after a double swipe that hit, the Lunge key works at once, whatever its wait | Link | **Teach the grip**: their bites hold what falls by their own size for a second |
| 150 | **Wall catch**: in the air, your claws catch a wall for 3 seconds at most. Jump leaps off it, Sneak drops | Habit | **Pin it**: when two of them hurt the same foe within a second, it is pinned for 2 seconds if it falls by the size of the bigger one |
| 200 | **Drop bite**: a plain bite or a Lunge out of a fall of 1.5 blocks trips, and so does a plain bite out of a pounce | Link | **Follow me in**: when your Lunge or a bite out of a fall lands, they leap at the same foe |
| 250 | **Shake**: the first plain bite within 1.5 seconds on whom your Lunge hit wrenches it. What falls by size is thrown, and one with a stagger bar gets 15% of it filled | Twist | **Finish it**: when somebody goes down by your doing, they turn on them, whatever they were at |
| 300 | **Old hunter**: every link of yours, those of Tail and horns too, has 45 ticks to follow and not 25 | Mastery | |

**Tail and horns**

| At | For you | Kind | You teach |
| --- | --- | --- | --- |
| 50 | **Trip**: a tail slam or gore sweep that hurts somebody takes them off their feet for 1.5 seconds | Twist | **Brace together**: while you brace, they take 0.7 of each blow somebody deals them and aren't moved by it |
| 100 | **Sweep and gore**: after a tail slam that hit, Heavy gores at once. Without tusks it charges, with horns | Link | **Teach the trip**: their tail slams and gore sweeps trip, by their own size |
| 150 | **Turning charge**: your charge turns toward where you look, 6 degrees a tick at most | Twist | **Wedge**: as your charge begins they run beside it for half a second, each with one blow of its own at whom it meets, who is tripped |
| 200 | **Prop**: while you brace you stand up to 60% of a push more | Habit | **Firm line**: they stand up to 40% of a push more, always |
| 250 | **Skid slam**: Heavy charges while nothing is behind you, and during the charge or just after it Heavy slams your tail across what is in front | Link | **Stomp with me**: when your tail slam hits, each stomps, 2.5 blocks round it, for half its own blow |
| 300 | **Ground shaker**: tail slams and stomps reach 1.5 blocks further, and slow for 1.5 seconds whoever they reach only by that | Mastery | |

**Shooting**

| At | For you | Kind | You teach |
| --- | --- | --- | --- |
| 50 | **Steady breath**: a shot that leaves while you stand still or sneak doesn't stray | Twist | **Point**: the first time in a fight that a shot of yours hurts somebody, those who are after nobody, or after somebody who isn't hurt yet, go for the same one |
| 100 | **Step and shoot**: after a sidestep, one pull of the trigger fires at once: no wind-up, and whatever the wait | Link | **Volley**: when a shot of yours leaves, those who shoot and have a foe in sight shoot too |
| 150 | **Mark**: what a shot of yours hurts glows for 5 seconds | Habit | **Cover me**: while you aim or wind up a shot, they draw off whoever is after you |
| 200 | **Follow the shot**: after a shot that hurt somebody, the Lunge key works at once, whatever its wait | Link | **Heads down**: while your part is warm, they take 0.7 of anything shot or thrown at them |
| 250 | **Spoil**: a shot that hurts a creature winding up a move spoils the move if it falls by size. One with a stagger bar gets 15% of it filled, once a move | Twist | **Pin down**: a creature that shoots can't for 2 seconds after a shot of yours or theirs hurt it, once in 10 seconds |
| 300 | **Long eye**: an aimed shot flies half again as far and faster, and hits no harder | Mastery | |

**Running**

| At | For you | Kind | You teach |
| --- | --- | --- | --- |
| 50 | **Long slide**: a slide goes half again as far | Habit | **Keep up**: while you sprint, those who follow you are 30% faster |
| 100 | **Running leap**: a jump out of a sprint of a second or more gets a push along of 0.25 blocks a tick | Habit | **Over the ledge**: they step a block higher |
| 150 | **Roll**: if you land sprinting, or faster than a walk, 4 blocks of the fall don't count | Habit | **Soft feet**: falls of up to 6 blocks don't hurt them |
| 200 | **Shoulder**: after a second of sprinting, whoever is in your way and falls by size is put aside, unhurt | Twist | **Make way**: you and they walk through each other |
| 250 | **Slide spring**: a pounce out of a slide goes 1.3 times as far | Link | **Swim with me**: they move in water as fast as on land |
| 300 | **Second wind**: running costs no food while nothing is after you | Mastery | |

**Evading**

| At | For you | Kind | You teach |
| --- | --- | --- | --- |
| 50 | **Riposte**: after a parry, a plain bite on whoever you parried trips them | Link | **Scatter**: when you sidestep a wide move, those within its reach hop away from it |
| 100 | **Step in**: after a blow went through your sidestep, a Heavy move winds up as a link does | Link | **Watch my back**: a blow from behind is taken by one of them within 3 blocks of you, each once in 5 seconds |
| 150 | **Moving brace**: a brace no longer slows you beyond what sneaking does | Twist | **Turn aside**: a shot at one of them misses, each once in 5 seconds |
| 200 | **Shove back**: after a brace that met a blow, a plain bite on whoever dealt it shoves them | Link | **Back me up**: while you are winded, they draw off whoever is after you |
| 250 | **Slip behind**: a sidestep toward a foe within 3 blocks ends a block behind it | Twist | **Stand over me**: while you are down, they come to you and draw off whoever is after you |
| 300 | **Send it back**: a shot you parry flies back at whoever shot it | Mastery | |

- **Hold on.** The grip ends with its time, with whoever it is on dying, going down or being more than 6 blocks off, with a sidestep, another Lunge, a ride or going down yourself, and at a wall, for nobody is pulled through one. Who is carried is kept
  within a bite and may move about there. Its one limit is the Lunge's own wait, while a creature's grip holds the same foe once in 10 seconds (`Stuns.hold`).
- **Rake.** Once for each double swipe, whichever of its two blows lands. That Lunge starts no wait of its own, and the one that runs goes on as it did. Other Heavy moves open nothing for it.
- **Drop bite.** The fall counts from its highest point and the speed is that of your last step (0.45 blocks a tick, which a pounce has and walking hasn't; the first moment of a leap out of a sprint may have it too). Both are
  what your own game tells the server, so they are right to about a tick. Not in water, on a ladder, riding, gliding or flying. A Lunge is always that fast, so for it only the fall counts, with what you had fallen before it.
- **Wall catch** (`core/companion/WallCatch`). Your own game does it, and the server only ends the fall, if there is a wall (`CaughtWallPayload`). It has to be solid from your feet to your head; you catch it on your way down, so a jump onto a ledge stays one, and never when you
  fall faster than 0.9 blocks a tick, about six blocks. Once in the air, and again after a leap. `wallCatch` in `primordia-client.toml` turns it off. More in [movement](movement.md).
- **Bites of your creatures** are their plain blow and the moves `TechniqueRules.BITES`. Pin it asks for no bite: any blow of theirs counts. A creature that is pinned can't turn or walk, anything else is held, and nobody is pinned again before it is over.
- **Whom they go for.** Join in, Follow me in and Finish it send only who follows you and may fight (`PackPlan.sends`): nobody told to stay or to attack one foe, and nobody who falls back. A creature goes for what you strike by itself too, a moment later;
  Join in makes it at once, and has those turn whose own foe isn't hurt yet. Follow me in is for the six nearest who stand on the ground and aren't in the middle of a move, and no leap goes over an edge.
- **Step and shoot, Follow the shot.** Once for each sidestep and each shot that landed. The shot leaves the wait that runs as it was and starts none, but it heats the part, and one that is too hot stays shut. Follow the shot is to a Lunge what Rake is.
- **Point** does for shots what Join in does for every blow, so whoever has Join in gets nothing more from it.
- **Volley.** Only one creature at a time winds up a shot at the same foe (`Shot.TOKENS`). So one shoots now, and the others have their wait cleared and follow as soon as they can. Six at most.
- **Pin down** works on the mod's own creatures, and not on skeletons and other mobs, nor on a boss. A shot that was being wound up is lost. Your own shots never hit your creatures at all, with Heads down or without (`SpitGlob.mayHit`).
- **Long eye.** Nothing flies faster than 3.89 blocks a tick, which Minecraft can send: the Beam organ and the Rail spine gain reach and next to no speed. A lob only goes further. How much a shot has lost on its way goes by the old reach.
- **Drawing off** (`Techniques.drawOff`: Cover me, Back me up, Stand over me). Twice a second, whoever is after you within 12 blocks is turned on the nearest of yours that may fight, and keeps to it for 4 seconds. Never a boss, and never a player.
- **Running leap.** Once a jump, in the first moment off the ground. Not out of a pounce, with wings spread, in water or flying. More of it, the slide and the spring in [movement](movement.md): your own game does all three.
- **Shoulder** puts each aside once a second at most, by 0.6 blocks a tick and to the side they are already on. Nobody's own creatures, and other players only where a blow of yours could hit them.
- **Make way.** Your creatures pass through each other only while one of them walks; two that stand still push apart as ever. The server decides this and your own game doesn't know it, so you may still feel a push from troops and kin. Your pack and you already passed through each other.
- **Second wind** asks that no mob within 24 blocks has you for a target. Swimming costs what it did.
- **Riposte, Shove back.** They answer the one you parried or braced against, with one plain bite. Shove back trips too what falls by size. A brace that broke opens nothing. **Step in** opens on any blow that a sidestep dodged.
- **Slip behind** works with a hop and a dash and not with a Blink, from the ground only, and where there is a clear way and room to stand; otherwise it is the sidestep it was.
- **Send it back.** What creatures spit and shoot goes back, and so do arrows and tridents, which could only be braced against up to now. Ice from an Earth throw goes back for everybody, as before. Spears are only stopped, and fireballs and other players' shots are met by no brace.
- **Watch my back** is for blows and shots and not for explosions. The creature takes what the blow would have done to you before any armour. **Turn aside** and it count each creature's 5 seconds on their own.
- **Keep up, Over the ledge, Swim with me** are lent: gone half a second after the creature is out of reach, or you have logged out.
- **Links.** The second move of a Heavy may come until 25 ticks after the first has hit, or after a charge has ended, and all the while it runs. It winds up for 3 ticks instead of 12 and comes though Heavy is still
  recharging; it starts no recharge of its own. No move comes twice in a chain, so it is two moves: slam and gore, slam and charge, or charge and slam. A linked slam that hits nobody ends the chain, and so does any other move.
- **Size** (`TechniqueRules.yields`). A body's size is its width squared times its height. Whoever is at most 1.1 times as big as the one who trips them goes down; a bigger one stands. One with a stagger bar,
  of any size and bosses too, gets 15% of it filled instead, and a boss without a bar isn't moved. A tame creature is dazed and not stunned.
- **Your creatures** (`Techniques.theirs`): the mod's own that are the player's, which are the pack, kin, heroes and troops, within 12 blocks. Not wolves and other Minecraft pets. Wedge and Stomp with me are done by the six
  nearest who are on their feet; Wedge leaves out those in the middle of a move of their own. Brace together, Firm line and Teach the trip are for all of them.
- **Who taught it**: one that is taught counts if the player knows it, whatever body they are in, or a hero who is with them. All others need the part, as the skill does.
- **Which move Heavy makes.** Turning charge and Wedge need the key to give a charge, and a charge comes last (`HeavyMoves.ORDER`). That takes horns with no tusks, no claws that swipe, no weapon with a Heavy of its own, no stout legs and no tail weapon;
  or a charge through Sweep and gore; or Skid slam, which puts the charge before a slam or a stomp. Server, key and Moves page all ask `HeavyMoves.of`.
- **Against other players.** A player's own techniques act on nobody their blow couldn't hit anyway, and go by size there too: a player who falls is slowed. What is taught leaves players and what is theirs, pets too, alone unless `creaturePvp` is on.
- **Heroes** choose them as they choose talents. Their own Trip, Ground shaker and Turning charge work in their own body, and so does Prop, always, for they don't brace. With Hold on a hero's bites
  hold for 1.5 seconds as Teach the grip has them do for one, a hero's shots mark and spoil with Mark and Spoil, by the hero's own size, and with Shake a bite on somebody who is held or pinned throws or staggers them. What a hero has no use for (`Talent.NOT_FOR_HEROES`: Rake, Wall catch, Drop bite, Old hunter, Sweep and gore, Skid slam,
  Steady breath, Step and shoot, Follow the shot, Long eye) is not offered to one, who has one technique at those levels, and none at 300 of Claws and jaws or of Shooting. They learn neither Running nor Evading.
- **On a battlefield** the troops that came with a player, or that nobody else leads on their side, count as theirs for all of this (`FieldLessons.leader`), and heroes as ever. Troops' blows there are plain hits and none of a creature's moves, so
  `core/battle/Lessons` says what each technique comes to. Teach the grip and a hero's Hold on hang on a quick blow or the one at the end of a run, Teach the trip and a hero's Trip on a sweep, and Pin it on any blow. The one held, pinned or tripped can neither strike nor guard.
  Each troop can have one of these done to it once in 10 seconds, whoever does it, for there are many on each. Nobody who leads, in the air or underground is held or tripped. A player's own trips and Hold on have no such limit.
  Join in, Point and Finish it have theirs near them go for the same foe for 6 seconds, as far from their place as their group's orders let them. Follow me in has the six nearest who don't shoot leap up to 4 blocks. With Volley those who have half of their wait behind them shoot at once.
  Pin down keeps a troop from shooting for 2 seconds, once in 10. Cover me and Back me up turn whoever is after the player on the nearest of theirs. Firm line and Prop take their share off a shove. With a third of an army taught the grip, the trip and Pin it, it wins 71 of 120 even battles, and 59 untaught (`BattleTests.lessons`).
  Three of what is taught do nothing there: Keep up, for ranks keep step; Scatter, for good troops step back from a sweep by themselves; and Stand over me, for a player who falls is out of the battle.

## Practice shows

Whoever watches can tell who has learnt what. Each of the five skills of the body has four stages of **bearing** (`core/skill/Bearing`): clumsy, steady from 50 (the first technique), practised from 150 (the third) and mastered at 300.
They are looks only. They change no speed, no damage, no timing and no hitbox, and a steady body moves exactly as every body does. A skill that is closed, or that the body has no part for, shows nothing.

| Skill | A beginner | Practised, then mastered |
|---|---|---|
| Tail and horns | Tail hangs lower, and sways and trails 25% wider | Tail held higher and ready, and it sways and trails 20%, then 40% less |
| Claws and jaws | Head up, jaws open 15% wider in a bite | Head, front and forelimbs a little lower and readier, jaws open 10%, then 20% less |
| Running | Steps rise and fall 12% more | 12%, then 25% less, and the body is held lower in a run |
| Evading | A landing presses it down 15% more | 15%, then 30% less, on slightly bent legs |
| Shooting | Shifts its weight 30% more as it stands | 35%, then 70% less |

- **How it moves**: `core/anim/Poise` has the numbers, and adds them to the pose. They fade out in water, on wings, asleep, while eating and with hands at work. In a fight by sides, where a body has a way of fighting, its tail blows and bites are done wider or tighter too, never sooner or later.
- **Marks of use** (`core/look/UseMarks`): paint on a copy of the body's skin. Horns, tail clubs and tusks grow paler and chipped with Tail and horns, all other mouths and arms with Claws and jaws, and Evading leaves one, three, then five scars on the flanks. A steady body has a few, a clumsy one none.
  Carved weapons have no marks, and Running and Shooting leave none.
- **Who sees it**: everybody. The stages go out with the body in one small number (`SyncFormPayload.bearing`), and again within a second of a new stage (`neoforge/skill/Bearings`). Nothing of it is saved, for it follows from the skills.
- **Not yet**: outside a fight by sides a player's Heavy move has no motion of its own that others see, so a wide slam or a stagger after a miss doesn't show there. Heroes and other creatures look as they did. Pages that draw a body without its player, such as the editor, leave the marks out.

## With others

- A sheet is one player's own and never adds to another's. Two friends side by side are two parties, and a town has only its governor's Providing and its leader's Building.
- Skill and talents together: at most 20% more damage against another player and what is theirs, 40% in a declared war (`BodySkills.more`). The 9% is for the body's own blows and shots from Creature on: not for the Tide Pool's bites, nor for a power or a ship's weapon. It counts in this most, and techniques add none. A carved weapon's talent counts for nothing there.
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
- A skill's talents or techniques have a view of their own, behind the button beside Add focus: one cord, with the two of each level to its sides. A press picks one to read about, and only the button takes it.
  A technique has its kind beside its name, and a line that says what that is (not in a small window, which leaves out the other of the two as well).
- Whoever joins with a technique to choose gets one toast that says so (`Skills.techniqueWaits`).
- It is laid out in units of whole screen dots, at least 700 by 400 of them. A smaller window has a plain list.

Pictures: `./gradlew runClient -Pshots=skills`.

## Worlds from before techniques

`skills` v3 and `heroes` v7 let go of the eleven old talents of Tail and horns, `skills` v4 and `heroes` v8 of those of Claws and jaws, and `skills` v5 and `heroes` v9 of those of Shooting, Running and Evading, for players and heroes. Points, and talents of all other skills, are as they were.

- Each old pick is open again, from the techniques, and a player is told so at the next login.

**Tail and horns**

- Every blow of tail, horns and tusks does 9% more than a bare one, for everybody: what 60 points of Claws and jaws gave, which the fights with the apexes were set for (`FightModel.grown`). It was 0.16% a point, so above about 56 points one blow hits less hard than it did: at 300 that was 48%.
- Nobody's points are worth less in a fight for it. The moves come oftener instead: the wait is 0.21% shorter a point where it was 0.06%, which at every level is at least as much
  damage over a fight as before (`TechniqueTests`). At 300 a tier I move is ready every 4.9 seconds, not 6.8.
- The damage of Heavy tail and Bone crusher, up to 25%, is not made up by points. A link is: it is one more Heavy move in each wait.
- Gone with the old talents are the health of Broad back, the damage of Follow through and Earthquake at foes below half health, and the 5% less damage of Hard to move. For their people: Big name (5 more troops), Close ranks, Ram the gate,
  All want to join, and the 5 morale of the old Ground shaker.

**Claws and jaws**

- Every blow of claws and jaws does 9% more, for everybody. It was 0.15% a point, so above 60 points one blow hits less hard than it did: at 300 that was 45%.
- Plain blows come as much faster as they did, 0.07% a point. Making them come faster still can't make up for the damage: Minecraft lets a foe be hurt in full only twice a second, and a body
  with no made weapon strikes faster than that already. **So a plain bite is the one thing that is worth less than it was above 60 points**: 5% less at 100, 11% at 150 and a quarter less at 300 (`SkillRules.blows`).
- What points shorten instead is the wait of a Lunge and of the Heavy moves of claws, jaws and legs, which they didn't before: at 300 three fifths of it. Whoever fights with those and a link does more than before; whoever only bites does less.
- Gone with the old talents are the damage of Hard hitter and Champion (25% together), of Clean kill and No escape at foes below half health (20%), and of Cornered and Last one up while you are below it (25%), and the health of Thick hide and Unbroken (25%). For their people:
  the damage of Pack hunter and Lead the hunt (15%), and the 5% that troops learnt more from fights by Show them how.
- A hero who fights with shots has what Shooting gives them. Before this they had what Claws and jaws gives, for the three ways count as one to a hero.

**Shooting**

- Every shot does 9% more, for everybody and at every level. It was 0.11% a point, so above 81 points one shot hits less hard than it did: at 300 that was 33%.
- Shots come 0.08% oftener a point, so at 300 the wind-up and the wait for the next one are 19% shorter. By the rule that is at every level at least as much damage over a fight as before (`TechniqueTests`). Two things take from it. Heat is a shot's own
  and is not less, so **whoever shoots until the part is too hot does less than before above 81 points**, up to 18% less at 300. And a wait is whole ticks, so the Beam organ, which fires every 4, comes faster only from about 180 points on.
- Gone with the old talents are the damage of Hard shots and Piercing shots (25% together), of Weak points and Never misses at foes below half health (20%) and of From the back (8%), and the 8% less damage from shots of Shot for shot. For their people:
  the 8 blocks of Lookout, the 5% that troops learnt more by Target practice, the 5 troops of Good company, the 5% less damage of Covering fire, and the 10% off recruits of Famous aim.

**Running**

- What the points give is what it was.
- Gone with the old talents are the speed of Light feet and Like the wind (4% together), the hunger saved by Long wind and Never tired (half of it, now all of it with Second wind while nothing is after you), the 15% of a push of Firm step, and the 25% of a fall of Soft
  landing. For their people: the 5% harder blows of Run together, the food of Small meals, the mending of Walk it away, the 5 troops of Worth following, and the lighter load of Light packs.

**Evading**

- What the points give is what it was.
- Gone with the old talents are the stamina saved by Easy steps, Slippery and Hard to hit (25% together), what Second breath and Turn the blow gave back for a parry, and the 10% less damage from shots of Duck. For their people: the 15% less damage of Watch out and
  Guardian, the troops spared by Keep your head and Stay low, and the 5 morale of Calm nerves.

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
