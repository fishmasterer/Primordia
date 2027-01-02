# Championships

A contest for one weapon that is on show from the start, so a player can fight for a certain prize where raids and chiefs give a chance one.
Cities hold them in their colosseums. What the sixteen meet at is the contest of the host's people: a herd stands its ground, those with wings race. Part of the weapons' design:
https://claude.ai/artifact/9KcC42x6gFDszDSf3a1a7r.

## The colosseum

- A big city's (`docs/big-cities.md`) is an oval of sand, 41 by 29, with ten rows of seats inside two storeys of arches, on ground of 72 by 60. It is inside the walls, built with the rest of the city.
- A square city has a gatehouse instead, 19 by 14: two towers with flags, and a hall behind an arch that ends at a barred passage. Those that built a whole colosseum before the fights moved keep it.
- Only cities have one, not villages or towns. A square city builds its gatehouse outside a gate, beside the road, once it stands as a city: on the evenest of eight spots that is dry,
  unclaimed and has nothing built on it. If none will do it has none, and looks again after a restart. It is on the city's land and saved.
- Its keeper stands by the front gate while a player is within 72 blocks. While a championship is open or a fight goes on, up to 12 of the city's people sit about in it.
- No fight is held in that building: it is the door to one.

## Where the fights are

Each fight has a colosseum of its own in another world, as an apex's challenge has. It is made while the player waits by the keeper, who then takes them there, and it is gone when all are home.

- Its sand is 85 by 69, with slopes, rocks, dead trees and what else lies about in that land. It is as wide as 208 blocks with what stands round it.
- There is one for each kind of land, and the city's colosseum decides which by the biome it stands in, or the city by where its people live:

| Land | What it is |
| --- | --- |
| Desert | Sandstone under sails |
| Snow | A hall of ribs |
| Jungle | A ring of roots |
| Plains | A tilt yard of wood and banners. Any land not named here has it too |
| Savanna | A ring of tusks |
| Swamp | A ring on stilts |
| Taiga | A ring of standing stones |
| Sea | A drowned court of shell. Nobody who fights there runs out of air |
| Caves | A hall in a geode |

- Only the player goes. Their companions, mounts and heroes stay in the city; heroes who fight beside them or in their place do so as copies.
- 80 of the city's people watch, and up to 8 players. The keeper takes a player to a seat while a fight is on. Whoever watches can't strike, be struck, use anything or leave the seats.
- Holding the key that leaves an apex's arena leaves here too. When it is over everybody may look round for eight seconds. All go back to the very spot they came from.
- Nobody dies there. Whoever would, by any way but a blow, has lost and is taken home with some health. Whoever logs out has lost too, and logs in where they came from. What they threw is back in their pack.
- Two fights go on at once on a server (`colosseumFights` in the server config). Anyone else is told to try again, and pays nothing. A bet is given back if the place can't be made or they can't be brought there.
- Nothing there can be changed or dropped, nothing lives there and nobody gets in another way.

## How a championship goes

- Each day each city with a colosseum, and without a siege, may open one: 15% with only its own lord in it, 10% more for each other lord there, 60% at most.
  It stays open for 15 days. Players hear of it whose town has met the city, within 3,000 blocks. A siege ends it, and whoever is fighting in it gets their bets back.
- Sixteen enter: the player or a hero in their place, up to 6 lords, then soldiers of the garrison. Up to 3 of the player's heroes who are beside them take the last soldiers' places, and up to 2 guests the ones before those.
- The prize is a won weapon of tier III, or of tier IV with 3 lords or more. It suits the nearest player who heard of it. All of it is settled and saved when it opens.
- Four rounds. Each round draws everybody who is left into matches of two or four sides, with up to four on each. Half the sides go on, whole, and the last round is one against one.
  Only the player's own match is fought. The stronger side wins the others more often.
- Fighters have their species' body and speed. Their health, attack and armour are their grade's as their body shapes them (below). Lords are of grade 5, and with 3 or more one of them of grade 6.
- Whoever would be left with 30% of their health yields and is out of the match. If the player's side still wins, they go on with it. After two minutes the sides with the most health left go on.
- Before each round the player may bet up to 150 on themselves. A bet pays 4, 3, 2.2 and 1.6 times in the four rounds, less 0.3 for each championship won before, and never less than 1.1.
  It is paid only to the champion.
