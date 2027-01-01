# Empires and spice

Voyage's trade and diplomacy. The plan and what comes next (envoy favours, stocking planets with life, relics) is
in the project's `research/voyage.md`, "Empires and spice". Every name here is a placeholder: empires are data
(`data/primordia/empires/*.json`, their people `data/primordia/empire/*.json`, temperaments
`data/primordia/temperaments/*.json`) and spice names are in the lang file.

## Spice

| Spice | Grows on | Ring | Base, credits a lot |
| --- | --- | --- | --- |
| Moonsalt | Hush | 1 | 200 |
| Brinepearl | Selke | 1 | 200 |
| Emberpepper | Scald | 2 | 300 |
| Frostclove | Brumal | 2 | 300 |
| Glowmace | Verdance | 3 | 400 |
| Skyanise | Loft | 3 | 400 |
| Dustroot | Fallow, once its land is Living | 3 | 700 |

- A lot is 4 items. A colony gathers 2 a dawn (up to 6 on better land), and more with a Works by a spice vent, into a
  store of 16 (see `docs/colonies.md`). Use the Outpost block to collect it or to set its route to a post.
- Every made planet grows one of the seven spices, rolled from the world seed and its address; dearer ones on fewer.
- A Trade Post also sells 4 lots a day of its own planet's spice.
- As in Spore, each post buys only three spices, never its own, each at one of ten steps from 0.6 to 3 times its
  worth, and draws all three again every day from the world seed (`SpiceRules.wants`): the same for everyone, so nobody
  can reroll it. The draw leans to what grows on worlds unlike the post's own (`Spice.unlike`: heat, water, air and life), so the
  hot world's post wants the cold moon's spice more often than any other, though any may come up. 4% less for each lot sold there lately (floor 40% at 15 lots, half of it clearing each dawn), which is ours
  because several towns sell to one post; a quarter more for an ally. A post asks half its spice's worth for its own
  spice. What an empire craves counts for gifts only.
- A colony's route may be set to any post but its own spice's. It sells on the dawns that post buys the spice; until
  then the spice waits in the store.
- A city of a planet's people works the vent nearest it, within 200 blocks (`docs/planet-peoples.md`, "Cities").
  A team may buy its spice at the city's market at the source price once the city likes the team, or take a lot by hand
  from the vent once a day, which the city remembers as stolen. A Friendly city buys the planet's spice at its whole worth
  (`docs/planet-peoples.md`, "Dealing with a city").
- **Spice trades through the hold, as in Spore** (interiors brief R1; the decomp's `SPSpaceTrading.cpp` checks the ship's
  cargo on every trade). A post buys spice only out of the hold of the trader's ship, and what it sells goes into that hold
  (`Cargo`): the ship they ride or stand inside, else their own that is out within 64 blocks in the same world. A friend
  flying the owner's ship trades from that ship's hold. A purchase that won't fit is refused ("No room in the hold") and no
  credits move; each stack is held to the game's own 64. With no ship near, the screen's rows say "Bring your ship".
  Gifts of spice and jobs that ask for spice take it from the hold too. Collecting at the Outpost block fills the hold of
  a ship near by, and the rest goes to pockets, since carrying is not selling. Spice can still be carried in pockets, to
  load and unload by hand; it just isn't sold from there.
- Spice, job freight and relics are **ship goods** (the item tag `primordia:ship_goods`). Inside a ship, any container but
  the ship's own hold hands them back as it is closed: to the player's pockets, then the hold, then by the door. So no room
  of chests stands in for holds.
- The first sale of each spice pays 40 DNA. Later sales pay credits only.

## Credits

Every price and payout in Civilization and Voyage is in credits: a number, never an item. "Credits" is a placeholder: the word stands in the
lang file once, as `primordia.ui.money.name`, and `MoneyTests` keeps it that way.

- **The scale.** A credit is one of the Civilization stage's sporebucks: a house at Spore's 1,600 costs 1,600 here. Until then
  Spore's 1,000 had been 20 credits, so every price, payout and saved sum was raised by 50 at once, which changed no balance.
  Older saves are raised as they load (`SaveFormats`: `money` v2, `realms` v9). Space's own sums are far bigger in Spore, so
  they go through `EmpireRules.fromSpore`, one credit for 125 of its coins (`price_scale`, 0.008). That is set by what a grown
  home earns, 13,000 to 15,000 a dawn: a star is two or three dawns. The Embassy and licences are not on it: they stay at
  1,600, about one job's pay.
- **Purse.** Each player has one, from 0 to 1,000,000,000, saved by player in `primordia_money`, so death and a new stage
  don't touch it. It shows on the HUD for a moment when it changes, and on the galaxy map, the hail screen and the
  Shipyard. The purse screen opens from an envoy, the Town Hall or the Journal's You page.
- **Paying a player** works from the purse screen, within 16 blocks, and asks twice. There is no command for it.
- **Town fund.** Anyone in the town pays in; the leader and stewards spend it (`TownRoles.Act.FUND`; in a town of one or
  two, everyone), and only on what belongs to the town: stars and embassies. Spice routes pay into it. Its last 100 moves are
  listed with who made them. The leader alone (`Act.LEAD`) may pay some out to a
  member who is online, themselves included, so route income can buy ships and licences too. When someone who may spend it buys for the town, the fund pays if it holds the whole price,
  else their own purse does; a price is never split. Licences, ships and spice always come from the buyer's purse.
- **In Civilization** a market keeper sells its goods for credits, and the Fair's buyers pay
  the town fund.
- **Emeralds** change into credits at a Trade Post or a rival city's market keeper, for 50 each (`MoneyRules.EMERALD`) and never back, up to
  `emeraldsADay` (64) for each player each day played (`WorldClock.playedDay`; sleeping gives no more). No price or payout is an emerald. It is still a gem: the third grade of
  bead, a treasure for the Town Chest beside gold and diamonds, the trader's mark on a Job Board, and a find in old sites.
  Emeralds a route had already sent to a pad before this still unload there.
- **Downed ships** sometimes drop a little, Spore's rule: by the ship's kind and its owners' strength, paid to whoever
  brought it down with the reason `ship_drop`. A Corsair pays one time in four. See `docs/shipyard.md`, Hulks.
- **In code** every move goes through `neoforge/money/Money`, over the rules in `core/money`, and posts a `MoneyEvent`
  with a reason. Nothing else keeps a balance or takes an item as money. `/primordia money give <n>` is for ops.

## Empires

The four written ones, nearest to home. The rest are in "The galaxy's empires". The names below are the first of eight
each of the four may have: `names` in its file. A new world draws one from its seed, and a people from the species generator in the
empire's colour, as the galaxy's other empires have (`EmpireGen.cast`). Temperament, colour, posts, home, craved spice and favours are the
same everywhere, and so is everything about the Gloam. An empire with no `names` keeps its `name` and its `body` design in every world.

- `Empires.all()` is the data; `Empires.get` and `EmpireRealms.everyone` have this world's names, so text shown to players comes from those.
  A favour's text may name another empire by its id in braces (`{primordia:tessellate}`).
- Worlds from before this keep the names and bodies they had: `EmpiresVary` in `primordia_galaxy`, set when a world's galaxy is first made.
- The ship makers (Exchange, Ascendancy, Choir, Tessellate) are lines sold by every empire of a temperament, so their names don't vary.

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
  between two that run posts takes one (never the last). The galaxy map's **Empires and news** (Empires beside a star) lists stances, posts and the news.

## The galaxy's empires

`core/galaxy/EmpireGen` makes one empire for every 12 stars from the world seed, the written four among them, so
the same world always has the same ones: name, colour, temperament, craved spice, a people from the species
generator, a home star outside the Home Cluster and the Gloam's seventh, and 1 to 4 stars to begin with. Nothing of
this is saved. Peoples of planets who reach space found empires of their own, which are saved (`docs/planet-peoples.md`, "Reaching space").
What else is saved (`primordia_realms`) is who holds which star now and each town's dealings.

| Temperament | Nature | A gift is worth | Goes to war at | Feels most |
| --- | --- | --- | --- | --- |
| Trader | +10 | 1 | -60 | |
| Warlike | -10 | 3/4 | -35 | you beat its war party +5 |
| Devout | 0 | 1 1/2 | -60 | you declare a war -10, make peace +4 |
| Builder | 0 | 3/4 | -60 | |
| Scholar | 0 | 3/4 | -60 | a star charted +2, a species surveyed +2 |
| Warden | 0 | 1 | -60 | a world raised +8, lowered -15, a herd lifted -12 |
| Minstrel | +5 | 1 1/4 | -80 | a rare gift +4, a visit +2 |
| Envoy | +5 | 1 | -80 | you declare a war -8, make peace +8; ends other empires' wars early |

The deeds column gives what one event is worth to that temperament; the full rows are in `empire_deeds/`.

