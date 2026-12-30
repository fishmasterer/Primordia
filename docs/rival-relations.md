# Rival relations: feuds and living alliances

Design by Fable, 16 Dec 2026, approved by the owner. This is release 1 of 2. Release 2 (escalating enemies,
tribute, grudges, creature-stage history carrying over) is **not** in this document and must not be built here.

All numbers are invented and are checked at the next play-test checkpoint. Put them in plain-Java rules classes
under `core.tribe` (pattern: `RivalRules`, `RivalRaidRules`) with unit tests, and keep Minecraft code thin.

> **Dec 2026, after the Tribe playtest:** the chief's trials are replaced by music (`MusicRules`, `RivalMusic`): the chief
> plays the instruments a rival's chief calls for. Wherever this document
> says "trial" or "Trials", read a performance and the music route; saved data keeps the old names. All five rivals
> must now be won (`wins_needed: 5`), and each one won adds a carving to the player's Totem.

## Why

Today each rival is a separate checklist. Once won it is finished: a trade ally is 15 food a day and nothing else,
rivals have no opinion of each other, and the built `Stance` (alliance, war) is used by nothing in play. The aim
is that every choice about one rival costs or earns something with another, and that an ally stays a relationship.

## How rivals start, and what moves them (24 Dec 2026, after Spore)
- The first rival starts neutral (0) and the fifth hostile (-60). The second and third are wary (-30), and the fourth is
  wary or hostile by the tribe's id. Personality nudges the number, never the mood. Rivals past the fifth and Nether
  ones are rolled (`RivalPersonality.startMeter`). Rivals already settled keep their meter.
- Taking food from their store costs 15, a fallen guard 10 and a raider killed at your camp 5; the Totem or the chief falling still costs 25.
- **A hostile rival needs food before music**, on the day itself (a counted gift, or a load of what it trades). The
  others listen at once. Being turned away costs nothing.
- **A gift buys a minute's peace.** A hostile camp holds off for 60 seconds after a counted gift, unless the chief's side
  strikes one of them.
- **It joins at 90.** See the next section: one meter, however it was warmed.
- Robbing them, breaking or burning their Totem, or a demand ends the minute of peace a gift of food buys.
- A camp of fewer than 3 is not raided.
- Hostile rivals raid on 35% of nights they may, about one raid in four nights, with one more raider for each teammate
  at home (three at most).
  The server setting `tribeRaidLevel` makes it 20%, 35% or 50% of nights, and one raider fewer, as many or two more.
- A wary rival at -20 or below may send a thief by day (`docs/wild-events.md`, Food thief).
- **What a win hands over** (`RivalSpoils`, `Spoils`), on every route: one of the rival's huts as a stake that costs no
  food, from a short list by its diet, and a beaded Hide piece (head, chest, legs and feet for the first four rivals; the
  bead by its diet, the grade by its size). The Rivals tab names it before the win. A chief who is away gets it on their
  return (`SpoilsOwed`); a rival won before Dec 2026 owes nothing.
- A coloured mark over a rival's Totem says how it feels, to the tribe's team within 48 blocks (`RivalMoods`).

## One meter, five wants (27 Dec 2026)

Rules: `core/tribe/RivalWants` and `RivalTribe` (`Meeting`). Game side: `neoforge/tribe/RivalMeetings`, `RivalMusic`,
`RivalRaids`. By peace there is one way to win a rival and many ways to walk it: its relation meter. At **90** it
offers to join, and the chief accepts at its Totem with an empty hand. Counting songs or trade points wins nothing.

**No day sets the pace (30 Dec 2026).** What is done for a rival is food, music or a fight (`RivalWants.Deed`). The same
kind in a row is worth less and then nothing, until another kind is done or a new day comes. So a first rival can be won
within half an hour of founding, and no one easy thing repeated wins any. Trading is no deed: it neither uses this up nor
starts it again.

