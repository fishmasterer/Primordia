# Sieges

Winning a rival city by Force. The rules are in `core/civ/war/AssaultRules` and `CampWork`, with what every siege shares in `SiegeRules`,
`GuardRules` and `EngineRules`, tested by `./gradlew civTests`. The world side is `neoforge/civ/war`: `Sieges` runs a siege, `Storm` the
assault, `SiegeCamp` the camp, `SiegeLadders` the ladders. Game tests: `SiegeGameTests`. Numbers: `civ_tuning.json`, section `sieges`.

This is a siege on a rival city no other town holds. Raids on your town and wars between towns (`docs/player-wars.md`) keep the older
rules: they are fought at night, a gate has a meter that fills with time, and the square is held until a meter is full. `Storm.on` says which.

## The road to a city

1. **Declare.** Plant a War Banner by day within 64 blocks of a gate.
2. **Camp.** Build ladders and engines, and duel with the city's own.
3. **Assault.** The leader or a steward sounds it at the banner, day or night. It lasts 15 minutes.
4. **The wall.** Beat a gate down, climb over, or ride a siege tower to the winch.
5. **The square.** Three waves hold it.
6. **The chief.** It makes its last stand by the bell (`docs/rival-chiefs.md`). Beat it, hold the bell rope for 5 seconds, and the city joins as Occupied.

If time runs out the siege goes back to camp. Half of what was won in the square is kept, and so is all the damage to the gates. Once
the chief is out, the assault goes on for 5 minutes more while one of you stays in the city. If the banner is broken the siege is over.

## The camp

Use the War Banner. The camp has four plots. Each holds one thing the leader or a steward orders, one war vehicle from your
blueprints, or one you brought.

| Order | From the town's stockpile | From whoever orders it | Time |
| --- | --- | --- | --- |
| Ladders (2) | 10 materials | nothing | 1 minute |
| Ram | 36 | 8 iron, 12 sticks | 3 minutes |
| Siege tower | 76 | 10 iron, 4 sticks, 8 ladders | 5 minutes |
| Catapult | 36 | 12 sticks, 8 redstone, 6 string | 4 minutes |

- An engine costs what it does at a Vehicle Workshop, with its wood taken from the stockpile. It needs a Workshop, paid upkeep and room
  under the town's vehicle limit. Ladders need none of that.
- Work on an order goes on only while a member of the town is within 32 blocks. A blueprint is assembled as before, with nobody near.
- A frame grows on each plot. The city's engines shoot at it when they have no vehicle to aim at; each hit costs a quarter of the work.
- The assault can be sounded once ladders or a vehicle are ready, or after 2 minutes of camp to go on foot.
- If the siege is called off, what was unfinished is paid back.

## The assault

What used to come at dusk comes at the signal: the alarm, people going indoors, a Martial city's sally at your banner, relief from the
city's allies after 4 minutes, and the war wagon.

### Gates

| What | Number |
| --- | --- |
| Health of a palisade gate, a stone gate | 200, 400 |
| A ram at it | 20 every 2 seconds |
| A catapult's stone on it | 40, once the engines standing over it are knocked out |
| A blow from you or a companion | a quarter of its damage |
| The winch inside | opens it in 10 seconds, whatever its health |

The bar at the top shows the weakest gate. Its bars crack as it weakens. A gate that was beaten down stays down in the next assault;
one opened at the winch is shut again. A Builder city's inner gates have the health of a stone gate too, but only blows count there,
and they are whole again for each assault.

### Ladders

Use a ladder on the outer face of the wall, away from gates and towers. It goes up to the top, only through air. A guard on the wall
within 24 blocks comes for it and, from 3 blocks, pushes it off in 8 seconds. Anyone at its top, or fighting that guard, stops it. A
ladder pushed off lies at the foot of the wall. Sneak-use one to take it down yourself. Companions don't climb.

The rungs are blocks. They are kept with the siege and taken away when the ladder falls, when the assault or the siege ends, and when
the world closes. A rung that no siege knows takes itself away within 3 seconds of its chunk ticking.

### The square

