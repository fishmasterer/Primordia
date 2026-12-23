# Wild events

Set pieces the world plays near players now and then: the Night Lurker, the Tidemaw, the Starfall and the Visitors.
Brief L of the Spore parity work. Rules: `core/wild/events/` (pure, tested in `WildEventTests`). In the world:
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
  0.8 more for each extra player who hurts it; the brief's 60% was the boss figure then). Rewards go to everyone who hurt it, never split.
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
| The Visitors | Any time, under the sky, Creature and Tribe | A ship comes for the nearest grown wild creature (never a pack, Nest, tribe or player creature, an alpha or a boss), beams it for five seconds and lifts it. Strike the ship and they let go | +5 standing with the species, once a day, for driving them off |

Herds also react to the weather (`HerdWeatherGoal`): they bolt from lightning within 32 blocks, and in rain or a
Starfall they look for cover within 12 blocks, the young huddling up to a grown one.

## Settings

`wildEvents` in the server config turns them all off; `nightLurker`, `tidemaw`, `starfall` and `visitors` turn
one off each. Data packs can override any event file (chance, duration, cooldown, time, weather, stages, numbers).

## Still to come

The second half of the brief (its 13:10 section) comes in a second pull request: the rain storm as an event, the
creature attack and summoned help, the tribe food raid and prowlers under the director, the Tidemaw guarding deep
water, and the Visitors taking a pack mate's wild kin. The baby game waits for brief P, and "taken by Visitors" in
the zoo catalogue waits for brief F.
