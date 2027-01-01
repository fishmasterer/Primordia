# Heroes

A hero is somebody with a name who goes with a player: one of their kin, or a companion. Heroes are never troops (`docs/squads.md`):
no stack holds one, and they don't count for a party's size. The Party screen has them stand beside the troops, and others show them as navy cards.

Rules: `core/civ/hero` (`Hero`, `HeroRules`, `HeroPerk`, `HeroGift`), tested by `HeroTests` in `./gradlew civTests`.
In the world: `neoforge/civ/hero/Heroes`. Saved in `primordia_heroes`, which holds who is a hero, whose, what they learnt and what
they chose. None of the numbers is playtested.

## Who is one

- A hero's id is the id of its creature. Where the body stands, is stored or recovers is kept where every creature's is.
- **1 kin and 3 companions** a player, until names have ranks. They belong to the player, not to their town.
- **Old worlds.** The first time a player with a town has companions about, those become heroes, as far as there is room: whoever goes
  with them first, the closest friends before the others. It happens once. The rest stay ordinary companions.
- **From the pack.** The Creatures page of a Nest says of each of the pack whether they come to a battlefield, with Make a hero (or Hero page) beside them, for a player who has a town.
- **Kin** hatched at the player's Totem can be raised for nothing: People at the Hall, pick them, Hero. They stay in the town, as a companion does (`TribeMember.Kind`).
  Those who came to the town by themselves can't.
- **For hire.** In every city that is no village somebody of another people waits at the Playhouse for a week (its tavern keeper, or Recruits, Playhouse), the
  same for every player, with one skill at 20 to 35 and one at 10 to 20. Hiring costs 200 and 5 for each level of the two, and 20 a day
  after that, both times `army_cost` in `civ_tuning.json` (1) and from the town's fund. The record keeps the 20. Without pay for 3 dawns they leave, which is no death: they are a hero no more at
  once, so their place and their pay are free. One who is parked in land that isn't loaded is an ordinary companion there from then on,
  with no skills and no talents.
- **Whose people wait there** (`ForHire`). Those of any city where the city's own people could live: a land city never offers somebody of
  the sea, nor a land body without legs. Whoever is hired in the sea has a lung sac as well, so they go ashore with their player. One of the
  sea or the caves hired before 0.45.0 was taken for land folk, and is put right when they are next about.
- With a full pack whoever is hired goes to Storage, as a befriended creature does. Only with no room there, or no Nest, can't they be hired.
- One who is given away or set free is a hero no more.
- For now a hero can live only in the town its own player leads. One who is a member of any other, a teammate's too, leaves it at the
  next look (every 5 seconds) and goes with their player again. Visiting is no membership, so it moves nobody.
- So a player who leaves a team keeps their heroes: one who lived in the team's town goes with them.

## What they think of you

Each cares for one thing, and says so when the town does what they can't bear. A hired one leaves if it goes on ([hero hearts](hero-hearts.md)).

## Skills

Ten, 0 to 300, all but Running, Evading and Carving, which only help whoever has them; they are on a sheet like a player's ([skills](skills.md)), and each grows only by doing it. They have levels, attributes
and focus by the same sums as a player, and place their points themselves unless their player does. A steady day teaches 2,400 experience, and no day more than 3,000 in one skill.

| Skill | Grows by | At 300 it gives |
| --- | --- | --- |
| Leading | Dawns on the road with a party (all of it with 16 troops), and fights won | One more troop for each 4 points and 0.1 morale a point |
| Claws and jaws, Tail and horns or Shooting, whichever their body fights with | Blows at something that fights | Techniques. Their own blows and shots do 9% more from the first point on, and no more at 300 |
| Trading | Trades while they are with the player | The keeper's cut in cities' markets from 6% down to 3.75% |
| Providing | Governing a place, or leading a crew or the garrison of the town | 2 loyalty a day and 15% more income in the place they govern |
| Healing | Being a town's Healer, and hurt troops in the party at dawn | 1% more of the hurt mend each dawn a point, and heroes recover 0.5% faster |
| Scouting | The way they walk with the player | The party sees 144 blocks further, and has the senses of their body too ([scouting](scouting.md)) |
| Tactics | Every fight of the party they are in | 9% harder blows of its troops, and 30% better in a fight nobody sees |
| Looting | Loot and captives of the party they are in | 75% more after a won fight |
| Befriending | What pleases others with them beside the player | 150% more standing |
| Building | Buildings and siege works finished with them beside the player | 75% faster building in the town, 30% faster siege camps |

