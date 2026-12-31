# Tribe tools (Spore parity, brief T)

Spore's tribal stage gives a village twelve tool huts. Primordia's huts already cover gathering, building, healing,
the pen and the drums; brief T adds the rest. Part T-a: the three weapons, the chief's staff, the alarm drum and Show.
Part T-b: the instrument stands, fishing, the firepit and the food pile.

## Weapons: the Armoury

One hut (90 food) holds the club, the axe and the spear, and the designs the chief hangs for them (Tribe plan, step 6). It
took the place of three racks, one for each weapon. One of the kin may carry theirs of a giant's bone (`docs/giant-bone.md`). Code: `core/tribe/Weapon`, `KinBlows`, `TribeGear`,
`HutKind.ARMOURY`, `neoforge/tribe/TribeTools`, `KinFight`.

| Weapon | In the hand | What only it does |
| --- | --- | --- |
| Club | +10% attack | Every third hit on one target stuns it for 1 s (0.4 s for a chief, an alpha or anything greater), at most once every 6 s. A blow on a rival's Totem counts 2 |
| Axe | +20% attack | Each swing goes on into the nearest other foe within 2.5 blocks in front, for half. Passes 3 armour |
| Spear | +5% attack | Thrown at 3.5 to 10 blocks for 80%, every 2.5 s. Set against a charge: a foe that runs at its holder is hit for double as it comes in reach and stops for 0.5 s, once every 8 s |

- None of this ever happens to a player: stuns, sweeps and set spears are for creatures.
- Hunters take spears and guards axes until the chief picks otherwise: the button on the Work page, or using the Armoury
  with an empty hand, which goes through the pairs. With the pick missing, a job takes the hardest hitter there is.
- **Fetching.** A hunter or guard given a weapon, and each of them every morning, walks to the Armoury (or an old rack) and
  takes it down (`ArmFetch`). It is only shown: at a foe, a raid, the alarm, any order but Work, or after 30 seconds the
  weapon is in its hands at once.
- **Designs.** Used with an empty hand while the chief wears a weapon they crafted, the Armoury takes its design: a
  cutting blade makes an axe, a piercing one a spear, a blunt one a club. Kin who carry that kind show the design (if
  they have arms) and hit harder by half of what the design gives a companion, at most 10%. The weapon stays the chief's.
- A member with a weapon who follows the chief hacks at a rival's Totem it stands next to (chief within 16 blocks),
  only while the tribe means to attack that rival: it is hostile, one of its guards has fallen, or the chief struck
  one of its members in the last 30 seconds. A camp visited with a gift is never touched.
  The Totem falls after 24 points of blows (axe and spear 1, club 2). Only the rival's own player tribe can do this.

## Orders in a fight

The town stage's battles in small. The order wheel has four orders for the tribe, and the pack takes the last three too.
Rules: `core/tribe/TribeTactics`; who stands and runs where: `neoforge/tribe/Tactics`.

| Order | What they do |
| --- | --- |
| Work | Their jobs. When one is struck, the nearest three within 12 blocks who aren't fighting help it |
| Follow | They come along and fight what the chief fights: three on the foe the chief strikes, the others on those with it |
| Charge | Everyone within 32 blocks runs at the foe the chief looks at (or the nearest) and those with it, each at its own, then follows again. Rests 10 s |
| Hold | They stand in rows of seven where the chief stands, looking the way the chief looks, and fight only what comes within 3 blocks. Those who shoot shoot from their place |

- A charge that ran 4 blocks or more lands a first blow of 125% to 175%, by how good a hunter the body is, and stops its foe for 0.8 s.
- **A charge breaks on a line that faces it:** the blow does half and whoever charged is stunned for 1.5 s (0.4 s for a chief,
  an alpha or anything greater).
- In a line they take 20% less from the front (40% with a guard's shield, and up to 5% either way by how good a guard the body
  is) and 25% more from behind. What is front and back is the town's own rule (`SquadRules.FRONT`).
