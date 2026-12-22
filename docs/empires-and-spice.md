# Empires and spice

Voyage's trade and diplomacy. The plan and what comes next (envoy favours, stocking planets with life, relics) is
in the project's `research/voyage.md`, "Empires and spice". Every name here is a placeholder: empires are data
(`data/primordia/empires/*.json`, their people `data/primordia/empire/*.json`, temperaments
`data/primordia/temperaments/*.json`) and spice names are in the lang file.

## Spice

| Spice | Grows on | Ring | Base, credits a lot |
| --- | --- | --- | --- |
| Moonsalt | Hush | 1 | 4 |
| Brinepearl | Selke | 1 | 4 |
| Emberpepper | Scald | 2 | 6 |
| Frostclove | Brumal | 2 | 6 |
| Glowmace | Verdance | 3 | 8 |
| Skyanise | Loft | 3 | 8 |
| Dustroot | Fallow, once its land is Living | 3 | 14 |

- A lot is 4 items. A colony gathers 2 a dawn (more on better land), and more with a Works by a spice vent, into a
  store of 16 (see `docs/colonies.md`). Use the Outpost block to collect it or to set its route to a post.
- Every made planet grows one of the seven spices, rolled from the world seed and its address; dearer ones on fewer.
- A Trade Post also sells 4 lots a day of its own planet's spice.
- A post pays `base x demand x drift x glut` (`SpiceRules`): half on the planet where it grows, a quarter more for
  each ring between, half as much again if its empire craves it, a daily drift of a quarter either way, a tenth
  less for each lot sold there lately (floor 40%, clearing by a third each dawn), a quarter more for an ally.
- The first sale of each spice pays 40 DNA. Later sales pay credits only.

## Credits

Every price and payout in Civilization and Voyage is in credits: a number, never an item. "Credits" is a placeholder: the word stands in the
lang file once, as `primordia.ui.money.name`, and `MoneyTests` keeps it that way.

- **Purse.** Each player has one, from 0 to 1,000,000,000, saved by player in `primordia_money`, so death and a new stage
  don't touch it. It shows on the HUD for a moment when it changes, and on the galaxy map, the hail screen and the
  Shipyard. The purse screen opens from an envoy, the Town Hall or the Journal's You page.
- **Paying a player** works from the purse screen, within 16 blocks, and asks twice. There is no command for it.
- **Town fund.** Anyone in the town pays in; the leader and stewards spend it (`TownRoles.Act.FUND`; in a town of one or
  two, everyone), and only on what belongs to the town: stars and embassies. Spice routes pay into it. Its last 100 moves are
  listed with who made them. The leader alone (`Act.LEAD`) may pay some out to a
  member who is online, themselves included, so route income can buy ships and licences too. When someone who may spend it buys for the town, the fund pays if it holds the whole price,
  else their own purse does; a price is never split. Licences, ships and spice always come from the buyer's purse.
- **In Civilization** a market keeper sells its goods for credits and pays credits for Keepsakes, and the Fair's buyers pay
  the town fund.
- **Emeralds** change into credits at a Trade Post or a rival city's market keeper, one for one and never back, up to
  `emeraldsADay` (64) for each player each day. No price or payout is an emerald. It is still a gem: the third grade of
  bead, a treasure for the Town Chest beside gold and diamonds, the trader's mark on a Job Board, and a find in old sites.
  Emeralds a route had already sent to a pad before this still unload there.
- **In code** every move goes through `neoforge/money/Money`, over the rules in `core/money`, and posts a `MoneyEvent`
  with a reason. Nothing else keeps a balance or takes an item as money. `/primordia money give <n>` is for ops.

## Empires

The four written ones, nearest to home. The rest are in "The galaxy's empires".

| Empire | Temperament | Posts at the start | Craves |
| --- | --- | --- | --- |
| the Vashti Exchange | Trader: starts at +10 | Hush, Loft | Frostclove |
| the Korrund Ascendancy | Warlike: starts at -10, declares war on you at -35 | Scald, Brumal | Skyanise |
| the Lumen Choir | Devout: gifts count half as much again, -10 when you declare a war | Selke | Glowmace |
| the Tessellate | Builder: gifts count a quarter less | Verdance | Emberpepper |
| the Gloam | At war with everyone from the start, at -100 | none: they hold the Kiln | nothing |

- Use a Trade Post or its envoy. Standing is the same meter and stances towns use (`RelationLedger`, side kind
  `empire`): alliance at 70, peace at -9, one stance change a day.
