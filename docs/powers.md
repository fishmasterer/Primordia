# Powers from your past

Spore's captain carries their history. So does ours: the paths of the four stages before Voyage settle two things once,
on entering it, and neither changes after. Both are worked out from the four paths a player's deeds record keeps, so
a world already in Voyage has them without anything new being saved. Names are placeholders.

## Philosophy and its ship power

The philosophy (`core/voyage/Philosophy`) gives one ship power, used from the helm once a game day for no fuel (key
N). Spore first: each philosophy is one of Spore's archetypes, and its power is that archetype's, doing what Spore's
does. Where Spore's code is in the decomp (`SPToolStrategies.cpp`, `cEmpire.h`) we follow it; where it isn't, we
follow how Spore plays.

| Paths | Philosophy | Spore's archetype | Power |
| --- | --- | --- | --- |
| Peaceful in all four | Shepherd | Ecologist | Safari Vacuum: two of every species within 96 blocks come up into the bay at once, as far as there is room. Ours beside it: the hostile creatures left near are calmed |
| Mostly peaceful | Warden | Shaman | Return Ticket: home from anywhere |
| Middle in all four | Merchant | Trader | For now our own: credits for every Trade Post sold at. Spore's Cash Infusion fills a pact's buy-out bar, which comes with deals and demands (brief H) |
| Mostly middle | Scholar | Scientist | For now our own: charts the stars around. Spore's Gravitation Wave comes with standing that fades (brief G) |
| Aggressive in all four | Conqueror | Warrior | Raider Rally: raiders drop in below the ship and fight for a minute |
| Mostly aggressive | Zealot | Zealot | For now our own: the nearest war party fights for you. Spore's Fanatical Frenzy comes with standing that fades |
| Peaceful two, middle two | Bard | Bard | For now: calms every hostile creature near. Spore's Soothing Song comes with standing that fades |
| Peaceful two, aggressive two | Knight | Knight | Summon Mini-U: a ship like yours joins you for three minutes, even when your fleet is full. The decomp's archetype list has no Knight; the power's code (`kToolCallForBackup`) is there |
| Middle two, aggressive two | Diplomat | Diplomat | Static Cling: holds every war party and Corsair within 64 blocks still and harmless for 20 seconds |
| Anything else | Wanderer | none (ours) | Home from anywhere |

Powers that act on a planet's own things (Raider Rally, Static Cling, the war-party turn) are refused on a planet where
another town has a colony or a claim: nothing here is bought PvP.

## Stage powers

Each earlier stage also leaves one small power, always on, by the path taken in it (`core/voyage/StagePower`): twelve
in all, four held. A stage with no mark leaves a blank. A colony has the powers of any member of its town.

| Stage | Peaceful | Middle | Aggressive |
| --- | --- | --- | --- |
| Tide Pool | Mend: a still ship patches itself up, 1% a second | Charge: sunlight fills the tank twice as fast | First Strike: the first blow on something not yet fighting does half again as much |
| Creature | Kindred: wild creatures near your first landing on a planet are friendly for a day | Deep Bay: room for one more small specimen | Claws: 2 more damage on foot |
| Tribe | Feast: colonies have one more cheer | Gatherers: colonies gather a fifth more spice | Watchtowers: colony turrets count as one more |
| Civilization | Goodwill: gifts to empires count a quarter more (with standing that fades) | Haggler: colony routes are paid a tenth more | Dread: war parties against the town are one smaller |

No stage power makes one player hit another harder. Haggler pays only on what colonies make, so nothing bought at a
post can be sold back at a profit. The Journal's Deeds tab shows all four, with the stage each came from.
