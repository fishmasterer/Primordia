# Rival chiefs as champions

A rival chief is an ordinary creature to everyone who comes in peace. Music, gifts, trade, talking and standing beside it
never start a fight, and a chief whose tribe or city is won can't be fought as a champion at all. The first blow between it
and a player, their companions or their kin makes it a champion. When that fight is over, it is an ordinary chief again.

The rules are in `core/companion/ChampionRules`, the state in `neoforge/entity/Champion`. Everything else is the boss
fight that alphas, giants and apexes have: threat, moves, wind-ups, co-op health and recovery.

## A camp's day, and picking out the chief

A rival camp's members keep a day (`core/tribe/RivalRoutineRules`, `neoforge/tribe/RivalLife`). Each has a role from its
camp's land and carries that role's tool, as the player's tribe does: snow and swamp camps fish, savanna and taiga camps
hunt, jungle and plains camps gather, desert camps gather and build, and slot 1 of every camp is a guard. They work from
morning to late afternoon, sit at the fire at dusk and sleep round it at night, while guards keep posts six blocks out.
It is all for show: nothing they do moves a block or changes the record. They drop it to fight, and stop to watch a
performance or a player who walks right up to them.

The chief stands a quarter taller, wears a headdress in its tribe's colour, holds the chief's staff and shows its name
from afar. It keeps to its Totem, walks over to one of its members now and then, and sits at the fire at dusk.

## Tribe and city

| | Tribe's chief | City's chief |
|---|---|---|
| When | Until its tribe is won | In a war between towns, once the square is taken |
| Where | Its camp: 16 blocks round the Totem | The square: 6 blocks past its edge, round the bell |
| Phases | One | Two, the second from 60% health, with chains |
| Calls | Guards within 16 blocks, at half health | Two honour guards are with it from the start |
| Signature | After its call | In its second phase |
| Ends | It falls, and is back in 3 minutes while its Totem stands | It yields at a quarter of its health |
| Health, armour, attack, at least | 600, 6, 6.2 | 950, 14, 14 |
| A heavy hit takes, of the player it is balanced for | 20 to 25% | 25 to 30% |
| Lasts, by the fight model | 30 to 45 s | 45 to 75 s |

The floors of a tribe's chief go once its tribe is won: it is back to 80 health, 4 armour and its body's attack. A city's
chief has its floors only for its last stand.

Both have a stagger bar of half their health. Neither has the tough hide of a giant or an apex, so a body's shots and blows count
in full. Arrows do half and never fill the bar (`BossHide.arrow`), and all a player has learnt and wears adds 60% at most (`Learnt`). The signature is the heaviest move the body has, twice; a body with none charges. Past the edge of its ground it
targets nobody and takes no harm from a player's side.

A governor whose city no town holds is no champion in a siege: they lead those who ran in the last fight at the hall, and yield when beaten (`docs/sieges.md`, "How it ends").

## A war party

- Each guard keeps one of the kin to itself. Guards left over fight whoever they like.
- Up to 3 of the kin or companions are in melee with the champion. The others help against the guards, or wait 6 to 8
  blocks off. Players are never counted.
- Kin step out of a move that isn't meant for them, and take half from a wide one that still catches them.
- Half of the kin's damage counts as their leader's threat, and kin share the hurt cooldown of whom they follow.
- Guards within 8 blocks of their champion take a fifth less. When it falls or yields they run for 30 seconds.
- An honour guard draws companions off its champion with Stand guard. It never draws players.

## Vehicles

No vehicle takes health from a champion. Each counts as its driver's blow, so it can start the fight.

| | What it does |
|---|---|
| Bolt thrower | Counts as a shot from afar |
| Catapult | A stone within 3 blocks fills a tenth of the stagger bar, and honour guards that near duck for 8 seconds |
| Ram | Driven into it, fills a quarter of the bar, once in 6 seconds |
| A ram's front | Stuns it like a wall when it charges into it |

After two shots or stones within 6 seconds it answers whoever sent them. Nobody can Evade while riding.