| Deed | Warms by |
|---|---|
| Gift | as before, 3 in a row, never past 55 |
| Trader's run | 6, never past 55 by itself |
| Deal by the chief | 6 a load, 9 a rush, 15 a big order (`docs/trade-deals.md`) |
| Pact, once | 30 |
| Good song | 12 alone, 20 with kin, 30 with a full band; a third of that after the first until its want is met or a new day comes, and after three in a row it has heard enough until something else is done (a Musical one still hears more until its want is met). A failed song can be tried again at once |
| What it wants most | 50 the first time, 15 again once a good song came since (a Musical one's: a gift), or on a later day |
| Another rival won | 10 to each of the rest |

What each wants, by its place (`RivalKind`):

| Rival | Wants |
|---|---|
| 1, Hungry | two loads of its own food |
| 2, Proud | your best kin to beat its best fighter: a bout of a minute, first to 30% health yields, nobody dies. A lost one, or one the chief walks away from, still warms it by 10, once a day. It can be fought again at once |
| 3, Musical | a song with a full band and not one note missed |
| 4, Frightened | the beast that prowls round its camp driven off. That also counts as feeding it |
| 5, Warlike | one of its raids beaten back. The chief can dare it at its Totem (an empty hand, twice), and it sets out once they are home. A camp of fewer than 3 can't. In the Nether, from where no raid comes, it is a Hungry one |

- A ripple (Part 1) from one deed is 30 at most.
- **Trails.** Once the chief has been to a rival's camp twice, the grass between the two camps wears down to a path and the
  chief, the kin and the pack go 30% faster on it.
- **Older saves** (`SaveFormats.rivalMeetings`): an unwon rival's songs and route points are turned into the meter they were
  worth of the way (30 a song, 5 a point, no further than 60 for points and 90 in all) and paid the first time it is
  looked at. The meter is only ever raised by this. Won rivals stay won.

## Part 1: rivals care about each other (feuds)

### Data
- Each pair of one tribe's rivals has a meter in the existing `RelationLedger`, between `Side.tribe(rivalA.id)`
  and `Side.tribe(rivalB.id)`. No new storage.
- Since Dec 2026 the built-in `rivals.json` settles 5 rivals (6, 8, 8, 10 and 12 members) and a town needs all
  five (`wins_needed: 5`). Packs without `wins_needed` still need every rival.
- Set when the later rival of the pair appears (`Rivals`, where `startMeter` is applied today). With three rivals
  there are three pairs. Deal the values **-60 (feud), -20 (wary), +30 (friends)** over the three pairs, shuffled
  by the player tribe's seed, so every world has exactly one feud and one friendship. With fewer or more rivals
  (datapack `count`), cycle through the same three values in pair order.
- Worlds saved before this release: deal the pairs the first time rivals tick after loading, if no pair is known
  (`ledger.known`).
- Names for display: meter <= -50 "feud", >= 10 "friends", otherwise nothing shown.

### Ripples
When the player tribe's meter with rival A changes by `d` because of a **deliberate act** (delivery, passed or
failed trial, gift, guard defeated, attack on the camp, theft from their store), every other placed, unwon rival B
reacts once:

| A and B are | Change to the player's meter with B |
|---|---|
| in a feud | `-d / 2` (help my enemy and I cool, hurt my enemy and I warm) |
| friends | `+d / 3` (help my friend and I warm, hurt my friend and I cool) |
| neither | 0 |

- Integer division, rounding toward zero. A ripple of 0 is not applied and not announced.
- Ripples never cause further ripples. Starting meters, daily goodwill fade and raid outcomes at the player's own
  Totem do not ripple.
- Personality does not scale ripples.

### Winning ripples (one-off, on the win)
| A was won by | A's feud partner | A's friend |
|---|---|---|
| Raid (camp destroyed) | +20 | -25 |
| Trade or Trials (ally) | -15 | +15 |

