# Battlefields

Where field battles are fought: worlds apart from home, made from the land where two parties met. The design is
"Field battles in Civilization" (https://claude.ai/artifact/KjBs5akL6wt41fKrqgrQiQ). This page covers the ground,
going there and back, and the fighting. Only operators can go so far: `/primordia battlefield visit [land]` to look, `fight [troops] [tier] [land]` to
try a battle against another species, `army [tier]` to lead the army that marches with you, with real losses, `horn` to begin early without a key, and `leave`.

```
land, hills, water, woods, seed ── FieldPlan ──> FieldScore ── fit ──> FieldChunks ──> the world
                                       ^             |
                                       └── a fault: tried again, up to 24 times
```

`core/field` has no Minecraft imports, so a battlefield can be judged and tested with no world running, as a
[generated planet](generated-planets.md) can.

| Piece | What it does |
|---|---|
| `FieldPlace` | What a battlefield is made from. The same place always gives the same ground |
| `FieldLand` | The nine kinds of land: their blocks, trees, plants, and the game's biome they are dressed as |
| `FieldPlan` | The ground's height, blocks, rocks, ruins and trees, and the features worth holding |
| `FieldScore` | What is wrong with a plan: steep ground, a wet or rough zone, facing zones at different heights or with unequal room, a middle that can't be seen, no way across |
| `FieldSize`, `FieldSide` | How much of it is fought on, and the four edges armies come from |
| `FieldChunks` (`neoforge/civ/field`) | The chunk generator: a row of plans, 2,048 blocks apart |

## The ground

- **One big shape each** (`FieldPlan.Form`): a hill, a river with two fords, a ridge with a gap, a ruin, standing stones, a
  marsh, or the shore. It lies in the middle, so there is always something to race for. Coast is always a shore, and a place
  with water has the river (a swamp has the marsh). The rest are dealt by the
  place's seed from the shapes that suit its land: ridges with a pass for snow, ruins for jungle, stones and ruins for forest.
- **Four glades.** Armies may come from any side and the field may be any size, so each side has a glade kept dry, open and near
  level. Big features stand in the middle and in the corners between the glades. On a shore only the two sides along it are used.
- **A fair start.** At least 72% of the ground in and round each zone is open and dry, and facing sides differ by at most 15%. What lies
  in the middle can be seen from both start lines over the ground (trees aren't counted): stones stand on a mound, land slopes down to a river.
- **The marsh** has an island with a broken tower, and an old road to it from every side. Off the road it is wading.
- **No cliffs.** At most 3% of the largest field may be more than a block's step. In practice it is near none, except round a swamp's pools.
- **Past the field** the land climbs into hills, and wood grows in patches. Everything eases to one height 500 blocks out,
  so neighbours in one world meet without a wall.
- **Water** always stands at y 62. Swamp pools are a block deep, so troops can wade.
- **Trees** are the game's own, each with dice of its own, so ground made again grows the same trees.

Making 640 by 640 blocks, trees and all, took 5 to 8 seconds on the build machine. Judging a plan takes about a fifth of a second:
do it off the server thread.

## The worlds

A battle world is one kind of land (`primordia:battlefield/<land>`, `FieldLevel`), opened by `FieldWorlds` when a battle needs it
and closed 30 seconds after the last person leaves. At most two are open at once.

- **Nothing in one changes.** `FieldLevel.setBlock` refuses everything but our own banners and the defences laid before the horn, so no spell, explosion or tool needs
  a rule of its own. Nothing grows, freezes or burns either. The hour and the weather are the overworld's.
- **The ground is never kept.** Every battle gets new ground in a slot of its own, made from the same plan, saving passes these worlds by, and any files are
  deleted when one closes. They are cleared again before it opens, in case a crash left some.
- **What is kept** is what each 256-block square of the map was like the first time (`FieldBook`, world data `primordia_battlefields`),
  so its battlefield stays the same if the map's own rules change later. `FieldReader` reads it from the map's noise and biomes; nothing has
  to be loaded, and nothing built there counts. Only the overworld has battlefields so far.

## Going there and back

`Fields` holds the battles standing now. Everyone waits where they are while the ground is made (a few seconds), then:

1. **Arriving.** Each side stands in its own zone, facing the other. Companions stay behind, which the talk before the battle and a line on arriving say; only heroes come (`docs/heroes.md`). Someone in mid-air is brought once they land. A leader's view goes
   once from behind their line across to the enemy's, in five and a half seconds (`client/moment/ArrivalMoment`, `core/moment/FieldSweep`). Holding Jump skips it, it follows the
   setting for staged moments, and it stops short where the far side hasn't loaded. The screen stays black, for five seconds at most, until the land is built, both armies have come
   and every kind of troop has been drawn once behind the black: painting a kind the first time costs a frame, and would stop the view in mid-way.
2. **Forming up**, until the leader sounds the horn (B with the orders key held, or the wheel) and for a minute at most. It sounds once everyone stands on the field, and
   only for the one whose battle it is, or the next of their friends once they are gone. Banners in a side's colour stand round its zone until then (`FieldRules.rim`) and the battle screen counts down (a bar, for those who only look).
   Whoever steps out is put back, and nobody can be hurt.
3. **The horn.** Now anyone may go anywhere.
4. **The edges** have a banner every 16 blocks: blue north, yellow east, red south, green west. More than 30 seconds past them, or 480 blocks from
   the middle, and they have left.

Everyone goes back to the very spot they came from. It is kept on the player (`FieldTrip`, attachment `primordia:battle_trip`), so it is always
saved together with the place it leads away from. Logging out leaves the battle, and they log in where they came from. With no way back
known, or the world gone, they go home as a planet's visitors do.

`FieldGuard` sees that a battlefield never costs anyone anything: nobody dies there (they wake behind their own line), what is thrown goes back in the pack,
boats, buckets, eggs and rockets stay in the hand, and a trident left lying comes home. No command, pearl or teleport leads in; any that leads out
counts as leaving.

## Pictures

    ./gradlew runGameTestServer -PfieldSamples=1
    java tools/planet-samples/Render.java build/field-samples <textures> <pictures>

The first makes one battlefield of every land in a real level and saves its blocks (`FieldSampler`); the number picks which. The
second draws each from above, through a soldier's eyes from both sides, and as a map. It is a stand-in for the game's own picture.
`<textures>` is the game's `textures/block` folder, unpacked.

`./gradlew runClient -Pshots=battle` films a battle in the game itself, wherever the two sides are nearest each other. With a world in `run/saves/primordia-old`
whose player `Dev` has squads on the march, it meets an enemy army there first (`MeetShots`).

## The fighting

`FieldForce` is a side before it is on the field: a species' body, a colour, a commander's nature and its groups. `Fields.fight` brings a player there
to lead one against another. While everyone forms up, `FieldBattle` makes a creature for each fighter, four a tick, where `core.battle.Battle` puts it
(docs/battle-ai.md). `FieldLevel.place` is the only way a creature gets onto a battlefield.

Each tick after the horn it tells the battle where every body is, which way it faces and what health it has, lets it think, and has each one strike or
throw. The bodies have no goals but keeping afloat: their move control (`Legs`) walks them where their fighter wants to go, sideways or backwards if need
be, so walls, water and trees stop them as they would anyone. Every blow is the game's own damage, multiplied by `Blows`, and the battle hears of it from
the damage events, players' and stray shots' too. Who falls dies or lies knocked out by docs/knock-outs.md, leaves nothing,
and if they came from a player's army is written down there at once (`FieldForce`), as is what their squads learn.

When an army breaks, its field slows for a second (`FieldLevel.slow`): it ticks one time in three and its players' clients are told the same, and no other level is
touched. The battle ends when nobody of one side is left standing on the field. The winners cheer, those who ran go on running, and the fallen lie where they fell. Everyone may
stay and look round for ten minutes, and goes home by holding the orders key for a second. If another battle needs the room, whoever has stayed longest, and a minute at least, goes home first.

### Places and reserves

An army can be any size; only so many have a body at once (`core/field/FieldPlaces`, `FieldBattle.enter` and `waves`), as in Bannerlord.

- **Places.** 200 on a field, both sides together (`battlefieldTroops` in the server config, 100 to 400), and 400 on all the fields of a server. With fewer
  than 100 left there is no room for another battle, and the armies fight where they stand.
- **Shares** go by the size of the two armies, three quarters at most for one side. What a small side can't fill goes to the other.
- **The best go first,** by tier; stacks alike in step with their number.
- **Waves.** Every 3 seconds: once half of the number a side began with have fallen or left, as many of those who wait come in from its edge. They join their
  own unit's group, or are a new one.
- **They count.** A side with anybody waiting isn't beaten, the battle screen's numbers have them, and those who never had to come go home as they are.

A player's blows land on the other side only, and "The player's own fighting" says what comes of them.

### The player's own fighting

The rules are `Battle.played`, `roar` and `Group.captainNear`; `FieldBattle.played` brings them to the game's own damage.
A player's blow does 1.5 times what it does elsewhere (`field_player_hurts` in `civ_tuning.json`), because troops have 2.5 times their health here.
Troops' blows and shots do 0.65 of it to a player (`field_hurts_player`), whose health is plain while the fight lasts longer.

| What the player does | What comes of it |
| --- | --- |
| Holds attack and lets go | They draw a blow back to a side and strike, as [in the colosseum](championships.md#how-you-fight). From a saddle they strike as anywhere |
| Strikes a troop from the front | It may see the side and guard there, and one that had no time to watch may still turn the blow aside. The player can't draw another for 8 ticks, and it hits back |
| Strikes one that is down, held, off its balance or looking elsewhere | It can't guard, and is hurt 1.5 times as much |
| Sprints 8 blocks and strikes | A charge: no guard stops it, it does 1.5 times as much and knocks down all but a body 1.8 times the player's size or more, as drawn. One with its horns or shields set stops it, and the player takes that troop's blow, 1.5 times as hard |
| Holds the use button with both hands empty | Braces, as the Evade key does, and never sidesteps. The orders key takes the button for itself |
| Braces against a troop | The right side stops a blow for no stamina, and the wrong one stops nothing. A parry leaves the troop open for longer. A heavy blow or a shove, which glints red, breaks it |
| Has many troops round them | A blow at them is wound up for 14 ticks, 12 from tier IV, no two land within 10 ticks, and none is begun while blows are on their way for the next 24 |
| Roars | Troops of theirs within 12 blocks get 25 courage, less for better ones ([how](battle-ai.md#courage)), once in 45 seconds |
| Stands within 8 blocks of their troops | They lose half as much courage when a friend falls or runs |

The view goes behind the player's own body as they arrive, and what they had comes back when they leave (`client/BattleView`; `battleFromBehind` in the
client config turns it off, and the perspective key works as always).

Falling costs troops close by courage, once. They wake behind their line and may still give orders, but no blow of theirs lands any more and none lands on them.
The view then follows one of their groups (`FieldFallPayload`): attack goes to the next group, use to the one before, and sneak gives back their own eyes.
Orders point from where the view stands.

An even fight that nobody leads costs the winner about seven in ten (100 v 100: 68 and 75 of 100 fell). That is how soldiers who run one by one fight, not a fault.
A hero is there from the first, is none of those counted against the places, and never waits.

## Defences

Before the horn each side lays rows of stakes and barricades, three blocks long, by hand. In code they are works (`core/field/FieldWork`); players read "defences",
because the Works is a town building. The blocks are `FieldDefences`, those on one field `LaidDefences`, and their look `tools/art/make_field_works.py`.

| | What it does |
| --- | --- |
| Field Stakes | Whoever charges onto the other side's goes down for a second and loses a quarter of its health. Three chargers break a row. On foot they halve the pace. A side's own know the gaps |
| Barricade | Nobody gets through, on either side. Shots fly over it, and do half to whoever stands within 3 blocks behind it. Nothing breaks it |

- **How many.** 4 for a side on a small field, 6 on a middling one, 8 on a large one, however many players it has.
- **Where.** In the side's own zone or up to 4 blocks before it, on dry ground that is level to a block. A barricade is kept 2 blocks from other players, so that nobody is walled in. It faces the way the player looks. A ghost of it shows where (`client/BattleDefences`).
- **Whose.** Any player of a side may take one up again before the horn (left click), and it goes back to whoever laid it. Won or drawn, those still standing go back to them too. Lost, or left
  in the middle, they are gone. How many a player has lying there is kept in their `FieldTrip`, so a server that stops gives them back.
- **Nobody is kept waiting.** The minute is no longer than it was, laying is never needed, and only those who lead can sound the horn early.
- **A side that no player leads** lays its own as the armies are drawn up, for nothing ([how](battle-ai.md#defences)).

At home they can be set down and taken up like any block: one row, one thing.

## What you hear

A battle can be followed with your eyes shut. The sounds are made by `tools/sounds/battle.py`, each in three or four takes and never at quite the same pitch. `FieldSounds` plays them.

| What | When |
|---|---|
| A horn for each side | The horn: yours at once, theirs from their side of the field a moment later |
| A captain's short call | An order is taken: rising to go, level to stay, falling to come back. The three largest groups told answer, one after the other |
| A roar | A group of either side is told to charge, with real voices of their species over it; once in 16 seconds for each |
| The noise of the melee | It grows with the blows near you and comes from where most of them land (`client/MeleeDin`) |
| A low horn | An army breaks |
| Cheering | The side that won: a few at a time for ten seconds, then one now and then |

## Meeting an army

`civ/field/Meetings`, rules in `core/field/MeetingRules`. A player whose own army is with them, at home under the open sky, is told of a hostile
rival army (`civ/war/RivalArmies`) within 96 blocks: how strong, how far, which way. Hostile is one on its way to their town, or from a city at -50 or less.
Within 40 blocks it stops and its bearer talks (the chiefs' talk screen): both sides' numbers, where it would be fought, and

- **Fight.**
- **Send your troops:** they fight without you, and it is over at once (below).
- **Tell them to go home:** with three times their strength. A martial city's army never does. It turns back and its raid is off.
- **Turn away:** if you are the faster, or they don't want the fight. They leave each other alone for 5 minutes. So does walking 72 blocks away.

With no answer in 30 seconds they attack if they are as strong as you; a martial city's with three quarters of your strength. A player with no army with them is let be.
Strength is heads times rank times the body's health and blow, so a few tough Veterans can outweigh many of a frail species. Soldiers made for a fight have the health their body gives (`Armies.ownHealth`), not a wild creature's.

Six or more a side and sixteen in all go to the battlefield of that square, and the player comes back to where they met. Losses are written down at
once on both sides (`FieldLedger`). Afterwards a beaten army goes home, and a rival's raid is off only then: after a draw it marches on. Leaving the
field, even before the horn, is losing.

**Where they stand** (`SmallFight`): with fewer, or with no room for another battlefield, eight a side step out at the two banners, the best of
each squad in turn, two every half second, and the next when one falls. A side of up to eight has lost when
all have fallen, a larger one when half have. A leader who goes 80 blocks away has lost. After 3 minutes with nobody falling nobody has. Ten seconds later all are a record again. A skirmish teaches a quarter.
They fight hand to hand as [in the colosseum](championships.md#how-they-fight) (`RingFight`), and so does the player. Shooters and the player's companions have minds of their own, and the others go for them as for anybody.

**Sending your troops** (`SentTroops`), as in Bannerlord: the party, and the captains who go along, fight while their leader stays where they are. It goes by
`UnseenFight`, as a captain's fight does (`docs/heroes.md`): both sides' strength, with the party's morale, Tactics and its talents, and up to 15% of luck for
the player's side, who begin it. The button says how it would go. The player's own blows and companions don't count, and heroes beside the player count by their
Tactics alone and can't be hurt. The fallen die as in any fight nobody sees (`docs/knock-outs.md`). All else is as after a fought one: loot and captives
to choose from, morale, lessons as a captain's troops have them, and a beaten party goes home. A fight they are forced into, after 30 seconds without an answer, is always fought in person.
A sent fight always costs more troops than the same one fought: of the winner's 60% fall against 45% between equals, 30% against 20% at 1.5 times the strength and 18% against 8% at twice (battles by the model, 48 each).
For another kind of foe, make its side a `FieldForce` with a `FieldLedger` and call `SentTroops.fight`. If only some of the party go, as into a hideout, only their part of its strength counts.

A player's captains never leave the field by themselves.

Not built yet: leaving a rearguard.

## Friends

Players of one town fight side by side (`civ/field/RideIn`). Whose meeting it is stays the leader; everybody else is a friend.

- **Who:** anyone of the leader's town (`RivalCities.townOf`) within 96 blocks of where the armies met, in any stage from Creature on, who is in no fight or talk
  between armies of their own. With no army near they ride in alone. A teammate with a town of their own, an ally and a rival can't come, on either side.
- **How:** once the leader chooses to fight, or is attacked, each friend near gets a line with **Ride in** to click (`/town ride`). Using the leader's banner bearer asks the
  same without a chat line. Nobody is taken along unasked. The talk says how many friends are near, and **Fight on your own** keeps them out.
- **Until the horn.** Each friend who arrives has both sides drawn up anew (`Fields.joined`): the same dice, the same defences, and the orders already given (`FieldBattle.carry`).
  The battle takes up to as many places as everybody fills, and the best of all the side's troops go first. At least 10 seconds are left to form up after an arrival.
- **Orders.** Each player orders their own groups. The horn and the captains' plan are the leader's. Friends' groups show on the map and under pennants.
- **Leaving, logging out, falling.** Whoever falls orders on from behind the line. When somebody leaves, the leader too, their troops fight on under their captains while anyone of
  the side is there, and how it ends counts for them. Until then that party can't fight elsewhere, be ordered or change its troops (`Fields.fights`). Nobody comes back in. Once
  nobody of the side is left it is lost; before the horn only for the leader.
- **Defeat** costs each party its own fallen and morale, and each player their own defences. Winning is shared by strength: `docs/loot.md`.
- **The foe weighs them:** an army that thinks of attacking counts friends near on your side. They don't make a fight big enough for a battlefield.

**In a fight on the spot** and in a hideout a friend is in it from the first foe they or their companion hurt: the foes go for them from then on, until they die, log out or are 80 blocks away.
It stays the leader's fight, which is over when the leader leaves, and only the leader answers the chief. Where the leader has no town a teammate may help the same way. The blows of any
other player, or of their companions, do nothing to either side, and nothing there hurts them.

When a battle had to be fought on the spot because both battlefields were in use, or that one was, the player is told so.

## Orders

A leader's groups are run by the battle AI until they are told something, and again once they are handed back. `client/BattleOrdersClient` holds the
keys, all of them with the orders key (H) held: 1 to 7 pick a sort of troop (more than one press adds), 0 everyone; left click sends them where you
look, up to 64 blocks, and a drag draws the line they stand in; right click sends them at an enemy group or turns them to face the ground there; the
wheel changes shape; Q follow, E charge, R hold, F fall back (held a second: leave the field), C shots, G back to their captain, and before the horn B sounds it. A tap calls everyone
to you. Marks on the ground show each one's place before the button is let go, red where nobody can stand.

While the key is held the screen shows, without a panel (`docs/ui-kit.md`, "The thin style"): the letters down the left, what each mouse button would do now
under the crosshair (Attack only when an enemy is looked at), a small map top right, and along the bottom each sort of troop with its number, pennant,
how many stand and what it is doing. In a narrow window with many sorts only the one picked says what it is doing. `./gradlew runClient -Pshots=orders`
takes pictures of it and of the map at three sizes, also with all seven sorts.

Tab or the middle mouse button, with the orders key held, opens the wheel (`BattleWheelScreen`); on a controller the orders button does. It asks one thing: what
to do, in at most eight outlined slices with a picture each. The commonest eight come first, and the right mouse button or Y turns to the rest: advance, hold
shots, next shape, wait in reserve (22 blocks behind the front of their zone), leave the field, own call. Who it is for is the row along the bottom, moved along by
the scroll wheel, the numbers, a click or the bumpers: everyone, one sort of troop, or Plans, what all the captains are to do (`FieldCommand.PLANS`, the three simple
ones first), which hands every group back to them. Until the battle starts, sounding the horn has the charge's place, at the top. The middle says who is picked and what they are doing. Let go to give the order; one with a place goes where you
look. `-Pshots=wheel` takes pictures of it.

`FieldOrderPayload` carries an order and `FieldBattle.order` checks it: only the leader's own groups, only on the field, and only at groups their side knows of.
`core.field.FieldCommand` says where several groups sent to one spot stand, for the marks and the battle alike. Orders given before the horn are
carried out at the horn. `FieldGroupsPayload` tells the leader twice a second how their groups are, and `FieldSidesPayload` once who fights.

## Coming and going

Whoever glides, falls or jumps gets three seconds to land, and is then brought all the same: their way back leads to the ground or water below them (`FieldTrip.below`).
Over lava or nothing they are told to land. Flying in Creative, swimming and riding need no wait. On the field tips stay quiet (`Prompts`), and toasts other than
danger and the battle's own wait until the player is home (`BattleQuiet`).

## The battle screen

`client/BattleHud`, in the thin style (docs/ui-kit.md). It is up while the player leads an army on a battlefield, and answers who is winning, where the groups are and
what just happened, with no number to learn but how many stand.

- **One bar** of who still stands, a face and the count at each end. The pin is at your share of everyone standing. While some of your army wait for a place on the
  field, words beside your count say how many of it they are ("60 waiting"). It goes once all are in.
- **One line of words** under it when a group's mood changes, the gravest first (`core/field/FieldNews`). Before the horn it counts down, with the keys that
  sound it now. It also says when an army breaks and whom you felled.
- **Who fell**, at the right (`core/field/FieldFeed`): at most four short lines ("Your Line felled 3 Runners"), one for each group that fells another, with a count. Lords, heroes and
  players have their names and lines of their own. A line goes six seconds after it last changed, and all are away while orders are given. What you fell yourself is told under the bar.
- **How it ended**, once it has: a line in place of the news, and at the left what became of each sort of troop of yours: how many stand, are hurt, are dead and ran, who has
  learnt enough for the next rank, and how many you felled yourself (`core/field/FieldTally`). It stays until you go home.
- **A pennant over each group**, never over a single troop, with its sort and a thin line for how many are left. Yours always show, theirs while any of yours sees them.
  A gold outline wavers, a grey and ragged one runs. Those that would cover others slide up, the nearest lowest (`core/field/PennantRows`).
- **Your health** at the bottom left, away while the order cards are up.
- **A curve by the crosshair** on the side a troop's blow comes from, from the glint until it lands (`FieldBlowPayload`): white to guard. Red, in three pieces, is
  for heavy blows and shoves, which go through a guard: step away from those.

Courage is told in words only: steady, shaken when a group has under 65% of what it came with, wavering under 35%, and running once most of those left have run (`core/field/GroupMood`). The server picks the word, so the enemy's number
never leaves it. Minecraft's hotbar, hearts, food and boss bars, the pack column, goal lines and the look card are away meanwhile, and the ability slots show only
while one is still coming back. It needs no key, so a controller has all of it, and it fits a window of 320 by 240.

## Room for bodies

`BodyFit.stands` gives how wide and long a body is as drawn, since its hitbox is slim enough for doors. The ranks stand further apart for long bodies, blows reach from edge
to edge, and `Battle.apart` presses apart whoever stands in another, at most 0.08 blocks a tick. Only those who run or leave cross the field's edge.

## The map

M opens it on a battlefield (`BattleMapScreen`), and a small one shows beside the orders while H is held. `core.field.FieldMap` is the ground from above, a byte for each two blocks, sent
once (`FieldMapPayload`). It shows your groups, the enemy's that any of yours see, faded where they were last seen for 20 seconds, and you. Clicks, drags, numbers,
letters and the scroll wheel do as they do with the orders key held, at any distance. The battle goes on meanwhile.

Not built yet: the rally call and war cry, tier moves by key, and the calls that go with orders.
