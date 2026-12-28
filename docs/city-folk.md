# Talking to a city's people

As in Bannerlord, everybody in a rival city can be talked to. The governor and the market keeper have pages of their own
(`docs/city-dealings.md`); this is about the rest: those at work in the wards, the guards at its door and the people in the street.
Rules: `core/civ/rival/FolkTalk`. World side: `neoforge/civ/rival/CityFolk`. The screen is the governor's, `client/CityTalkScreen`.

Use somebody at work or a door guard with anything in hand, and a citizen in the street with an empty one. Nobody talks during a siege.

| Who | What they are good for |
| --- | --- |
| Stall-holder, smith, farmer, mason | Opens the city's market, with the keeper's prices, stock and purse |
| Smith | Also which weapons the city has ordered, and what they pay, and their forge: weapons are made, taken apart and put on there as at a Nest (`Weapons.atForge`), unless the city is hostile. It costs nothing, as in Bannerlord |
| Soldier, door guard | The city's recruits, as at the governor |
| Tavern keeper | Heroes, soldiers for hire, a buyer for captives and a rumour (below) |
| Porter | Takes a crate for the town's trade route |
| Shrine keeper | Takes a candle, one a day from each town: whoever lit it heals for 60 seconds, and the city thinks 2 better of the town |
| Citizen | Says something about the city at once. May ask to come home with you (`docs/city-sheet.md`) |
| Everybody | News, and the way to the governor, the market and each trade |

## Those who speak for the city

A city's market keeper, captain and priest are people with a name, like Bannerlord's notables (`core/civ/rival/VoiceJobs`, `neoforge/civ/rival/CityVoices`).
The captain is the city's first soldier at work and the priest its first shrine keeper; where there is none, another worker is. Their names are gold.

- **They remember.** Each thinks of a town as their city does, plus a lean of their own of up to 60 either way. The face on their page is theirs.
- **They have tempers**, two each, which their page names. They like or mind what the town is known for, and say so: `docs/town-name.md`.
- **They offer troops** by what they think themselves: their second place opens at 10 and the third at 30 (`docs/squads.md`).
- **They have jobs**, one each in 3 online days, for as long as those last: bring some of an item (a market keeper asks for a crate of what the city wants), or
  take a message to the market keeper of the nearest other city the town has met. A message can be taken as long as it needs. A job pays the town's fund 250, by the difficulty,
  and a lean of +10. Whoever gets a message thinks 3 better of the town. There is no penalty for leaving one.
- An ask of the governor's done (`docs/city-missions.md`) gives the governor a lean of +10 too, and a candle one of +2 with the priest.
- Everybody in the city says who has a job for the town. Numbers: `pay_voice`, `voice_lean` and `voice_letter` in the `missions` part of `civ_tuning.json`.
- What is really wrong in the city comes before any of these favours: `docs/city-troubles.md`.
- They also remember help on the road that nobody asked for: `docs/thanks.md`.
- Kept in the standing's progress under `voices` and `voice_jobs`, so the save format is unchanged.

**Not as in Bannerlord:** its notables also own workshops and caravans, hold power over each other, and can be sent a companion to do their job. A failed
job costs relation there.

## The tavern

Every town and city has a Playhouse with a tavern in it (`core/civ/CityTavern`): a counter by the door, tables across the aisle and the stage before them. Its keeper is there day
and night. Rules: `core/civ/rival/TavernRules`; the keeper's buttons: `neoforge/civ/rival/CityTavernDesk`.

- **Where it stands.** In the first ward of houses, else of houses with a garden, shops or gardens. `CityPlanning` puts it up like a ward its holder has planned, once the city
  stands and is loaded, so cities already in a world get theirs too. It stays in that ward unless the holder puts something else there, and a Playhouse the holder builds takes its place.
  It counts for nothing in what a city earns or how its people feel. A village has none, nor a castle.
- **Somebody for hire** (`docs/heroes.md`), the same one as on the Recruits screen.
- **Soldiers for hire**: a band of 6, 9 or 12 of another city's people, all of one kind and of rank II to IV. Another comes every 3 days, and each town can hire each band once. They
  cost three times what recruits do, as in Bannerlord, whatever the city thinks of the town as long as it isn't hostile. Their wage is a troop's usual one, where Bannerlord's is half as much again.
- **Captives** are bought as the governor buys them (`docs/captives.md`).
- **What's new?** tells which of the cities the town has met pays best today for what this one makes.

**Not as in Bannerlord:** there are no board games, and nobody else sits here to talk to than the city's own people.

## The back street

Every town and city has a back street (`core/civ/CityBackStreet`): a walled yard with a den behind it, where a gang's leader is day and night. Rules: `core/civ/rival/GangRules`; the
leader's buttons and the fight: `neoforge/civ/rival/CityGang`.

