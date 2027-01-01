# How armies fight

Two armies on a [battlefield](battlefields.md) fight as armies, not as a crowd that each runs at the nearest enemy. The design is
"Field battles in Civilization" (https://claude.ai/artifact/KjBs5akL6wt41fKrqgrQiQ). It is pure code in `core/battle`, with no
Minecraft in it. **It moves nobody and deals no blows**: it says what each fighter wants, and whoever runs the battle does it.

```
Commander ── a Plan ──> GroupMind ── a Job, as an Order ──> Drill ── places ──> SoldierMind ──> Fighter: go, look, foe, shoots
   every 5 s              every 1/2 s                         the shape moves       every tick
```

| Piece | What it does |
|---|---|
| `Ground` | The battlefield as the AI reads it: height, water, wood, solid things, ways round. Making it takes a moment: do it off the server's thread |
| `Commander` | Scores the plans it knows, picks one, and says where the line stands and where each group's post is |
| `GroupMind` | Finds its group's own part in the plan: hold, help a neighbour, go round, pull back, chase |
| `Order` | What a group is told. A player's keys and the AI make the same ones, so the AI can do nothing a player can't |
| `Drill` | Carries an order out: moves the shape over the ground and gives each member a place in it |
| `SoldierMind` | Keeps one soldier in its place, picks whom to strike, and runs when its courage is gone |
| `Melee` | When a soldier winds up a blow, guards, or waits for an opening, and what comes of a blow |
| `Skill` | How well a soldier fights, by its tier |
| `Fear` | Each soldier's own courage, and who runs |
| `Sight` | What a side has seen: 96 blocks in the open, 48 through wood, nothing over a ridge. A sighting is kept for 20 seconds |
| `Blows` | What a body part does against another on a battlefield, for whoever deals the blows |

## Plans

The commander weighs as Mount & Blade II: Bannerlord's does, in our own words. Every 5 seconds it scores each plan it knows and takes the
best, the one in use counted 1.5 times. Nothing else keeps it at a plan. There is no luck in it. `BattleTuning` holds the figures, the `battles` section
of `civ_tuning.json`.

P is our power left beside theirs (each fighter by how many Levies one of its tier is a match for, `holds_2` to `holds_6`), and P0 the same when the battle began. Shares are parts of a side's
number: foot (line and shock), shots (on foot), riders, and those who shoot while they run. The first three are of all but the last.

| Plan | Who may | Score |
|---|---|---|
| Push together | both | foot x √P |
| Riders first | both | riders x √P |
| Wear them down | attacker | shots x (our shooters' share / theirs, 0.5 to 2) x √P |
| Take the hill | attacked | (foot + shots) x 1.1 x riders' term x nearness / √P |
| Wall and shoot | attacked | (foot + shots) x 1.2 x place x riders' term / √P |
| Stand in a ring | attacked | the smaller of foot and shots x 3 x place x riders' term / √P, if a ring goes round the shooters |
| Hold the crossing | attacked | (foot + the smaller of the two) x 1.3 x outnumbered (1/3 to 3) x place x riders' term / √P |
| All forward | both | the largest share (+ 0.33 when attacked) x 1.6 x the greater of: the share of all power that is gone x 2 (1.5 when attacked), and P x 0.25 (0.17) |
| Leave together | attacker | the largest share x P0 / P / 2 x 0.8 to 1.2 by riders x √P, at most 1 |

- **Riders' term:** (their share of fast ones / ours, 1 to 1.5) to the power of 1.5 x the larger of the two.
- **Place:** slope (to 1.5 at 60 degrees) x nearness (1 within 50 blocks, 0.7 at 150), and for each kind:
  - a line's: whether the line fits (to 0.67) x 1.3 when nobody can walk straight up to it x up to 1.5 for shooters who see over the line. In a wood riders and shooters count half.
  - a crossing: 0.67 to 1.5, the more the line fills it the better, and none it can't fill half of.
  - a ring's: x 1.5, on hills and hard ground only, where riders count half.

  They come from the ground's features. A place past half the way to the enemy is no good, and an army with nobody on foot waits nowhere.
- **Shot at.** The most that were under fire at once (hit in the last 10 seconds, with no shield) isn't forgotten, and the shot dead count too. Who was attacked may wait only while (how badly it is shot at / how badly they are) to the power of 3 x their shooters' share is 1.5 or less. Out-shoot a line on a hill and it comes down.
- **Two stages.** The second begins when the enemy is 5 seconds from the line at the enemy's own run, or the line charges, and lasts till they are 10 away. Riders first goes by its
  riders, 7 and 14. See Groups for what each offers.
- **Skill** is which plans a commander knows (`Plan.Nature`), by its city's level: 1 only All forward, as raiders and wild packs; from 2 Push together, Take the hill, Wall and shoot and Wear them down; from 4 all.
  Its troops are never better for it.

**Ours, and not Bannerlord's:** power goes by what our tests measure each tier to be worth. An army knows only what it has seen. City level
stands for the leader's skill, and a player's captains know every plan but leaving. No place to wait is further than 50 blocks from where the army formed up, since our
fields are small and nobody should have to look for them in a corner. An army that leaves runs from 25 blocks off its edge, not 75. The line stops while its shooters wear the enemy down, for a minute at most altogether, and a line stands
for its stragglers for 30 seconds at most before it goes on slowly.

## Groups

Twice a second a group weighs the jobs its plan offers it and does the best (`GroupMind`). The one it is at counts twice for its first 5 seconds, falling to 1.2 times at 10.

| Job | Worth |
|---|---|
| Walk up, hold | 1 |
| Charge | below |
| Guard the side, ride ahead (all riders in one body), go round (only a foe that is busy with somebody else and not turned this way) | 1.2 |
| Screen: before the line, and in the second stage only with Wear them down or a stand | shooters' share x trust x 0.5 within 4 s of the enemy to 1.2 from 8 s |
| Shoot from behind | shooters' share x trust x 0.5 to 1.1 by how squarely the line faces the enemy (0.8 with the enemy straight beside it) x 1.2 within 4 s to 0.5 from 8 s; 9 when they wait on a height they can shoot over the line from |
| Skirmish | shooters' share: 0.1 to 1 as up to half of them have shots left |
| Harry | 1, for those who shoot while they run |
| Pull back | (their strength there / ours x P / 3, 0.1 to 1.21) x 1 within 4 s to 0.1 at 10 s; only from a foe that has us nearest and isn't much faster |
| Help a neighbour, chase | 1.3 |

- **Trust** in the line is half when it charges or runs, and x 0.8 when it is being hit.
- **Charge** goes by seconds to contact at our own run: for foot 1 within 4 s, less further off; for riders best at 4 s. x 1.2 between 1.5 and 4 s, x 1.2 when the foe is
  busy with another, up to 10% by the slope, x 1.5 for riders, x 0.5 for foot against riders. A group its plan sends in (the second stage, or a line that waits on good ground)
  goes by that alone. Any other asks whether it is strong enough there too, beside how the whole battle goes: who is losing is less choosy.
- Riders who **guard a side** ride at the nearest foe once it is within 36 blocks of their post, and turn back 43 from it.
- A line that was sent in stands and sets itself when riders come at it within 6 seconds.
- **All forward** has everybody charge, shooters too: they shoot as they go and strike from 6 blocks.

**How a group turns** (`Drill`). When it isn't fighting, it takes a new front all at once, a moment after it was told and if that is 10° off or more (30° on the march), and each soldier walks to a place in it by itself; the shape doesn't swing round. In a fight it wheels slowly. Told to turn 45° or more, the places are dealt out anew,
so that nobody walks further than need be. Each heeds an order a moment after the one beside it, stands a little off its exact place, less so in a tight shape, and goes
faster or slower as it is behind or ahead.

**Ours, and not Bannerlord's:**

- A line that goes in keeps its shape (Bannerlord's only when it is narrower than its foe's), and shock troops until the last 6 blocks. Where each fought alone, better troops lost to Levies.
- Riders wait until their line is within 30 blocks of the foe (at 45 a mixed army beat a mob in 628 of 960 battles, at 30 in 717), and aren't put off by other riders. They choose whom to go for by what they are good against.
- Only riders of tier III and up ride through and come again: it is what that tier teaches. Bannerlord's only charge the nearest.
- Riders on guard go 36 and 43 blocks from their post, and not 50 and 60 m: our fields are smaller, and at 50 a mixed army beat a mob less often.
- Helping a neighbour and chasing are jobs, since our groups keep their shape. No group closes up as a job of its own; `Drill` does that all the time.

## Courage

Each soldier has their own (`Fear`), and only two things change it: somebody falls, or somebody runs. Being hit, being struck from behind and a captain near by do
nothing. At 0 one runs, for good. No group and no army breaks as a whole: they come apart one by one, faster the more are gone, and whoever is left fights on and still
takes orders. The figures are in the `courage` section of `civ_tuning.json`.

- **Start:** 35, up to 29 more by luck, half of what morale is over 50, and up to 5 either way for the balance of the two sides. Never under 15.
- **How much one matters** when they fall or run: 1.1 at tier I to 2 at tier VI, a little more for riders, twice (and as a hero) for who leads the side, x 1.2 for a captain.
- **How little one feels:** everything is divided by 1 + half the tier.

| | Up to 10 friends lose | Up to 10 enemies gain |
|---|---|---|
| Falls to a blow | x 3 x C | x 2.25 |
| Falls to a shot | x 2 x C | x 1.5 |
| Runs | x 1.1 x C | x 2 |

- C is 1 + 2 x the share of the side that has fallen or run.
- **Friends:** those within 4 blocks, then others of the group. **Enemies:** whoever did it, those within 4 blocks, those near whoever did it, then that one's group. Of one who runs, only
  enemies within 4 blocks take heart. One who is cut down running costs only friends within 4 blocks.
- Under half of what one began with, one gets back 0.4 a second, up to that half.
- A group is **running** when most of those who haven't fallen have run, and so is an army. The bar shows how much of the courage they came with those who haven't fallen still have.

**Ours, and not Bannerlord's:**

- **A fall counts for more in a small group** (`crowd`). A fall touches ten at most, so the last of a hundred has felt about 33, and the last of eight only 7. The source's figures assume a formation of a hundred or more. A tier I
  soldier loses about 2 to 4 courage a fall, so 7 falls can never empty a start of 35 to 64, and nobody runs. Scaling by falls felt keeps the figures true at the source's size and fades
  to 1 by itself as groups grow. Each therefore counts 4.1 times in
  a group of 8, 1.7 times in one of 25, and once from 100 up. `battleTests` keeps the beaten side's fallen under 80%.
- A player who falls costs their side courage as any leader does. A leader feels none, and stays as long as anyone does.
- A player who leads their side halves what friends within 8 blocks lose, and their roar gives those within 12 blocks 25, divided like the rest. Those who run already don't hear it.
- A side of which nobody holds has got away once nobody was struck or shot at for 20 seconds. Bannerlord has no such rule; our fields are long to walk off.

**Later waves.** A side may say how many still wait for a place (`Army.reserve`), and bring them with `Battle.join` or as a new group. They come in at their side's edge and count with their group once they
are beside it. Those who wait count in the balance and in what is gone, and while any do their side isn't beaten.

**Getting stuck.** Whoever walks for three seconds and gets nowhere steps out of its corner and goes round the other way. Someone knocked out is out of
the fight as someone dead is.

## Bodies, ground and hour

A people is its wild species, grown up ([peoples.md](peoples.md)), and it fights like it. Each soldier has a `Breed`: how its people lives and when it is awake, from its
species' body, and whether it swims, has night eyes or frightens, from its own body with what its line has grown. Every figure is in the `peoples` section of `civ_tuning.json`
(`BreedTuning`). A troop of no people (`Breed.NONE`), as the tests and tables above use, goes by none of it.

- **Hour** (`Hour`). It is the overworld's, and may change during a battle. By day, by night or in between, each is in its hours, half out of them or out. Out of them one sees half
  as far, loses 20% more by all that costs courage, and its shots stray 30% more. Half out is half of that. Night eyes see and aim as well at any hour.
- **Water** doesn't slow those who swim. Whoever else stands in it strikes at 0.85. Groups that swim go straight through, and commanders don't wait behind a river for them.
- **Mud** leaves a heavy body (3 blocks or more, width times length) 0.6 of its pace, and any other 0.9.
- **Woods** hide a small body (up to 0.6): it is seen there from 8 blocks and not 16.
- **Roar.** A player whose body frightens in the wild costs each foe within 12 blocks 8 courage, times how much bigger they are (0.5 to 2), divided by tier as all else. Once for each foe.
- **Marked.** Troops of a people who stand within 16 blocks of the player who leads go for whoever that player struck in the last 6 seconds, and round to its back.

| People | What a loss costs it, of what it costs anybody | Besides |
|---|---|---|
| Herd | 0.7 with three friends within 3 blocks, else 1.1 | Who leads the side falls: all lose 35% of what they came with. A captain: the group loses 10%. One who runs costs the rest 1.25 times as much. Within 256 blocks of its own hall none of this, and it never runs |
| Hunting pack | 1 | Gains 1.5 times as much by a foe brought down. After 45 seconds of a fight in which both lost alike, each loses 0.7 a second and mends nothing |
| Tank | 1 | Never runs. Under 45% of its courage it strikes at 0.65 |
| Hidden hunter | 0.6 for 20 seconds if its group was in sight for 6 seconds or less at its first blows, else 1.2 | Under 40% of its courage it slips away, once, and is back within 15 seconds with 70% |
| Wing | 0.85, but 1.4 under trees or with two foes on it | |
| Burrower | 0.9 on earth and sand, 1.2 on stone or in water | |
| Scrounger | 1.3 while its side has lost more than the other | Gains 1.4 times as much while the other has lost more |
| School | 0.7 in water, 1.2 on land | |

Before a battle on a battlefield, the talk says what the ground is, how awake both sides are and how the others hold (`Outlook`).

**What it is worth**, 128 battles of 48 a side for each, the sides changed, the same troops on both (`battleTables` with `-Ptables="ways ground"`). About 4 points either way is chance.

| Against troops of no people | Wins | | Like against like | Wins |
|---|---|---|---|---|
| Herd | 45% | | In its hours against out of them | 66% |
| Herd at home | 64% | | In half light | 50% |
| Herd whose leader falls after 20 seconds | 13% | | Swims, at a river | 59% |
| Hunting pack | 43% | | Swims, in a marsh | 55% |
| Tank | 61% | | | |
| Hidden hunter | 59% | | | |
| Wing | 47% | | | |
| Burrower | 56% | | | |
| Scrounger | 45% | | | |
| School, on land | 38% | | | |

Numbers still count for more: a herd of 42 in its hours and at home wins 46% against 48 out of theirs, and 36 win 10%.

## Fliers, diggers and swimmers

Three lines of troops that any land's levies can become if the body has the part: wings for fliers, digging claws for diggers, fins or gills for swimmers (`troops.json`, roles `flier`, `digger`
and `swimmer`). A town whose own body lacks it can still hire from a people that has it. Their numbers are in the `peoples` section of `civ_tuning.json`.

- **Fliers** (Fledglings, Swoopers, Skyfallers, Stormwings, Skylords) fight among the Runners. Within 56 blocks, told to go round or by their captain's own wits, they fly over at 3 times a walk and
  come down behind whom they are after, as from a charge. In the air only shots reach them, and do a quarter more. They rest 30 seconds before the next. Rain and trees keep them on the ground.
- **Diggers** (Scrabblers, Delvers, Underminers, Groundbreakers, Deepquakes) fight among the Shock troops. Within 34 blocks they take 1.5 seconds to dig in, go under and come up right behind the last
  rank, all at once. Nothing reaches them on the way, and nobody but diggers and Burrowers feels where they are. They rest 45 seconds. They need earth or sand all the way: no stone, road, mud or water.
- **Swimmers** (Dabblers, Lurkers, Riptides, Undertows, Maelstroms) keep their full pace in water and strike a quarter harder from it. Lying still in deep water they are seen from 8 blocks only.
- Whoever one comes down or up beside loses 6 courage. A hero among them whose own body can't do it stays on the ground.

The way over or under is `core/battle/Passage`, the bodies on a real field `neoforge/civ/field/Crossings`. What fliers and diggers do at a city's wall: [sieges.md](sieges.md), "Over the wall and under it".

**What they are worth**, 16 of them among 44, against 44 without (`battleTables` with `-Ptables="kinds"`), 4 to 5 points either way being chance:

| | Open ground | Woods | Rain | Marsh |
|---|---|---|---|---|
| Swoopers | 63% | 57% | 43% | |
| Stormwings | 59% | 66% | 43% | |
| Delvers | 51% | 39% | | 50% |
| Underminers | 59% | 41% | | 43% |

A handful of them gains little. Lurkers win about as often as any (47%) on a whole field, as captains seldom bring the fight into a river. Sixteen against sixteen in the water itself they win every time.
Woods don't ground fliers there as much as they should: armies meet in the clearings.

## Skill

How well a soldier fights goes by one number, its level, as in Bannerlord (`Skill`; the `skill` section of `civ_tuning.json`).

| Tier | I | II | III | IV | V | VI |
|---|---|---|---|---|---|---|
| Level L | 0.10 | 0.25 | 0.40 | 0.55 | 0.70 | 0.85 |
| Does something about a blow: 0.5 + 0.49 x √L | 65% | 75% | 81% | 86% | 91% | 95% |
| And the right thing: for certain L³ of the time, else 0.5 + 0.45 x L | 55% | 62% | 70% | 79% | 88% | 95% |
| Changes a blow that will be guarded: L^2.5 - 0.1 | 0 | 0 | 0 | 12% | 31% | 57% |
| Has a shield up when a shot comes, out of a wall of shields: 10% + 80% x L, and 20% more when told to hold | 18% | 30% | 42% | 54% | 66% | 78% |
| Time between shots, beside tier III: by 30% + 70% x L | 1.57 | 1.22 | 1 | 0.85 | 0.73 | 0.65 |
| How far shots go astray, beside tier III: 1 - L | 1.5 | 1.25 | 1 | 0.75 | 0.5 | 0.25 |

**Ours, and not Bannerlord's:**

- **The levels.** Bannerlord's common troops have about 0.06 to 0.37, so that few of them read a blow at all. Ours are spread wider, for a tier to be seen.
- **How far one leaves its place to strike** is as it was: 5 blocks in an advance and 2.6 in a held line, and its own reach. A led army beat a mob in 153 of 192
  battles so. With Bannerlord's 7 in a line and 1 in a wall of shields it did in 86, with 7 and 2.6 in 119, and with 5 and 1 in 93. Its distances belong to
  formations that re-form all the time round a frame that moves, and ours don't.
- **Which answer** a troop knows (stepping aside, bracing, striking first) goes by its tier.
- Bannerlord's soldiers also wait longer after they were hit, and kick and bash by level. Ours are off balance, and shove, by the rules below.

## Close fighting

What a blow does is its kind (`BlowKind`). The sixty or so animations are sorted into the kinds in `FightStyle`, and a part's animations decide which
kinds its troop has. Every troop can shove with its body.

| Kind | Lands after | Damage | What it does | Picked when | Answered by |
|---|---|---|---|---|---|
| Quick | 8 ticks | 0.75 | Hard to see coming | The foe winds up something slow, or is nearly down | A guard |
| Sweep | 13 | 0.5 each | Hits up to three in its arc, slow to recover | Two or more are in the arc | Stepping back, from tier II |
| Heavy | 18 | 1.5 | A guard only halves it, and breaks. A miss leaves it open for 26 ticks | The foe is guarding, down, held or off balance | Stepping aside, from tier III |
| Shove | 11 | 0.25 | Throws back 1.5 blocks and off balance; a lighter body goes down. No guard against it | Three are on it, or the foe stands in a tight shape | Bracing, from tier III. Horns that are set and much bigger bodies stay anyway |
| Hold | 12 | 0.5 | Pins both for a second and a half. A much bigger body shakes it off | A friend is on the same foe | A neighbour of the pinned strikes the holder |

- **Sides.** Every blow but a shove and a hold comes from above, below, left or right (`Side`), and a guard is held to the side it comes from. Someone who saw a blow
  and read it wrong guards the wrong side. For troops this is only to look at: the rolls above decide. In a small bout (`Bout`) and for a player it counts.
- **Choice.** At each wind-up a troop reads the moment (50%, and 5% more for each tier) or strikes by whim. Reading weighs the kinds, and never forbids one.
- **Wind-up.** The blow at the end of a run is a plain one of 8 ticks, and hitting back takes 0.6 of the usual. Then the striker rests about two seconds.
- **Guard.** Whoever a blow is meant for may see it, if it comes from the front, by its [skill](#skill). A quick one is seen 0.7 times as often, and one who is
  off balance or busy sees fewer. A guard stops one blow, so two at once get through. About one in six of the blows that can be guarded are.
- **Other answers.** Whoever answers right gives the best answer its tier knows, and otherwise guards. In a tight
  shape or a ring there is no room to step. From tier IV three in four who are free strike first, with a quick blow at one who winds up a sweep or a heavy one.
- **Changing a blow.** A good one may see that its blow will be guarded, and make a heavy one of it, if it knows that kind. It lands as late as a heavy one does.
- **Breaking off.** A blow worth 13% of its foe's health elsewhere (2% more for each tier), or any by a troop of the shock kind, breaks off what the foe was
  winding up and leaves it open for 8 ticks. So does any quick blow that lands on one who winds up a sweep or a heavy one, unless that one is three tiers above. Shots never do.
- **Opening.** One whose blow was turned aside, or met nobody, is off balance for 16 ticks, and whoever turned it hits back at once. In
  a held line a soldier waits up to 14 ticks for a foe to be off balance, busy or looking elsewhere; in an advance 7 (`field_waits_held`, `field_waits_advance`); in a charge not at all.
- **Stepping back.** The badly hurt back away with their face to the foe, and so do those with three on them, from tier II, if they are not charging.
- **Ranks.** When someone in front falls, the one behind steps up and nobody else in the front rank moves. Twice a second whoever in
  front is under 40% health changes places with someone fresh behind.

### What they fight with

A troop's parts are its weapons, and each strikes as a weapon would (`Arms`). The sums for hide follow Bannerlord's for armour: a blow is thinned to
50 / (50 + hide), and of what isn't felt through anything (a cut 10% felt, a point 25%, a blunt blow 60%) hide x 0.5, 0.33 or 0.2 is stopped.
Hide goes by tier (4 to 21), a third more for the shielded and the heavy, 40% less for whoever runs or shoots. It only sets the three kinds beside
each other: what it stops of them all is in a troop's health.

| Fights with | Kind | Reach | Pace, force | Besides |
|---|---|---|---|---|
| Horn | Pierce | +0.7 | 1, 1.03 | A quick one pushes back whoever can't reach yet. Inside its point it does 0.75. Turned aside, it is open 4 ticks longer |
| Club | Blunt | +0.35 | 1.15 slower, 1.09 | Its heavy blow goes through a shield with 0.3 of its force |
| Tusk | Pierce | +0.15 | 1.05, 1.05 | As a club against shields |
| Pincer | Cut | +0.15 | 1, 1 | |
| Crest, beak | Pierce | +0.1 | 0.85, 0.87 | |
| Claws on the feet | Cut | 0 | 0.95, 0.95 | |
| Hump | Blunt | 0 | 1.15, 1.09 | As a club against shields |
| Jaws | Pierce | 0 | 1, 1 | |
| A made claw, or arms of its own | Cut | +0.35 | 0.95, 0.95 | Not a troop's |
| A shield too | | | 1.1, 0.8 of the above | Up 1.1 times as often. Heavy blows of what isn't blunt or a tusk don't get through it, and are seldom tried |

A shield is beaten down after about seven blows of its own tier, half as many from a club, and is no more use in that battle. Of two alike but for this, clubs beat
shields (about 65 in 100), high tiers' shields beat blades, horns and jaws, and the rest are within ten of even at low tiers (`BoutSim`).

A player's own blows and guard are theirs (`Fighter.played`). A player [draws blows and braces by sides](championships.md#how-you-fight) (`Hand`): whoever faces them may see the side and guard there. From a saddle nobody sees the blow wound up, and they may turn it aside as a quick one. A troop's blow they stop or step away from leaves the troop off balance. The game shows
a wind-up with an animation of its kind, and the glint before it lands on a player: white for one to guard, red for a heavy one or a shove.

`Army.timed` makes a side fight as it did before any of this, for comparing. Troops have 2.5 times their health on a battlefield (`field_health` in `civ_tuning.json`), so that
lines grind and don't melt, and shooters have 36 shots and throwers 9 (`field_shots`) that hurt 1.4 times as much (`field_shot_hurts`), to go with it. 64 battles of each size on four grounds, the median in seconds from the lines' meeting:

| | A first group runs | An army runs |
|---|---|---|
| 24 a side, before kinds of blow | 21 | 34 |
| 24 a side, now | 51 | 112 |
| 48 a side, before | 18 | 37 |
| 48 a side, now | 56 | 148 |

About 60% of a beaten army have fallen when it is over; the rest ran.

Better troops against Levies, 48 battles for each number on four grounds. This is the number of Levies each of them holds, where either side wins half:

| Tier | II | III | IV | V | VI |
|---|---|---|---|---|---|
| Before kinds of blow | 1.6 | 2.7 | 3.2 | 3.7 | 4.4 |
| Now | 1.6 | 2.3 | 3.3 | 4.5 | 5.5 |
| Wage in Levies' wages | 1.5 | 2.5 | 4 | 6 | 8.5 |

Longer battles leave less to luck, so an army somewhat better than its foe wins more surely than before.

So for the same pay many weak troops beat a few good ones, as in Bannerlord. The good ones take less room in a party, eat less and more often live.

## Running one

```java
Ground ground = Ground.of(plan, size);                     // off the server's thread
Battle battle = new Battle(ground, size, seed);
Army ours = battle.army(FieldSide.SOUTH, true, nature);    // the first is side 0
battle.group(ours, troop, count, body, captain);           // each squad
Fighter us = battle.leader(ours, body);                    // a player, or a rival leader
battle.deploy();                                           // fighters' places say where to make the creatures
```

Each tick: set every fighter's place, facing and health, call `tick()`, then do what each now wants (`goX`, `goZ`, `pace`, `lookX`,
`lookZ`, `foe`, `shoots`, `lands`). Report blows with `struck` after health is set, every shot with `loosed`, and `fell` once. When `lands` is
set, ask `swept` for whom else it hits, call `land`, then `sweeps` for each of those, and do what they say: deal the damage, or put the charger down. Move whoever has
`thrownX` and `thrownZ` so many blocks and set them back to 0. Set `downUntil` on whoever is knocked over. For a player, set `played`
and the place. Call `foiled` when a blow came to nothing for a reason of the game's own. `over`, `won` and `notes` tell how it went.

## Defences

`Works.choose` is what a captain lays before the horn: half of what a side may, and all of it only where a strong city (level 4 or 5) was come at. Stakes and barricades are shared out by how many of those who
come are fast and how many shoot, with one of each at least where there are both, and two barricades against neither. They stand in one row two blocks inside the front, seven apart so that its own line walks through between,
barricades in the middle and stakes at the wings.

`Battle.lay` tells the minds of them. `Ground` weighs only the squares they stand in anew, so ways lead round them at no cost a tick. The captains of a strong city, and a player's, may wait right behind their own works, which is worth as much to them as the works are. Fast troops
of tier 3 or better go round stakes and greener ones run onto them. Shooters may shoot over a barricade.

What they are worth: how often the attacker wins, over 1,008 battles of 48 a side for each, the same ones each time (`battleTables` with `works`). A point and a half either way is chance.

| The city attacked | No works | Only its own | The attacker's four too |
|---|---|---|---|
| Level 3, lays 4 | 54% | 49% | 50% |
| Level 5, lays 8 and waits behind them | 57% | 41% | 48% |

Laying 8 and not 4 is worth little by itself (42% and 43%, both waiting behind them). It is the waiting that is: without it 4 cost an attacker 7 points, with it 13.

## Testing it

- `./gradlew battleTests` fights about eighty battles in `BattleSim`, which stands in for the game. The same troops, led this way, must beat as many who
  each run at the nearest. When this was written they won 25 of its 32 battles, the crowd
  striking as often.
- `./gradlew battleReplay -Pout=battle.mp4` films three of them from above (needs ffmpeg). `-Pfight=close` films two lines meeting,
  before and after `Melee` and `Fear`.
- `./gradlew battleTables` prints what a change to the AI is judged by: how long battles last, whether any stands still, how often a led army beats a mob, and how many Levies each tier holds.
- The minds cost about 0.05 ms a tick for 48 a side on a cloud build machine, against the 8 ms a battle may take ([field-bench.md](field-bench.md)).
  Moving the bodies is the game's cost and not in this number.
- `BattleSim`'s blows are simpler than a creature's own. It shows how armies move, not how strong a troop is.

## Not built yet

A player's keys for orders, `USE_MOVE` (it holds, for now), troops who wait off the field for room, and vehicles.
