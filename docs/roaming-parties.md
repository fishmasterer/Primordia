# Lords and robbers on the roads

The first part of "A living map": parties that travel the Civilization stage's roads by themselves. None of them strolls. Each always
has a **purpose**, a goal and what it is aimed at, and its bearer says it above their head ("Dreeg of Ironwatch: keeping the road to
Fernhaven"). Right-click a robber's or a trader's bearer for the same in a line. A lord is spoken to: see "Speaking to a lord" below.

Rules: `core/civ/roam` (`Roamer`, `RoamRules`), tested by `RoamTests` in `./gradlew civTests`. In the world: `neoforge/civ/war/Roamers`,
tested by `RoamGameTests`. Saved in `primordia_roamers`. Fights nobody sees go by the shared `core/civ/war/UnseenFight`. The server
setting `roamingParties` turns it all off. None of the numbers is playtested.

How Bannerlord does it, as far as we follow it: every option a party has gets a score in one list and the best wins; what it is doing
already counts for more, so it doesn't dither; distance lowers every score; needs come before wishes; lords spread out; nobody chases
what they can't catch; robbers come by night, prey on the weak, keep clear of lords and go back to their hideout with what they took.

## A party is a note

A party is a record with a roster of stacks (`docs/squads.md`), a place and a purpose. It walks its way every 2 seconds whether or not
anyone is there. Bodies, a banner bearer and a short column, stand only within 112 blocks of a player and are put away beyond 136, and
are drawn from as far (other creatures only to 64), so that a party is seen coming. They never come into the world before a player's
eyes: nearer than 96 blocks they walk up from behind a hill or a wall up to 64 blocks off, never from inside a city or a town, or wait
until the player looks away (`Roamers.unseen`). They are never saved, and nobody can hurt them yet but a player in Creative, who can strike down whoever bears the banner (`Roamers.struckDown`). With nobody on the server nothing moves.

- At most **24** parties in a world besides caravans: **one lord** for each city, the one home longest first, up to 12 of a civilization, and **2 bands**
  of robbers. At most one sets out every 10 seconds.
- A lord has 15 + 15 for each level of their city troops, 30 more for a ruler, so 30 to 120, mostly of the lowest tier. They are the
  lord's own, not taken from the city's garrison. That is what a lord has who was never out. Later ones set out with what came home (see "A stop").
- Only cities whose people walk on dry land send a lord: water, underground and air cities have none yet.
- Parties keep to a road where one leads their way, walk straight where none does, and go round every town's land.

- **Carts** of a city's tribes (`Kind.CART`, `Goal.DELIVER`, `TribeCarts`) are parties too, moved by the same steps, and don't count towards the most there may be.
  Robbers and enemy lords stop them as they stop traders. What they carry and what a stopped one costs: "On the road" in `docs/villages.md`.

## What a lord does

Every 10 seconds, and whenever they arrive, a lord scores everything they could do (`Roamers.wants`, `RoamRules`). Each score falls with
distance, halved at the usual gap between neighbouring cities in that world (each city's way to its nearest, on average, held
between 150 and 1,500 blocks), and what they are about already counts 1.3 times.

| Purpose | When | Worth |
| --- | --- | --- |
| Food | No food left: 12. One day left: 6. A lord carries 10 days and eats at dawn; with none, one troop leaves each dawn. Something to sell adds 2, and a quarter of them hurt 3 | highest |
| Troops | Under a quarter of their full number: 11. Under half: 8. Under three quarters: 4. Under nine tenths: 1. A tribe's camp counts for half | |
| Defend | Raiders are on the road to a city of their ruler's and the lord can be there before them: 4.5 for the ruler's own city, else 3.5, times the lord's strength over the raiders' (up to 2) | |
| Hunt | Robbers were seen on a road of their ruler's within a day, and the lord is 1.5 times as strong: 10 while they are in sight, else 5 and less the staler the sighting; down to half if the lord is slower than they run. Given up after 90 seconds of chasing | |
| Escort | Their city's traders are out on a road that had trouble in the last 2 days: 3.5 | |
| Garrison | A city of their ruler's has far fewer troops than it should and the lord more than half of theirs: up to 8 for an empty one, falling fast with each troop that is there (`LordSiegeRules.leave`). They leave a fair share, at least 8 stay with them | |
| Home | Under two fifths of their full number fit: 4 to 6, more the fewer there are, however far it is. After 30 days out: 5, and 1 more each day | |
| Patrol | Always: 1, plus 0.5 for each day since the road was last walked (up to 4), plus 1 if it had trouble. Halved for each other lord walking it already | lowest |

- A lord's roads are those to the other cities of their ruler and to the city theirs trades with, within 1,500 blocks. A city with
  neither keeps the way to its nearest neighbour. A road counts as walked when its far end is reached.
- For food or troops a lord makes a stop (below). Home, they go in. Their city sends nobody for a day after.
- A lord who sees robbers (64 blocks) thinks again at that step, not at the next look, so nobody walks past them: only hunger and a
  city to defend come first. Robbers a lord sees are known to every lord. A lord who comes within 12 blocks of robbers and dares (`UnseenFight`)
  fights them, each side counting its friends within 36 blocks (whole within 12, the robbers' at nine tenths): robbers who lose, or of whom fewer than 4 are left, are gone, and the towns that know the lord's city hear of it.
- **Raiders.** When a city's raiders (`docs/rivals-act.md`) arrive and a lord of the victim's ruler stands within 80 blocks of its
  wall, they have to get past that lord first. Beaten, they take nothing, and the towns that know the city hear of it.

In a war a lord also hunts enemy lords, raids or besieges enemy cities and runs home from the stronger: `docs/wars.md`.

## A stop

`core/civ/roam/StopRules` and `Pack`, `neoforge/civ/war/Stops`; tested by `RoamTests` and `RoamGameTests`. A party goes into a city for a minute, for food or troops, or in passing if it needs
anything. One place does this for a party once a day, and none under siege does.

- **Where:** cities of their own side, and any city at peace that trades with theirs, which sells food and buys but gives no troops. A castle only sees to the hurt.
- **Money.** A lord sets out with 200 and 10 for each troop. Their city brings them 100 a dawn for each of its levels.
- **Selling.** The crates and captives they carry go to the city for its market's prices and the usual ransom, out of half the keeper's purse. Captives of its own serve it again.
- **Food** is bought off the city's market, the cheapest first, and the price moves as for anyone. A crate feeds 100 troops for a dawn. They take only what the
  city's own people don't need (`Markets.forArmies`), and a city with less than 5 days of food for its people sells them none. On their own side a lord without money takes it on their ruler's word.
- **The hurt** are a day nearer to being well.
- **Troops** come from the same places a player hires from (`docs/squads.md`), for the same price: up to 5 bands of 3 in a city, one at the camp of each tribe on their side. The first place of each voice is left.
- **At home** food costs nothing, their purse is filled up to what they set out with, and levies join for nothing until there are 30. So nobody is beaten for good.
- **While they rest** all of this happens each dawn. They set out again with who is there then, not with a new army.

**Fights nobody sees** leave some of the fallen hurt for 2 days (`WoundTuning`). The winner takes half of the beaten side's hurt along as captives, one for every 2 troops at most, with all the goods and money
they carried. A raided tribe's goods travel with the lord too.

**A town's army that beats a lord** has what he carried as well (`FieldLedger.carried`, asked by `AfterBattle.won`; docs/loot.md): his money
is counted with the loot, his goods lie on the won field for the leader to choose from, and those he held are free and may come along to serve.

**Measured** (`docs/realm-bench.md`, 30 days with 52 lords). Six runs with stops beside six without: 7.2 places taken by lords against 8.7, 5% fewer troops at the end (8275 against 8697), and as
much hunger (16 days of a hungry city a run against 17). Lords' choices aren't seeded, and places taken went from 3 to 17 between runs of the same game. In five earlier runs, before lords sized up
whoever they meet, one beaten down to 45% was back at 75% after 3.1 days on average (85 cases). Not playtested.

Not here yet: what a lord carries goes to nobody when a player beats them.

## Speaking to a lord

Right-click a lord's bearer and the talk opens: the screen a city's chief has, with the lord standing where they stood on the road.
The rules are `LordMeetings`; the words about war and peace are `WarTalk`, which the chief at the bell uses too.

**First the two bodies speak.** A lord on the road is greeted as a governor is, with Call, Dance, Flare, Glow or nothing
([city-dealings.md](city-dealings.md#before-a-talk)): once for each lord in each 3-day window, for Standing +3, +1, 0 or -3. Not when the lord came after you and waits for an answer.

- **Anyone** can ask what they are about. The answer is their purpose in a sentence.
- **A ruler** (the lord of a side's seat) speaks for their side. With them a town's leader can do on the road what they can do at
  the bell: ask for peace, accept or refuse a peace that is offered, buy peace for a daily sum, pay the rest of such a peace off,
  buy a taken town back, and at peace declare war. Any other lord says that war and peace are for the ruler.
- **In a war** a player who has an army with them can **Fight**, **Send their troops** to fight without them (settled at once,
  `SentTroops`), or **Tell them to go home**. They go home without a fight only
  before an army three times as strong, and a martial city's lord never does (`MeetingRules.yields`, as for a city's army).
  Leaving the screen is turning away, unless the lord would come after them (below).
- **At peace**, a lord sits down at the bargaining table for their city as its chief does (`Bargains`), when the chief would. In war
  or peace a lord buys the captives a player's army has with it, at their city's price (`Ransoms`).

While they are spoken to the party stands still, for up to 30 seconds after each word and 90 seconds in all. After that it listens as
it walks, for five minutes, so that nobody can talk a lord out of a siege or a raid.

**The fight** is a real one, the same as against a city's army: on a battlefield if either side has more than eight, where they stand
if both are few. Every troop of the party who can fight comes. Lords of the same ruler within 24 blocks stand with them, and all their
troops come too, in the look of the lord spoken to. Who falls is written to their own party as they fall; a player's captives and
loot are what any field battle gives. When it is over:

- Whoever of theirs is dead counts for the war's tally, as a lord's dead at a town do.
- **Beaten**, each lord's leader may have gone down, and may die if the world lets leaders fall (`Leaders.fought`, docs/leaders.md).
  A party with fewer than six left, or whose leader went down, is off the roads and its city sends nobody for a day. Any other
  walks home and stays on that road.
- **If they win**, they go on with what they were about.

A lord whose troops are inside the player's own town can't be fought on the road: they are fought there.

### Challenging a lord

A player who belongs to a town can challenge a lord met on the road at their people's contest ([championships.md](championships.md#the-contest)). Rules: `TrialRules.answers`; in the world: `civ/field/LordDuels`, tested by `ContestKindGameTests`.

- A pack, a herd, a tank, a wing and a school have their own contest. Hidden hunters and burrowers fight. Scroungers can't be challenged.
- **The page says before you ask** whether they will. They always do for a champion of their people. Otherwise they do if their city doesn't think ill of the town, or if they are Martial. A lord who was challenged by anybody in the last 5 days says no to all.
- Not one who is with an army, at a siege, beaten and on the way home, in hiding or held. Not within 64 blocks of a place under siege, nor by a player in an assault. A challenge settles a meeting on the road and nothing else.
- It is one against one, in a colosseum of its own, by the contest's rules. The lord is of grade 5, as their body shapes it, as in a championship. There are no classes. It counts toward the fights a server holds at once. If there is no room, the challenge isn't used up.
- **If you win**, the meeting is over. Their party leaves you and your town's parties alone for 3 days, unless your town attacks it. Their city thinks 5 better of the town. The town's first win over each lord gives 8 Influence with their city. They are easier to win over too ([winning-a-lord-over.md](winning-a-lord-over.md)).
- **If you lose**, or leave, their city thinks 3 worse of the town. You are back before them with no more health than you came with, and the meeting goes on as it was.
- Nobody dies, nobody is taken captive and there is no loot.

Lords who storm your own town are no meeting on the road, and the 3 days don't hold them off. Numbers: the `contests` part of `civ_tuning.json`. Kept in `primordia_won_over`, who beat whom in the town's progress with the city.

### Whom a lord goes for, and whom they run from

At war, a lord weighs everybody they meet within 72 blocks (less or more by the hour if theirs is a people of the night or of dusk, and by how large a player's body is: [scouting](scouting.md#who-notices-you)) at every step (`Roamers.weigh`), by the rules Bannerlord's lords go by and a player's
captains here too (`PartyWits`, `docs/heroes.md`): enemy lords and players' armies alike, each with the friends beside it. This comes before
the plan of the "What a lord does" table, which they take up again afterwards.

- **They go for** one they can beat and catch, a bold city's lord a little sooner and a mild one's a little later (`PartyWits.nerve`).
- **They run** from one who would beat them: to the nearest city or castle of their side that isn't besieged, or to a friend on the road who is stronger
  than that enemy. Behind a wall they stay a while, and then go on with what they were about.
- **They don't turn aside** when hungry, on the way home, for food or for troops, in an army, or at a siege or a raid, and hardly on the way to defend a place. They still run.
- **A chase ends after 90 seconds.** That lord then leaves that enemy alone for five minutes.

For a player's army there is more (`Roamers.mayHunt`, `LordMeetings.Army`):

- It counts with its captains, on the same measure as a lord's troops. Under a roof, in a talk or in a fight nobody comes after it.
- One lord hunts it at a time, with those beside them.
- A lord begins only within one usual gap of a city or castle of their side, and never within 128 blocks of the army's own Hall (`RoamRules.HALL`).
- Whoever is not at war with that town leaves it alone. A town with nobody on has no army out, so it is never hunted.

**A lord comes after a player** (`LordMeetings.look`). A lord who goes for a player's army calls out to it within 40 blocks, under the open sky. The talk opens by itself and the party waits 30 seconds for an answer, then attacks. The player can:

- **Fight**, or **Send their troops**.
- **Pay for safe passage** from their own purse: 7.5% of it against an equal party, up to 37.5% against one far stronger, 50 at the
  least (`MeetingRules.passage`; Bannerlord's 5% plus up to 20%, half as much again for a lord). No lord of that side comes after
  that player again for a day. The town's fund is not touched.
- **Turn away**, if their army is faster. Getting 72 blocks off does the same.

After any of these that party leaves that player alone for five minutes.

The lord fights on a battlefield in person: `docs/leaders.md`, "On the field".

Not built yet: winning a lord over, serving a ruler, and taking a beaten leader captive.

## Speaking to robbers

Right-click a robber band's bearer and the same talk opens (`LordMeetings`). Alone, a player hears what they are about and can
**Fight** them by themselves (below). With an army along, whatever the town's wars:

- **Fight** or **Send your troops**: as against a lord. Beaten robbers are gone from the road, and nobody looks for them any more.
- **Give yourselves up.** By chance, the likelier the weaker they are beside the army: even odds at a tenth of its strength, almost
  never past a quarter, never when they are as strong (`MeetingRules.gives`, Bannerlord's sum for bandits). If they do, all of them
  are down unhurt: the army takes captives and loot as after a won fight (`SentTroops.yielded`), with what they carried off as the goods.
- **Pay, and we leave you be.** The same chance with even odds at a fifth. They pay 15 for each of them, which is ours: Bannerlord's
  robbers pay a share of a purse, and ours have none. Whoever took it can't fight them, send troops or ask again for a day.

A no to either ends the asking for five minutes.

### Robbers come after a player

Each step a band weighs the players near it as a lord weighs his enemies (`Roamers.wary` on `PartyWits`, with the same sight and
the same ninety seconds on a chase, after which it leaves that player be for five minutes). A player with an army counts as the
army; one alone counts as themselves: their health, stretched by their armour, times their blow with what they hold
(`MeetingRules.alone`). The band goes for one it would dare to fight who is within 96 blocks of where it hides, and runs from a
stronger one who is near. It begins on nobody under a roof, in Creative, within 128 blocks of their own Hall, or whom it has
fought or been paid by lately. A lord near by and crates to carry home still come first.

Beaten beside a caravan or a cart, whoever they were a danger to thanks the player: `docs/thanks.md`.

Within 40 blocks it calls out and the talk opens with what it wants: **Pay them**, an eighth of what a lord's safe passage would
cost and 10 at least (`MeetingRules.toll`), after which that band leaves the player be for a day; **Fight**; or **Send your
troops**. No answer in thirty seconds and they attack.

One with no army fights them alone where they stand (`SmallFight` with nobody on the player's side). If the player dies the
robbers take a tenth of their purse (ours: Bannerlord takes a share of the party's gold and makes its leader a prisoner, which
we leave out). If the player gets 80 blocks away it is nobody's fight. If enough robbers fall they scatter; a player alone takes
no captives or loot.

## What robbers do

- They come only by night, a 1 in 4 chance every 10 seconds while there is room, to a trade road no lord has walked today and none
  walks now: any road a caravan is on just then, or else one from a city to the one it trades with (`Roamers.tradersRoads`). They are 4 to 8 levies of the nearest free tribe within 1,500 blocks that belongs to no city (`docs/villages.md`), or outcasts of the city itself.
- They hide beside the middle of the road and **wait**. Traders within 96 blocks with no lord within 48 of them: they **go for them**,
  take the day's load (`docs/city-markets.md`; nothing is left on the road, the city that waited goes without, the trader is off the
  road until tomorrow) and **carry it** back at three quarters of their pace. The crates stay in the hideout, and the band is off the road.
- They leave alone traders bound for a city a town holds while nobody of that town is on.
- The nearest city is less safe for each robbery and safer for each band beaten: `docs/city-safety.md`.
- A stronger lord within 64 blocks: they **run**, a tenth faster than they walk.
- A band that has taken nothing is gone after a day, and so is one driven more than 220 blocks from its hideout.

## Town patrols

Troops of a large city who keep the land round it (`Kind.GUARDS`, `core/civ/roam/PatrolRules`, `neoforge/civ/war/TownPatrols`).

- Cities of **level 4 and 5** send one, by day, the least safe first (`docs/city-safety.md`): at most **2** in a world, 8 to 12 strong; **15** in a conquest, 15 to 25
  strong. The less safe the city, the more go. They don't count towards the parties there may be.
- They are the least trained of the city's **garrison**, which keeps at least three quarters of what it is by itself, and they go back into it. Meanwhile nobody takes their places, and they count for the city's safety as if they stood on its walls. Whoever falls is lost to it.
- A patrol stays within half the usual gap between cities, 120 to 400 blocks, of its city. It goes from one of the city's villages, or a spot on a road, to another, whichever comes.
- Whoever is near comes first, by the rules lords go by (`PartyWits`), a little bolder: robbers it can beat it goes for, and from an enemy lord who would beat it it runs to a
  city of its side's. Then a village of the city's that a lord is raiding, if patrol, villagers and the lords on the way would dare to face them. Then robbers somebody saw in its land.
- Robbers it meets it fights as a lord does. It counts as a friend to lords of its side beside it, and caravans feel safe near one.
- After 2 days, or with half of its least number left or a third hurt, it goes **home**. The next sets out after a day.
- Robbers run from one and keep off traders beside it, as with a lord. It carries nothing and goes 1.3 times as fast as others of its size, so it catches some of them. Lords don't go out of their way for one. A player can't fight one or speak to it. A town of players has none.

## Hideouts

A hideout is where bands come from. Rules: `core/civ/roam/Hideout` and `HideoutRules`. The record and the camp: `neoforge/civ/war/Hideouts`, saved in
`primordia_hideouts`. The attack: `neoforge/civ/field/HideoutRaid`, a `SmallFight` with a chief. Tested by `RoamTests`, `RoamGameTests` and `GarrisonGameTests`.

- The first band on a road makes one where it hides, beside the road's middle third. Later bands of that road come from it. There are as many as there may be
  bands: 2 in a world, 15 in a conquest. One is left after 8 days, or when a city of its road is gone.
- **Who stays at home:** 6 and 2 more for each level of the city they rob, none above Veteran, and a chief: a Veteran, an Elite from level 3, a Champion at
  level 5. A band that is there fights beside them. Two join each dawn for those who fell.
- **Seen** by scouts from afar (`docs/scouting.md`), and by anybody of a town within 40 blocks. It stays on the Atlas of whoever saw it, in the save too.
- **The camp** is block displays, as a siege camp's frames are: nothing is placed, and nothing is saved. A barrel stands for every 3 crates.
- **The attack.** Right-click one of them with a party beside you. Only the best 10 go in (Bannerlord's number), and companions fight along, and so do friends who strike a robber (`docs/battlefields.md`, "Friends"). The robbers fight to
  the last. The chief comes last with up to 3 others, and nobody fights while they offer to fight the player alone (20 seconds, then everybody fights). Then only
  the two can hurt each other, and the chief has 2.5 times the health and strikes 1.5 times as hard (3 and 1.75 times at level 5; sums, not playtested). The offer shows both healths. If the chief falls the others give themselves up. A player the chief beats is left at a quarter of their health, and the fight is lost.
- **Send your troops** has the ten go in without the player (`SentTroops`, `docs/battlefields.md`). The button says how it would go, with the band that is there. They count for what they are worth of the party.
- **When it falls:** loot and captives as after any won fight, the stolen crates on the ground, 50 credits for each who stays at home to the town's fund,
  5 relation with both cities of the road, the band that is out gone too, and no robbers on that road for 5 days.

Deserters of a beaten army rob a road too, and have no hideout: `docs/deserters.md`.

Not as in Bannerlord: it can be attacked by day too, robbers don't move between hideouts, and lords don't look for them.

## Caravans

A city's caravan carries goods to wherever they pay best (`CaravanRules`, `neoforge/civ/rival/Caravans`, tested by `CaravanTests`). It follows Bannerlord's own sums.

- At most **6** in a world, one for each city, Merchant cities first. Cities a town holds have them too. One that is lost is made up for with a 75% chance each dawn.
- It sets out with 2,000 and room for 12 crates, and 4 guards and 1 more for each level of its city.
- **Where to.** As it leaves a city it scores every other: what its goods would bring there over the average of all cities, plus the bargains it could buy,
  over the days to get there. Its home counts for more the longer it has been away, and a city its own trades with counts twice. It never goes to a city that is besieged, or that is at war with
  its own or refuses its trade. On the road it keeps to its choice, unless that city would no longer let it in.
- **In a city** it sells what is dear there, stays about 3 hours, buys up to five goods that are cheap, and leaves. Each dawn its owner takes a fifth of what it has over 2,000.
- **Robbers** go for it only if they are the stronger, and its guards fight. When they come for it, it turns for the nearest city that isn't beyond them,
  as a weaker party does in Bannerlord (`PartyWits`), and goes on once they are gone. Those who lie in wait it doesn't see. In 30 days of a conquest they arrive 3,856 times, 94% of what they did with no robbers about, and 19 are taken.
- **It is a party** (`CartGuards`). Its master rides the cart under a flag with the count of all its guards, as a lord's bearer has, and up
  to four of the guards walk beside the cart, two on either side of its way. They are the caravan's own roster, which robbers and lords
  weigh; the bodies only show it, and nothing can hurt them. Bannerlord's caravans have 30 to 50 beside lords' parties of a hundred and
  more; ours have 5 to 9 beside lords' parties of our size.
- **Speaking to it.** Right-click its master or a guard and the talk opens (`LordMeetings.caravan`): where it is going and how many guard
  it. **Attack the caravan** and its guards fight as a lord's party does, also against a player alone; beaten, it is taken. **Hand over
  your goods** and **Pay to go on** work by chance, the likelier the weaker it is beside the army: even odds at three tenths and at about
  half of the army's strength, never when it is as strong (`MeetingRules.CARAVAN_SURRENDERS`, `CARAVAN_BRIBES`, Bannerlord's sums). It
  pays a twentieth of its money and goods, 2,000 at most, and is then left be for a day; a no ends the asking for five minutes. A
  caravan that is taken is as one whose cart was stopped (`RivalRoads.take`): its crates lie on the road and the two cities think less
  of the town. Ours: this works at peace too, at that price, where Bannerlord lets only enemies be attacked. A player's own caravan,
  or another player's, only says what it is about. Trading with a caravan is not built.
- **Players** see it as a trade cart (`RivalRoads`), whose crew say where they are going. Stop the cart and its crates lie on the road, its city thinks 40 less of the town and the city it was going to 20 less.
- A caravan of a town with nobody on waits where it is, and nobody can touch it.
- **Its cart keeps out of ditches** (`RoadDriver`). Where the straight way to its place is over a drop, a wall or water it plans a way round
  over the ground as parties on foot do (`WayPlan`), and waits rather than drive in. It is put down on firm ground only, there or a little
  further on (`RoadDriver.firm`). One that falls into a ravine, under a roof or into water all the same is put back up after 15 seconds
  held up, whoever looks on; otherwise a cart is moved only out of sight, as before.

Ours, not Bannerlord's: it leaves half of a keeper's purse for players; its money isn't lost to whoever stops it, only its goods; the gap between two cities counts as 0.6 days however long it takes here,
and each day away from home as 3, as trips are about that much shorter; its guards aren't paid; only the city its own trades with counts twice, not every city of a friendly civilization;
it goes round no road for fear of robbers; and how safe a city is doesn't count yet (at most a twentieth there).

## Whose body carries it

A caravan is as good as the bodies that walk with it (`core/civ/roam/CaravanBody`, `Caravans.body`): a player's has their town's Worker body, a city's the body of its people. Each is a share of the usual, and the usual is the middle one of the peoples cities have.

| | Goes by | From, to |
| --- | --- | --- |
| Crates | health and defence | 0.75 to 1.35 |
| Pace | speed | 0.85 to 1.2 |
| How strong robbers take it for | attack and defence; 1.3 if it can frighten | 0.8 to 1.2, or 1.3 |
| How far off robbers notice it | half for a quiet body, 0.75 for a small one | 0.5 to 1 |

Robbers only choose by looks: once they attack, its guards fight as they always did. The crew and guards of a player's caravan look like their Workers. The market keeper says what the body does before the player buys one.
A tribe's own trade carts are as before.

The cart shows its load (`PeopleCraft.Load`): an empty bed with no crates, a small crate up to a third of its room, a crate up to two thirds, stacked crates above that and a great crate when it is full.
It changes where the caravan trades, also while somebody looks. A player's caravan drives a cart built round their Workers' body. Carts that only go to and fro always have one crate.

## A player's caravan

`neoforge/civ/rival/PlayerCaravans`, on `CaravanRules`. Bought from a market keeper with a free hero beside the player, who leads it (`Duty.Kind.CARAVAN`, [heroes](heroes.md)). It picks its road and trades by the same sums as
a city's, and is a trade cart like theirs. The limit is the player's heroes; the 6 of the world count cities' only. All money is a fifth of Bannerlord's.

| | Small | Large |
| --- | --- | --- |
| Price, which is what it sets out with | 3,000 | 4,500 |
| Guards from a city of level 2 | 9 | 15 |
| Room, in crates, for the usual body | 12 | 20 |

- **Each dawn** its owner gets a tenth of what it has over 2,000, for both sizes, and it pays its guards. Under 1,000 the owner's purse fills it up to that, but only while the owner is on: a townmate who plays draws nothing from it. What it pays teaches its hero Trading and counts for the owner's
  trade rank, once it has more than the owner's own money that is still in it (`Own`). So buying one and calling it in again teaches nothing.
- **Wages** are a fifth of Bannerlord's for each guard, about 12 a day for a small one. Armies here cost three times Bannerlord's (`armyCost`); a caravan's guards don't, or no caravan would earn its keep.
- **Where it goes:** home is the city it was bought in. A city of a land the owner's town has a trade agreement with counts twice (`docs/trade-agreements.md`). It keeps out of cities that are besieged, hostile, have stopped their trade, or are at war with the town.
- **Beaten**, all it has is gone and its hero is hurt for a day, as any who is beaten. No city blames anybody for it.
- **Called in** from its hero's page, it goes to the nearest city, one of the town's own first, sells all it has at the market's prices and gives everything to its owner. Bannerlord gives nothing back; that is ours. So is ending it when its
  hero is taken out of Storage, where Bannerlord gives a day to send another.
- **What it brings**, from a sum over five cities and 200 days, wages paid: about 140 a day for the only caravan in the world, 40 beside two others and 15 to 20 beside five. A large one brings about 10 more.
- Not here yet: moving its home, and keeping it out of a civilization's cities. Its hero's own Trading doesn't lower a keeper's cut for it.

## Multiplayer, saves and cost

- Everything is the world's, not a player's: one file, the same parties for everybody. Messages go to the towns that know the city.
- `primordia_roamers` (version 1) holds the parties, when each city's lord last came home, the trouble reports and when each road was
  last walked. It touches no other file. Rival cities, garrisons and armies are read, never written.
- The way by road is worked out a stretch of 24 blocks at a time and kept until it is walked (`Roamers.leg`): looking at every road at every step took ticks over 10 ms once civilizations had paved theirs.
- One pass over at most 24 parties (90 in a conquest) every 2 seconds, each looking at the others, the parties on the roads and its city's few roads.
  Bodies: at most 5 for each party near a player. Eight parties at once, 40 bodies on the move 66 to 110 blocks off, cost the server
  2.2 ms a tick of its 50 and a frame 5.4 ms with no graphics card at all (`-Pshots=lords`, build machine).
- `primordia_hideouts` (version 1) holds the hideouts, the roads that are quiet after one fell, and the last day looked at.
- A party, a stack or a report that can't be read is left out alone, and the file is backed up first. A body is never saved; one
  that was, by a crash, is dropped when it loads (`Armies`).
- **Ground** (`Footing`, `Headway`, `ArmyWalk`). The game's height for a column is the floor of a ravine or an open cave. So nobody comes into the
  world, or is helped along, in a hole with sheer walls, on a cliff or on water while firm ground is near, and robbers in view who run pick a way without a drop.
  One that stands still for 6 seconds or gets no nearer for 30 is stuck: it is put on firm ground 12 to 64 blocks on, or beside the hole, once no
  player sees it go or come; after 5 minutes in plain sight it goes anyway, as carts do. A player's own army doesn't wait.
  A party keeps together: the leader waits for a soldier more than 16 blocks behind, one who can't follow is put beside them, and a stuck leader takes all of them along. None of it
  happens while a player sees any of those it moves. Bodies aren't saved, so parties stuck in old worlds come right by themselves.
- **Ledges** (`ArmyWalk.way`, `CreatureEntity.setScrambles`). The way is planned over ledges up to three blocks high, and a body walks up one. In the 0.49.0
  playtest a ruler on his way to a raid stood below the banks of a badlands river. So where a body can't get to its next point on its feet, a way
  that climbs ledges of two and three blocks is looked for, and it climbs them as a spider does, out of the water too, whoever looks on. A
  player's own troops don't: they are put on at once.
  A ledge is climbed only with open space over it, and one whose head meets a roof, or who hangs for 3 seconds, lets go and looks again from the ground.
  It climbs straight up, not along the wall. While it is on the march only `ArmyWalk` says where it walks (`CreatureEntity.onTheMarch`): a creature's own way
  home led parties straight through a cave.
- **Above ground** (`ArmyWalk.go`, `ArmyWalk.under`). The way is planned over the open ground, but each stretch of it is walked with
  Minecraft's own path finding, which takes a cave or a tunnel when that is the flatter way: in the 0.44.0 playtest a ruler on his way to a raid
  stood in a cleft. A spot is under ground when it lies 3 or more below the open ground there with rock or earth overhead (a branch, a gate's
  arch or a built roof don't count). A path that leads through such a spot is not taken: one 45 or 90 degrees to a side that keeps up is, and
  with none the party stands, which is being stuck, and is helped on as above. One that is under ground walks to the nearest open ground it
  can reach within 16 blocks. A player's own troops follow them down wherever they go.
- **The way** (`Trails`, `WayPlan`). The long way counts a block of road as 0.6 of one of open country, so a party goes a little aside for a road
  and from one road to the next. In view it plans 64 blocks of ground at a time, round walls, drops and water, a road counting half, and plans the next
  stretch before this one ends. One party plans in any tick. Cities' armies and players' parties on their way home or under a captain walk the same way.
  A block of water counts as 1.6 of dry land: a wide river is swum unless a ford or a bridge is near. Everybody in a party swims 3 blocks a second
  (a land animal by itself makes half a block), and a leader who has to wait for someone gets out of the water first.
  Carts keep to the long way too, but drive round what is in front of them as before (`RoadDriver`).
- Nobody who belongs to a city or a town hunts animals, though they count as wild: leaders, soldiers, robbers and armies alike.
- **In and out of a city** (`Gateway`). A lord's party in view goes in by the nearest gate it can walk through, or the edge of a village without a wall, and
  through the nearest house door, one after the other; it comes out the same way. The record is where the party is, so it counts as home
  meanwhile, and one that sets out waits before the gate until all are there. A city under siege, or one that isn't built or loaded, has no such way: there the bodies
  come and go at once. So do those that can't get through in 2 minutes, once nobody sees them, and after 5 anyway. Robbers and carts don't use it.
- On the game test server nobody sets out by themselves; a test sends its own (`Roamers.forTestsLord`, `forTestsBand`, `forTestsCaravan`, `forTestsPatrol`).

Test menu: **Lords and robbers on the roads**, or `/primordia test roam <lord|robbers|patrol|caravan>`.

## Against Bannerlord

Compared with the original's rules on 27 December 2026 (`bannerlord-rules/checks/pr-909-roaming-parties.md` in the project files).
On purpose: a plan every 10 seconds, not every 5 minutes; lords look for robbers and escort traders, to have something to do before
there is war; 10 days of food (Bannerlord's 30, for sieges a quarter as long). Until 28 December 2026 lords went home after 4 days and each civilization had 2 out at most. Now every city's lord may be out, and need ends a tour; robbers wait by one road.
Town patrols are fewer and smaller than Bannerlord's on the Civilization stage (2 of 5 to 8, not one for each town of 15 to 25), come out of the garrison, and only cities of level 4 and 5 send them.
Whom lords go for and run from is Bannerlord's since 28 December 2026. Ours are the 90 seconds, the 128 blocks round a Hall, one hunter for an army, and hunting only near
their own land. Still to follow: captains' parties that march without their player, which lords don't size up yet; and recruits taken from the
city's own offers and garrison, which is the gate for letting players fight, capture or loot a lord.

A side that gave up a siege begins none at that city for a day (`LordSiegeRules.AGAIN`, ours and not Bannerlord's). Without it a lord between two
cities went to and fro, and 295 sieges were lifted in 30 days of the full map. Now 67 are, and as many places change hands.