| Wave | Who | The siege's meter |
| --- | --- | --- |
| 1 | the guards posted in the square, a third of the garrison | 0 to 50% |
| 2 | those left from the wall and the gates, and the militia, under a captain | 50 to 75% |
| 3 | everyone left, and those who have not got up once yet, under another captain | 75 to 100% |

- The meter is the share of the waves beaten. A Merchant city offers to pay you off at half, and a Devout city rings its second bell at 75%.
- A **captain** has half as much health again, a gold name and a glow. A large body's blows count 1.5 times on one.
- Leave the square for 30 seconds and half of the wave's beaten get up. A crewed war vehicle there, or a catapult that sees it, prevents that.
- After a failed assault, as many of the square's guards as the kept share says are still laid up.
- Up close a defender fights as a wild creature does. It winds up every blow, uses the moves its parts give it, and only two at a time
  strike at one of you while the rest circle or go round behind. It gets out of the way of a companion's signature move, or braces for
  it, at most once in 8 seconds. Guards with a post stay at it: they never charge, lunge or pounce away.
- Those blows land less often than the old ones, so each does 1.4 times the species' own (`GuardRules.SIEGE_BLOW`), and none does a
  player more than 10 before armour. In test sieges of 2 minutes, besiegers who never dodge took about a fifth less damage than
  before, and guards stayed on their feet about a fifth longer.
- At most three guards go for one of you, and at most two engines aim at one person, as before.
- They carry no weapons: a guard on the wall shoots with its own parts, and one whose species can't holds its place as a Warden and strikes
  whoever comes up. Whoever gets close to one that shoots is struck too.

## The locked ground

From the banner going up until the siege ends, the city's ground and 24 blocks round it, at every height, stay as they were,
for the besiegers, for whoever holds the city and for anyone else (`core/civ/war/SiegeLock`, `neoforge/civ/war/SiegeGround`):

| What | Before this rule | Now |
| --- | --- | --- |
| Breaking and placing blocks, tools that change one, fire, bone meal | refused to outsiders on the city's own land only | refused to everyone, 24 blocks out too |
| Buckets, by hand | poured and filled anywhere: a claim never stopped them | refused. A claim refuses them too now, siege or not |
| Water and lava spreading, pistons | worked | nothing new flows, nothing is pushed |
| TNT, crystals, beds, anchors | went off, claimed blocks stood | don't go off. Other blasts leave every block standing |
| Elytra and a creature's own wings | flew over the wall | close at the edge; an elytra's fall outside the wall doesn't hurt |
| Balloons and planes | kept off the wall, but not the holder's own | can't enter the sky over the locked ground, whoever's they are; one inside may leave |
| A boring wagon | stopped at the city's land | stopped at the locked ground |
| Ender pearls, chorus fruit across the wall | crossed it | a pearl lands at the wall's foot on the side it came from, the fruit does nothing |
| Making a Wither, one that wanders in | worked, and it could fell the guards | can't be made; its blows don't touch the city's people |

Land someone else has claimed that reaches into those 24 blocks (a Nest, a Totem, an outpost, a town) stays theirs: whoever may build there
still may, and their water and pistons work. TNT and flight are stopped over it as well.

Walls and gates never broke before and don't now. The War Banner keeps its own rules, and what the siege itself puts up (ladders,
engines, gates) asks nobody. Doors, chests and bells work. Players in Creative are let be. A village has no wall, so a pearl works
there. A tribute siege of a town's Hall has no banner and no lock: that land is the defender's own.

## Where the numbers come from

Spore's cities are taken by vehicles alone, and have no gates, ladders or waves. The four plots, ladders and a gate with health follow
Mount & Blade II: Bannerlord. Every number here is ours, and none has been playtested.

## Saves

`SaveFormats.SIEGES` v2 gives each vehicle a camp was assembling a plot. A gate's meter was a share from 0 to 1 and still is, now of its
health, so an old siege keeps the same share. A siege saved in the middle of its night goes on as an assault with 15 minutes left.

## Not built yet

Breaches in the walls, a levy of citizens, and starving a city out or agreeing on terms.
