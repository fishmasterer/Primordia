# Powers from your past

Spore's captain carries their history. So does ours: the paths of the four stages before Voyage settle two things once,
on entering it. Only a strong ally's lesson changes the first after, and nothing changes the second. Both are worked
out from the four paths a player's deeds record keeps, so a world already in Voyage has them. Names are placeholders.

## Philosophy and its ship power

The philosophy (`core/voyage/Philosophy`) gives one ship power, used from the helm once a game day for no fuel (key
N). Spore first: each philosophy is one of Spore's archetypes, and its power is that archetype's, doing what Spore's
does. Where Spore's code is in the decomp (`SPToolStrategies.cpp`, `cEmpire.h`) we follow it; where it isn't, we
follow how Spore plays.

| Paths | Philosophy | Spore's archetype | Power |
| --- | --- | --- | --- |
| Peaceful in three or four | Warden | Shaman | Return Ticket: home from anywhere |
| Middle in three or four | Merchant | Trader | Cash Infusion: at an empire's star, the bar of the town's trade pact with that empire fills at once, and it calls to sell a star. The star must still be paid for |
| Aggressive in three or four | Conqueror | Warrior | Raider Rally: raiders drop in below the ship and fight for a minute |
| Peaceful two, one of each other | Shepherd | Ecologist | Safari Vacuum: two of every species within 96 blocks come up into the bay at once, as far as there is room. Ours beside it: the hostile creatures left near are calmed |
| Middle two, one of each other | Bard | Bard | Soothing Song: every empire the town knows with a star within 40 of here hears a `song`, which fades in days. Ours beside it: calms every hostile creature near for two minutes |
| Aggressive two, one of each other | Knight | Knight | Summon Mini-U: a ship like yours joins you for three minutes, even when your fleet is full. The decomp's archetype list has no Knight; the power's code (`kToolCallForBackup`) is there |
| Peaceful two, aggressive two | Zealot | Zealot | Fanatical Frenzy: the empire star the ship is at turns to the town (never an empire's home, the Gloam's, a star where another town has a colony, or one where another town has a pact bar or an open job with that empire), and the code is broken. Then the town plays five days before it turns another. At no empire star, ours: the nearest war party fights for you |
| Peaceful two, middle two | Diplomat | Diplomat | Static Cling: holds every war party and Corsair within 64 blocks still and harmless for two minutes, as long as Spore's |
| Middle two, aggressive two | Scholar | Scientist | Gravitation Wave: every empire post within 96 blocks is levelled (only the blocks it built, its Trade Post and its envoy; back the next day), and every empire that knows the town hears of a broken code. With no post near, ours: charts the stars around |
| None at all | Wanderer | Wanderer | None. In Spore this is a captain who began in Space |

A missing stage (nothing won in Civilization, say) is a card less, and the rest still settle it: only one path left
gives its plain philosophy, two against one goes by the two, one each of two paths gives the pair's. One each of all
three goes by the latest, which is ours: Spore doesn't say.

**Learning another's ways.** As in Spore, a strong allied empire (tier 3, four stars or more: our number) may offer to
teach its ways through a job, one draw in four, and not again for ten days after one is done or failed. Its temperament
says which (`Philosophy.taughtBy`); nobody teaches the Knight's or the Wanderer's. For many players: the job is the
town's, but only the one who hands it in changes, and the job says so before. The stage powers don't change.

**Saves.** A player's record keeps the four paths, and a world from before this table has its philosophies worked out
from them again, once (step 1 of `SaveFormats.DEEDS`). A taught one is saved like any other.

Powers that act on a planet's own things (Raider Rally, Static Cling, the war-party turn) are refused on a planet where
another town has a colony or a claim: nothing here is bought PvP.

## Stage powers

Each earlier stage also leaves one small power, always on, by the path taken in it (`core/voyage/StagePower`): Spore's
consequence abilities, each on Spore's own stage and path, twelve in all, four held. A stage with no mark leaves a
blank. A colony has the powers of any member of its town. Where Spore's own data file (`spacesuperpowers.prop`) gives a
number we use it ("file"); the rest follow how Spore plays. Some carry an extra of ours beside them.

