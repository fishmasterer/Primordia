# Wild events

Set pieces the world plays near players now and then. All nine of Spore's drama kinds are here, each with a
`wild_events` file, listed, timed and switched in one place: the Night Lurker, the Tidemaw (the sea monster), the
Starfall (meteor strike), the Visitors (UFO abduction), the rain storm, the creature attack, summoned help, and a
tribe's own troubles (the rival food raid, the prowlers and, since Dec 2026, the food thief). Spore's baby game waits for brief P. Brief L of the Spore
parity work. Rules: `core/wild/events/` (pure, tested in `WildEventTests`). In the world:
`neoforge/wild/events/` (`WildEventDirector` and one scene class each). Data: `data/primordia/wild_events/*.json`.
Save: `primordia_wild_events` (`WildEventData`, format `WILD_EVENTS`).

## The director

- **Areas, not players.** The world is cut into 8 by 8 chunk areas (128 blocks). An event belongs to an area:
  everyone near it sees the same one, and two players standing together never get two events. One event at a time
  in an area, and the same kind at most once a game day there (the Visitors once in three days).
- **Checks.** Each event file checks every `check_minutes` for every area with an eligible player in it, and rolls
  `chance`. The roll is seeded from the world seed, the area, the kind and the check number, so it is the same on
  every server and after a restart.
- **Who counts.** A player in the right stage (`stages`) who is awake: alive, not asleep, not in the editor, not in a
  boss fight, and who has moved in the last two minutes. An idle player never pulls an event onto the others.
- **Where never.** Not in claimed land, not within `site_distance` of a Nest, a tribe totem or a town hall, not
  within 64 blocks of a raid or a boss fight, and only under the sky where the file says `"sky": true`.
- **Warning.** Each event gives a 10 second lead-in (sounds, particles; a quarter longer on relaxed worlds) and a
  news line to everyone near before it begins.