- The champion gets the prize, their bets, and 12 Influence with the city.
- There is one try. Being beaten, leaving, giving up and logging out all lose it, and so does resting for more than five minutes between two rounds. After a crash, or when the server stops, it is still open and the bets are given back.
- During a round nobody else can hurt a fighter, and a fighter hurts nobody else. Nobody gets out of the others' reach: barriers nobody sees close the seats off, and the air over everything on the sand that a fighter couldn't follow onto (`ColosseumLid`). Slopes, tops a block high and narrow ones of two stay open. Wings, gliders and jump packs don't work there, but for wings in the air course. Whoever gets up there all the same is put back on the sand.
- The player's side is blue, with an arrow over each and an outline. The other sides are red, yellow and pink, and in practice everybody is orange (`RingSide`). A fighter wears the colour as a cloth, and has it on its name and in the list before the round. Nobody enters in creative mode or without room for the prize. One player at a time fights in a city's championship, but several can practise.

## What a body is worth

The grade sets the scale, and the body shapes it. Each of a fighter's health, attack and armour is the grade's, multiplied by

`(what the body has / what a middling body has) ^ weight`, and never by less than 0.75 or more than 1.1.

| | A middling body has | Weight |
| --- | --- | --- |
| Health | 14 | 0.8 |
| Attack | 4 | 0.5 |
| Defence | 4.7 | 0.5 |

- It holds for whoever isn't a player in a championship, in practice and when a lord is challenged, and for the matches nobody watches. Players fight with what they have.
- Middling is what half of 5,200 species have that are drawn as the game draws those of rival cities. For defence that is 5: with 4.7 the grades stay as strong as they were. On average a grade's health is multiplied by 0.96, its attack by 0.98 and its armour by 0.95.
- `TrialTests` measures both again, so that a change to the parts that shifts them is noticed.

## The contest

A city's people respect what their bodies are made for ([peoples.md](peoples.md)), and that is what its championship is held at. It is settled and saved with the prize when
the championship opens. The news of it, the colosseum's screen, the Atlas and the city's sheet name it, with a line on what it tests. Everything above holds for all of them.
Numbers: the `contests` part of `data/primordia/civ_tuning.json` (`TrialTuning`). None is playtested.

| The host | Holds |
| --- | --- |
| Hunting pack | The fight |
| Herd | The stand |
| Tank | The long bout |
| Wing | The air course |
| School | The sea race |
| Hidden hunter, Burrower | The fight, until the hunt and the dig are built |
| Scrounger | What the nearest other city's people hold in that world, or the fight if there is none |

### The fight

As above. It tests strength. A championship from before there were others is a fight.

### The long bout

The fight, but nobody yields before 10% of their health, and it may last 4 minutes. It tests who lasts.

### The stand

A ring in the middle of the sand, 6 blocks from its middle to its edge.

- Each second, each fighter who stands in it is a point for their side. Whoever has yielded, at 30% as in the fight, scores no more.
- After 90 seconds the half of the sides with the most points goes on. Equal points go by who still stands, then by health. It ends sooner only if nothing can change any more.
- In the ring a push is multiplied by 1.45 over the body's size, from 0.6 to 1.5. So a big body is hard to move, and a small one flies out. Size is the measure scouts see a body by.
- A body braces by its defence: the push is also multiplied by 12 / (12 + defence), but never by less than 0.5.
- A hale body is hard to move too: the push is multiplied by 14 over its health, from 0.6 to 1.5 (`push_health`).
- In matches nobody watches, how well they fight and how little a push moves them decide.

### The race

Eight gates round the sand, three times round. It is everybody for themselves, in matches of two or four, and the first half to be through goes on.

- After 3 minutes those who passed more gates are ahead.
- Nobody can hurt anybody in a race.
- Racers go at their body's own pace for that way of moving, up to 8% more or less each time. How well somebody fights counts for nothing. In matches nobody watches the same sum decides.
- **The air course**: the gates hang 6 to 14 blocks over the sand. The lid over the sand is off for the round, up to 32 blocks, and wings work. The seats stay closed.
  Each gate gives a flyer their wingbeats back, and warm air rises under the next one. Gliders and jump packs still don't work.
- Whoever can't fly runs under the gates, and each costs 3 seconds. The list before the round says so.
- **The sea race**: in the drowned court the gates are 3 to 8 blocks up in the water, and swimmers go at their pace in it. In any other colosseum the gates are on the sand, and all run.

### What a champion has of them