- **Where it stands.** In the last ward of houses, else of houses with a garden, shops or gardens, put up as the tavern is and just as lasting. What its holder builds there takes its place.
- **Jobs.** One each window of days, for any town, even one the city hates: something to bring, or thugs of another gang to fight. It pays `pay_gang` (`civ_tuning.json`) into the town's fund,
  a tenth more for each job done before, up to half as much again.
- **The fight.** Three to five thugs come into the yard, more when more members of the town are near. All of them down, the job is done, and the captain thinks 3 less of the town. Whoever goes
  more than 48 blocks away ends it, and can ask again. On Peaceful there is only something to bring.
- Kept in the standing's progress under `gang`, so the save format is unchanged. A fight isn't saved.

**Not as in Bannerlord:** there is no crime rating, no smuggling and no bribing, and gangs don't own a street the player can take over.

## The jail

Every town and city has a jail (`core/civ/CityJail`): a stone house with cells, and a jailer day and night. It is put up as the back street is, in the last ward that is left. The jailer's
buttons: `neoforge/civ/rival/CityJailDesk`.

- **Your people** whom the city took when it stormed a city of yours (`docs/town-wars.md`) are bought back here, for what the governor asks. It works in a war too.
- **Captives** you bring are bought as the governor buys them (`docs/captives.md`).

- **Leaders your town holds** (`docs/leaders.md`, "Captive leaders") sit in the cells of the first of its cities to have a jail (`LordCells`), and can be talked to through the bars. The town's leader
  takes ransom for them or lets them go there, at that city's jailer, or at a jailer of their own side.

**Not as in Bannerlord:** nobody breaks out or bribes a guard.

## Lords in the Hall

A lord who isn't on the road is in a Hall (`neoforge/civ/rival/HallLords`), day and night: their own city's while they rest at home, and any of their ruler's while they
are inside for food, for troops or to be safe. At most three in one Hall. A leader in hiding is nowhere, and nobody is there in a siege. They look as they do at the head
of their troops.

- **In a great hall** (`docs/castles.md`) the city's own lord stands before the high seat and the others at the ends of the dais. A ruler at home is there too, and
  a governor stands by the bell. In a square city, or one still growing, they stand at the back of the Hall on the square, and a ruler at home stands by the bell.
- **The lord's court** (`HallCourt`) is in a great hall with them: two of the family by the high seat, two guests at the tables and two guards at the door. A new lord has a
  family of their own. A castle has a castellan on the high seat and one guest, as its lord lives in their city. Each says whether the lord is in and where they are if not,
  though not to a town at war with them. A town that holds the place finds its hall empty.
- They say what keeps them, bargain and buy captives, as on the road (`docs/roaming-parties.md`). A city on its own has a lord who speaks of war and peace.
- **Where are the other lords?** They tell where each lord of the same ruler is and what they are about. Not to a town at war with them, nor to one they can't stand (-50 or less).
- Anybody at work who is asked the way names the lords who are in.
- In a Hall on the square, where they stand is found on its own floor (`core/civ/HallSeats`), so any Hall will do.

## Who gets in

The guards at the door of a great hall let in whom `core/civ/rival/HallGate` says. In a castle it is the lord's city that counts.

| Who | At the door |
|---|---|
| Of a town the place thinks 20 or more of | Walks in |
| Of any other town, or of none | Pays the guards from their own purse: 100, and 50 more for each level of the place over the first. It holds 3 days |
| Of a town at war with it, or that it can't stand (-50 or less) | Kept out. They can try to slip in: 50 in 100, 20 better at night, 10 worse in a war. It holds for the day. Caught, they can try nowhere until tomorrow |

- Whoever is inside without leave is put back on the doorstep and told to talk to a guard (`HallGuards`). In creative mode nobody is stopped.
- No guards stand there in a siege, nor where a town holds the place, so anybody can walk in.
- **From Bannerlord:** free, bribed and shut halls, by standing and enmity, and a disguise with a chance. **Ours:** the numbers, a bribe that holds for days, and that being caught costs a day and no fight.

## The rest

- **News** comes from `CrowdTalk`. Three different people in a day and the town knows the city's numbers for 10 online days; people at work count.
- **Help wanted.** Each online day one worker of a city asks a town for a few things of their trade (`RequestRules`), and everybody else says who it is.
  It is asked in cities the town holds, and in those nobody else holds that aren't hostile to it. It pays a lot of the city's speciality, and
  loyalty +3 in a held city or standing +3 in another.
- **A hostile city's** people warn you off. They take no candle, ask for no help and trade nothing, by the rules those things have anyway.
- The day of the last candle is kept in the standing's progress under `folk`, so the save format is unchanged.

## Getting about

- However large they are drawn, a city's folk, tribe kin and chiefs fit a doorway 1 wide and 2 high (`BodyFit.CREATURE_DOOR_WIDTH`,
  `CREATURE_DOOR_HEIGHT`; a chief's extra size is drawn only, `CreatureEntity.isChief`).
- The governor and those at work open the wooden doors in their way and shut them again (`TribeLife.DoorGoal`).
- "Can't get there" shows only over a player's own creatures (`Unstick.showGaveUp`).