- A member below a quarter of its health leaves the fight as a companion does, for a healer, behind the Totem or to the chief.
- Players are never stunned, stopped or charged by these rules: a creature's blow at a player winds up as ever.
- **Raids.** The first raid a tribe meets charges, which Hold stops. A later one of three or more on open ground holds half
  the time: a line 13 blocks before the Totem while one goes round it for the food. The way through is to go round and Charge
  from behind, or to catch the thief, after which they charge. The line turns to whoever stays behind it for 6 s, breaks up
  when struck from out of its reach, and stands for a minute at most.
- **Camps.** The guards of a hostile camp stand in a line before their Totem. Struck from out of reach, or with somebody at
  the Totem behind them, they charge, and form up again 15 s later.
- Raiders spread out: each one already on a member makes it count as 5 blocks further off.

- **How it looks.** In a fight a tribe's people, raiders and rival guards make the colosseum's blows with the parts they have
  (`FightStyle.of(body, weapon)`): horns thrust, tail clubs whirl, jaws snap. One who holds a club, an axe or a spear swings that,
  with its arms or, without any, with its head. Out of a fight they move as ever. A hit shoves whom it lands on and holds both still
  for 2 or 3 ticks (`TribeBlows`); it is only drawn, so it changes no fight. Players within 48 blocks are sent one small message a blow.

## Guards and healers in a fight

- The guard's shield (Watch Post) gives 4 armour. The alarm's Hold puts everyone in a line 5 blocks before the Totem
  that turns to whoever comes, or by a drum that redstone or a blow calls it to (`docs/drum-posts.md`). Under Hold foes within 6 blocks that are after anyone on a guard's side turn on it.
- A healer within 8 blocks of a fallen member picks it up, whatever the order, and carries it at 70% of its pace. In the
  Mender's Hut it stands again after 20 s with 40% of its health; without one, or with no way there, after 45 s with 20%.
  A fallen member can't be hurt, carried or not.

## The six jobs

Gatherer, hunter, builder, guard, trader and healer. Code: `core/job/JobFold`, `TribeRoles`. Fisher, hauler and scout are
a town's jobs (a Nest has its own haulers and scouts): in a tribe a gatherer fishes, a builder with nothing to build carries
what lies about, and a fed tribe's Watch Post doubles a raid's warning.

## Older saves

- `tribe_work` v3: a tribe that had a Watch Post before there were racks owns a spear that needs no building.
- `tribe_work` v4: the first standing rack becomes the Armoury and the first standing instrument stand the Drum Circle, if
  the tribe has none; blocks and work orders stay as they are. Other racks and stands stay too: each does all of the Armoury's or the Drum Circle's work, can be moved and
  packed up, and no more can be planned. Whom each rack armed becomes the weapon each job takes.
- Jobs are folded when the tribe is next looked at, not in the save, because a town keeps all nine: counts are added
  together, a member's practice and days served count for the job that does the work now, and the old
  entries stay for the town to come. A pinned hauler with no arms becomes a gatherer.

## Chief's Staff

Crafted (sticks, a bone block, a feather, a gold nugget). The chief uses it on the Totem once to raise it. From then
on members within 16 blocks of the chief, or of the Totem while the chief is away or offline, work 10% better (every
job skill +0.1) and take a tenth less from each blow. Players never: PvP is untouched.

Held out at a rival's Totem by someone who may command the tribe, once its staff is raised, the staff demands
tribute, once a day per rival. A rival yields when the tribe's Show is
at least 1.5 times its own: it hands over up to 30 food and the meter drops 3. Otherwise it refuses and the meter
drops 6.

## Alarm Drum

Crafted (leather, planks, a note block) and put down on the tribe's land. Any player of the tribe's side may strike
it; others only hear a boom. When a raid begins, a guard strikes it by itself if the tribe has a drum and a guard. With
a raid on, the alarm sets the Hold order and every grown member, whatever its job, takes a weapon. When the
raid ends the tribe goes back to the order it had, and the weapons go back.

## Show