| Stage | Peaceful | Middle | Aggressive |
| --- | --- | --- | --- |
| Tide Pool (Cell) | Social Suave: friendly tools cost a fifth less energy. Beside it, Mend: a still ship patches itself 1% a second, 10 seconds after a hit, never a crippled one | Gentle Generalist: energy bought at a yard costs a fifth less. Beside it, Charge: the tank fills twice as fast | Power Monger (file: energy x1.5): every tool costs two thirds of its energy. Beside it, First Strike |
| Creature | Gracious Greeting: an empire's first words with the town count double. Beside it, Kindred | Speed Demon (file: interstellar speed x2): a warp spools and travels in half the time; flight in a world is untouched. Beside it, Deep Bay | Prime Specimen (file: health x1.5): the ship's hull; crippling and dock mending go by the raised hull. Beside it, Claws |
| Tribe | Pleasing Performance: colonies have one more cheer | Colony Craze (file: colony tool x0.8): a founding gives back one iron ingot of the kit's six | Arms Dealer: Hardpoint licences cost a fifth less. Beside it, Watchtowers |
| Civilization | Green Keeper (file: eco-disasters x3 rarer): the town's planets fall sick a third as often. Beside it, Goodwill: gifts count a quarter more | Spice Savant (file: spice x1.5): colonies make half as much spice again. Beside it, Haggler | Pirates-B-Gone (file: pirates x3 rarer): raids on colonies come a third as often; blights don't change. Beside it, Dread |

No stage power makes one player hit another harder. Prime Specimen's hull counts in fights between players, as Spore's
does. Haggler pays only on what colonies make, so nothing bought at a post can be sold back at a profit. The Journal's
Deeds, under Space, show all four, with the stage each came from.

## The chief's two powers, in the Tribe stage

Spore's chief carries two active powers into the Tribe stage, one from the cell's diet and one from the creature's path
(`core/tribe/ChiefPower`, `neoforge/tribe/ChiefPowers`). So does ours. The effects follow Spore's; every number is ours.

| From | Power | Where | What it does |
| --- | --- | --- | --- |
| Tide Pool, Grazer | Ripening Rain | 48 blocks of your Totem | Up to 32 unripe crops, berry bushes and glow vines within 24 blocks ripen, and foraged spots are fresh again. Only on your own or unclaimed land |
| Tide Pool, Forager | Sea's Bounty | 48 blocks of your Totem | 8 fish land ashore and 40 food goes into the store. Needs 12 open water sources within 24 blocks |
| Tide Pool, Stalker | Pit Snare | 128 blocks of your Totem, not on anyone else's land | For a minute, the first 6 wild creatures or night prowlers within 6 blocks are held 8 seconds and take 40 damage. A giant dies at once, leaves what giants leave, and pays no DNA |
| Creature, Kindred | Sky Blossoms | 16 blocks of an unwon rival's Totem | +20 relation, never past what gifts reach (55); counts as the day's food, so they will listen to music; a minute's peace |
| Creature, Adaptive | Wild Kin | Anywhere | Up to 4 wild creatures within 32 blocks fight beside you for 90 seconds, and play in your band at a rival's camp |
| Creature, Hunter | Ember Pots | A spot you look at within 16 blocks | Within 8 blocks: your unwon rivals' members and raiders, and prowlers, take 12 damage and burn (a chief 6). A rival Totem there loses 8 of its 24 points and its store 20 food. The rival takes it badly (-10) |

The diet power goes by the chief's own Tide Pool mark. A chief that hatched on land or has no mark goes by what the
tribe's body eats, so everyone has one. The path power goes by the tribe's copy of its chief's play style, as kin do.

**How.** Both are on the order wheel (Bone Whistle in hand), and the Totem screen's Tribe tab says what they do. Each
works once a day, and only a use that did something spends it. The days are saved per player, so founding again refreshes
nothing. They end when the tribe becomes a town. The server setting is `chiefPowers`.

**Many players.** Only the chief has them; a teammate who leads a tribe has their own. No power hurts a player, a pet or
another tribe's members or rivals, and none breaks or places a block. Wild helpers never fight what belongs to a player.