- The weapon, the bets and the 12 Influence, as above.
- **A step toward a part** that the host's species has, as a first favour gives ([city-missions.md](city-missions.md#what-its-own-people-cant-do)). Once in 10 days for each player and city, counted in the days somebody of the town is on.
  Only for a player with a town.
- **5 Standing** with the other cities of the host's civilization. They think as one, so it counts once.
- **Champion of that people**, for good. No lord of a people that lives like them turns down their challenge on the road ([roaming-parties.md](roaming-parties.md#challenging-a-lord)).

### Classes

A championship is held for one of three classes of bodies: that of its host's people. It is settled and saved with the prize. One from before there were classes has the class its host has now.
The news of it, the colosseum's screen, the Atlas and the city's sheet name it.

| Class | Complexity, as the Creature editor counts it |
| --- | --- |
| Light class | under 64 |
| Middle class | 64 to 82 |
| Heavy class | 83 and more |

- A third of the rival species that the game draws are in each (`BodyClass`; `TrialTests` counts them).
- Anybody may enter. For each class that a player's body is above it, their blows do 15% less harm, they take 15% more, and each gate of a race costs them half a second. The screen before the round says so.
- A hero in the player's place and a guest pay the same.
- Whoever is of a lighter class fights as they are. So do all others, whatever their class: lords from other cities, and heroes beside the player.
- There are no classes in practice, nor when a lord is challenged on the road.

### Who wins what

`TrialTests` draws 40,000 pairs for each contest from the bodies the parts give, and plays each one against one by the contest's own rules. Both are soldiers of grade 3, so only the bodies differ.
Shares of 100 won by each people:

| | Fight | Long bout | Stand | Air course | Sea race |
| --- | --- | --- | --- | --- | --- |
| Hunting pack | **53** | 53 | 52 | 36 | 49 |
| Herd | 56 | 56 | **56** | 35 | 42 |
| Tank | 61 | **62** | 62 | 39 | 42 |
| Wing | 43 | 43 | 44 | **100** | 42 |
| School | 47 | 47 | 46 | 35 | **99** |
| Hidden hunter | 42 | 41 | 38 | 64 | 42 |
| Burrower | 48 | 48 | 50 | 54 | 42 |
| Scrounger | 50 | 50 | 51 | 35 | 42 |

- Tanks are the best at their own contest, and herds second best at theirs, after tanks. Each grazer's mouth gives 1 health more than it did and health counts against a push, which took herds from 50 stands to the 56 they were meant to win.
- **One aim is missed.** Packs were meant to win at least 56 of 100 fights and win 53, after tanks and herds. Half of them have less than 5 attack, 4 defence and 14 health, which is hardly above the middle of all. No weights or bounds tried (some 600 sets) brought them
  there, nor did stronger jaws or more health on hunters' mouths: most packs are of fierce bodies that eat both, with a plain mouth. More weight on attack gives the fights to burrowers.
- The bounds on what a body does are narrow for the same reason. With 0.7 and 1.45, and half the weight on each of the three, burrowers win 65 fights and 68 stands, and herds 42 stands.
- A few peoples have some with wings or fins too, which is why not all others win the same share of a race.

Within a class the shares are others, as peoples don't have their bodies alike in each. Both are of the class here, of 8,000 pairs. No wings and hardly a burrower are light:

| | Light: fight, long bout, stand | Middle | Heavy |
| --- | --- | --- | --- |
| Hunting pack | 58, 59, 58 | 55, 55, 54 | 48, 48, 44 |
| Herd | 53, 53, 55 | 56, 55, 55 | 61, 60, 63 |
| Tank | 56, 56, 60 | 58, 59, 59 | 62, 64, 63 |
| Wing | | | 46, 45, 45 |
| School | 33, 31, 28 | 44, 44, 45 | 53, 53, 55 |
| Hidden hunter | 48, 48, 43 | 36, 34, 33 | 44, 43, 40 |
| Burrower | | 45, 46, 47 | 47, 47, 50 |
| Scrounger | 52, 53, 55 | 56, 56, 56 | 41, 40, 41 |

### Not yet

The hunt and the dig.

## A hero in your place

Before they enter, a player chooses on the colosseum's screen who does: "Enter yourself", or "Send" with the name of a hero beside them. It holds for all four rounds.

- Up to 3 heroes are offered: the best fighters, or in a race the fastest. Each choice has a line on how that body suits the contest, and what its class costs if it is too heavy.

| Contest | The line says |
| --- | --- |
| The fight, the long bout | Health and attack |
| The stand | Size and defence |
| A race | Blocks a second in that way of moving, and in the air course whether they can fly |

- The hero has the player's place among the sixteen, and the lists have the hero's name there. Their other heroes may still take soldiers' places: three in all, with the one who is sent.
- A copy of the hero fights, whole at the start of each match, with the health, attack and armour the hero had when they were sent, their own speed, weapon and skills. It fights as the game's fighters do, and learns from its blows as on a battlefield ([heroes.md](heroes.md)). In a race it goes at its body's pace, like the other racers.
- A hero above the championship's class pays what a player does: 15% for each class, or half a second a gate.
- The player sits in a seat kept for them during each match, and can't strike or be struck there. Between two rounds they stand on the sand by the keeper, to bet and go on.
- If the hero wins, the player has all a champion has: the prize, the bets, the Influence, the step to a part, the Standing and the name of champion. If the hero is beaten, it is lost.
- Nobody dies. The hero's own creature stays in the city and is as well afterwards as before.
- It is lost too if the player leaves their seat with the key or logs out, or if the hero is dismissed, knocked out or dead meanwhile. Bets go as they always do.
- No hero stands in for a player in practice, nor when a lord is challenged on the road: a lord accepts the one who asks.

## Guests

Up to 2 places that soldiers would have go to creatures of other players on the server.

- A player's creature can come if it has come onto land and their town has met the host city. The nearest towns come first, and the championship's seed decides between two as near. There is one at most for each player, and never one of the player who enters.
- They are settled when a player enters, and saved with the championship. They never take a lord's place or a hero's.
- A guest has the Fighter body that the leader of a town has shaped for it, or else the player's own body. It is of grade 4, as its body shapes that, at its own size and speed.
- It is called "<player>'s <species>", or "<player>'s creature" if the species has no name of its own.
- A guest above the championship's class pays what a player does, also in the matches nobody watches.
- When the championship is over, its owner gets one message, at once or when they next log in: the city, the contest, and the round it came to or that it won. If the player went out before, the rest is played out unseen.
- The owner's town gets Influence with the host city: **2** for a guest who came to the last round, **5** for one who won. Half of it where a greater city is near, as for a champion. There is no weapon and no step to a part.
- If a siege ends it, the message says so and there is no Influence.
- Where no other player's creature can come, guests are drawn from the creatures on the Catalogue's shared shelf ([catalogue.md](catalogue.md#the-shared-shelf)), but for the player's own. They have the design's name, and nobody is told. With none there, or with `sharedShelf` off, there are no guests.
- `championshipGuests` in the server config turns them off.

## Practice

While no championship is open there, thirty of the garrison come in, six at most at a time and slowly at first. It is everybody for themselves. Whoever beats 3, 6, 10 or 20
is paid 5, 10, 25 or 60, and the last one standing 250. It is paid once a day,
lasts ten minutes at most, and leaves the player with the health they came with.

## The Totem's championship

Until 0.42 a tribe held them at its Totem, with eight fighters and three bouts. None is announced any more. One that was open in a save can still be fought.

## Where it is

| Place | Holds |
| --- | --- |
| `core/civ/ColosseumDoor`, `Colosseum`, `ColosseumGate` | What stands in or by the city: the whole building, or the gatehouse |
| `core/civ/rival/ColosseumSite` | The spots outside a city and how their ground is judged |
| `neoforge/civ/rival/Colosseums` | Choosing the ground and building. Gatehouses are saved as `primordia_colosseum_gates`, whole ones from before as `primordia_colosseums` |
| `core/contest/Championship` | One championship: who enters, how each round is drawn, who wins what nobody watches, and the class it is held for |
| `core/contest/BodyClass` | The three classes, and what it costs to be above one |
| `core/contest/TrialRules`, `TrialTuning`, `Build` | What a body makes of its grade, and the contests: which a city holds, points, pushes, yielding, odds, and when a lord accepts a challenge |
| `core/contest/RaceCourse`, `RaceRules` | The gates and the ways round them, the pace of a body, what counts as through, and the order |
| `core/contest/StandIns` | Which heroes can be sent, which fight beside the player, and how a body suits a contest |
| `core/contest/GuestRules`, `neoforge/contest/Guests` | Who comes as a guest, their places, and what their owners hear and get |
| `core/contest/ColosseumRules` | When one opens, the fighters, the prize, bets and practice |
| `neoforge/contest/ColosseumFights` | The keeper, the crowd and the fights. A fight is only in memory |
| `neoforge/contest/RaceRun`, `Trials`, `Champions` | A race by real bodies; a city's contest in words; what a champion has, kept among the progress of their town with the city |
| `client/TrialClient` | The ring and the gates as others see them |
| `core/arena/ColosseumPlan`, `ColosseumLand`, `ColosseumBowl` | The ground a fight is brought to, block by block, for each land |
| `neoforge/arena/Scenes`, `Scene` | Making it, and bringing players there and home |
| `neoforge/contest/RingFight` | A fight by real bodies: walks them, deals the blows and shows them |
| `neoforge/form/OwnHands`, `client/HandsClient`, `core/battle/Hand`, `Aim` | The player's own blows and braces by sides: what the server does, the keys and marks, and the rules |
| `core/battle/Bout`, `Footwork` | The rules of a fight of a few: who goes for whom, when they close, circle, wait and strike |
| `neoforge/contest/ChampionshipsData` | What is open and with which guests, who has won how many, who was paid for practice. Saved as `primordia_championships` |
| `client/ColosseumScreen` | The prize, who enters, the sides, everybody who entered and the bet |
| `core/contest/Contest`, `neoforge/contest/Championships` | The Totem's |

`ContestTests` plays them out by the bout's own rules, with a player who swings and avoids blows as guessed. With one lord there, iron wins 27% of city championships, diamond 77% and netherite nearly all. With four lords it is 1%, 31% and 80%.

Tests: `./gradlew colosseumTests contestTests`, `ColosseumGameTests`, `ContestKindGameTests`, `ChampionshipEntrantGameTests`, `ChampionshipGameTests`. Pictures: the last ones of `-Pshots=shape`.

## How they fight

The blows are the battlefield's ([battle-ai.md](battle-ai.md#close-fighting)), with what each body fights with: the weapon it wears, or else its horns, tail, jaws or arms. `Bout` and `Footwork` do what a battle's ranks
do there.

- They stay just outside a foe's reach, circle, step in with a blow and out again. The hurt give ground, and a horn keeps shorter weapons off.
- Two at most strike at one foe in turn. Any others wait round it, or go for somebody else.
- A blow comes sooner after the last than on a battlefield, does 1.5 times the damage, and is broken off by any hit worth 3.5% of the striker's health (0.4% more for each grade).
- A blow at a player is drawn back for 14 ticks, 12 from grade IV, and two never land on them within 10 ticks. It glints 6 ticks before it lands: white for one to guard, red for one to step away from.
- Those who face a player may turn their blow aside, and can't when off balance: then it does 1.5 times as much.
- They walk straight at a foe in sight, and find a way round what stands between. In water they swim up or down to one.

## How you fight

In these fights your blows and your brace go by sides too, as whoever has the keys says with the mouse. Marks round the crosshair show it: green for your own blow, white where one comes from, red for one to step away from.

- Hold attack to draw a blow back to the side you last moved the mouse to, or else the way you walk. Let go, and it lands 4 ticks later on whoever is before you and in reach. A tap draws it for as long as it must be, 8 ticks or your weapon's own pace, and strikes by itself. Held twice as long it does 1.15 times as much. You walk at 0.8 of your speed meanwhile.
- Bracing puts a drawn blow away, and a hit for 5% of your health breaks it off, though not twice in 30 ticks.
- Whoever you draw at sees the side after 8 ticks at grade I and 3 at grade VI, and may brace there. Draw again to another side and few go along: 10%, and 15% more for each grade. Whoever waits for a blow longer than 30 ticks strikes instead.
- Hold Evade, or use with nothing in hand, to brace on the side you move the mouse to; going over to another takes 3 ticks. The right side stops a blow for no stamina, and the wrong one stops nothing. Just in time it is a parry, as anywhere. A blow of your own from the same side, let go as theirs lands, stops both.
- Whoever you stop is open for 8 ticks, 11 after a parry, 13 after crossed blows and 16 after a thrust. A blow begun in that time can't be turned aside and does 1.5 times as much.
- If you only brace for 40 ticks, they come with heavy blows and shoves.
- With a controller, the left stick picks the side and a brace goes by itself, for stamina. So it does with `braceSide` set to `BY_ITSELF` in the client's config.