`TribeRules.standingShow`: 1 per weapon and instrument owned, 0.5 per member, the members' average outfit points,
2 for the raised staff. Shown on the Totem's Tribe tab beside the member count. Used in exactly three places:

1. A rival that settles near the tribe starts up to 15 meter points warmer (1 per 2 Show).
2. A full band's good performance counts for two only with Show 8 or more (switched on with T-b's instrument
   stands, which add to Show). When it counts once for want of Show, the chief is told the Show it has and needs.
3. The staff's demand: whether a rival yields (a wild rival's Show is its members, its instruments and its chief).

It never changes a fight number. Worked out on the server and sent with the Totem screen.

## Instruments

The Drum Circle has a place for the drum, the flute and the horn since the Tribe plan's step 6. Before, each had a stand:

Three small huts beside the Drum Circle, one of each, 20 food each. Spore's rival asks for instruments in turn and
members holding the one named play it; ours already had the rival chief call for the Hide Drum, Reed Flute or Tusk
Horn, four calls a performance. The stands add the members' part. Code: `HutKind.STAND_*`, `TribeWork.stands`,
`MusicRules.bandAnswers`, `neoforge/tribe/RivalMusic`.

- A stand at home counts as bringing its instrument: the chief no longer has to carry all three.
- With kin playing along (the band, `MusicRules.BAND_FULL`) and a stand for the instrument called, the band answers
  the call itself if the chief hasn't after 3 seconds. With one stand a band answers about a third of a big rival's
  calls, with three all of them.
- The rival's personality sets a favourite it calls more: plant-eaters the flute, meat-eaters the horn, omnivores the
  drum, mouthless kinds none.
- Each stand is 1 Show. Evening drums at the Drum Circle keep their Strength.

## Fishing

A tribe's gatherers fish when nothing is ripe, within 24 blocks of where they stand or at a pinned spot, by the better of their
gathering and fishing skill. A town has the Fisher, a job of its own. The Larder stocks the Fishing Spear they show. Code:
`core/tribe/FishingRules`, `neoforge/tribe/Fishers`, `data/primordia/jobs/fisher.json`.

- A fishing spot is found, not built: water at least 3 by 3 and 2 deep, open above, within 32 blocks of the Totem.
  The fisher stands at the bank, catches 3 food per catch at skill 1 (every 4 s, the pace of a gatherer fishing while
  it forages), carries up to 24 and brings it to the store. With no water in reach it looks again after a minute.
- Skill comes from speed, arms, paddle legs, side fins and grasping hands.
- Each spot (an 8 by 8 square of water) holds 24 food a day and refills at dawn, so a big tribe needs more water or
  other food. The day's catch is one number on the server: two tribes fishing one pond share it, first come. It is
  kept in memory only, so a server restart refills every spot early.
- A fisher keeps fishing when food runs short (it brings food already), like a hunter.
- In a town, Auto sets fishers by the water in reach (see Tribe extras below).

## Firepit

The camp's hearth campfire near the Totem is the Firepit. Code: `neoforge/tribe/Firepit`, `TribeGear.fueled`.

- At dusk (with the dusk meal, while the chief is on) it takes 2 logs from the Totem's stores and is stoked through
  the night: dawn meals cooked on it heal a quarter more. A camp with no campfire near the Totem gets one beside it at
  the first dusk with logs.
- Without logs it still burns as the hearth always has: members and healers light it, the dusk ring gathers round it,
  and lit fires keep night prowlers off. Only the meal bonus needs logs, so a tribe from before the firepit loses
  nothing. The chief hears once when a stoked fire first goes without, not every night.

## Food pile

The Larder shows the store as stacked bales, barrels and crops: one block per tenth of the food cap (at least one
while any food is kept). Code: `neoforge/tribe/FoodPile`. Display entities only, rebuilt every 5 seconds and at once
when raiders carry food off, so a raid visibly shrinks it. Nobody can pick it up. It moves with a rebuilt Larder,
goes when the tribe is disbanded, and blocks left by a tribe that is gone are swept from loaded worlds each minute.