### What the player sees
- The rival card and Totem rivals tab gain one line per relationship: "Feud with the <name>" or "Friends with the
  <name>". Shown from the moment both rivals exist.
- When a ripple moves B into a different mood (`RivalRules.mood`), the chief gets one chat line:
  "The <B> heard what you did for the <A>. They are now <mood>." (use "did to" when `d` is negative).
- A ripple that does not change the mood is silent.

### Guardrail
No route is ever closed for good. A feud can push a rival to Hostile, which pauses Trade with it (existing rule),
but a Hostile rival always takes food, and once fed that day it listens, so the way back always exists. Add a unit test that walks the
worst case: ally the feud partner by trials, then recover the other rival to Friendly by gifts and trials.

## Part 2: living alliances

### Who is an ally
A rival won by **Trade** or **Trials**. On that win:
- raise the meter to at least `RelationRules.ALLY_MIN` (70) and set the ledger stance to `ALLIED`;
- the camp stays populated and visible (today a won rival's camp members stop showing; an ally's must stay, and
  must not be attackable by accident: tribe members never target them, and they never target the tribe).

A rival won by Raid is gone, as today.

The meter stays live after the win. "Allied" below means: won by Trade or Trials **and** stance `ALLIED`.

### a) Allies defend you
When a rival raid on the player's Totem spawns its raiders (`RivalRaids.spawn`), each ally with members sends
helpers:
- 2 fighters, or 3 if the meter is 85 or more. Never more than the ally has members.
- They appear 10 seconds after the raiders, on the side their own camp lies (same placement maths as raiders),
  target raiders only, and leave (despawn) when the raid ends.
- An ally that is friends with the raiding rival sends nobody and says so:
  "The <ally> will not fight their friends, the <raider>."
- Chat when they arrive: "The <ally> have come to help."
- Helpers killed in the fight cost the ally nothing (keep it simple).

### b) Allies join your raid
Blowing the **Call Horn** within 16 blocks of an ally's Totem asks for a war party:
- 3 fighters follow the chief like pack members for 10 minutes (12,000 ticks), then walk home and despawn.
- Costs 10 meter (a favour spent). One war party per ally per in-game day.
- Refused, with a chat line and no cost, when the meter is under 70 or a party was already sent today.
- The party will not attack a rival their own tribe is friends with: they stop following and go home when the chief
  strikes a member of that rival, with "The <ally> will not raid their friends."
- The horn's existing behaviour elsewhere is unchanged.

### c) Allies call for help
- At dawn, each ally rolls a 25% chance to call for help, at most once every 3 in-game days per ally and one call
  at a time per tribe. Only rolls while the chief is online and within 128 blocks of their own Totem (the raid
  rule), and not during a raid on the player.
- The attacker is the ally's feud partner if that rival is unwon and has members; otherwise a wild alpha.
- Chat: "The <ally> are under attack by the <attacker>. Reach their camp before dusk."
  Also a line on the ally's rival card while the call is open.
- When the chief comes within 48 blocks of the ally's camp, 3 to 4 attackers spawn 24 to 32 blocks out and go for
  the camp. They target ally members, the chief and tribe members.
- **Answered** (all attackers defeated before dusk): +10 meter, 30 DNA, and if the attacker was a rival, the usual
  ripple for hurting that rival does **not** apply on top (the +10 already rippled).
- **Ignored** (dusk comes first, or the chief never came): -15 meter, the ally loses one member (never its last),
  attackers despawn.
- The DNA is deliberately small and rate-limited so `DnaPerHourSim` targets hold. Add it to the sim.

### d) Strengthening allies
- Each ally has an **arms level**, 0 to 3, saved on `RivalTribe`.
- The chief uses weapons on the ally's Totem: any sword, axe, bow, crossbow, trident or shield (the tribe's spears and
  shields are only role tools drawn on members, not items). Every 4 weapons given raises the level by 1. Extra weapons at level 3 are handed back.