- **War:** its posts turn you away, and a war party (3 plus the planet's ring) meets you once a day where it has a
  post. Near your outpost the party is a strike: if it holds the Outpost block for 20 seconds it takes at
  most a quarter of the spice in the store and nothing else. Three beaten parties and the empire asks for peace with 16 spice.
- **Alliance:** 16 spice as a gift, a quarter more at its posts, and its enemies cool toward you by 15.
- **Each dawn** (`EmpirePolitics`) the empires' own meters drift by trait and chance; they ally at 70, go to war at
  the temperament's threshold, make peace after 6 days (2 with an Envoy empire beside them), and the winner of a war
  between two that run posts takes one (never the last). The galaxy map's Empires button lists stances, posts and the news.

## The galaxy's empires

`core/galaxy/EmpireGen` makes one empire for every 12 stars from the world seed, the written four among them, so
the same world always has the same ones: name, colour, temperament, craved spice, a people from the species
generator, a home star outside the Home Cluster and the Gloam's seventh, and 1 to 4 stars to begin with. Nothing of
this is saved. What is saved (`primordia_realms`) is who holds which star now and each town's dealings.

| Temperament | Starts at | A gift is worth | Goes to war at | Hears of |
| --- | --- | --- | --- | --- |
| Trader | +10 | 1 | -60 | |
| Warlike | -10 | 3/4 | -35 | you beat its war party +5 |
| Devout | 0 | 1 1/2 | -60 | you declare a war -10, make peace +4 |
| Builder | 0 | 3/4 | -60 | |
| Scholar | 0 | 3/4 | -60 | a star charted +2, a species surveyed +2 |
| Warden | 0 | 1 | -60 | a world raised +8, lowered -15, a herd lifted -12 |
| Minstrel | +5 | 1 1/4 | -80 | a rare gift +4, a visit +2; cools after 5 days without one |
| Envoy | +5 | 1 | -80 | you declare a war -8, make peace +8; ends other empires' wars early |

Each kind of deed is heard once a day, and only by empires your town has met.

**Territory** (`core/galaxy/EmpireLand`). Each dawn an empire may settle a free star within a level 2 drive's reach
of its own, up to 8. In a war between two generated empires the stronger takes a border star every second day, up
to 12. Nobody loses its home star. A town's stars are those it was sold, given or ceded, and those where it has the
most colonies (`EmpireRealms.territory` is where colonies on stars plug in). A town's stars and colonies are never
taken.

**Hailing.** At a star an empire holds, the galaxy map has a Hail button; an envoy at a Trade Post opens the same
screen (`HailScreen`). The first of a town to speak to an empire makes first contact, and is named there.

| Ask | Needs | Does |
| --- | --- | --- |
| Trade, gift | not at war | as at a Trade Post |
| Trade pact | standing 20 | pays a tenth more, and counts lots |
| Embassy | 32 credits, from the town fund or your purse | standing +1 a day |
| Buy star | 30 lots along a pact, at a star that isn't their home | the star is your town's, for 96 credits and 16 a planet, from the town fund or your purse |
| Alliance | standing 70 | as below; after 10 days they give a border star, once |
| Borrow a ship | an alliance, and room in your fleet (1 to 4 by rank) | one ship from each such ally joins you on every planet and fights Corsairs, war parties and monsters. Shot down, one is back the next day |
| Shipyard | at a star they hold, not at war | licences for their maker's modules (32 credits a class) and three ships (96 or 192), at the standing the maker asks for: `docs/shipyard.md` |
| Demand | neutral, once in 7 days | two lots of spice if your stars, allies and wins outweigh theirs (-15), else -10 |
| War, peace | as at a Trade Post | war ends the pact and embassy; three war parties beaten and they cede the star, or their nearest to it |

**Jobs** (`core/voyage/EmpireJob`, `Jobs`). The written four each have three favours of their own first, one at a
time. After that, and with everyone else from the start, three jobs are open at once: deliver spice, survey species,
chart a star, bring down Corsairs, meet an empire, or a **hunt** (below). A job never expires and is replaced only when
it is done. Your home town offers three too, from the galaxy map at your home star. Raising a world, healing its
wildlife and escorting a ship are written and off (`Kind.live`) until those are in the game.

**Hunts** (`core/galaxy/Clues`, `neoforge/voyage/Hunts`; Spore's star and planet clues). A hunt names no star. The
empire gives two or three clues to the star and one to the planet, and the galaxy map's **Hunts** button (top left)
shows them and dims every light they rule out:

| Clue | Reads |
|---|---|
| Distance range | "12 to 24 from the black hole Vey" |
| About | "About 35 from Orrin", where the hunt was offered, to the nearest 5 |
| Between | "On the line from the black hole Vey to the blue giant Tal, nearer the first" |
| Toward the centre | "Nearer the centre of the galaxy than Orrin" |
| Star kind | "Its star: Blue star" |
| Planet | "World 2, counting out from its star", or "A cold world" when no other planet there is as cold |

The star clues leave 3 to 8 stars among those on the team's map; the planet clue leaves one planet. Landmarks are the
centre, black holes, and a seeded few young stars, blue giants and red giants (`Clues.landmark`: about one star in 15;
being a giant is a name only, so the galaxy's fingerprint doesn't move). Clues only name stars on the team's map; one
it has not charted is named by kind and direction ("an uncharted black hole, toward the rim").

- **FETCH** (every empire but the Gloam): what they lost is in a sealed case (a vault) at a wreck or vault site of the
  planet, else any site, else by the landing. Members are told the way on arrival. Use the case for **Lost Cargo**.
- **SEEK** (Traders and Scholars, with `spaceFlight` on): a ship adrifts in the Deep at the star, 3,300 blocks from
  the sun and 300 above the planets. Members in that system get its bearing every 15 seconds. Come within 12 blocks,
  in a ship or on foot, and its **Ship's Log** is yours with no click (to any member there). One hunt in three finds two Corsairs there first; the log can't be
  taken while one is within 64 blocks.
- Hand the find in at the empire like any job: pay and standing, and the hunt's copies leave your bag.

Multiplayer: a hunt is the town's, like every job; each member sees its clues and any member can find it and hand it
in. The case and the drifting ship give only to that town, so a rival who gets there first can take nothing from the
hunt; a case of a finished hunt is cleared when a member passes, and copies other members still carry of it go
within five seconds. The screens get a hunt's clues, never its place: rows carry no target. Hunts are drawn from the empire's seed, the town and
the job count, so two towns get different hunts and asking again draws nothing new. Targets are never in a town's own
space. Clues are made on the server; the map dims stars only from what the team's map already holds (a seen star's
place, a charted star's kind). Nothing happens while the town is offline: there is no timer. Settings: `clueHunts`
(offer hunts at all) and `clueHelp` (off: no dimming, only the words).

## Talking with empires

A hail is a conversation (`core/voyage/talk`, `voyage/Talks`, `client/HailScreen`). Everything that could be done at a
hail before can still be done, by the same acts and the same server checks; the talk is built round them.

- **The speaker** stands on the left, alive, in one of six moods: pleased, warm, wary, cold, hostile, afraid
  (`TalkRules.mood`: from the stance, the standing, what was just done, and whether your town is the stronger). The
  mood shows in its eyes and how it stands, in the lights of the room, and in what it says. From orbit you see the
  bridge of one of their ships; at a Trade Post, their city. Their colour and a mark made from their name are on both.
- **It speaks.** A line for each occasion (`Say`): greeting, each topic, each thing done or refused, each answer and
  each hail of theirs. Lines are data, `data/<ns>/empire_lines/*.json`: each file is a list of sets, a set names an
  occasion and may name temperaments, moods, stances and whether the speaker likes the pilot's philosophy. The sets
  that name the most are chosen first; the same line is never said twice running. The mod has 525 lines, with every
  temperament in its own voice. **Nothing is said that the rules don't back**: an occasion that claims your standing
  rose or fell is only spoken when it did (`TalkRules.honest`), and a test reads every line for such claims.
- **First words.** The first time your town speaks to an empire it chooses how: friendly, proud or plain. Each
  temperament feels that in its own way (`greet_warm` and `greet_proud` in its `deeds`).
- **Topics** on the right: Trade (the board; the local spice is bought on its own row), Jobs, Diplomacy (pact,
  embassy, alliance, a lent ship, a star, a demand, war and peace; each says what it does and why it is refused), the
  Shipyard, and Ask.
- **Ask** them about their people (what they honour and what they don't forgive, from their temperament), their
  neighbours and how they stand with each, their wars and treaties, what they crave, and where their stars are, which
  puts their home and their three nearest stars on your town's map as stars not yet flown to.
- **Standing you can read.** Under the speaker: the meter, with marks where a pact, an alliance, peace or war lie, a
  line saying how far the next one is, and what they last heard of your town. They remember the last eight things
  that moved them, each with its day and what it moved.
- **They hail you** (`Calls`): on first flying into their space; to thank or blame your town for a deed they heard
  of (if it moved them by three or more); to ask your town to stand with them when another empire declares war on
  them (a real choice: +8 with them and -8 with the attacker, or nothing); to say an ally has given you a star; to
  ask for peace; and **before they declare war**. An empire now warns a town when its standing comes within 15 of
  the meter at which it declares, and declares no sooner than the day after. A hail waits as a line on the HUD and is
  answered with the galaxy map key, or from the map at a helm. It never opens by itself, never comes while you are
  offline, and lapses after three days. At most four wait, one from each empire, the gravest kept.
- A hail answered from afar is talk only: trade, jobs and agreements still need their star or their Trade Post.

## The Gloam

- They keep their seventh of the galaxy and never settle or take a star. A pilot at war with them who orbits a star by
  their border is met by two raiders, once a day, until the Kiln is rekindled.

- Their cordon of 5 forms at the Kiln's hearth when a town at war with them comes near. While one guard stands the
  hearth can't be used. Beaten, it stays down until the next dawn; the first time pays 150 DNA.
- Their war party also meets a pilot landing on a ring 3 planet, once a day.
- They never come onto Living land, and never once the Kiln is rekindled.
- They alone take gifts from an enemy, at half worth. Peace at -9 lifts the cordon. Allying with them costs 40 with
  every other empire and ends those alliances.

## What waits at the Kiln

- The first time a town rekindles the hearth, the Kiln answers: the Forgeheart, a being of the forge's own fire, speaks
  in a call-style scene (`neoforge/voyage/Kiln`, `client/KilnSceneScreen`). It names the town, its philosophy, the
  worlds its team brought to Living and how it dealt with the Gloam (peace, broke them, or neither), and ends one of four
  ways: gardener (3 or more Living worlds), peacemaker, breaker or wayfarer. Lines are lang keys under
  `primordia.kiln.voice.`; the rules are `core/voyage/Kindling`. Anyone who lit it hears it again at the hearth.
- It gives the town the **Kindling**: a belt tool every member may then fit, with 42 charges for the town, never
  refilled. The charges are a pool (`Kindling.Pools`): the player who lit the hearth and their town draw on it, and so
  does anyone who joins that town later. A player keeps their pool wherever they go, and lighting the hearth again makes
  a new pool only for someone who holds none, so leaving a town or founding another never makes fresh charges. One use over a planet raises it to Living at once: both gauges to 50 and every row of life counted, so it
  holds without a census, with a wave of green running out from the ship. Refused over the Kiln itself, a planet that
  is Living already and anywhere that is not a planet (the home world, the Deep). It only moves gauges toward the middle,
  so another team's colony there loses nothing. Empires hear of it as a world raised.
- The galaxy map's Kiln line says which town lit it first and on what day. The Gloam's rules after rekindling are as
  above. All of it is saved in `primordia_voyage` (v7, `Kiln`).

## Debug commands (operators)

| Command | Does |
| --- | --- |
| `/primordia space empire list` | Every empire, its posts and how your town stands with it |
| `/primordia space empire meter <empire> <n>` | Set your town's meter with an empire |
| `/primordia space empire stance <empire> <neutral\|allied\|war>` | Set your town's stance |
| `/primordia space empire dawn [n]` | Run n dawns of empire politics now |
| `/primordia space empire party <empire>` | That empire's war party attacks you now (it fights only while at war) |
| `/primordia space empire cordon` | The Gloam's cordon forms round you |
| `/primordia space empire post` | Build this planet's Trade Post beside you |
| `/primordia space empire hail <empire\|home>` | Open an empire's hail screen from anywhere, or your town's jobs |
| `/primordia space empire star <empire>` | Its nearest star becomes your town's |
| `/primordia space empire job <empire\|home>` | Finish and hand in the first job there |
| `/primordia space empire ship <empire>` | Its ship joins you now |
| `/primordia space hulk [gloam]` | A hulk is left in front of you, yours to claim or strip |
| `/primordia space spice give <spice> [n]` | Give yourself spice |
| `/primordia space spice prices` | What every post pays your town today |