A hero who only rides along learns half of what the deed teaches in these four, and one who leads the party all of it.

At 50, 100, 150, 200 and 250 a skill offers two talents, and at 300 a last one ([skills](skills.md), "Talents"), of which one can be had, for good. The ways of fighting offer techniques instead ([skills](skills.md), "Techniques"), at some levels only one, for some are of no use to a hero.

## Limits

- **Only the best with the party counts** for each thing, the player among them, never the sum. With the party means within 64 blocks and on their feet.
- Their own damage: at most 26% more, 9% from their way of fighting, at 300 as at 0, and 17% from talents of Leading and Tactics with your troops near; and 20% against another player's side unless the server's war between players is on.
- Recruits: at most 25% off. Pace: at most 15% more. A party never has more than 170 troops, whatever adds to it.
- What Providing gives counts only for the place that hero governs.
- A talent that spares troops counts only in the fights that hero is in.

## The page

`client/HeroScreen`, one panel over the screen it was opened from: click them on the Party screen and press Meet, Hero on a citizen's page, or
Playhouse on the Recruits screen. It has their skills, what they do and what they wear, and no tabs. A gold skill opens a pop-up of the
two talents to choose from, and Story one of the deeds told of them (`KinStories`, the same as on the page of a kin). The same page makes a companion a hero and raises kin.
Somebody for hire has `client/HireScreen` instead: the player faces them, their two skills are the first words of the row, each with what it does for the player and the talents
to pick at once, and the price, the wage and the town's fund stand at the top right. The server's side is `HeroDesk`. Pictures:
`./gradlew runClient -Pshots=party`.

## Trading

A talent for selling pays a share on top of what goods bring, but never for the part bought in the same city that day (`HeroRules.bonus`):
a friendly city's prices are the same both ways, so buying and selling back would pay. The player's trade rank adds to it
([city prices](city-prices.md), "Trade rank"), 12% at most for both together.

## Knocked out

A hero beaten with nobody to help is hurt for a day and comes back: at the home Nest on its food, or in Storage. Heroes who live in a town
move back in after. The server setting `heroDeath` (off) lets one in ten of them die of it, and a Hardcore world always does.

## Duties

What a hero does away from their player is their `Duty`, saved with them: lead a party (follow, guard, patrol, escort), govern, or lead a caravan. Give a
duty on their page has the player face them (`client/HeroDutyScreen`, `neoforge/civ/hero/Duties`). What they could do is a row of words, a duty that can be done at
several places has those in a second row, and what can't be done says why. A hero who is far away is seen before the player all the same.
Meanwhile their creature is in its player's Storage, so that it is in one place only. Taking it out ends the duty: a captain's
party then walks home by itself and joins the garrison, more than it has room for if need be. Nobody is lost by it.

A hero can also be sent to a rival city whose people ask for help, from the page of whoever asks: `docs/city-troubles.md`.

## Captains

`neoforge/civ/hero/Captains`, rules in `CaptainRules`.

- **One** hero of a player leads a party, until names have ranks. The party is an ordinary one (`docs/squads.md`), led by the hero's id, with
  food, morale and wages of its own. It holds as many troops as the player's own (`docs/squads.md`), and what the hero's own Leading adds.
- **Troops** change hands on the Party screen, with the captain on the left, while the two are within 64 blocks. The food is shared by how
  many eat. A captain with no troops left is with their player again.
- **On the war map** each party of the town is a banner, and a row in the list. Clicking one of your own gives it a duty: follow, guard a
  place, the town or a pinned plan, patrol the road to a city or town the town trades with, or go with a member or a city's trader.