- Each level gives that ally's fighters +15% health and +15% damage. This applies to helpers, war parties and the
  ally's members when defending their own camp in a call for help.
- The rival card shows "Arms: level N of 3".
- Food gifts keep working as today (meter and goodwill). They are the way to repair a slipping alliance.

### e) Losing an alliance
- Striking an ally's member or Totem uses the existing attack penalty (-25, Forgiving halves it) and ripples.
- The ledger already breaks an alliance at -50. A broken alliance means: no helpers, no war party, no calls for
  help, and the trade route food stops.
- The win still counts for stage progress. It is never taken back.
- The alliance re-forms by itself when the meter is back to 70 (stance cooldown of one day applies), with
  "The <ally> stand with you again."
- A former ally does not raid the player in this release. That belongs to release 2.

## Config
One server config switch, next to the raids switch: `rivalAlliances` (helpers, war parties, calls for help). Feuds
and ripples are always on.

## Tests
- Core unit tests: pair dealing (exactly one feud and one friendship for three rivals, stable for a seed), ripple
  arithmetic and rounding, no chained ripples, winning ripples, helper count, war-party refusal rules, call-for-help
  eligibility and both outcomes, arms levels and the stat multiplier, alliance break and re-form, the guardrail walk.
- Game tests: a delivery to A moves B when they feud; helpers spawn in a raid and target raiders; the horn at an
  ally Totem gives a party and costs 10; an answered and an ignored call for help; an ally camp stays populated
  after a Trade win.

## Out of scope (release 2)
Hostile rivals that grow and demand tribute, grudges after failed raids, rivals raiding each other off-screen,
former allies turning on you, and creature-stage species standing setting a rival's starting mood.

## Offers from saved tribes

Rules in `core/tribe/TribeThanks`, world side in `tribe/TribeOffers`. Each time a town answers an allied tribe's call
for help, that tribe remembers it. Once a town exists, a tribe that remembers may send it an offer: at most one every
6 days, a 1 in 4 chance each day after that, and never while 2 are waiting. An offer is a gift of materials, food or
money (larger for up to 4 saves) or, from a tribe saved at least twice, sometimes a champion: one of its kind with
half again the health and attack, who joins the town's citizens if there is room. Offers wait at the Town Hall for 5
days under the Offers button. The leader or a steward accepts or declines; every member is told when one arrives and
how it was answered, and can read it there.

## The Other towns menu

`civ/TownsMenu`, `client/TownsScreen`. Every city and town yours has met has sent somebody to your square, who stands by its banner in its colour (`core/civ/rival/EnvoySquare`,
`./gradlew yardTests`). Where your Hall is too far off to be seen, or in another world, they stand on the ground you are over instead (`client/MusterYard`). Eight stand there at once; where there are more, they come in turns. A click or the wheel chooses one, what can be done about it is a row of words, and the
gold button does it. What you know tells the rest. What concerns your own town (Peaceful or Open, grand acts, the conquest, a union) is under Your own town. After an act nothing
else takes its place under the mouse, so that a second click does nothing by mistake.

## A won city's ways

Each city your town holds does something for you by its trait: a Merchant city sends a quarter more money, a
Builder city half again as many materials, a Devout city keeps its own peace (+2 loyalty a day) and a Martial city
beats off raids without your guards. A Hermit city sends its tribute and nothing more.

The town's leader can change a held city's ways from its card in the Other towns menu ("Change its ways"). The first change after winning it is free and needs no governor, as Spore lets you
keep a won city's type or make it yours. After that it costs
400 credits per city level and 15 loyalty at once, the city must have its governor and not be under siege, and its ways
then stay for 6 online days. An Occupied city can't be changed if the loyalty cost would make it rebel. No city can
be made a Hermit. Where several towns hold a city, only the one with its seat decides.

The change is the city's own, for every town: its trait is what every player sees and what it likes from then on.
Its streets keep the look they were built in (`RivalCity.founded`). Rules: `core/civ/rival/CityWays`.