### Standing that fades (brief G)

An empire's standing with a town is not a running total any more. It is made of what the empire remembers, as
Spore's empires keep it (`core/faction/Memories`, game side `voyage/Standing`):

    standing = nature + fit + the sum of memories, clamped to -100..100

- **Nature** is the temperament's `start`. **Fit** is how the town's philosophy sits with the temperament
  (`TalkRules.fit`, -10 to 10: what the philosophy likes or dislikes, plus the temperament's own `likes`). It is
  settled once, from the first member of the town (in the town's order) who has a philosophy. Neither fades.
- **A memory** is one row per kind of deed for each town and empire (`EmpireDeeds`, about 60 kinds). A new event of
  the same kind adds to its row. Each kind's tuning is data, `data/<ns>/empire_deeds/<kind>.json`: a `default` row
  and a full row for each temperament that feels it its own way (`by_temperament`), each of the six numbers Spore
  keeps: `base` (what one event is worth), `repeat` (each further event the same day is worth this share of the one
  before; 0 means once a day), `min` and `max` (the furthest the kind can ever move standing), `decay` (points a day
  back toward 0; 0 never fades) and `size` (a multiplier of an event's own size: a gift's worth, a job's standing, a
  tool's number). A data pack temperament feels every kind by its default row.
- **Caps.** An event that would pass its kind's cap adds only what fits. When nothing fits, the act still happens,
  the floating number on the hail screen says "no effect", and the speaker says so (`Say.NO_EFFECT`, `GIFT_SHRUG`).
- **Fading** runs at dawn. Every memory moves toward 0 by its row's decay, so a grudge is forgiven and a gift
  forgotten. **For a town with nobody on, good memories do not fade** (grudges still do): a town never loses a pact
  or an alliance it did nothing to lose.
- **Peace wipes the slate**, as the decomp shows: every memory goes, even one that never decays, and the war is left
  as one `was_at_war` grudge. That holds for peace asked at a hail and peace an empire sues for. Unlike Spore, the
  grudge is softened so standing never ends below the peace floor (-9): otherwise a warlike empire would go straight
  back to war over the last one. A star ceded when an empire sues for peace is part of the treaty, so it is wiped too.
- **Fit** is taken from the town's first member with a philosophy, the first time it is known, and never changes.
- **Who did it.** Each row names the member who did its latest deed, and a deed that costs standing tells every
  member of the town who is on, by name (once a day for each player, empire and kind).
- **Bands.** The meter is read in five bands from four thresholds in `data/<ns>/empire_bands/standing.json`. They carry
  the glossary's names (Hostile to Allied) and only label the standing bar; stances read the meter itself.
- **Old worlds.** The first time a town and empire from before memories are looked at, their whole meter (less nature
  and fit) becomes one memory, `old_standing` (fading a quarter a day) or `old_grudge` (half a day), so nothing
  changes on the day a world updates. A meter set from outside (the debug command) is kept as a `decree`, which
  fades slowly (a tenth a day) and goes at peace. Any other code that moves an empire's meter directly is logged as
  a warning: it should feel a kind through `Standing.feel` instead.

Where each kind is fired today:

| Kind | Fired by |
| --- | --- |
| `chart_star`, `survey_species`, `world_raised`, `world_lowered` | as before, now with who did it; every empire met hears |
| `greet_warm`, `greet_proud` | first words, once |
| `compliment`, `insult` | new choices on the Diplomacy topic, once a day each |
| `spoke`, `visit` | the first dealing in a day: a hail (answered or made), or a landing at their post |
| `ignored_hail` | a call of theirs that lapses unanswered (not a greeting) |
| `sanctuary` | the town's sanctuary planet reached 5, 10 or 20 species, once each; Wardens feel it most, then Scholars |
| `gift`, `rare_gift`, `trade_done` | a gift of spice (sized by its worth), a rare one, a lot bought or sold |
| `job_done` | a job handed in, sized by its standing |
| `embassy` | each dawn while the embassy stands and you are not at war (max 50, as in Spore) |
| `cheered` | a cheer ray or Fireworks over their post, city or camp: 3, 6 or 12, and 3 (max 50 for all of them together, 30 for the Gloam; two uses of each a day) |
| `demanded`, `pushed_too_far` | a demand for tribute (more if they gave in), and a third in 30 days |
| `allied`, `alliance_broken`, `declared_war`, `was_at_war` | stance changes, and the grudge after peace |
| `declare_war`, `make_peace` | every other empire met hears you started a war or made peace |
| `beat_them`, `shared_enemy` | a war party of theirs beaten; one of an empire they are at war with |
| `ally_of_enemy`, `gloam_ally`, `sided`, `sided_against` | as the old fixed numbers were |
| `gloam_peace` | peace with the Gloam: -20 with every other empire met, held while it lasts, then it fades by 0.5 a day |
| `took_star` | a star ceded to you after three beaten war parties, or taken by war (never decays) |
| `took_their_star` | a star taken by war from somebody else: every other empire met hears. -6, -12 for the loser's allies, +3 for Warlike ones, to -30 at most, fading 0.1 a day. Halved if the town stopped or spared more of the loser's ships over that star than it sank in this war (`StarMemory`, `StarWars.ship`) |
| `won_force`, `won_influence`, `won_trade`, `won_union` | once, when an empire first meets the town: how it won most of its cities (`Philosophy.civilization`), fading 0.5 a day. On top of the philosophy's fit. An empire the town had met already is told nothing. After a union it is `won_union`, and for the first empire ever met `union_ended` instead |
| `city_razed` | a city destroyed after it raised its white flag; its allies feel it too |
| `uplifted` | a town's Monolith brought a people to space: every empire it has met hears |
| `raised_us` | the young empire that Monolith made remembers its town (never decays) |
| `union_ended` | the town ended its Civilization stage in a union: the first empire it ever meets, once |
| `deal_broken` | an ally's ship lost |
| `building_broken` | a block of their post broken (once a day) |
| `tool_good`, `tool_bad` | a climate tool used within 64 blocks of their post (good when it pushes toward life), or a weapon fired there; sized by `ShipPart.standing` |
| `galactic_bad` | a tool with a galactic number: every empire holding a star within its radius of your home hears (no tool has one) |
| `species_ended` | a species of theirs lost or ended by the town, by sickness, a Cull or the Species ender; Wardens never forget |
| `used_great_weapon` | a planet broken (`docs/planet-tools.md`, "The World breaker"): every empire the town has met with a star within 44 of it, never decays; the Gloam are glad |
| `job_taken`, `job_failed`, `gift_accepted`, `trade_declined`, `demand_refused`, `tribute_withheld`, `good_offer`, `bad_offer`, `joined_alliance`, `ship_downed`, `ally_ship_downed`, `citizen_taken`, `goods_stolen`, `city_flooded`, `city_panicked` | tuned and named; fired by the later briefs that add the act |

The old once-a-day rule, boredom (`bored_after` is no longer read) and the philosophy's one-off lean at first
meeting are gone: repeats, fading and fit do their work.

**Territory** (`core/galaxy/EmpireLand`). Each dawn an empire may settle a free star within a level 2 drive's reach
of its own, up to 8. In a war between two generated empires the stronger takes a border star every second day, up
to 12. Nobody loses its home star. A town's stars are those it was sold, given or ceded, and those no empire
holds where it has the best colonies (`StarClaim`): on the planet at the highest level, then with most buildings, then founded first. A town's stars and colonies are never
taken.

**Hailing.** At a star an empire holds, the galaxy map has a Hail button; an envoy at a Trade Post opens the same
screen (`HailScreen`). The first of a town to speak to an empire makes first contact, and is named there.
The very first welcome a town gets comes from whichever awake empire would like it best (`FirstMeetings.welcomes`), and an
empire's first line names how the town won Civilization (`first_won_*` in `empire_lines`).

| Ask | Needs | Does |
| --- | --- | --- |
| Trade, gift | not at war | as at a Trade Post; or a gift of credits, small, fair or generous (below) |
| Trade pact | standing 20, and room: a town holds 1 to 6 pacts in all, by rank | pays a tenth more; a bar toward buying a star fills by trade (below) |
| Embassy | a first alliance with any empire (the badge Common cause at tier 1) or the badge Stargazer at tier 3 (Spore: Diplomat 5 or Traveler 5), and 1,600 credits, from the town fund or your purse | a building: set down within 64 blocks of one of their Trade Posts or cities, standing +1 a day while it stands. While allied, they fill and mend your ship from orbit at their stars, once a dawn (`Depots.embassy`). One for each empire. Embassies opened before it was a building go on without one |
| Buy star | a pact whose bar is full, at a star that isn't their home | one of five offers (below); sold, the star is your town's, paid from the town fund or your purse |
| Alliance | standing 40, and the day's roll (below) | as below; an Influence bar fills, and full, they give a border star, once (below) |
| Ask for a ship | an alliance, and none of theirs lost today | their ship joins your fleet (below) |
| Shipyard | at a star they hold, not at war | licences for their maker's modules (1,600 credits a class) and three ships (12,000 or 24,000), at the standing the maker asks for: `docs/shipyard.md` |
| Demand | neutral, once in 7 days | two lots of spice if your stars, allies and wins outweigh theirs (-15), else -10 |
| War, peace | war as at a Trade Post; peace for one of five offers (below) | war ends the pact and embassy; from three war parties beaten they may sue for peace on a call, with a sum, and cede the star or their nearest to it |

### The card for a star

A charted star of an empire you have met, and one only its own people live at, has a card over the galaxy map (`client/StarCard`): press
**Win this star** beside it, or double-click the star from further out. The map goes on drawing the star; the view goes to its largest
world. Trade hangs on their trading ship, Influence on their world and Force on their warships, each saying open, half open or shut and
why. The three bars are along the bottom, and it opens on the one furthest along (`StarBars.leading`). A click picks a way, and a second
one does what the gold button does: fly there, sell, make an offer, talk, or on to the worlds. A people's star has one bar. An empire's
home star says that only Force wins it. What it says comes from `StarCards` in `Empires.chart`: also `TradeDay` and `InfluenceDay`, what the
next dawn adds, `Route`, `Craves`, two ships of their yard (`Fleet`) and how many stars your town holds (`Stars`).

**How it is introduced.** While a town holds fewer than 4 stars and has not set out to win one, the map has a gold light and "you could
win this star" on the nearest charted one that Trade or Influence is at least half open to, or whose people are partly won
(`StarFollow.chart`). Picking a way on a card sets the town's one goal of this kind (`StarFollow`, a mark in `EmpireRealms.Data`), and
the light goes out. The first lot sold by hand under a pact says what it added.

`core/voyage/StarCardPlan` places all its words, so `./gradlew starCardTests` can lay it out with the longest names at six sizes of window and
fail if any leave their room or cross. `-Pshots=star` takes its pictures from the title screen, and the galaxy map's set has them too.

### Deals and demands (brief H)

The numbers that are Spore's own are in `data/primordia/space_tuning.json`, read by `core/voyage/SpaceTuning`, at Spore's
size, and so are the sums below. Two scales in the file turn them into credits: `price_scale` for stars and gifts (that of `EmpireRules.fromSpore`), `small_scale` for
peace, strikes and what downed ships drop, because a star costs over a hundred times what peace does.

Spore's comm screen, button for button (`core/voyage/Deals`, `voyage/EmpireDeals`). Every price comes from one table by
the empire's **wealth tier**, 1 to 4 from the stars it holds (1, 2 to 3, 4 to 6, 7 and up; core empires are 4):
`Deals.PRICES`.

- **Gifts of credits** in three sizes (small, fair, generous; 150,000/375,000/900,000 credits at tier 1 up to three times that at tier 4),
  from your purse. Each is one `gift` memory of size 1, 2.5 or 6, so G's cap makes gifts stop working; the button
  says how many more of that size would still be taken to heart. Spice gifts stay on the trade board.
- **Alliance** is asked for and can be refused. The chance is 0 below 40, 60% at 70 and 95% at 90 and up, shown as a
  word (none, unlikely, even, likely, near certain), never a number. One ask a day, and the day's roll is seeded by
  town, empire and day, so reopening the screen can't reroll (Spore lets you ask again at once; we don't, so the
  button can't be spammed). A yes makes the alliance even below 70. **Breaking an alliance** asks for a second press;
  their own allies hear of it (`deal_broken`, half size).
- **A pact's bar (Trade).** Numbers are in `StarBars`. It fills while you are not at war and standing is 20 or more:
  - *Lots sold by hand* at one of their posts or stars: `8 / (your stars + 6)` a lot, half more for the spice they crave,
    and up to twice at standing 100. Ten lots a day count for each empire.
  - *A mission* for them counts as 6 lots.
  - *A dawn* with someone of the town on adds `10 / (1 + 0.15 x jumps)`, clamped to between 100/60 and 100/10. Jumps
    are first-drive hops from the nearest colony that sold them spice by route that day to the post it sold to. With no
    route it adds half of what the way from your home to theirs would.
  Each day's trade is also a `trade_done` memory. When the bar fills,
  the empire calls to say a star is for sale. Old pacts carry their lots over as that share of the bar (realms v4).
- **An ally's bar (Influence)**, `StarInfluence`. Each dawn as allies adds 10 (20 from a generous empire), a mission for them 10,
  standing with them when they call for help in a war 20. Full, they give their star nearest yours, once for each
  ally, never their home or their last two. An alliance from before the bar has its days so far. The bar and the
  refusals end with the alliance; a new one starts afresh.
- **Allies call for help** when a war breaks out, and every 6 days played while they are in one. Told no twice
  running, their ship goes home and none is lent until you do a mission for them. Saying yes doesn't declare war.
- **A people's star.** On a planet with people of its own, when every camp or city is Allied, a star that no empire and no
  other town holds is your town's, with no colony, for as long as they live there (`PeopleStars`). If they
  rise to space as an empire, the star goes back to them.
- **Buying a star** is an offer: five fixed sums whatever the star, as in Spore, 500,000, 1, 3, 5 and 10 million of its coins: 4,000, 8,000, 24,000, 40,000 and 80,000 credits. A usual star takes the third or the fourth. The
  screen says about what it is worth (the tier's base, plus a sum per planet), and the
  empire weighs the offer against its own price, within a fifth of the worth and the same every time for that star: 20%
  over is sold and remembered as a `good_offer`; at the price, sold; a little under, refused politely; well under,
  refused and remembered as a `bad_offer`. The top offer always sells. **Any refusal sets the bar back to half**, a sale to empty, and
  money is only taken on a sale. One offer a day for each star.
- **Peace has a price.** At war, Diplomacy offers peace for one of five fixed sums, more for each rank. **The sum is
  paid whether or not it is taken.** The empire's own price is Spore's sum (`Deals.peacePrice`): less the longer the war
  has gone on, more for each star on either side and for ill will, times 1 + 0.2 a rank. Spore's code has the sum but
  not its numbers, so those are ours. The offers are Spore's, 40,000 to 80,000 credits in even steps at rank 1, and so is how one is judged, by its distance
  from the price: 10,000 over is honoured (`good_offer`), less than 5,000 under is accepted, 5,000 under is refused, and 11,000 under is an
  insult. These distances grow with rank as the offers do. All but the first leave a small `bad_offer`. The top offer is always taken, and none is free. The rank is the
  highest of the town's members who are on, where Spore reads the one player's level. Stars taken in the war count in
  Spore too: that comes with taking a star by war.
- **Peace with the Gloam** isn't an offer but one price at every rank (`Deals.gloamPeace`), bought on their own screen: see below.
- **They sue.** From the third beaten war party an empire may sue for peace, by its own chance (lower for those that
  fight), and always by the fifth: a call offering its own sum. Take it, and the war ends, they pay you the sum and a
  tribute of spice, and cede a star; refuse, and the war goes on.
- **Tribute** (H2). When an empire's turn would warn a town it doesn't like (brief I's `TowardTown`), a war-minded
  temperament (`demands: true`: Warlike, Hoarder) demands tribute instead, once until a peace or until things mend: a
  `DEMAND` call with a sum (twice the tier's peace base) and 3 days to answer, counted only at dawns when someone of
  the town is on. The screen shows the sum and the days, on the call and at any hail. The leader pays (purse or town
  fund; `tribute_paid`, +10 fading 1 a day) or withholds (`tribute_withheld`). Let run out, it is withheld. Withheld
  counts as their warning: the empire's next turn may declare war from the next day if standing is under its line.
  Other temperaments keep the plain warning.
- **An ally's strike** (H2). Allies only, the leader, one a day for each town and ally: "Ask them to strike" lists up
  to four posts of empires neither of you is allied with, nearest the ally's home first, never a star where any town
  has its home or a colony. The price is Spore's: 10,000 for each of its turrets (its arms level), 2,000 for each of its
  posts at that star, and a flat 2,000 (`Deals.strikePrice`; the flat sum is Spore's, the other two are ours). Each strike of that ally's that failed since the last it won adds a quarter. A post already under raid, or one the ally can't raid, is refused before anything is
  paid. Paying makes a real raid of the ally's on that star (I's `EmpireMinds.raid`), settled by strength at the next
  dawn, and the victim keeps a lighter grudge against the town that paid (`raided`, half size). Until the ship kinds
  land, no ships fly it.
- **Money from an empire** (H2). At a dawn with someone of the town on, an empire may offer it money:
  a generous empire one dawn in four from standing 50, any other one in ten from 70, never at war, at most
  once in 10 days. The sum is the tier's fair gift times the quirk's gift share. A `PURSE` call that the leader
  answers: taken, it goes to the town fund and is remembered (`gift_accepted`). Declined, unanswered for 7 days played, at
  war, or with the town gone, it is taken back.
- Not yet: the per-level part of a star's worth (no planet level is read yet), D's Cash infusion toy, the demand's
  envoy ship, ships flying a paid strike, and job
  memories (`job_taken`, `job_failed` need jobs that are taken, brief J).

**Jobs** (`core/voyage/EmpireJob`, `Jobs`). The written four each have three favours of their own first, one at a
time. After that, and with everyone else from the start, three jobs are open at once: deliver spice, survey species,
chart a star, bring down Corsairs, meet an empire, or a **hunt** (below). A job is replaced only when it is done or
fails. Your home town offers three too, from the galaxy map at your home star; they never fail. One of those can always be done
with a first drive: survey Hush, Selke or The End, or deliver their spice (`HomeStar.near`). If an old save's three are all further off, the
one with the least done is replaced.

**Hunts** (`core/galaxy/Clues`, `neoforge/voyage/Hunts`; Spore's star and planet clues). A hunt names no star. The
empire gives two or three clues to the star and one to the planet, and the galaxy map's **Hunts** (top right, or top left beside a star)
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

Empires (not your town) also ask for four more:

| Job | Offered when | Done when | Pays |
| --- | --- | --- | --- |
| Raise a world | the empire holds a planet's star (written or made) and it isn't Living | two steps, as in Spore: the climate reaches Living (`base` holds the level, 3), then the life rows fill and the planet stands there | 2,000, +8 |
| Cure a planet | a planet in your town's reach is sick, at a star this empire holds, or nobody holds it and this empire's home star is the nearest | your town cures it (`Sicknesses`). It fails, with word, if the sickness fails (`Jobs.cureFailed`) | 1,200, +7 |
| Bring (`BRING`) | animal: your town surveyed a species elsewhere and the empire holds a planet it doesn't live on. Plant and spice: the empire holds a planet. Target `kind\|what\|to\|from` | animal: a pilot of the town sets it down there with the Lift beam at half health or more (`SpecimenEvent.Released`); a Minecraft animal counts by its kind. Plant (4) or spice (a lot): dropped by hand on that planet (`ItemTossEvent`), taken as it lands. Spore's fourth fetch, a relic, is the FETCH hunt below | animal 1,000 + 200 a ring, +6; plant 900, +5; spice 3 x base + 400, +5 |
| Escort | always, to one of their other stars you know, else the nearest you charted | their ship (`EmpireShips.convoy`) joins a pilot flying at their home star and keeps by them through every hop. Two Corsairs come for it once, at the first hop away or on arrival, and go for it before you. At the star with them gone, it is done (`Escorts`) | 1,200, +6 |
| Passenger | always, to the nearest of the stars an escort could go to | one of their envoys takes a free seat when a pilot flies at their home star (never on a full ship; a pilot is told once). The seat is kept for them, so no player can sit there, until the ship reaches the star and the job is done. Leaving the ship, a logout or a restart sends the envoy home and the job waits (`Ferries`, memory only) | 800, +5 |

Outrunning the ambush is allowed: a Corsair left behind after a hop counts as gone once it unloads. Ending or calling
off a run takes its Corsairs away. Losing the escorted ship fails the job for the day: the empire remembers a `job_failed`, and `base` holds the day it may start again. Nothing
of a run is saved; a restart or leaving the ship calls it off and the job waits as it was.

**Teammates on the star map** (`Crews.chart`, `ColonyThreats.chart`). Each teammate online has their name over the star they are
at and a button at the bottom left; so has each colony under threat, with the minutes left. A button picks the planet or
star, and the main button then reads "Fly to" them: the ordinary warp, at its ordinary cost and with its refusals. The map
shows where they were when it was opened. A star this map doesn't know shows nobody.

**Shared pay** (`Crews`, `CrewRules`). A job pays whoever hands it in, and the same money again to each member of the
town who flew aboard with them for at least a minute in the last ten. A Round's stops and a chain's reward are shared
the same way. Each gets the badge, the empire's standing moves once, and a rider who has not moved or looked about for
5 minutes stops counting. Nothing of this is saved.

**Jobs for two ships** (`EmpireJob.Kind.crew`, `Wings`, numbers in `CrewRules`). An empire asks for these only while two of
the town who have ships are online. Two ships count, whoever else is in the town; more may come.

| Job | Done when | Pays |
| --- | --- | --- |
| Armada (`ARMADA`, a star) | two ships of the town are at that star within 128 blocks of each other, and beat two waves of Corsairs: 2 for each ship, then 3 (one fewer each from four ships). They fight to the end. With nobody of the town left to fight for 20 seconds, or after 7 minutes, the wave draws back and comes again whole after 2 minutes | 1,800, +8 |
| Sweep (`SWEEP`, `star\|star\|star`; `base` holds which are done) | at each of the three stars, in any order, two ships stay within 64 blocks of each other for 10 seconds | 1,400, +7 |

Each wave and each star pays its part (`CrewRules.part`) at once to everyone of the town aboard those ships, and the rest
comes with handing it in, to all who flew together in the last ten minutes. They have no deadline. Dropping one costs nothing
while fewer than two of the town can fly. They are no steps of a chain, for the same reason.

### Jobs that fail, six more kinds, and chains (brief J2)

**Bounties** (`BOUNTY`, a star; `core/voyage/fight/Bounties`, `BountyHunts`). Once a town has lit the Kiln, empires offer a
price on a named Corsair flagship at one of the 12 charted stars nearest them that nobody holds: 8,000, +8, one open at a time
and none more the day one is beaten. The captain's name comes from the star and the world's seed. The flagship and a gunship meet
the first pilot of the town to fly there, and go when nobody of the town is within 220 blocks for 15 seconds; they are there
again, whole, for whoever comes back. Shot down, taken or let go for what it had, the flagship counts. The gunship alone does not.

**Deadlines** (`EmpireJob.deadline`, `neoforge/voyage/JobDeeds`). An empire's Deliver and Round jobs give 6 days, a
Defend job 2 (the raid comes on the last); the rest have none, and neither do your town's own jobs or the written
favours. A day counts only at a dawn after someone of the town was online (memory-only: a restart loses at most a
day's count). The Jobs topic shows the days left, in red on the last. A job out of days fails, and so does one
dropped with the small cross on its card: it goes, the empire remembers a `job_failed` (twice over for Defend), the
town hears of it, and the speaker answers a drop with a `job_failed` line in its temperament's voice.

| Job | Offered when | Done when | Pays |
| --- | --- | --- | --- |
| Defend (`DEFEND`, `planet\|raider`) | the empire runs a Trade Post, and has an enemy at war with it, else the Gloam | on its last day, someone of the town on that planet meets the raider's war party (`Empires.raise`), and beats it | 600 + 300 a raider, +7 |
| Strike (`STRIKE`, `planet\|victim`) | another empire's Trade Post, of an empire at war with the giver that the town isn't allied with | on that planet, the victim's garrison turns out once a day; beat it. The giver remembers a `shared_enemy`, the victim a `building_broken` | 1,500, +7 |
| Balance (`BALANCE`, planet; `base` holds the parts) | one of their worlds with life | a grazer and a hunter set down there by Lift beam (a creature's diet, or a Minecraft animal's kind) and a plant of the food web dropped there | 1,500, +6 |
| Cull (`CULL`, `planet\|species`) | one of their worlds with life | 8 of that species brought down there by the town. Bring down more than 2 past that before handing it in and the species counts as ended there: a `species_ended`, and a Warden fails the job (`base` counts the extra) | 1,300, +6 |
| Cheer (`CHEER`, `planet\|ask`) | the empire runs a Trade Post | what the post asks, drawn by seed: a lot of the spice it craves dropped there, 8 small flowers planted there (each spot counts once), or a record played on a jukebox there | 1,100, +7 |
| Round (`ROUND`, `spice\|a\|b\|c`) | three Trade Posts exist (theirs first) | a lot of the spice dropped at each in turn; each stop but the last pays a quarter at once, and handing in pays the rest | 2,400 in all, +6 |

Fair to neighbours: Defend, Strike, Balance and Cull are never offered on a planet where another town has a colony,
nothing counts for them there if one is founded after the job was taken, and no raid is raised there. A job's raiders
fight only the job's town: they neither hurt nor can be hurt by anyone else, and beating them moves standing only as
the table says (no `beat_them`, no peace count). What is kept in memory only: which towns played since the last
dawn, and which raids and flower spots were already counted, so a restart can bring a Defend raid or a Strike garrison
twice in one day.

**Jobs that help the goal** (`Beats.helps`, `SpaceGoals.helps`). When a giver opens a job and none of its open ones helps the goal the town
is on, the new one does, if it has any that would; so of three open jobs one helps. Open jobs are never swapped. The last free place is kept
for it ahead of a chain's step. A gold edge on the card, and a line on hover, say which.

| Goal | What helps |
| --- | --- |
| Sell a first load | Deliver, of a spice your colonies give (any, with no colony) |
| A friend and a Settled world | without a friend, an empire's jobs worth 6 standing or more, and your town's jobs to meet someone; without a Settled world, raising your own |
| Four stars | Chart, your town's jobs to meet someone, raising your own world to Sheltered, and jobs worth 6 or more from an empire that is no ally |
| The Kiln | Chart, your town's jobs to meet someone, jobs worth 6 or more from an empire that is no ally, and any Defend or Strike against the Gloam |
| Five of the Gloam's worlds | Jobs worth 6 or more from an empire that is no ally, and any Defend or Strike against the Gloam |

**Jobs from what is happening** (`Jobs.source`, `Jobs.offer`, `Jobs.over`). There is one list of jobs. A system whose events make work registers a
`Source`: whenever an empire has a free place for a town, sources are asked before any job is drawn. `offer` puts one there at once, for a ship that is
hailed, and says no when there is no free place; `over` takes one back with no penalty when its event ends. The reason is the job's text. Neither
may take the last place while it is kept for a job that helps the goal.

**Raise your own world** (`TERRAFORM` with `base` 1 or 2, `EmpireJob.raisesOwn`): to Sheltered for 1,000 or Settled for 1,500, +6. Asked by any giver,
your town's too, but by one at a time for each world. It goes if your last colony there does. The pay is a starting number.

**Chains** (`core/voyage/JobChain`, `data/primordia/job_chains/*.json`: `title`, `temperament`, `steps` of
`{kind, text}`, `money`, `standing`). An empire offers the chains written for its temperament, one step at a time,
each step drawn from what it could ask now and told in the step's words (on hover when other jobs share the board).
After the last step it pays `money` and remembers a `job_done` of size `standing`. A failed step ends the chain; it
can be offered again 10 days later (`JobChain.AGAIN`). An empire with a headquarters gives and pays them there instead
(docs/headquarters.md, Commissions). Sixteen ship, two for each temperament. Datapacks add more; a chain needs 3 to 5 live, non-hunt steps.

| Spore | Primordia | Difference, and why |
| --- | --- | --- |
| Missions have time limits and fail | Deliver, Round and Defend have deadlines, counted only on days the town plays | fair to towns that are away |
| Abandoning a mission costs relations | dropping costs a `job_failed`, and the speaker minds | none |
| Defend a planet from raiders | defend a post on its raid day | the raid comes to a post, not a home world |
| Destroy an enemy's turrets | beat its garrison | posts have no turret block to break |
| Balance an ecosystem | release a grazer and a hunter and drop a plant | none to speak of |
| Kill a pest species | bring down 8, never all | ending it costs standing, and a Warden fails you |
| Make a colony happy (music, spice, buildings) | spice, flowers or a record, drawn by seed | there is no Minstrel tool or happiness building yet |
| Deliver to several planets | Round, paying at each stop | none |
| Mission chains | written chains by temperament | rewards are money and standing; licences and relic leads are not given yet |

**Sick planets** (`core/voyage/Sickness`, `Sicknesses`, world data `primordia_sickness`). Spore's eco-disaster
mission, with fairness rules for many players. At each dawn a town with someone online may find one planet with life in
its reach (the planets of the stars it charted, and the home star's) fallen sick: one in three dawns, never while one is
sick there already, never within 3 days of the last nor the day after a raid, and only for a town that has a colony or a member who has landed on 3 planets. Colony worlds can fall sick too, but only for a town with a
colony there, so no town's colony is put at stake by another's roll. A sanctuary (`docs/young-worlds.md`) never falls sick, nor does
a planet with all three rows of plants and animals full; two make it half as likely (`docs/colonies.md`, "Rows"). Every town with a colony there is told, any of
them may cure it, and a day counts only once someone of each has been online. Their blights are separate
(`docs/colonies.md`). One species is ill, and the town hears of it (brief H makes this an incoming call from whoever
holds the star). While anyone is on that planet its sick creatures come out in herds of 2 to 4 a short walk away, every
30 seconds while fewer are out than are left to destroy, named Sick, slowed and coughing green. They are never saved:
one 96 blocks from everyone, or saved with its chunk, goes, and more come out, at most 15 a sickness in all
(`Case.mustered`). Killed, one drops nothing and pays no DNA or experience; the galaxy map marks the star.

Destroy 6 with the ship's weapons (a kill credited to a player, or to the pilot of the ship that fired). One taken up in
the Lift beam counts too, and dies in the beam. The sixth pays whoever destroys it 40 DNA and 1,200 credits; the empire that holds
the star remembers a `job_done` of size 6, and does the town's Cure jobs there. The town has 4 days, and a day counts only if
someone of the town was online for it. If its people kill more than 4 healthy wild creatures on that planet meanwhile,
or the days run out, it fails: the species is gone from that planet (`Data.gone`: it leaves `PlanetLife.species` and
never spawns there again, and the loaded ones go, until a player sets one down there from a ship: then it lives
there again, as Spore lets you restock a planet), the empire holding the star remembers a `species_ended` (Spore's extinction event), open Cure jobs fail
with word, and if it is a colony world the planet drops a level (`Climates.dropLevel`: the climate falls back
with it, and the devices can raise it again). The game test server never rolls a sickness by itself.

| Spore | Primordia | Difference, and why |
| --- | --- | --- |
| A planet in your empire's space gets an eco-disaster; you get a call | a planet in your town's reach falls sick; you get the news (a call after brief H) | none to speak of |
| Kill the infected creatures with weapons, a set number | destroy 6 sick creatures with ship weapons | none |
| Abducting one counts | the Lift beam counts, and the creature dies in the beam | none |
| Killing too many healthy ones fails | more than 4 healthy wild kills by the town fails | only the town's own kills count, so a stranger can't fail it for you |
| A time limit | 4 days, counted only on days the town is online | so nobody loses a planet while asleep or away |
| Failing loses the species from the planet | the same | none |
| Failing costs standing with the empire | a `species_ended` memory with whoever holds the star | none |
| Failing on your colony costs a level | the planet drops a level | none |
| Any planet in your space | any planet with life in reach, but only for a town with someone online | fair for many towns on one server |

### Empires with minds (brief I)

Empires choose what to do, as Spore's growth sim does (`core/voyage/mind`, game side `voyage/EmpireMinds`). This
replaced the old daily drift of empire meters and the fixed lines at which they allied or went to war.

**Who acts.** Only the empires near a player: at each dawn, those holding a star within reach (a level 2 hop) of a
star where an online player is, or of a colony or star of a town with someone on, are awake. An empire's Trade Posts
count as its stars here, so the Home Cluster's four wake for a player at home. Each awake empire takes a turn with
its temperament's chance (`turn_chance`, one dawn in two for Warlike to one in four for Scholar, Warden and Devout),
seeded by empire and day, and the turns are taken one a tick after the dawn. With nobody on, the galaxy stands still:
no turns, no fading between empires, no war moving on. A restart drops the turns left of a dawn.

**The turn.** For every star within 4 jumps of its own (a jump is a level 2 hop), as in Spore, and every act that can be done there, the score is a base plus
a weight times each of Spore's ten inputs: the share of stars around it that are its own, its allies', neutral and
its enemies' (half a star each, at most 1), whether the star's holder is at war with it, its ally, or a players'
town, its opinion of the holder (-1 to 1), how many stars it holds and how many of those are developed (in tens).
A day's chance adds up to `jitter`. The best act wins if it scores over `floor` (1); one act a turn. If the winning
star belongs to an aggressive (Warlike) empire, the whole turn is given up, which is how they are left alone.

| Act | Can be done at | Does |
| --- | --- | --- |
| Settle | a free star with a planet, not a town's colony star, not where a player is | takes it as a raw colony |
| Develop | its own raw colony, not where a player is | the world is developed: its first mild planet is raised to air 50 and heat 65, Spore's numbers, which is Settled, and the life there holds it. A planet nobody has landed on is found so; one a town has worked on is left alone. A town that gets the star keeps the raised world |
| Raid | another holder's developed star, never an ally's | declares war, the victim keeps a `raided` grudge (-20, fading a quarter a day); settled at the next dawn by strength. A won raid leaves the world raw |
| Ally | another holder's star (toward the holder) | both remember `be_nice`; if the alliance curve on their opinion is over one half (opinion over 25), they ally |
| War | the same | both remember `be_nasty`; if the actor's opinion is at or under its war line, it declares war |

Weights are data, `data/<ns>/empire_minds/default.json` (three size tiers for each act: under 4 stars, under 8, 8
and up; `turn_chance`, `floor`, `jitter`) and one file per temperament that replaces the acts it names.

**What empires think of each other** is G's memory model in pairs: each remembers the other (`be_nice`, `be_nasty`,
`raided`, `declared_war`), with the same tuning files, and the pair's meter is the average of the two sides' fixed
part plus memories. The fixed part is the two temperaments' drift (5 a point), -20 if either cools toward the other,
and Spore's **allies share enemies**: -50 while, for some town, one of the two is in its top band and the other in its
bottom two. Memories fade at dawn while either is awake; peace wipes both sides' and leaves the war, softened to
-5. An old pair's meter comes in as one memory each way the first time it is touched, so nothing changes the day a
world updates.

**Wars** end after 6 days (3 with an Envoy who has met both), and the winner, drawn in proportion to the two
strengths, takes a Trade Post if the loser has more than one. Every second day of a war its better side, drawn the
same way when it began, takes a border star. A war where neither side is awake stands still. The Gloam stay at war
with everyone.

**Quirks and means.** Each empire has, from the seed, a **quirk** (about a quarter each, and a quarter none):
**Stingy** (gifts count 25% less, its jobs pay 20% less, `acceptance` 125% for deals), **Generous** (the reverse, and
an ally of long standing gives its star in 5 days, not 10) or **Accident-prone** (a world falls sick about every 6
days and each cure is worth 50% more; this waits for B3's sickness, and only `Quirk.sickToday` exists yet). Its
**means** are its arms (1 to 5, one up for a Warlike empire), fighters, bombers, turret damage and health, travel,
and its own sum and chance to sue for peace. As in Spore an empire has no purse and no limit on its stars: only the
weights slow a big one down, so that a galaxy played for long still has free stars for towns. **Strength** = 2 x stars + 3 x arms + 4 x allies decides every
fight nobody watches. The map's card shows the quirk of an empire you have met; asked "about themselves" an empire
tells its quirk, arms and strength.

**Saved** in `primordia_realms` v4: `Raw`, `Minds` (keyed `who>of`), `Means`, `Raids`. An older world gets
every empire's means from the seed the first time they are asked for, and all its stars count as
developed.

**Toward towns (I2).** A town's colony stars that no empire holds (outside its home system) are the town's in a turn's
eyes: an empire's score can pick an act there like anywhere else (`player` is one of the ten inputs). What it comes to
is `TowardTown`:

- **Shielded.** A town with nobody on, or with no colony outside its home system, is never acted toward. Neither is
  one the empire has not met once it has had its first word.
- **First word**, once, to a town not yet met: a **welcome** call from the alliance act, a **warning** call from the
  war act. Answering it is how they meet.
- **The alliance act** calls with an **alliance offer** when the alliance curve on its opinion is over one half (a
  meter over 25), and with a plain **friendly** call otherwise. An offer is answered on the call: yes makes the
  alliance there and then, with no roll and short of the standing asking needs (70), so long as the meter is still over 25. The town answers
  once for all its members. A warning from the same empire takes the offer's place.
- **The war act** demands **tribute** once while the meter is above the empire's war line (until deals land, brief H,
  the demand comes as a warning call), and at or under the line declares war, but only if it warned or demanded on an
  earlier day (the rule `TalkRules.declaresNow` keeps). Mending things or making peace clears both the warning and
  the demand, so the next war needs fresh ones. A town only learns of war from a call; nothing is declared on a town
  with nobody on.
- **Raids** come only once at war: a real raid on one of the town's colonies at that star (`ColonyThreats`), a fight
  if one of the town is in that system and its turrets' affair if not, a quarter of its store at most, once a day,
  never on Peaceful, and never while the town is offline. The raiders wear the empire's body.

Each act that does something costs the empire what the act costs, as among empires.

**Allies take your side.** Spore's shared enemies is the flat -50 above, so an empire friendly with you scores raids on
your enemy up and the reverse. When your ally raids an empire you are at war with, your town hears of it ("Your ally
strikes at your enemy at ..."); when such a raid is won with one of your town at that star, your ally feels
`shared_enemy` toward you. `EmpireMinds.raid(server, raider, star)` makes a raid from outside a turn (brief H's paid
strikes): at an empire's developed star, as a turn does; at a town's colony star, a raid on the colony.

Calls added: `welcome`, `friendly` and `alliance` (`Calls.Kind`), with their lines in `empire_lines/common.json`.

### Empires' own ships (Spore's interceptors, planet ships and merchants)

`core/voyage/fight/FleetRules` (pure) and `neoforge/voyage/EmpireFleets`. The ships are `CorsairEntity`s of the type
`empire_ship`: same flight, weapons, boarding and hulks, but they fight only their empire's quarrels.

| Spore does | We do | Why it differs |
| --- | --- | --- |
| 3 interceptors rise when you reach a star of an empire hostile to or at war with you | the same, 3, in the star's space | one flight a visit for each town, however many of it come; the visit ends 5 seconds after its last ship leaves |
| Allies' ships fight beside you | each takes one interceptor on itself, the oldest the oldest, and the rest go for the pilots | so an ally counts for one whoever flies best |
| They leave when you are beaten, make peace or leave | the same | crippled ships are left alone |
| A planet's own ships circle it, defend it, and one is rebuilt every 30 s | the same: 2, and 3 at stars past a level 4 drive's hop from home (our numbers) | never more than 8 ships about one place; each town the planet fights meets a set of its own, and towns at peace share one that fights nobody |
| They fight those the empire is hostile to, or who shot first | the same | what one town did is never held against another there |
| Attacking a planet calls 3 interceptors after 30 s | the same | one call a visit |
| Merchants fly from planet to planet unarmed, and drop no money | the same, 5 minutes a trip and 1 on the ground (our numbers) | worked out from the seed and the clock, so everyone sees the same ship |

Ships that fly themselves keep out of each other (`SpacingRules`, `Spacing`): a planet's ships, a raid's and a pilot's
allied ships have even places on one circle, and any that still come too near give way, the newer to the older.

Taking one by boarding outside a war is `ship_taken`, and taking a pirate at a star pleases its holder (`corsair_taken`).
Shooting one down is the deed `ship_downed` with that empire (`ally_ship_downed` with its allies), for the shooter's
town only. Nothing here is saved.

### Freighters between the stars

`core/voyage/errand` (pure) and `neoforge/voyage/Errands`, saved in `primordia_errands`. The merchant above is local
traffic. A freighter is a real load: 4 lots of a star's spice, on its way to a star that buys it, of the same empire or
one it isn't at war with. Every number is a first value for playtests.

- **Where it is** follows from the errands' own clock: 5 minutes out from a planet, 2 between stars, 5 in. The clock
  runs only while someone is on, so nothing lands and nothing is lost on an empty server. It is a ship only within 160
  blocks of a pilot; every pilot at that star sees it on the strip.
- **When one leaves.** Once a minute at most one starts, from the empires near a pilot: 3 trips an empire, 24 a server,
  one load a day to a star. A star with a pilot and no freighter comes first.
- **Landing** lowers that spice's price there by about a fifth for the day, as lots sold do (`ErrandRules.counts`
  follows `SpiceRules.GLUT_STEP`).
- **Lost**, its post is short: for up to 3 days it buys that spice whatever it buys that day, for no less than its worth
  and a quarter more, until a load lands or that much is sold there. A post runs short once in 3 days at most.
- **Hail** (`ShipHails`, Y or the action wheel, within 96 blocks): buy a lot out of its hold at the price of the post it
  came from, ask where it is going (the star goes on your map) or for news, all of it true, or demand its load.
- **Demand.** Once it has struck (alone, shield down, hull at 40% or less) it hands over half its load and its strongbox,
  as terms do. Before that it refuses, and at a star of its own empire interceptors come in 30 seconds. Robbing it is the
  deed `ship_robbed`; empires at war with its owner like it a little (`shared_enemy`, half). One that jumps away has
  got away, and lands its load.
- **Raiders** find one trip in four, part of the way, and only while a pilot is at the same star: one Corsair for a
  new captain, two later. The freighter waits where it is. Beaten, its empire feels `ship_helped` for every town there,
  and the nearest pilot gets a lot. With no pilot near for 3 minutes, half of them get away and half are lost. Not
  helping costs nothing. Never on Peaceful.
- **Escort one** (`ESCORT` with `star#trip` for a target; `Errands.asks`, a `Jobs.source`). One of an empire's freighters at a time asks for
  company: on its board, or hailed on its way out from its star, if your drive reaches where it is going. It waits up to a day. Within 96
  blocks it comes alongside and flies as any escort does (`Escorts`), with one Corsair on the way for a new captain and two later. Seen in,
  its load lands at once. Lost, its post goes short and the empire remembers a `job_failed`. Leave it, and it goes on alone. 900, +6.
- **Rescue one** (`DISTRESS`, `star#trip`). Now and then, once a day at most, a freighter at a star within your drive's jump calls: raiders
  are on it, and it holds out 10 minutes. The job opens if the board has room, and helping counts without it too. 900, +6, beside the thanks above.
- A job goes without a word against you when its freighter lands, leaves or is lost before you came.
- **Not a nuisance:** a ship calls a pilot once a visit to a star, in one line of chat, never in a fight and never from
  an empire that is after them. The client's `shipRadio` narrows it: `ALL`, `HELP` (ships in trouble, and allies) or `MINE` (only those of a
  job your town has open).

### What empires do, done by ships

An empire's turn (`EmpireMinds.turn`) picks an act as before. Settling, raising, raiding and making friends are then carried by a ship
(`Errands.carries`), and `EmpireMinds.lands` does the act when it gets there, usually 12 to 13 minutes later, if it still can be done. War is
only words, and is declared at once, as is anything toward a town. With no ship to spare (2 acts an empire, 12 a server, beside 24 freighters and patrols), or no planet to fly
from or to, the act is done at once. They leave from the empire's home star if it is in reach, else from its nearest.

| `Errand.Kind` | Ships | Landed | Lost |
| --- | --- | --- | --- |
| `SETTLERS` | 1 | the star is theirs, raw | it stays free |
| `BUILDERS` | 1 | the raw world is raised | it stays raw |
| `FLEET` | 3, armed | the raid begins | no raid |
| `ENVOY` | 1 | both think better of each other, or ally | nothing, and both blame a town that did it |
| `PATROL` | 2, armed | | |

- **Nobody keeps an empire small by lying in wait.** Lost ships are counted by empire and kind, wherever they were bound, until one gets
  there. After two, the next settlers, builders or envoy bring two armed ships. After three, the act is done at once with no ship to stop.
- Settlers and builders don't land while anyone is on the ground at that star. They wait a day at most, then go home.
- **Patrols** set out now and then where a pilot is in an empire's space, for its nearest other star. No Corsairs find a pilot, or a
  freighter, at a star with one.
- **Stolen spice.** What a town takes from a freighter is written down (`ErrandBook.Taken`, for 48000 ticks somebody is on). While a pilot
  of that town has some of it in the hold in that empire's space, half the looks send a patrol, not one in six. Within 96 blocks it
  says so once; hailed, it takes the spice back or twice its worth. A pilot still near it 30 seconds later without an answer is fired on, one who
  flies off isn't. Beaten, that empire asks no more, and the town has the standing it lost for it. Nothing on Peaceful.
- **A pact's freighter.** What a colony's route sells to an empire its town has a pact with is priced at dawn as ever, leaves aboard one
  of that empire's freighters, and is paid into the fund when it lands (`ErrandBook.Load`; `SpiceRouteEvent` is posted then, so the pact's bar moves then
  too). It moves no price a second time, sells nothing on its way, and only its own town's pilots can escort it or draw raiders to it.
  Lost to raiders, or taken by the town itself, nothing is paid; lost to another town, the town is still paid. With nobody of the
  town on it is paid at once, and so it is with no ship to spare, one of that colony's out, or no way to fly.
- **Armed ships** (`Duty.WING`) leave everyone be until a town fires on them. A fleet or patrol is lost when all its ships are beaten.
- **Raiders** find one in four of the others, as they do freighters, but not settlers with ships beside them.
- **Hailed**, each says what it is out for. Settlers, builders and envoys that have struck can be told to turn back, which is a robbery without
  a load. Escorts work for all but patrols; a fleet's victim remembers `sided_against` of whoever led it in.
- **Stop one** (`HINDER`, `star#trip`): an empire at war with the settlers' owner, or the one a fleet is coming for, asks a town that isn't
  the other's ally. One empire pays for each ship. The ship waits a day a third of the way in at the star it is bound for. 1,100, +6. Never on Peaceful.
- **Captains** (`Captains`): three an empire, named in its people's sounds from the galaxy's seed. Each remembers the last thing a town did
  to them (helped, traded, robbed, shot down) and greets it so. Saved with the errands.
- Game tests share one world, so there turns act at once; `forTestsCarries` sends a ship.
- **At the headquarters** (`neoforge/voyage/Harbour`): each captain has a place there, the model's `WAITING` spots, and their ship lies at
  it while they are home and until they leave. Trips from the home star start there, one freighter in two does where there is the choice,
  and every ship that lands one flies back (`Errand.Kind.HOME`, empty, counted against no limit). At a city the ships lie on its pads, and trips
  start over its world. "What ships are out?" on the leader's talk, or using the wall by the board, lists what each captain is doing and offers escorts, also
  for ships that haven't left yet.
- **A captain whose ship is lost is missing** (`ErrandBook.Missing`) for three days somebody is on. They fly nothing, their place is empty,
  and the leader asks a town that didn't shoot them down to find the ship: a `SEEK` hunt with clues to the star, 1,500, +8. Its
  log handed in, the captain is home and remembers who helped. A ship shot down at its own place needs no finding.
- **With the headquarters taken by force** an empire sends no more ships: what it picks on its turns isn't done. Ships still leaving turn for its largest
  other star, the others fly on and do nothing there. A Partnership or a Union changes nothing.

### Taking a star by war

`core/voyage/fight/StarWar` (pure), `neoforge/voyage/StarWars` (whose stars they are) and
`neoforge/voyage/people/EmpireCities` (the cities and the bombs). An empire's people live on one world of each of its
stars (`EmpireLand.raisedPlanet`; for an empire that began in this world, the planet it began on), in cities like a
planet's own people's (`docs/planet-peoples.md`), laid when someone first comes near.

| Spore does | We do | Why it differs |
| --- | --- | --- |
| A city has turrets that fire on your ship | wall engines on its corners fire on the ships of a town the empire is hostile to or at war with; a bomb by a corner knocks one out for 30 s | |
| You bomb a city until it raises a white flag | the same: 13 to 22 Ground bombs for a walled city, 8 to 13 for a town, by the highest rank of your town there (our numbers); left alone a minute it mends | only a town at war with the empire can hurt it, so one player's stray bomb never starts a war for the rest; each town's bombs are counted apart |
| Spare it and it is yours, or keep firing and destroy it | hold your fire 10 s with someone near and it is your town's for good, and pays the town fund each dawn; 4 to 6 more bombs leave a ruin | the flag is for the town it was raised to |
| All cities taken or gone, the system is yours | the same, for the town | never while another town has a colony at the star, a trade pact with that empire whose bar has begun to fill, or an open job of theirs there (as for the Frenzy); jobs any empire gave other towns there are withdrawn with no loss of standing. A town's own cities can't be bombed by anyone, even in a town war |
| An empire that has lost enough stars may give up, by a roll | when it has lost as many in this war as it has left: the chance is the share lost (our numbers), and all its stars but its headquarters and those with another town's colony or open job are your town's. The clock is in the seed, so each surrender is its own roll | never while another town is allied with it, in a pact with it, or has a Partnership or a Union with it, unless (for an alliance or those two) the two towns are at war |
| An empire's home can be taken, and an empire wiped out | the same | the home star not while another town is allied with it, unless the two towns are at war. An allied town is called (`Calls.Kind.SIEGE`) when a white flag goes up at any star of its ally |
| A star you buy keeps a share of its planets, cities and buildings | half its cities, rounded up (our number); the others are left as ruins | |
| Star captures in a war change the price of peace | 10,000 off for each star you took (our number) | |

Cities by star: one town on a raw colony, a walled city and a town on a grown one, and a third at the home star (our
numbers). No bomb or flag changes a block there: with `shipWeaponsBreakBlocks` on, an empire's city is still left whole. An
empire never takes a town's star back; its raids go for colonies, and only while someone of the town is on. No War Banner can be planted at an empire's city: it falls from the air. A world
somebody has built on gets no city over their blocks. Destroying a city that gave up is the deed `city_razed`, felt by its empire and
that empire's allies. What is saved: the cities (`PlanetPeoplesData`), and in `primordia_realms` who built them
(`Settled`) and how a star was passed on (`Passed`). A siege is not saved.

**Raids can be seen.** While one empire raids another's star, a paid ally among them, three of its ships are over the
world its people live on for whoever is there. They leave bystanders alone. Shoot all three down and the raid fails.

The Gloam's stars can't be taken this way: the way through them is the Kiln.

### The allied fleet

`neoforge/voyage/EmpireShips`, `Ranks.fleet`, `FleetRules.friends` and `allyStrength`.

| Spore does | We do | Why it differs |
| --- | --- | --- |
| An ally sends a ship by itself when you ally | the same, to every pilot of the town, once an alliance | each pilot flies their own ship |
| One place for every two master badges, 5 at most | the same, with one place to begin with; a master badge is one at its top tier | |
| Its strength follows the empire's size | hull and guns at 0.75 to 1.5 of an ordinary ship's by the empire's tier (our numbers) | |
| In a full fleet a new ship takes the place of the one with the weakest guns | the same | |
| Losing one costs a little standing, and you ask for another | the same, from the next day | |
| | the pilots about one place share 8 such ships, one each at least | a crowded server never fills the sky |

They fly on planets and in a star's space. Which allies have sent theirs is saved (`ShipsSent`); the ships never are.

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
  temperament feels that in its own way (`greet_warm` and `greet_proud` in `empire_deeds/`).
- **Topics** on the right: Trade (the board; the local spice is bought on its own row), Jobs, Diplomacy (pact,
  embassy, alliance, a lent ship, a star, a demand, war and peace; each says what it does and why it is refused), the
  Shipyard, and Ask.
- **Ask** them about their people (what they honour and what they don't forgive, from their temperament), their
  neighbours and how they stand with each, their wars and treaties, what they crave, and where their stars are, which
  puts their home and their three nearest stars on your town's map as stars not yet flown to.
- **Standing you can read.** Under the speaker: the meter and its band, with marks where a pact, an alliance, peace
  or war lie, a line saying how far the next one is, and what their standing is made of: the fit of your philosophy
  and their nature first, then every memory, strongest first, with an arrow when it is fading, "at its limit" when
  capped, and who did it. The list scrolls, and hovering shows it all.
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
  their border is met by two raiders, once a day, until the town has rekindled the Kiln.
- Their space drags on drives (`core/galaxy/CoreSpace`): no ship hops further than 14 units into, within or out of it in a
  galaxy of 300 stars (0.49 of its radius in any), so the way to the Kiln is about 7 hops with 2 or 3 stops at their stars, 17 energy, and
  interceptors at each while at war. Spore's drives fail near the Grox the same way; the numbers are ours. Where the stars lie
  too thinly the hop is as long as it takes, so the Kiln can be reached in every galaxy. Picking it on the map plots the route.
- **The stops** (`core/voyage/fight/StopRules`, `neoforge/voyage/GloamStops`), for a town at war with them. Three interceptors rise for one
  pilot, one more for each other pilot of the town, 5 at most. While one flies within 64 blocks the drive charges at a fifth of its speed,
  40 seconds for a plain one, and a hit still sets it back by half; one that is stopped or beaten doesn't hold it. Nothing fills the tank
  but a base of the town's own. Every ally sends a ship for the trip, 5 at most whatever the pilot's badges, and one lost comes again after
  the next dawn. Beaten, a stop stays clear for the town until dawn (`GloamStops.beaten`); with one of them taken whole, for three dawns
  (`GloamStops.taken`, for boarding to call). Clear stops are kept in memory: a restart brings the interceptors back.
- **The heart** is the inner half of it, with the Kiln in the middle. A drive below level 4 makes no hop further in there; any
  drive may leave, and home is free as ever. The level 5 drive hops 1.4 times as far there. This is the only gate to the
  Kiln: Waymarks' marks used to be one, and now pay DNA, a badge and a relic.

### Earning the last two drives (`core/voyage/DriveLicences`)

As in Spore, a badge for flying about puts the drive on sale, and then you buy it. Any empire's yard sells it, at its own
star, to a town it isn't at war with, whatever the standing. The licence is the pilot's; the drive still costs its items at the pad.

| Drive | On sale at | Price | Free with |
| --- | --- | --- | --- |
| Rift (level 4, `ring4`) | Stargazer 2: 25 stars | 20,000 | Common cause 2: three alliances, or Stargazer 3 (100 stars), so nobody at war with everyone is shut out |
| Heart (level 5, `ring5`) | Stargazer 3: 100 stars | 60,000 | Common cause 3: eight alliances |

They were 8,000 and 24,000, free with one alliance and with three. Whoever had one by those alliances keeps it (`deeds` v3, `DriveLicences.oldGifts`).

Each carries energy of its own (1 and 2), so a ship that flew with a level 3 drive needs no bigger tank. An alliance is the
town's, so it gives every member the licence. A galaxy of under 200 stars in all asks for half its stars where this says 100. In worlds from before voyage data v13, a team that held five marks or had lit the
Kiln is given the Rift drive's licence at login (`Deeds.oldMarks`).

- Their cordon of 5 forms at the Kiln's hearth when a town at war with them comes near. While one guard stands the
  hearth can't be used. Beaten, it stays down until the next dawn; the first time pays 150 DNA.
- Their war party also meets a pilot landing on a ring 3 planet, once a day.
- They never come onto Living land, and never for a town that has rekindled the Kiln. Lighting it is each town's own
  (`PlanetLife.kilnLit`): that town finds their stars free and their cordon gone, and every other town still meets them.
- They alone take gifts from an enemy, at half worth.
- **War or peace** (`core/voyage/fight/PeaceRules`, `neoforge/voyage/GloamPeace`, `client/WarPeaceScreen`). They are hailed from anywhere, as
  the place `GloamPeace.PLACE`, and at their own stars the hail opens the same screen. Peace has one open price: `Deals.gloamPeace`, 60,000, less
  1,000 for each lot of spice given to them since the last peace, never under 30,000. A leader of the town makes it, from the fund or their own purse.
  While it lasts nobody waits at the stops, the tank fills and the drive charges as anywhere, there are no raids and no cordon. But every allied
  ship stays at home, nobody new allies with the town, and every other empire holds `gloam_peace` against it: 20 standing, in full while it lasts.
  Alliances already made are kept. It ends when a leader ends it, a day after it was made at the soonest, or at once when someone of the town
  hits a ship of theirs. The allies' ships come back at the next dawn and the 20 fades by 0.5 a day. Nobody allies with the Gloam; a town that did in
  an older world is at peace with them.

## What waits at the Kiln

- The first time a town rekindles the hearth, the Kiln answers: the Forgeheart, a being of the forge's own fire, speaks
  in a call-style scene (`neoforge/voyage/Kiln`, `client/KilnSceneScreen`). It names the town, its philosophy, the
  worlds its team brought to Living and how it dealt with the Gloam (peace, broke them, or neither), and ends one of four
  ways: gardener (3 or more Living worlds), peacemaker, breaker or wayfarer. Lines are lang keys under
  `primordia.kiln.voice.`; the rules are `core/voyage/Kindling`. Anyone who lit it hears it again at the hearth.
- It gives the town the **Kindling** (Spore's Staff of Life): it is put on the belt of the ship that stands by, if there is room, and is a belt tool every member may then fit, with 42 charges for the town, never
  refilled. The charges are a pool (`Kindling.Pools`): the player who lit the hearth and their town draw on it, and so
  does anyone who joins that town later. A player keeps their pool wherever they go, and lighting the hearth again makes
  a new pool only for someone who holds none, so leaving a town or founding another never makes fresh charges. One use over a planet raises it to Living at once: every gauge to 50 and every row of life counted, so it
  holds without a census, with a white ring (life; green is Influence) running out from the ship. Refused over the Kiln itself, a planet that
  is Living already and anywhere that is not a planet (the home world, the Deep). It only moves gauges toward the middle,
  so another team's colony there loses nothing. Empires hear of it as a world raised.
- The galaxy map's Kiln line says which town lit it first and on what day. The Gloam's rules after rekindling are as
  above, for each town by itself. All of it is saved in `primordia_voyage` (v7, `Kiln`; the towns that lit it from v15). In
  a world where the Kiln was lit before v15 every town there was then keeps its free passage (`Kiln.settle`); one founded
  later lights it for itself.
- Someone who lit it once and is in another town now uses the hearth again, past the cordon, to light it for that town.
  The Starseed, the Kiln Fire and the Kindling's 42 charges are not given twice.
- **The last goal** ends the stage: five different planets of stars in the Gloam's space woken with the Kindling by one town (`Kiln.woke`,
  saved from v16 as `Woken`, by town, or by player for one with none). A world that slips afterwards still counts, and one two towns
  both woke counts for each. When the charges a town's members who are online can draw on are fewer than the worlds left, every Living world there
  counts, however it was raised (`Kindling.livingCount`), so a town that lit the Kiln can always finish. Every member who has come to
  Voyage finishes the stage, at once or when they next log in (`Kiln.finish`). Lighting the Kiln used to end it: whoever had finished by then
  has still. The Starseed, Kiln Fire, Kindler mark, Kindling and free passage come with the lighting. A town with free passage only from an
  older world has not lit the hearth and holds no Kindling (`Kiln.kindled`): the Kiln is still its goal.

- Play goes on afterwards: the tracker turns to worlds to wake, the Heart drive and the next pilot rank (`VoyageGuide.after`).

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