- **They walk by themselves**, with nobody near, but only while their own player is on: nobody loses troops in a fight they are away for. While that player
  is off a captain stays put, starts no fight, joins none and drives off no robbers. The troops still eat and are paid at the town's dawns. They walk at their slowest troop's pace, and hurry only after a player.
- **What they fight.** Armies of cities that are hostile to the town, within 128 blocks of what they keep, or 40 when they go with somebody, and only when they are a
  tenth stronger. It is settled by the strength of both sides and up to 15% of luck. A winner has up to 60% of its troops fall, far fewer the
  weaker the other side was, and the loser 60%. Who of them dies goes by tier (`docs/knock-outs.md`), a tenth less often than in a fight that is seen, and a healer in their town counts a quarter. The rule is
  `core/civ/war/UnseenFight`, for any two parties that no player sees.
- **What they make of others** is `core/civ/war/PartyWits`, after `DefaultMobilePartyAIModel` in Bannerlord. A captain weighs their own strength and
  that of captains near them against a foe and nine tenths of what is near the foe. Others count in full within 24 blocks and not at all from 72.
  They go for whoever is a tenth weaker, if that one is slower or is coming to what they keep: nobody chases what they can't catch. They run
  from whoever is stronger, from about 60 blocks and sooner the stronger it is, to the town, a held city or a stronger friend within 400 blocks,
  or straight away. One who goes with a player stays with them. A stronger army that gets within 12 blocks catches them, but not within 96 of the Hall.
- **Who may catch them.** Only a rival city's army, and only while their own player is on. Another player's captain or party never fights them unseen: a
  fight between the forces of two players always needs a player there.
- **Fights** are for all who are within 24 blocks on either side: armies of cities hostile to the town, and captains of the same town whose players are
  on. A party that a player leads is never drawn in or counted. Between equals both sides lose about the same, so an even fight is no cheap win. The winner takes what was on the fallen: money for the town, food, and captives, as many
  as they can guard.
- **Going home.** One who guards or patrols goes home by themselves with a day's food left, with a third hurt, with fewer than half of those they set
  out with (`Hero.setOut`), or with as many captives as they can guard while the Jail has room. At home the hurt are well at the next dawn, the captives
  go to the Jail, and troops of the garrison take the places of the dead, though half of what the garrison may hold always stays. Then they go back.
- **Not as there, for now:** a fight is over at once, where Bannerlord's go on in rounds that others can join or break off, and Leading does nothing in it.
- **Not as there, on purpose:** a chase is worth little after 180 seconds (theirs lasts 18 hours, 900 seconds of our day), as our roads are shorter. Half
  of the knocked out are caught, as in a fight a player sees. A player's own party near by counts when a captain thinks of running, as somebody to run
  to, but not when they think of attacking, for it doesn't join a fight nobody sees.
- **With a player** who fights a battle they come along, with their troops as part of the player's side, up to 96 of theirs together, and fight in it (below).
- **Robbers.** A patrol strong enough drives off those who come for a caravan on its road, and wins back one that was held. An escort does the
  same for a trader within 64 blocks.
- **Beaten**, their troops go home and the hero is hurt for a day (or dead, one in ten, where `heroDeath` is on).
- One who leaves the team, is given away or is dismissed leads no more, and the party goes home to the town that pays it.

**From home.** Beside the Hall a hero can also take soldiers of the garrison along: under Lead a party the player says how many with - and + and where to, on cards (`Captains.leadOut`, asked for as
`lead:<how many>:<duty>`). They may leave nobody at home, and pack what the town has for `RosterRules.PACK_DAYS` days. Change their troops still opens the Party screen for the details. Nobody may be sent while the town's alarm is on.

## Governors

Choose a governor on the town sheet shows all the player's heroes before the Hall, whoever governs now at the door between two banners (`client/HeroLineScreen`, places in
`core/civ/hero/HeroLine`, `./gradlew yardTests`). Over each is what they would bring, or what stops them. A place given to a member of the town (`docs/castles.md`) is chosen the same way.