## What Spore does and what we do (T-b)

| Mechanic | Spore | Ours | Why different |
| --- | --- | --- | --- |
| Instruments | Horn, maraca, didgeridoo huts; rival asks for each in turn | A Drum Circle with a place for the drum, the flute and the horn; the rival chief calls, the band answers | The game already ships three instruments as items; keeping them keeps saves and recipes |
| Favourite instrument | Some tribes prefer some | Set by the rival's diet trait | Players can read it from the body |
| Fishing | Fishing hut; members fish at the shore | Gatherers (a town: the Fisher) at any 3x3, 2-deep water; day's catch per spot | Minecraft water is everywhere, so a daily cap keeps it from replacing farms |
| Pinning spots | (none) | The chief pins up to 3 with a fishing rod; they go there first | Lets a chief steer fishers to the ponds it wants, still found water, not a hut |
| Firepit | Centre of the village | Campfire beside the Totem, fed 2 logs a night | Gives logs a tribe use |
| Food pile | Visible food pile, raided | Display blocks by tenths, shrinks on raids | Not real items, so no duplication and nothing to grief |

## Multiplayer

- The Armoury is a hut: built inside the tribe's claim and protected as huts are. Using it needs the right to command
  the tribe; raising the staff is the chief's; any member of the tribe's side may strike its drum.
- The alarm ends only when the raid ends, and raids already need the chief at home, so nothing here acts against an
  offline tribe.
- A rival's Totem can be felled only by members of the tribe it belongs to, as only that chief may break it by hand.
- The firepit's logs come only from the tribe's own stores.
- Fishing spots inside another side's land are never fished; unclaimed water is shared, one catch number per spot.
- The food pile is the store made visible: display entities, not items, so nobody can take from it. Taking food is a
  raid, under the same rules as now.

## Tribe extras (ours, on top of Spore)

The brief's optional extras, built after T-b. Code: `core/tribe/SmokeRules`, `NamedWeapons`, `FishingRules`
(`PINS`, `autoFishers`), `TribeGear` (`pins`, `smoked`, `hunts`), `neoforge/tribe/SmokeRack`, `Fishers`.

- **Pinned fishing spots.** The chief (or anyone who may command the tribe) sneaks and uses a fishing rod on a pond to
  pin it, and again to unpin it; up to 3. Only real spots (3 by 3, 2 deep) within 32 blocks of the Totem, never in
  another side's land. A fisher goes to the nearest pinned spot with fish left first, then finds water as before.
  The Huts tab lists the pins.
- **Smoked food.** The Larder's work since 30 Dec 2026. Before that it was a small hut of its own, the Smoke Rack: one
  that stands stays, smokes with or without a Larder, and no more can be planned. The stock is the tribe's
  (`TribeGear.smoked`), so none is lost. Nothing smokes in the sea. The store has no spoiling, so "lasts twice as long" works two ways:
  while the firepit is stoked (its 2 logs), meat and fish that hunters and fishers bring to a full store are smoked
  and kept, up to 60, instead of being lost; and when a dusk meal comes up short, each smoked point covers
  2 points of it. Raiders and thieves take from the store, never the smoked food. The Huts tab shows the stock.
- **Named weapons.** A hunter's 10th kill names its weapon (made from its id, such as "Redfang"); the chief hears
  of it, and the member card shows the name and the kill count. For show only: no fight number changes.
- **A town's Fishers.** With a Larder, a town whose citizens find their own work puts one member on fishing per spot with fish in reach
  (pinned or found), at most one per 5 grown members, taken from the food hands and always leaving one on gathering
  or hunting. A spot gives 24 food a day, about four members' upkeep, so more fishers than spots would only wait.
  Spots are counted every 5 minutes. A Fisher count the chief set by hand stays locked as before.

Saves: `Gear` gains optional `Pins`, `Smoked` and `Hunts`. Older saves have none and load with no pins, an empty rack
and no kills, so there is no format step.