- **More players, tougher.** A fighting event creature uses the boss co-op toughness (`BossPhases.PLAYER_ADDS`, now
  0.8 more for each extra player who takes 5% of its health; the brief's 60% was the boss figure then). Rewards go to everyone who hurt it, never split.
- **Who they hunt.** A hunting event's creature goes only for players whose stage the event lists, or who struck
  it first. A Tribe-stage player can watch a Night Lurker, or join in by hitting it.
- **What a blow may hurt.** A falling star or a lunge never hurts a villager or a tribe's or town's member, and hurts
  an owned creature only while its owner is within 32 blocks. Nothing of an absent team's is touched.
- **Overworld only.** Events run in the overworld; Voyage planets have their own (brief J).
- **Restarts.** An event in progress when the server stops has ended when it starts again. Its creatures carry the
  tag `primordia_wild_event` and are refused as they load; its cooldown stands.

## The events

| Event | When | What happens | Reward |
| --- | --- | --- | --- |
| Night Lurker | Night, under the sky, at least 48 blocks from any Nest | Eyes and growls first, then a stalker-shaped hunter (a third bigger) comes out 16 to 20 blocks off and hunts the nearest awake player it may hunt, or wild herd member. Its Might is 1.3 times the median of the players it may hunt. Block light 10 or more, or a fire within 6 blocks, holds it off; held off ten seconds it gives up. It leaves at dawn or after four minutes | 40 DNA and a fang sample to everyone who hurt it |
| Tidemaw | By water at least 12 deep and 16 wide, twice as likely at dusk | It rises within 5 blocks of a shore and lunges three times along a line it shows first. Dodge to take nothing, brace to take a quarter. It never leaves the water and takes a tenth of the damage while under it | 5 DNA once a day for dodging a lunge |
| Starfall | Clear nights, all stages up to Voyage | 12 to 20 streaks across the sky; 3 to 6 land within 24 to 48 blocks, each shown by a ring two seconds before. A landing hurts (6) and throws anyone within 2.5 blocks, and leaves a Starfall Shard. Never on claimed land, sites or near placed blocks | A shard pays 8 DNA, and one in ten a fossil part; it fades after ten minutes |
| The Visitors | Any time, under the sky, Creature and Tribe | A ship comes for the nearest grown wild creature (never a pack, Nest, tribe or player creature, an alpha or a boss), beams it for five seconds and lifts it. Strike the ship and they let go | +5 standing with the species, once a day, for driving them off, and the "Not on My Planet" advancement the first time you do it as a creature |

| Rain storm | Any time, Creature stage | Wind and far thunder first. Where the server lets it (`wildEventsWeather`) it brings the rain for its length and clears only that rain after; otherwise it waits for real rain and runs on top of it. Herds under the sky in the area make for cover, the young huddle to a grown one, and thunder rolls now and then | None: a sight |
| Creature attack (hungry hunters) | Under the sky, at least 48 blocks from any Nest, Creature stage | Howls from two sides; then two to four hunters of the area's own meat-eater (two, a third on half the rolls, a fourth when another huntable player stands within 16 blocks) come in a pincer, half from each side, for that player. Each has 0.6 of the Might of the weaker of that player and the median of the huntable players within 16 blocks of them, and only those players add to the count. They give up once the player is 48 blocks off or in claimed land. Not a Nest raid: it comes to the player | 20 DNA to everyone who fought, once all of them are down |
| Summoned help | A Creature-stage player brought under a third of their health by a foe | Up to three of the Allied species with most grown members within 64 blocks come and fight beside them for a minute, as when Called. Once a game day for each player; with no Allied herd near, nothing happens and the day's help is kept | |
| Tribe food raid | Night, a tribe's chief at home | `RivalRaids`' nightly roll, now on the director's clock and switch; the file's `chance` is its nightly chance (0.35, scaled by the rival's personality and the server's `tribeRaidLevel`), never two nights running | as before |
| Night prowlers | Nightfall, at a camp | `NightProwlers`' nightfall roll, on the director's switch; the file's `chance` is its 60 in 100. Behaviour unchanged | as before |
| Food thief | By day, day times 2,000 to 9,000, at a camp with its chief home | `FoodThieves` (`ThiefRules`): on the file's `chance` of days, the coldest wary rival at -20 or below sends one member for up to 20 food. It fights nobody; one blow turns it, and one struck on its way out drops the food. No meter moves and the rival loses nobody | one a day for the tribe (`LastThief`) |

Out at sea the Tidemaw also does its Spore job: a Creature-stage player swimming 24 blocks or more from any shore over
water at least 12 deep gets its shadow under them, then the lunge from below, and it keeps with them while they swim.
Such a swimmer's checks are three times likelier (`deep_factor`).

The Visitors take the wild kin of a creature in a player's pack first, as in Spore, and come back now and then all
game, never sooner than three days apart in an area. What they lift is kept (`EventLedger.taken`, the last 64, with
its body) for brief F's zoo catalogue, which will show it as "taken by Visitors"; read it with
`WildEventDirector.takenByVisitors(server)`.

Herds also react to the weather (`HerdWeatherGoal`): they bolt from lightning within 32 blocks, and in rain or a
Starfall they look for cover within 12 blocks, the young huddling up to a grown one.

## Settings

`wildEvents` in the server config turns them all off except the tribe's two nights, which only moved here and keep
their own switches; `nightLurker`, `tidemaw`,
`starfall`, `visitors`, `rainStorm`, `creatureAttack`, `summonHelp`, `tribeRaid`, `nightProwlers` and `foodThief` turn one off each.
`wildEventsWeather` (`AUTO`, `ON`, `OFF`) says whether a rain storm may start the rain itself; weather is the whole
world's, so `AUTO` allows it in single player and not on a dedicated server. Data packs can override any event file
(chance, duration, cooldown, time, weather, stages, numbers); a kind with no file keeps its built-in default.

## Still to come

Spore's baby game: brief P's lesson scene is to be started by the director when a young one and a teacher are idle
together; it waits for brief P. The zoo catalogue's "taken by Visitors" waits for brief F (the data is kept now).