`neoforge/civ/hero/Governance`. One for a town, one for each city it holds and one for each colony; a leader or steward decides. The town's has to live in it and stays
there. A city's is away as a captain is. The place, and no other, gains by them: a city their loyalty each day, the town the same as mood
(`TownMood.Source.GOVERNOR`), and either their share more income.
A governor whose player leaves the team, or whose city is lost, gives up the place. What a governor gives counts at each dawn of the town, whether or not their player is on. Others read them by `Heroes.governorOf`, `loyalty` and `income`.

**A colony** (`neoforge/voyage/ColonyGovernors`) is governed as a city is, and its governor needn't be flown there. Their loyalty is added to its mood, as a town's, and their income its spice: 15% more a dawn at Providing 300 and half
again at the most, 75% with Spice Savant, and always at least 1. Goods don't grow. They are chosen on the hero's own list or on the Outpost block's screen, learn only while the colony is awake, and are free when it is gone. A colony is
known to them by where it stands, since a new one takes the number of one that is gone. A hero who crews a ship governs nowhere, and a governor crews no ship.

## Sent to a city

`core/civ/hero/HeroErrand` and `ErrandTuning` (the `heroes` section of `civ_tuning.json`), `neoforge/civ/hero/Envoys`, `client/HeroSendScreen`. A leader or steward sends a hero to a
city on the Atlas for 3 days, from Send to a city on the hero's list of duties, Send a hero beside the city on the Atlas, or Help on a nation that wants a city of yours. What you do there yourself always does more.

| Errand | Skill | At 0, 100 and 300 | Needs |
| --- | --- | --- | --- |
| Trade | Trading | a delivery of 4, 6 and 8 crates a day, where a cart has 6 | an open route, unless the town holds the city; goods in the Market's chests |
| Perform | Befriending | 0.5, 0.6 and 0.75 of a stage vehicle somebody plays on | a stage vehicle of the town's that no other hero uses |
| Guard | how they fight | 3, 5 and 8 soldiers more among the Defenders, before the walls | a city the town holds |

- **When.** Everything happens at a dawn of the town's: the fund pays 100, the day's work is done and the hero learns. After the third they walk home and are there at the next dawn. Called back, they are home at the next dawn too.
- **What it moves.** Trade counts as one of the route's deliveries of the day. At a city that is free or a rival's, Trade and Influence rise for the town as by its own carts and stages, a rival's lead first falling. At a city
  the town holds they only pull back whoever leads (`Races.push` by the holder), so the screen offers them only while somebody does. What a performer wins has the city's drift of a day taken off,
  so alone they win nobody over where more drift back; at home nobody does.
- **How many.** One out from 2 cities, two from 4 and three from 6, for the whole town.
- **Risk.** A hostile city (Standing -50) lets nobody trade or perform. Below 0 each day has 1 chance in 6 that they are run out: they come home hurt and the day's goods are lost. No hero dies of it.
- **What it leaves out.** The stage vehicle isn't driven there and can't be harmed: like a captain's body, the trip is unseen. A crew sent with a real vehicle is `docs/vehicle-orders.md`.

Others read them by `Heroes.errand`, `canSend` and `guarding`.

## On a battlefield

`neoforge/civ/hero/HeroFights`. The heroes beside a player, and the captains of parties that join them, fight along on a big battlefield. Each is one of
the captains of the biggest group that has no hero yet, with that group's arms, as a troop of tier 1 to 5 by how well they fight. They aren't
counted among the troops. So that they are found there, their cloth and banner are gold whatever the town's colour (`FieldBattle.NAMED`), and their
name stands over them.

Who fights there is a copy with an id of its own that carries the hero's (`CreatureEntity.standFor`, `knownAs`), so the hero's talents and own weapon
count and the hero learns from its blows. Whatever becomes of the copy is none of the hero's, but whoever is knocked out there is hurt for a day once
their player is back beside them. A captain who is knocked out in a won battle stays with their party. In a small fight, where nobody goes to a
battlefield, companions fight themselves.

## Caravans

`neoforge/civ/hero/CaravanLeaders`: a hero can lead a caravan of their player's, away as a captain is. The rest is in [roaming parties](roaming-parties.md), "A player's caravan".
