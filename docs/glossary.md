# Primordia glossary and style

## The rule

**Minecraft is the world and your hands. Spore is who you are. Bannerlord is who you lead.**

- Minecraft owns the land, its materials, time, and everything done by hand: mining, crafting, building, farming, exploring.
- Spore owns the self: your body, your species, and how every living thing feels about you.
- Bannerlord owns other people: heroes, troops, lords, cities, wars, and learning by doing.

A new feature passes three tests:

1. **Hands.** Something from Minecraft goes in, and something is left standing in the world. Nothing works from a screen alone.
2. **Self.** Getting stronger comes from the body or from what was learnt. Minecraft's gear is material for the body, never its rival.
3. **People.** Anyone you lead or face follows Bannerlord's rules. A Minecraft trick may never beat them, and a Bannerlord scene
   may never switch the hands off without giving them a job.

Which game is loudest changes by stage: Spore in Tide Pool and Creature, Spore handing over to Bannerlord in Tribe, Bannerlord
in Civilization, Spore again in Space. Minecraft is never the loudest and never absent.

## How to use this page

Read this before writing anything a player sees: lang values, item names, screen text, chat lines, journal pages.
Every thread works from it, so the mod uses one word for one thing in every stage. If a new thing needs a name, add
it here in the same PR.

The **Banned words** table at the end is read by the core tests (`CoreTests.langUsesTheGlossary`): a value in
`en_us.json` that uses a banned word fails the build.

Source: the cohesion design, https://claude.ai/artifact/KTAyCU5TWdoUDxrmPphxdT.

## Stages

| Saved id (never rename) | Display name | Starts |
| --- | --- | --- |
| `tide_pool` | Tide Pool | By choice at a Nest with water nearby. Optional. |
| `creature` | Creature | On crawling ashore, or on hatching at a Nest. |
| `tribe` | Tribe | When the player places a Totem after finishing Creature. |
| `civilization` | Civilization | When the chief places a Town Hall after finishing Tribe. |
| `voyage` | Voyage | Starts when a town member places the Launch Pad, crafted from the Star Core. Your ship flies over your own world, and the galaxy map takes it to the planets and stars. |

Write a stage name with a capital letter when it means the stage ("the Tribe stage"), and in lower case when it
means the thing ("your tribe").

## The three paths

Every stage has a peaceful, a middle and an aggressive way through. Each stage keeps its own names for flavour, but
a path always has the same colour and icon, after Spore's green, blue and red cards.

| Path | Colour | Icon | Tide Pool mark | Creature play style | Tribe mark | Town style | Civilization route | A city you won | Civilization mark |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Peaceful | Green `#5FB04A` | `path_peaceful` (leaf) | Grazer | Kindred | Welcoming | Hearthbound | Influence | Befriended | Uniter |
| Middle | Blue `#4A8FD0` | `path_middle` (hand) | Forager | Adaptive | Industrious | Mercantile | Trade | Partner | Broker |
| Aggressive | Red `#C8463C` | `path_aggressive` (fang) | Stalker | Hunter | Aggressive | Martial | Force | Occupied | Victor |

Landborn (the mark for skipping the Tide Pool) and Settler (the Civilization mark when no city was won, or as many one way as
another) sit outside the three and are drawn grey, as are cities that joined
or were founded by charter. A display name appears in one column only: "Kindred" is the play style and nothing
else, and "Friendly" is a standing band and nothing else (`CoreTests.pathsAreOneColourEach` checks this).

The colours and icons live in one place in code (`core/lineage/Path.java`, step 3 of the cohesion design); draw them from there, never from a new constant. Saved ids
(`FRIENDLY`, `KINDRED` and the rest) never change. Only display names do.

## Relationship meters

| Meter | Between | Scale | Words |
| --- | --- | --- | --- |
| Rapport | You and one wild creature you are impressing | 0 to 100 | "rapport" |
| Standing | You, your tribe or your town, and whoever has a view of it: a wild species, a rival tribe or city, a planet's people, an empire, Minecraft's villagers and pillagers | -100 to +100 | Bands: Hostile, Wary, Neutral, Friendly, Allied. With villagers the number is Minecraft's own and only the band is shown, and with pillagers too only the band is. With a rival there is a stance on top: Neutral, Alliance, At war. For a city or town it shows as a face and its band; the number is only on hover |
| Bond | You and one companion | Its own tiers | Bond tiers, ending in Loyal |
| Loyalty | Your town, or a city you hold | 0 to 100 | "loyalty". Your town's is its citizens' mood; a held city's is its one bar |
| Bar (of a city) | Your town and a city it doesn't hold | One bar, 0 to 100, filled in the colour of the way you are furthest along, with the other two as marks on it | "Trade", "Influence", "Force"; never "loyalty" |
| Pull | Your town and the cities round it | Its own scale, on the Influence line at the Hall | "pull on rival cities"; "renown" is only its name in code |

Standing is the only word for this, with one bar and the same five band names everywhere; "relation" and "warmth" are only names in code. "Allied" is a band; the declared
state with a rival is an "alliance". In Civilization a feeling is one of five faces (`core/social/Feeling`), for a city's
standing and a town's mood alike, with the number and its reasons on hover. "Friendly" is a band and nothing else.

## Things

| Word | Means | Not |
| --- | --- | --- |
| DNA | What your body grows with, in every stage. Never spent on goods: that is what credits are for | points, genes, XP |
| Body | Your creature's design | form, model |
| Part | One piece of a body, from `data/primordia/parts` | limb (unless it is one), organ |
| Evolve, the editor | Changing your body at a Nest | customise |
| Nest | The block you hatch and evolve at, and respawn by | den, home |
| Spawnling | You in the Tide Pool | larva, fry |
| Micro-swimmer | Any wild life of the Tide Pool: Glimmerfry, Needlemaw, Stingbell, Shellmite, Lurkjaw, Gulper, Kelpcoil, Ringfin, Leechling, Spitfry, Bloatfin, Driftjaw, Linkworm, Popbladder, Nipper, Pebbleshell, Seepling, the Old One (names are placeholders) | cell, microbe |
| Spark gland, Ink sac, Sucker mouth, Cilia | The Tide Pool's zap, poison-cloud, drain and turning parts; the first two sit on the ability keys in the water | electric organ, poison, proboscis |
| The Old One | The Tide Pool's optional boss: a giant swimmer that passes as a shadow from step 3 and can be fought from step 4. Leaves the Old One's crest (a swim part) | dragon, boss cell, epic |
| Remains | The body a creature leaves: take a part from it or feed on it | corpse, carcass |
| Old bones | The skeleton a player leaves where they died, with what they carried, for them alone to dig up | grave, gravestone, death chest |
| Move | Anything a player does with one of the six move keys: a part's (Lunge, a shot, the Heavy move), the play-style ability, an apex move, a mob power or the gear helper | skill, spell |
| Set (of moves) | Which moves the six keys have now: Fight, Explore or Social. Fight and Explore are the player's to fill | loadout, bar, page |
| Moves page | Where the player puts moves on keys, opened by holding the stance key | ability menu, ring |
| Apex move | An apex's own move, learnt by dealing with it: a helpful one if you befriended it, a fighting one if you defeated it. All share one rest. Yours to use once you found a tribe or become King of creatures. They are: Long Tongue, Tongue Lash, Ram, Furrow, Slates, Roll, Anchor, Shell, Mow, Scythe, Fell, Toss, Pride Call, Grass Fire, Clamp, Sting, Snow Ramp, Boulder, Vine, Drop, Click, Snuff, Bubble, Wave, Grasp, Bone Hands | apex power, spell, skill |
| Granting | The scene right after an apex is defeated or befriended, where its move passes to you | cutscene, unlock |
| Mob power | The own trick of a Minecraft mob, in the part bred from it: Fuse, Swap, Rod Ring, Shed, Play Dead and Whirl. All share one wait | mob ability, signature power |
| Trophies | The page of every apex you have dealt with: a skull for one defeated, a garland for one befriended, and the move it taught. Opened from the Totem and from the Moves page. The page and its marks only, never an item | bestiary |
| Body piece | A part of a species you know, shown in its journal outline. Never an item | keepsake, trophy, creature-part loot |
| Pack | Wild creatures you befriended that follow you (Creature stage) | followers, pets, minions |
| Companion | One creature in your pack | pet |
| Storage | Befriended creatures packed away beyond your pack, up to 60, shared by all your Nests | herd (old word), box, bank |
| Resident | A creature living around one of your Nests, roaming its radius | |
| Job | What a creature works at: a Nest resident's (Guard, Hauler, Gatherer, Hunter, Builder, Scout or Healer, opened by the Nest's level) or a tribe member's and citizen's (the Jobs tab). Players have ranks, never jobs | role, profession, task |
| Rank | What a player may do in a town: Leader, Steward or Citizen | role, title |
| Grows (on the Worker body) | The one good a town's Workers grow on their own bodies each day, such as wool from fur. Players read "Your Workers grew 12 wool" | body good, produce, yield |
| Trading | A skill. In cities' markets each 75 points of it show you more prices, get you a little more and let you own one more workshop; 300 lets you buy a city | trade rank, trading level, reputation |
| Office, officer | A steward's power over one area, which the leader gives to one member: Marshal (sieges), Envoy (words and pacts with cities) or Treasurer (the fund). An empire's envoy is another thing, and is written small | minister, general, ambassador |
| Nest store | The Nest's own item slots on its Stores tab; the food store beside it is a gauge | inventory, warehouse |
| Needs | A Nest's Food, Beds and Safety | mood, happiness |
| Thriving | A Nest whose three needs were all met at dawn: its residents work a quarter faster that day | bonus, buff |
| Lead | A place a Nest's Scout tells you of at dawn; go there to follow it | quest, mission |
| Seasoned | A creature with ten fed days in one Nest job: one more work pip there, for good | veteran (a tribe's word), mastery |
| Hatchery | The place you make for an egg, and the Journal page on it: what it lies among gives it a part, a build and a job | incubator, nursery |
| Egg thief | The one of a Nest raid that goes for an egg | robber, poacher |
| Work pips | One to three marks for how good a body is at a job | stars, skill level |
| Auto | Nest residents without a pinned job share out what the Nest lacks; a tribe's Auto sets head counts from its needs. A town has no Auto: its citizens find their own work from its buildings | |
| Nest level | 1 to 5, bought at the Nest (Grow Nest) with DNA and vanilla materials; sets how many live there and how far they roam. Each evolution level unlocks one | tier, upgrade |
| Home Nest | The one Nest you chose with Make Home (your first, until you choose); your other Nests stay a level below it | main base |
| Camp | Your home Nest with the tribe's Totem standing on it; its residents are the tribe's members, and a new town's Hall goes beside it | village, base |
| Kin | Creatures of your own species, hatched at the Totem | tribesmen, villagers |
| Fighter body; Worker body | The body a chief shapes for the tribe's hunters and guards, and the one for everybody else's work; kin grow into it over a day (`docs/job-bodies.md`) | class, caste, form, upgrade |
| Member | A creature counted in a tribe (yours or a rival's) | |
| Citizen | A creature living in your town | villager, townsfolk |
| Villager | One of Minecraft's own, who trade for emeralds (`docs/villagers.md`). Only ever said of them, in lang keys that have `villager` or `pillager` in them. Where they live has no name of its own: say "these villagers" or "where villagers live" | citizen (your town's), kin; village (that is a small city) |
| Pillager | One of Minecraft's own hunters on patrol or at their tower, with the vindicators, evokers, witches and ravagers among them (`docs/pillagers.md`). Say "these pillagers" or "a patrol". Raiders are those of a raid that is going on | illager, bandit, robber; pack (that is yours); outpost (that is a colony: say "their tower") |
| Captain (of pillagers) | The one with the banner. Beaten in his fight he yields, at a quarter of his health | leader, chief, boss |
| Newcomer | Someone who comes to live in a town by themselves, in an empty House | family, settler, immigrant |
| Comfortable (of a House) | With something pleasant near: a Garden, Fountain, Market, Playhouse or Temple | happy, luxury |
| Skilled | Gifted at a job after five days of it | trained, veteran |
| Wind-up | The warning a creature gives before a strike: a pose and a sound | tell, telegraph, cast |
| Glint | The flash on a creature's head just before it strikes: white can be stopped, red can't | flash, alert |
| Evade | The player's own defence, on one key: tap it to sidestep, hold it to brace, hold it just in time to parry | dodge, guard, block |
| Sidestep | A tap of Evade: a short hop the way you move, and hits pass through you. Sprinting legs make it a Dash, a Warp Gland a Blink | dodge, roll |
| Brace | Holding Evade: stops or softens white hits from the front | guard, block |
| Parry | A brace begun just as a white hit lands: no damage, and the creature is left open | counter, perfect block |
| Draw (a blow) | In a fight by sides (the colosseum, a championship): holding attack, which brings a blow back to one of four sides until you let go | wind up, charge, aim |
| Side | Where a blow comes from or a brace is held: from above, from below, from the left or from the right, as whoever does it has it | direction, angle, zone |
| Stamina | What Evade runs on; shown as a bar during a fight | energy, endurance |
| Winded | Out of stamina: no Evade for a second and a half | exhausted, tired |
| Place | Where a companion stands around a boss, set by its fighting word: Bruiser in front, Striker at the side, Runner circling, Flier behind, Shooter at range; a Healer far out | position, formation, role |
| Fliers, diggers and swimmers (troops) | The three lines of troops that cross over a line or a wall, go under it, or fight from water. Not the companion role Flier | air unit, sapper, navy |
| Fight command | What you tell the pack in a fight, on the order wheel: Focus, All in or Fall back. It ends with the fight | stance, tactic |
| Outfit | The four Hide pieces (Headdress, Mantle, Kilt, Wraps), the cheap early armour, worn in the armour slots by you, your kin or a companion | clothes, costume, gear |
| Bead | Threaded on any armour, Hide or not, at a Smithing Table: Fang (Prowess), Feather (Charisma), Seed (Gathering) or Stone (Hardiness), grade I to III | charm, trim, gem |
| Prowess, Charisma, Gathering, Hardiness | What beads give, in points; each point is 2.5% | luck, perk |
| Might | One number for how strong a creature is in a fight, from its parts and owner's level; a starter body is 10 | power, level, combat score |
| Weapon | What a creature wears in place of its own claws, mouth, tail tip or the part it shoots from, made in the Shape view of four pieces. **Claws**: a Blade, a Knuckle, a Bone and a Spur, for plain blows. **Jaws**: Teeth, a Brow, a Jaw bone and a Hinge, for plain blows too. A **tail weapon**: a Tip, a Collar, a Tail and a Root, for the Heavy move. A **shooter**: a Dart, a Muzzle, a Barrel and a Sac, for shots. Named after its material and blade: Iron long hook | crafted part, gear, claw set |
| Made part | A weapon you own, won or made, on the Made parts tab of the creature editor. **Put on**, **Take off** and **Shape another** are its words | crafted part, equip, unequip |
| Piece (of a weapon) | One of the four things a weapon is made of, tier I to IV: bone, iron, diamond, netherite | module, component |
| Cut, Pierce, Blunt | What a blade does: most against light armour, least lost to heavy armour, and only stuns, for captives | slash, thrust, crush |
| Book (on a weapon) | An enchanted book put on a made weapon at an anvil: two at most, one of them for damage | enchant a weapon, socket, rune |
| Take apart | To break up a weapon for part of its materials and to learn its pieces | salvage, scrap, smelt |
| Carving skill | How well you make weapons, 0 to 300: better odds of Fine, Masterwork and Legendary work | smithing level, XP |
| Championship | A contest in a city's colosseum: sixteen fighters, four rounds, and one weapon that is on show from the start. Whoever is beaten yields | tournament, Games |
| Colosseum | Where a city's championships are fought: a great oval of sand in a place of its own. Its keeper stands by the one inside the city's walls or by a gatehouse outside a gate, and takes players there | arena, stadium |
| Standing (with a rival tribe) | How much a rival tribe likes yours. At 90 it offers to join, and you accept at its Totem with an empty hand | warmth, friendship points, reputation, progress |
| Best fighter (of a rival tribe) | The one a proud rival sends out to meet your best kin. Nobody dies | champion (that is a struck chief) |
| Trail | The path that shows between your camp and a rival's once you have been there twice. Your tribe goes faster on it | road (that is a town's), track |
| Contest (of a people) | What a city's people hold their championship at: the fight, the stand, the long bout, the air course or the sea race | discipline, event, game mode |
| Class (of a championship) | Light class, Middle class or Heavy class: which bodies a championship is held for, by their complexity | weight class, division, tier |
| Guest (of a championship) | Another player's creature that takes a soldier's place among the sixteen. Its owner hears how it did | visitor, ghost, clone |
| Send (a hero) | To have a hero enter a championship in your place, while you watch from a seat | substitute, proxy, stand-in |
| The stand; the ring | The herds' contest: each second in the marked ring is a point | king of the hill, capture point |
| Gate (of a race) | One of the eight rings round the sand a racer passes in order. Passing under one in the air costs 3 seconds | checkpoint, waypoint |
| Bout | One fight between two in the last round of a championship, or between your best kin and a rival tribe's best fighter. It ends when one yields, or on points | match, round, duel |
| Shot | What a ranged part looses: spit, quills or acid, and from Space a beam, a rail spike, a stun bolt or shock sparks. A body uses the first one it wears; a creature that has one is a Shooter | projectile, missile, bullet |
| Guard | A citizen on guard duty, ordered with the whistle | soldier |
| Hero | One of your kin or a companion with skills of their own, who follows you by name | champion, leader, character |
| Kind, Honest, Generous, Brave, Fierce; Proud to follow, Content, Unhappy, Had enough | What a hero cares for, and how they feel about following you (`docs/hero-hearts.md`) | trait, relation, morale (that is a party's) |
| Attribute | Strength, Toughness, Cunning, Charm or Wits: what three skills each come from. 2 to 10 | stat, characteristic |
| Focus (point) | A point put into one skill, 5 at most: it is learned faster and further | specialisation, skill point |
| Level | How far you or a hero have come in all, 1 to 50. Not the evolution level, which is called that in full | XP level, rank |
| Tracks | What lords, robbers and traders leave on their way; a scout finds them by their **prints** or by their **scent**, and reads them | trail, footprints (for the thing you read) |
| Sense (of a scout) | What a body notices others by, from its parts (`docs/scouting.md`): **Eyes**, a **Nose**, **Ears** and a feel for **Heat**. The Senses number in the editor is how sharp they are | perception, smell, hearing (as names) |
| Heard | Of somebody on the roads: near enough to hear and not seen, so that only about where and how many is known | spotted, detected, unknown contact |
| Skill | One of fifteen things you or a hero learn by doing, 0 to 300: Claws and jaws, Tail and horns, Shooting, Running, Evading, Carving, Scouting, Tactics, Looting, Befriending, Leading, Trading, Building, Providing, Healing. A hero learns six so far | level, stat, XP |
| Talent | One of two things you or a hero can choose at every 50 points of a skill, for good, and one more at 300 | perk, trait |
| Technique | What a skill offers in place of talents (the five skills of the body): something a creature has learnt to do with a part, which changes what a move does and never how hard it hits. Yours, or one you teach your creatures | talent (that is a number), perk, trick |
| Twist | A technique that changes a move the part already has, always | upgrade, modifier |
| Link | A technique that lets one move follow another at once, on the second move's own key | combo, chain |
| Habit | A technique that happens by itself in the right place | passive, aura |
| Bearing | How practised a body looks at one of its own five skills: **clumsy**, **steady** from 50, **practised** from 150, **mastered** at 300. Looks only | stance, rank, skill level |
| Marks of use | What practice leaves on a body: polish and chips on what it hits with, scars on its hide. Looks only | wear, damage, cosmetics |
| Wrench | What Shake does: a bite that throws whoever a Lunge has just hit, or staggers a big one | yank, rip |
| Draw off | What creatures do with a foe that is after their player: it turns on them instead, for a moment | taunt, aggro, pull |
| Captain (hero) | A hero who leads a party of their own | lieutenant, commander |
| Duty (of a hero) | What a hero does away from you: lead a party (follow, guard, patrol, go along) or govern | order, mission, task |
| Governor (hero) | A hero who governs your town or a city it holds | mayor, steward (that is a role) |
| Castle | A walled place with a garrison, a lord and tribes, and no townspeople or market. Never one of a town's cities | fort, keep (its main building), stronghold |
| Conquest (of the world) | The far map a finished town may open, once in a world: about 46 cities and 64 castles under eight empires. A town is in it or outside it | campaign, invasion, stage |
| Castellan | Who runs a castle for its lord, by its bell | governor (of a city), warden |
| Great hall | The one high room of a castle's or a big city's keep, where its lord receives people | throne room, lord's hall, the Hall (that is on the square) |
| Court (of a lord) | The family, guests and guards who are with a lord in the great hall | household, retinue |
| Yard; Keep | The open ground behind a castle's wall; its main building, at the far end | square (a city's), hall |
| Governor (of a city) | Who runs a city, by its bell or in a planet city's hall. In a capital that is the ruler, and a governor while the ruler is out on the roads. "chief" in code and ids | chief (that leads a tribe or a camp), mayor |
| Troop | Someone trained who fights for a wage, by the parts they have: a Sand Levy, a Frillguard. Never a citizen, companion or kin | unit, class, kind |
| Stack | Troops of one kind and species, counted together | squad, platoon |
| Garrison | The troops at home in a town or city | squads, guards |
| Wage limit | What the garrison of a city you hold may cost a day; its governor hires up to it | budget, cap, upkeep limit |
| Captive | A beaten foe held by a party or in a Jail (`docs/captives.md`). Never somebody with a name | prisoner, slave, hostage |
| Jail | Where captives are held: in a town's Barracks of level 2 or more, and in a rival town or city a house of its own, with a jailer | prison, dungeon |
| Won field; Spoils | The scene after a won battle, and the weapons, food and goods that lie there (`docs/loot.md`) | after-battle screen, loot, drops |
| Load | What a party carries, counted in stacks, and what it can carry (`docs/party-goods.md`) | weight, burden, encumbrance |
| Your troops want a word with you | Something came up in the party on the road and waits for an answer (`docs/march-events.md`) | incident, random event, encounter |
| Goods (of a party) | What your troops carry for you. The screen has two sides, Personal and Party | party inventory, stash, storage |
| Rations | The food a party packed at its town, eaten before anything else | supplies |
| Keep | To mark goods that are never eaten, sold or handed over | lock, favourite |
| Party | The troops and companions who travel with a player | army, warband |
| Recruit | A troop on offer in a city, village or tribe, and to hire one | mercenary, draft |
| Lord | Whoever leads a rival city's troops on the roads; a ruler's own is named Ruler | warlord, marshal |
| Rulers (in the Journal) | The pages of the civilizations, rulers and lords a town has met (`docs/leaders.md`) | encyclopedia, realms |
| Robbers | A band that waits by a road for traders nobody guards | brigands, looters, outlaws |
| Hideout | The robbers' camp by a road, where they keep what they steal until somebody clears it out | lair, den (that is a hut), bandit camp |
| Standing | What a city, tribe or one of its people thinks of your town, from -100 to 100, where recruits are offered | reputation, favour |
| Squad (of a rival city) | Up to eight of a rival city's troops | platoon, unit |
| Tier (of a troop) | How good a troop is, I to VI, shown as pips | level, rank |
| Experience (of a stack) | What a stack has learnt from fights and drill towards the next tier | xp, points, wins |
| Militia | Citizens who arm when the bell rings and go home after | reserves |
| Siege engine (engine) | A Ballista, Wall Catapult or Fire Pots, on a rival city's wall or on your own Guard Post; it works only with its crew beside it | turret, tower, cannon |
| Siege camp; plot | The ground round a War Banner, where your town builds engines before it attacks; one of its four places to build | base, outpost, slot |
| Climb (in an assault) | To go up a city's wall with one's own body: by grasping arms, clawed feet or six legs | scale, ladder |
| Ram (a gate) | To charge a city's gate with one's own body: with horns, tusks, a club or great weight. A vehicle's part of that name does nothing to a gate | batter, bash, battering ram |
| Siege Ladder | An item of before, which comes apart into plain ladders | scaling ladder, ramp |
| Assault | Your town's attack on a rival city, from the signal at the War Banner until the city falls or 15 minutes are up. A siege is the whole of it, camp and all | storm, raid (that comes to you), battle |
| Starve | To keep a city shut in until its food is gone and its garrison weakens each dawn. Its gates stay shut | blockade (a sea word), hunger victory |
| Breach | The gap beside a gate where a city's worn walls have broken open. It closes when the siege ends | hole, gap in the wall |
| Raid at dawn | Your garrison's attack on a city, ordered on the Atlas, for captives and loot | foray, sack |
| Sally | The garrison of a besieged city coming out to break your War Banner | sortie, counter-attack |
| Mercy, pillage, devastate | What a town does with a city it has just taken: nothing, take some of its goods, or take more and leave it a level lower | sack, raze, loot (that is from the fallen) |
| Defenders | Everybody a city has to hold it with, as one number | garrison strength, power |
| Force, Influence, Trade: open, half open or shut | How well each way into a city would go for you now, and the line under it says why | available, locked |
| Its ways | What a city's trait adds to or takes from its people's Mood | trait bonus |
| Beaten lately | What a lost storm or raid takes from a city's Mood | safety |
| Skip | Ends a guided look at once | close, cancel |
| Wave (of an assault) | One of the three groups of defenders that hold a city's square before its governor does | round, phase |
| Captain (of a wave) | The guard who leads a city's second or third wave: it glows, is named in gold and has half as much health again. A governor is never one | champion (that is a chief or governor), mini-boss, elite |
| Gate health | How much more a besieged gate takes before it is down; what it has lost stays lost while the War Banner stands | gate meter, durability |
| War wagon | The one vehicle a walled city sends out of a side gate, once an assault, against a ram or siege tower | tank, sortie |
| Vehicle Workshop | The block, and the screen it opens, where a vehicle is built from parts, painted, saved or refitted | vehicle editor, garage |
| Pad (of a Workshop) | The 9 by 11 blocks before a Vehicle Workshop where a vehicle is built, changed, mended and scrapped | platform, garage |
| Tow home (a vehicle) | Calling an idle vehicle back to the Workshop's pad | recall, summon |
| Trial; Try it | A minute's drive of a design before it is paid for | test drive |
| Garage | A player's own saved vehicle designs, 60 at most. Not a place | blueprint book, hangar |
| Town's shelf | The vehicle designs a town's members share, 200 at most. The leader can lock one | blueprint book, town garage |
| Lost vehicle | One that was wrecked, remembered so that it can be built again | wreck (that is what lies where it stood) |
| Part (of a vehicle) | One piece of a vehicle: a bench, a wheel, a crate, a ram. Not a module, which is a ship's | module, component, chassis |
| Preach; preacher | To win over a rival city's citizens with a parked vehicle that has a horn, drum, harp or stage; the vehicle that does | convert, missionary work, brainwash |
| Set; stars (of a set) | Four calls of music played for a rival city's crowd from a vehicle that preaches, and how well that went, up to three | gig, concert, song (a Song is a festival) |
| Performer (of a city) | The citizen a city that leans to you sends out to play against you | champion (that is the last stand's), rival |
| Temper (of a crowd) | How near a city's crowd is to driving your preachers off today, 0 to 100 | anger, patience meter, mood (that is the city's) |
| Harvester | A vehicle with a tap rig, for working Claim Posts and carrying home what a wellspring's store holds | miner, extractor |
| Rail car; Rail truck | A vehicle that runs on rails; the wheels that make it one | train, locomotive, bogie |
| Railway (of a wellspring) | A track home from it that a member has ridden with a load, so less is lost | rail line, supply line |
| Boring wagon; Bore head | A vehicle that digs tunnels; the part that does it | drill, mole, tunneler |
| Cramped; hunched | Sitting in a seat or cockpit too small for your body: slower to turn, and you see less. Never forbidden | stuck, blocked |
| Harness | The part on the front of a land vehicle in which somebody walks and pulls it | yoke, reins |
| Pod; Broad seat; Great seat | Seats for a small, a broad and a very big body; **Pod cockpit** and **Great cockpit** are a ship's | small seat, XL seat |
| Vehicle check | The list of what stops a vehicle from being built, with Fix, Add or Go beside each line | flight check (that is a ship's) |
| Weight; Pull; Holds up | What a vehicle weighs, what its crew and engine move at full speed, and what its wheels, hull or wings keep up | mass, thrust, capacity |
| Starter | A whole vehicle or ship to begin from | preset, template |
| Pinned | Somebody on foot who keeps down in cover because a machine aims at them: nothing it throws reaches them, and they neither shoot nor hold the line | suppressed, stunned |
| Boarded | A vehicle in a siege that enemies on foot have climbed on: they strike its crew and then wreck its wheels | hijacked, captured |
| Escorted | A vehicle in a siege with at least 4 of its own on foot close beside it, which nobody boards | guarded, covered |
| Machine | A war vehicle or siege engine in a siege, as orders and the city's card count it | war machine, unit |
| Unload (order) | To have whoever rides a machine get out where it is | disembark, deploy |
| The Hall's doors | What is left to break once a city's walls are won | keep gate, final gate |
| Harbour | The water outside one gate of a walled city, with a chain across it in a siege | port, dock |
| Balloon; Plane | The two vehicles of the air: one with a gas bag, which hovers, and one with wings, which needs a run to take off | airship, blimp, aircraft |
| Sails set; Furled | How far a boat's sails are out, in 4 steps, and all of them taken in | throttle, gear, sail state |
| Shut sky | The air over a walled city or town that isn't yours, where you may not fly | no-fly zone, airspace |
| Knocked out | A vehicle or engine beaten in a siege or raid: out of the fight, not lost, and mended for a quarter of its cost (a vehicle) or by its crew before the assault (a city's engine) | destroyed, dead |
| Crew order | What you tell a vehicle's crew with the whistle: go there, go home, attack, defend, preach, trade, take a gift, work, buy or bribe for a wellspring. "Hold your place" and "Go for foes" say what they do about foes | errand, mission, stance |
| Coat pattern | The markings on a creature's hide, in its three colours. Plain, stripes and spots are anybody's; the others, common to very rare, are learnt by befriending a creature that wears one | skin, camo |
| Knocked out (a creature) | Beaten by a stun: it lies at 1 health for a minute and can be befriended meanwhile | downed, unconscious, KO |
| Ranged mode | What the Spit key (G) turns on for a body with a shooting part: attack fires, use aims | gun mode, ADS, aim mode |
| Overheat | A shooting part fired too often: it steams and won't fire until it is cold | reload, magazine, ammo |
| Stun | A hit from one of the four blue Space parts: it never takes the last point of health | EM, tranquillise |
| Team | Players joined with a handshake (sneak and right-click with an empty hand) | party, clan, guild |
| Armoury | The tribe's weapon hut: hunters and guards take a club, an axe or a spear from it, as you pick on the Work page. Use it with an empty hand to hang the weapon you wear as a design. A tribe from before may still have a Club, Axe or Spear Rack | weapon hut, forge |
| Club, axe, spear (of a kin) | A club stuns with every third hit and breaks a rival's Totem twice as fast; an axe hits hardest and hits two; a spear is thrown, and stops a charge | mace, hatchet, javelin |
| Design (in the Armoury) | The look and half the strength of a weapon you made, for every kin who carries that kind | skin, template |
| Chief's Staff | Raised at your Totem, kin near the chief (or near the Totem while the chief is away) work and fight better; held out at a rival's Totem it demands tribute | sceptre, wand |
| Alarm Drum | Struck in a raid by your side or a guard: every member takes a weapon and holds the Totem until the raid ends | bell, siren |
| Show | How rival tribes size your tribe up: weapons and instruments, members, dress and the staff. Never part of a fight | gear score, power, prestige |
| Drum Circle | The hut with the drum, the flute and the horn: your kin answer a rival's calls, and evening drums give Strength. Old camps may still have an instrument stand | music hut |
| Fisher | A town's job: fishes ponds near the camp, each holding a day's catch. In a tribe the Gatherers fish | fisherman |
| Firepit | The campfire by the Totem: stoked with two logs from the stores at dusk, dawn meals at it heal more | hearth, campfire |
| Food pile | The Larder's store shown as stacked blocks, a block per tenth; shrinks when raided | larder pile |
| Bone Whistle | The one command tool: the order wheel, pointing, and calling your team | horn |
| Building Plans, Town Blueprint | The blueprint tools of Tribe and Civilization; both open the same card and show a ghost | schematic |
| Territory marker | One per stage: Scent Post (Creature), Species Banner (Tribe), Claim Post (Civilization); a raised banner takes over your Scent Posts nearby | flag, ward |
| Totem | Your tribe's centre block | |
| Pen, Pen Post | A fenced space round a Pen Post where your tribe keeps livestock | corral, paddock, farm |
| Livestock | Farm animals and wild plant-eaters kept in your tribe's Pen; they feed the tribe's store at dawn | herd, tamed animals |
| Town Hall, the Hall | Your town's centre block | |
| Village, town, city, Great City, Capital | The five sizes of a town. Only a player's own town can be a Great City or a Capital | settlement, metropolis |
| Look | The style a town or city is built in: Hearth, Merchant, Devout, Martial, Builder or Hermit | theme, skin, architecture |
| Colour (of a town) | The one of eight that its banners, doors and awnings show. Look and colour are picked together at the Town Hall (in code, the palette) | palette, livery |
| Three storeys, raise a House | Making a standing House a storey taller, asked for with the Town Blueprint in a city | upgrade |
| Building level, raise a building | A town building at level 1, 2 (iron) or 3 (diamond), raised with the Town Blueprint; it does more on the same plot. The town has a level of its own | tier, rank, upgrade |
| Mood (of a town) | How its citizens feel, 0 to 100: Joyful, Content, Restless, Weary, Angry. Never spent | happiness, morale |
| Ward | Four plots together on the Town plan, painted for a purpose: Homes, Trade, Craft, Leisure, Arms or Green | zone, block |
| Reserve | What the citizens leave in the stockpile and the fund when they fill wards by themselves | budget, savings |
| Draft | Buildings pencilled in on the Town plan, in the order they go up. Free until each one starts. Not a Ship Plan, nor "the plan" of a ship | queue, blueprint |
| Building links | What a town's buildings give or take from standing side by side: mood and money | synergy, adjacency |
| Playhouse | The town building that entertains citizens. A rival city's has a tavern in it | theatre, entertainment building |
| Tavern | The counter and tables in a rival city's Playhouse, with the tavern keeper. Soldiers for hire wait there | inn, pub, mercenary |
| Back street, Gang leader | The yard and den in a town or city where a gang's leader has jobs. Those of the other gang are thugs | slum, crime boss, mafia |
| Works (in a town) | The town building that gives jobs, and earns money beside a House; vehicles come from the Workshop | factory |
| Defences; Field Stakes, Barricade | What is laid by hand before a battle. In code works, but the Works is a town building | field works, fortifications |
| Civic object; Fountain, Statue, Garden, Bone Arch, World Garden | A small decoration on a plot that keeps 5 citizens content, a World Garden 25 | ornament, monument |
| Protest, riot | Unhappy citizens standing in the square with signs; a riot is what follows three days of it | strike, revolt |
| Ask (of a city) | What a rival city's governor, or a town's own unhappy citizens, want of the town: a delivery, an escort, a festival, a war, or what its own people's body can't do: to fetch, to find, to drive off. In code a mission; on the goal tracker "Asked of you" | quest, mission |
| The lost one; the hunter | Whom a city asks you to find, one of its own people; what it asks you to drive off, an alpha | missing person, target, bounty |
| Suits (of an ask) | What of a body makes an ask quicker, with a tick for what you or a creature beside you has. Never needed | requires, recommended |
| Trader (of a city) | The one a city sends to your Hall, for you to see there safely | merchant, envoy |
| Scene; Scene Stand | A few citizens acting something out for a moment; the block that has one played where you like | vignette, skit |
| Anthem; Anthem Stand | A town's or city's own tune of 8 to 16 notes; the block where it is played in on note blocks | jingle, song (a Song is a festival) |
| Horn (a vehicle's) | The first notes of its town's anthem, as it sets off; not the part that preaches | |
| Sell | Give a packed-up building or a parked vehicle back for a share of what it cost | scrap, refund |
| Street party | A small feast in the square that lifts a town's mood; not a festival | celebration |
| Rival tribe, rival city | Other tribes and towns in the world | enemy, NPC |
| Chronicle | The Journal's dated list of your firsts, in its Story; kept for good | log, diary, history |
| Lineage mark | The one mark each stage leaves, with one small effect in the next. Civilization's only names the stage power it brings | perk, trait card |
| Your past | The Journal's page of the stages you finished, each a life on one cord, with everything it gave you | lineage page |
| Play style | Kindred, Adaptive or Hunter, from how you played Creature | |
| Daily Instincts | The day's small goals | quests, dailies |
| Journal | The one book, opened with J | Creature Journal, guide book |
| Body trait; Bulky, Slender, Long-legged, Stocky, Armoured back | A small stat trade a body earns from how it is shaped (`core/part/BodyTraits`), shown in the editor's summary | perk, bonus, synergy |
| Town sheet; Security; standing work | The screen the Hall opens, with People, Food, Mood (Loyalty in a held city) and Defenders. Security, how well its guards watch a town, 0 to 100, is worked out and not shown. Standing work (Feast, Drill, Fields, Coin) is what builders do with nothing to build | overview, stats; safety, order; daily default |
| City sheet; Food, Order, Garrison | The four numbers every city runs on, Militia the fourth, shown on the Atlas. Order is its people's mood; Garrison its guards | stats |
| Its people (of a city); awake | What a rival or held city's species is like, grown up: its way of life, what it respects, when it is awake, and what it likes (`docs/peoples.md`) | race, culture |
| Herd, Hunting pack, Hidden hunter, Tank, Wing, Burrower, Scrounger, School | The eight ways of life of a city's people, by their body. Not the Pack that follows you, the Stalker mark of the Tide Pool or the Scavenger of a rich planet, which are `pack`, `stalker` and `scavenger` only in code here | class, archetype, trait |
| Respects (of a city's people) | The contest its way of life would put a stranger to: a fight, a race in the air, and so on. Only shown so far | challenge, quest |
| Food chain (of peoples); prey, hunter, rival, apart | What the bodies of two peoples make them to each other. It moves Standing and is never saved (`docs/peoples.md`) | race relations, natural enemy |
| Greeting | The display a talk with a ruler, a governor or a lord on the road opens with, once in 3 days (`docs/city-dealings.md`) | handshake, minigame |
| Favourite food (of a city's people) | The food their kind likes best; as a gift it counts double | luxury, preferred gift |
| Free tribe | A tribe that was in the world before you and is nobody's rival yet; once your tribe settles near, it is a rival like any other | neutral tribe, wild tribe, early tribe |
| Contract (for a tribe); messenger | One piece of work a rival city pays your tribe for: walk a cart, clear a lair, hold a waystation or conquer a camp; whoever brings the offer to your Totem | job, quest, mercenary, runner |
| Name | What people say of a town because of its deeds: merciful or harsh, honest or faithless, generous or greedy, brave or cowardly (`docs/town-name.md`). Not "reputation" or "renown" |
| Tribe of a city | One of the two or three tribes round a rival city that feed it, and go with it when it changes hands (`docs/villages.md`) | village (that is a small city) |
| Civilization (rival); capital; ruler | Two or three rival cities under one ruler, named in its own right ("Aurmark"); the city its ruler sits in; who leads them all from there, and on the roads. What a ruler agrees holds for every city of its civilization | kingdom, empire (that is Voyage's), king, seat (a word of the code) |
| War map; plan | The Atlas with War chosen, opened at the Hall; a short note a member pins on it for the town | battle map; marker, waypoint |
| Voice (of a city) | One of the four people who speak for a rival city: governor, market keeper, captain, priest ("speaker" in code). Each has a name and thinks of your town for themselves | notable, faction |
| Atlas | The item that shows the land your town has explored, with rival cities, nations' borders and whoever is seen on the roads standing on it | |
| Star Core | What the falling star leaves; each town member takes one, and it crafts the Launch Pad | |
| Launch Pad | Your town's Voyage block: placing it starts Voyage, using it makes or calls back your ship | launchpad, spaceport |
| Landing deck | The square of deck plates round the Launch Pad that ships are built over | landing pad, dock, platform |
| Deck Plate | The block a landing deck is made of | pad tile |
| Small find | One of the things underfoot on a planet, there for each player once: a glow pod, a geode, old bones | pickup, node, resource |
| Glow pod | The small find that gives back some of what a planet's hazard takes | oxygen plant, battery |
| Storm bloom | A small find that opens only in a storm | |
| Mineral | What one kind of planet has in its rock and no other: Moonpearl, Cinderite, Sunstone, Tidestone, Carnelite, Mossjade, Rimeglass, Violite. For captain's gear, building, a World Garden, weapons and the best troops, never sold | ore, resource, material |
| Seam | A mineral where it shows in a cave wall, a cliff or the sea floor | vein, node, deposit |
| Pulse | What the Survey Lens sends out when used on nothing: unknown things nearby show on the compass as "?" | scan, ping |
| Compass | The strip at the top of the screen on foot on a planet | radar, minimap |
| Shipyard | The screen the Launch Pad opens while your ship stands on it, where a ship is built from modules, given its tool belt and painted | Ship Editor (its name before modules), ship workshop |
| Module | One piece of a ship, filling one cell: a cockpit, reactor, drive, engine, hold and so on. `docs/shipyard.md` | part (for ships), component |
| Cell (of a ship's grid) | One place in the Shipyard's build space, two blocks on a side | slot, tile |
| Energy cell, Light cell, Long cell | The modules that hold energy. Never just "cell" where the grid is meant too | tank, battery |
| Dry dock | What builds a ship at the Launch Pad, one module at a time, from the chests beside it | builder, assembler, queue |
| First ship | The guide in the Shipyard that teaches it, one thing to do at a time | tutorial, onboarding |
| Help me choose | The Shipyard's list of goals: Faster, Tougher, More cargo, Farther, More crew, Fight, Live aboard | What do you want? (its button's name before), upgrades tab, presets |
| Overview | The Shipyard's screen, looking at the whole ship from outside | editor view, build menu |
| Walk mode | Building the ship on the pad in first person, hovering round it | first-person mode, build mode, fly mode |
| The plan | What the Shipyard or Walk mode would change on a ship, before Build. One for each ship, shared by all who may rebuild it. Not a Ship Plan | draft, blueprint, pending changes |
| Dark yard | The dark backdrop with a grid that Walk mode draws round the ship, on the builder's game only | void, studio, hangar view |
| Section | Modules of a ship painted their own way | zone, region |
| Ship Plan | The item that holds a ship's design, to keep, give away or build from | blueprint, schematic |
| Hangar | The ships you own that aren't out in the world | garage, fleet |
| Maker; Line | Who builds a kind of ship module (Exchange, Ascendancy, Choir, Tessellate, Gloam), and the modules they build | brand, manufacturer, faction parts |
| Licence | Bought from an empire: the right to build one of its maker's modules | permit, blueprint |
| Crippled; Tow | A player's ship with no hull left: slow and out of the fight until a dock mends it, with everything aboard. A tow brings it to one | wrecked, destroyed |
| Hulk | A beaten ship left adrift, to claim or strip | derelict (that is the event), wreck |
| Salvage; Claim, Strip | What you do with a hulk: keep it as a ship, crippled until a pad mends it, or take it apart to learn a module | loot, dismantle |
| Boarding; Prize | Going aboard an adrift AI ship, whose rooms are drawn in a hostile plot while it lasts; the ship being boarded | raid, capture |
| Deckhand; Bulwark; Marksman; Engineer; Honour guard; Captain | The crew of a prize, by what each does in the fight | guard, mob, boss |
| Prize; Strongbox | A ship taken by boarding, to sell, keep or strip; the captain's money, shared by those aboard at the end | loot ship |
| Adrift; Terms | An AI ship with its engines out and its shield empty: it stops and waits, and will hand over its strongbox and half its cargo for passage | disabled, surrender |
| Strike colours | An AI ship that is beaten stops fighting and will hear terms | surrender, yield |
| Strongbox | The money a ship carries. Shot down, it sometimes breaks open and pays a third; taken whole, it pays all | loot box, chest |
| Mark; Aimed fire | The ship your pilot has picked out, and stepping the aim to one of its systems to knock pips out instead of breaking the hull | lock, target |
| Fighter, Bomber, Raider | The kinds of Corsair ship, after Spore's raids: fighters hunt ships, bombers hit buildings, raiders steal spice | drone, thief |
| Inside (of a ship); Room | The place behind the bay door that players furnish and that travels with the ship: a room for each cockpit, cabin, hold and so on. `docs/ship-interiors.md` | interior, cabin (that is a module) |
| Ship door | The bay door, hatch or helm you go through between a ship and its rooms. An open bay door, or the hatch of a docked ship, is a doorway you see and walk through; elsewhere the screen goes dark for a moment | loading, teleport, portal |
| Docking collar; Hatch; Dock | The module that joins two ships, the way through it, and joining them. Not the dry dock, which builds ships | airlock, port |
| Shipmate; Off duty | A creature of yours that crews a ship: engineer, gunner, loader, cook, lookout or medic, or without a job | NPC crew, sailor, worker |
| Crew (of a ship) | Who else may fly or rebuild your ship, and the screen that sets it | permissions, access list |
| Flight check | The Shipyard's list of what stops a ship from flying and what it could do better | validation, problems |
| Reactor; Power | The module that makes power, and what modules want to run. Not energy, which hops and tools spend | generator |
| Deck (of a ship) | One layer of cells in the Shipyard, shown on its own with the others faded | floor, level, layer |
| Fix; Add; Go | What a line of the flight check offers: a change to accept, a missing module in the hand, or the view turned to the module at fault | auto-fix, repair |
| Class (of a ship) | A, B or C, set by its reactor: how big it may be and which modules it takes | tier, size |
| Pip; Boost | One point of power given to a system in flight (engines, shield, weapons, tools, drive); a boost is one of the two past what it wants. Not a **ship power**, which a philosophy gives | bar, energy |
| Engine station; Engineer | The module with a seat from which the power is shared out, and whoever sits there | engineering |
| Helm, Gunner, Operator, Passenger | The other seats aboard, by what they do | captain, co-pilot |
| Hardpoint, Tool mount | Modules that each add a tool belt slot | |
| Outpost, colony | Your town's colony on a planet, founded with an Outpost Kit. A planet holds 1 to 3 colonies in all, by its level | colony base, settlement |
| Climate; air, heat, water | A planet's air and heat, 0 to 100 and best at 50, which set its level, and its water, which follows them; one climate for the whole planet, shared by every team | atmosphere, T-score |
| Climate device; Air Pump, Air Vent, Heater, Cooler, Water Pump, Drain | A block stood within 48 blocks of a colony that moves air, heat or water by 2 every dawn; 5 count on one planet. The old Emitter still works and helps whichever gauge is further out | terraformer, generator |
| Food web, row | The life that holds a planet's level: each row is a small plant, a bush, a tree, two grazers and a hunter, all of kinds no other row uses | ecosystem |
| Spice vent | Where a planet's spice comes out of the ground; a Works within 48 blocks makes spice | geyser |
| Works, Hall, Turret | What a Workshop, a Temple and a Watchtower are called at a colony (a town's own Works is another building, with no use there) | factory, entertainment |
| Hauler (at a colony) | A vehicle with a hold, built at a colony, that brings it spice or minerals each dawn. The Hauler with a capital is a ship | truck, miner |
| Post (soldiers to a colony) | To send soldiers of the garrison to stand guard at a colony, and what they are while there. A Guard Post is a building at home | station, deploy, assign |
| Mood (of a colony) | How its people feel, 0 to 100, in a town's words; the unhappier, the slower it works | cheer, happiness, morale |
| Uber Turret | Spore's: the big gun bought for a colony, which no raid gets past. One a colony | great gun, super turret |
| Interceptor, Guard, Merchant (an empire's ships) | **Interceptors** rise to meet an enemy at an empire's star; its planets' **Guards** circle and defend them; **Merchants** fly unarmed between its planets | patrol, police, trader |
| White flag, ruin (an empire's city) | A city bombed enough raises a **white flag**: hold your fire to take it, keep bombing to leave a **ruin** | surrender, capture point |
| Raid, blight | The two threats to a colony: raiders, or wild creatures gone mad | eco-disaster, invasion |
| Sickness, sick | One species of a planet with life falls ill: destroy six **sick** creatures with ship weapons or the Lift beam within four days, or the species is gone from that planet. Not a blight, which is a colony's | plague, epidemic, eco-disaster |
| Terraforming | Raising a planet through the levels Barren, Sheltered, Settled and Living (T0 to T3) | habitability, greening |
| What a world is good for; its hardship | The one Minecraft job a kind of world does four times as fast near a colony, and the one thing that goes wrong there until it is Settled ([world gifts](world-gifts.md)). Say what happens, not "bonus" | biome bonus, buff, debuff, perk |
| Outpost Kit | The item that founds an outpost where you use it on a planet | colony kit |
| Ship; Dart, Hauler, Ark | The craft you fly in Voyage; you can own a few, with one out at a time; the three ships the Shipyard starts from (names are placeholders) | rocket, spaceship |
| Energy | What a ship's tank holds and hops and tools use. It fills for free at your pad, your outposts and friendly Trade Posts, and slowly in daylight. It was called fuel before the tool belt, and still is in some code | fuel, power, charge (as a noun) |
| Tool belt; Tool | The row of tools a ship carries (two from the cockpit and one for each hardpoint or tool mount; 9 at most), which the hotbar shows to its crew. A **weapon** fires with attack; any other tool works with use | weapon slots |
| Fitting | A module that always works, with no belt slot: Hull plating, Afterburner, Star scoop, Cargo magnet, Floodlight | tool mount |
| Star scoop | The fitting that fills the tank above the clouds. It was called the Fuel scoop, and its saved id still is | fuel scoop |
| Pulse cannon, Beam, Seeker, Ground bomb | The ship's weapons (names are placeholders) | laser, missile, torpedo |
| Lift beam | The ship tool that lifts creatures and items aboard and sets creatures down | tractor beam, abductor |
| Escort, convoy | A job: fly beside an empire's ship (its **convoy**) from its home star to another; Corsairs come for it once | protect, guard mission |
| Passenger, envoy | A job: carry an empire's **envoy** in a free seat from its home star to another | ferry, taxi mission |
| Climate tool; Cloud seeder, Vaporiser, Ember strike, Frost comet, Rain bringer, Dry wind | A ship tool that **pushes** a planet's air, heat or water by 4, once a day for each team and gauge. Not a climate device, which is a block (names are placeholders) | terraforming ray, weather machine |
| Mark (on a climate) | What a shot, a tool or a falling ship does to a planet's gauges: thousandths of a point that add up and are laid on at dawn | pollution, side effect |
| Flooded | A colony on the shore of a planet with water over 85: it makes a quarter less | drowned |
| Shaper | The ship tool that raises, lowers, levels or smooths the ground under it (name is a placeholder) | terraformer, brush |
| River line | The ship tool that digs a river between two points; a river has a **spring** or fills from the sea (name is a placeholder) | canal tool |
| Tinter | The ship tool that **paints** land with another biome (name is a placeholder) | biome gun, dye |
| Small cheer ray, Cheer ray, Grand cheer ray; Fireworks | Ship tools that **cheer** a people: they like your town more (names are placeholders) | happy ray, joy box |
| Crop circler | The ship tool that draws rings of light a city comes out to see (name is a placeholder) | crop circles tool |
| Mind wipe, World mind wipe | Ship tools that make a people forget thefts and liftings (names are placeholders) | mind erase |
| Enlarger, Species ender | Ship tools that make a wild creature a giant, and end a species on a planet (names are placeholders) | supersizer, eradicator |
| Species shaper, Species maker | Ship tools that open the editor to make a new species, out of one you have met or from a bare body (names are placeholders) | creature tweaker, creature creator |
| First flights, flight school | Each new pilot's opening jobs in the Voyage | tutorial, flight 101 |
| World breaker, Breaker charge | The ship tool that ends a planet for good, and the item each shot of it takes (names are placeholders) | planet buster, planet killer |
| Colours (of a planet) | The sky and water a team chose for a Living planet of its own, in the Outpost screen | theme, skin |
| Sanctuary | The one Living planet a town keeps for creatures of other worlds; a creature brought there **lives** in it (name is a placeholder) | zoo, reserve, exhibit |
| Specimen | A creature aboard a ship, taking 3, 6 or 9 bay slots; it is **lifted** and **set down** | cargo, captive |
| Pilot, gunner, operator | The first three seats of a ship: the owner, who may do everything; a teammate who fires the weapons; a teammate with Voyage's tools who works the rest | captain, co-pilot |
| Survey Lens | The Voyage tool that writes a planet's species into the Journal, under Space, and points to its Waymark | scanner |
| First | One of a planet's fixed rewards, paid once: landing, each species surveyed, the apex, the Waymark | mission, quest |
| Part family | A planet's own parts (Hush: Lithic, Selke: Abyssal, Scald: Scoria, Brumal: Mammoth, Verdance: Mycel, Loft: Aerial; Fallow has none), sampled from its apex | set |
| Spent, open | A creature resting after a big move, or stunned: its guards are off and hits do half as much again. On screen a boss is "spent" | vulnerable, weak phase |
| Closed hide | A boss's hide against a fighter it has no way to: their hits do nothing. On screen: "It can't be hurt from there" | immune, invulnerable |
| Quake | A giant's or stout-legged apex's stomp that shakes anyone off a narrow column | earthquake, shockwave |
| Shaken | Caught healing by a boss: no healing, given or taken, for 6 seconds | silenced, cursed, wounded |
| Shield breaker | The red move a boss makes at someone who keeps bracing | guard break |
| Phase | A part of a giant's, apex's or city governor's fight, started by a roar that throws everyone back. Code and docs only | stage (that is a game stage), form |
| Champion | A rival chief or governor who has been struck: it fights as a boss, in its camp or by its bell. One you befriend, trade with or have won is never one | captain, mini-boss, elite |
| Last stand | A besieged city's governor by its bell, with two honour guards, once the square is taken | final phase, boss room |
| Yield | What a city's governor does at a quarter of its health, a prize's captain and beaten crew, and a pillagers' captain in his fight: they stop fighting, and nobody dies | surrender, die |
| Pact (with a city) | A rival city and your town standing together against a third city: it pays your fund and goes to war | alliance (that is between towns, tribes and empires) |
| Treaty | What a pact leaves between your town and a rival city: neither raids the other and it sends no relief against you, until one is broken | truce |
| Alliance | Two rival civilizations that fear the same or another strong neighbour and stand together. Each is the other's ally, and goes to war for it when it is attacked | pact, treaty |
| Offer (from a city) | What a rival city asks of your town by itself: a pact against its enemy, or that you stop trading with it. You accept, refuse or bargain | proposal, quest |
| Offer (for a city) | One of five sums your town names to buy a whole city, once Trade there is full. The city never tells its price | bid, purchase |
| Enemy (of a city) | The city another is set against, by its nemesis or a pact. Fighting it pleases the other | rival (that is any city no town holds) |
| Paid raid | A raid your town pays a rival city to make on a weaker one at dawn | mercenaries, hire |
| Grand act | One of twelve things a town can call, four for each route: three given by how its people played earlier stages, and a last act | super weapon, power (that is a ship's) |
| Last act | The fourth grand act of each route: it takes every city on the Atlas that no town holds, once ever, by a vote | finisher, ultimate |
| Tribute (to a city) | What a hostile, stronger rival city demands of your town; paid, it leaves you be for three days. Your town can demand it of a weaker city too, and then leaves that one be | ransom, protection money |
| Embargo | A rival city stopping its trade with your enemy for five days because you asked | boycott, sanctions |
| Named enemy | The civilization your town's leader has set the town against for six days | nemesis (that is a rival city's) |
| Surrender | What the last cities on your Atlas do once you hold three quarters of it: they join by themselves | mop-up |
| Chain | Two moves an apex makes without resting between them. On screen it "links" them | combo |
| Drifting Giant | A giant of the open sea: it swims a slow loop, blows now and then, and fights only when hurt | whale, leviathan |
| Tidecrown Elder | The apex of the open sea, kin to the Old One of the Tide Pool. Its lair is a **reef** (name is a placeholder) | sea boss, kraken |
| Trade gate; Sea Gate, Cave Gate | Where a city on the sea floor or in the caves trades on the land side, on its landing stage or before its gatehouse (in code, a door). Its keeper is the gatekeeper | door, harbour, deepgate |
| Roost market, Burrow market | Where wing people or burrowers trade outside their city, without a toll: up a tower of perches, or in a mound whose way in is stopped up with earth (in code, a home market) | nest, den, lair |
| Cities below | The free city on the sea floor and the one in the caves. In a sentence: "a city on the sea floor", "a city in the caves" | underwater city, low city, "the Deep" |
| Burrowing Giant | A giant of the caves: it goes under the floor and comes up elsewhere, and from half health under whoever stays far off | worm, mole |
| Nightbellow | The apex of the caves. Its lair is a **hall** (name is a placeholder) | cave boss, "the Deep" (that is space) |
| Surge, beached | Undertow's, the Tidecrown Elder's or a Drifting Giant's charge through water; ended on land it lies spent | wave, stranded |
| Garden (in a cave) | A patch of life in a cave that herds and players eat: a **glowcap grove**, a **pale mat** or a **root tangle**. Bitten bare, it is **Grazed Ground** until it grows back | farm, plot |
| Grub Nest | A mound in a cave garden with Grubs in it; opened, it fills again in a day | larva, spawner |
| Burrow | To tunnel through soft ground with claws, holding a key | dig (that is by hand), bore (that is a wagon's) |
| Blind hunter, dropper, grub digger, mat grazer, roof glider | The five kinds that live only in caves. Never call where they live "the Deep": that is the space ships fly in | cave monster |
| Dive | Highwing's charge, from the air onto a marked spot | swoop, stoop |
| Signature (of an apex) | The string of moves only that apex makes, below a third of its health. Code and docs only; a pack creature's signature move is something else | ultimate, special |
| Threat | How much a wild alpha, giant, apex or champion wants each fighter; it goes for the highest. Code and docs only, never shown | aggro, hate |
| Apex (of a planet) | The one great creature that guards a planet's Waymark; defeated or calmed like the home world's apex | boss, alpha |
| King of creatures | A player who dealt with the apexes of all twelve Overworld lands while still a Creature (`docs/crowns.md`). The crown is Kindred, Adaptive or Hunter, by the ways taken | champion, apex king |
| Dealt with (an apex) | Defeated or befriended, either one. The Journal says which | cleared, completed |
| Wild event | Something the world does near players now and then: a Night Lurker, a Tidemaw, a Starfall, the Visitors, a rain storm, hungry hunters, summoned help, or a tribe's raid, prowlers or food thief. Code and docs only; on screen each has its own name | random event, encounter |
| Night Lurker | A hunter grown strong for the night that circles players out in the dark; light or a fire keeps it off | stalker (a Tide Pool mark), shadow |
| Tidemaw | A great swimmer that rises off a shore and lunges at whoever stands at the water's edge; it never leaves the water | sea monster, kraken |
| Starfall | A shower of falling stars over the land; where they land they leave Starfall Shards. Not Skyfall, which is a different thing | meteor shower, skyfall |
| Starfall Shard | The glowing block a Starfall leaves; break it for DNA, and now and then a fossil part | meteorite, crystal |
| The Visitors | A ship from the stars that comes to lift a grown wild creature away; strike it and they let go | aliens, UFO, abductors |
| Hungry hunters | A creature attack: two to four of the area's meat-eaters that come for one player from two sides. Never "pack", which is yours | raid (that is a Nest's), ambush, pack |
| Summoned help | An Allied herd coming, unasked, to a player losing a fight, once a day | reinforcements, backup |
| Waymark | The structure on each planet you take a mark from, for DNA, a badge and a relic. It opens nothing (name is a placeholder) | beacon, monument |
| Waymark Rubbing | A paper found in Minecraft's own structure chests, or bought from the wandering trader, that names a story planet whose Waymark still holds a relic for your team | map, clue, hint |
| Galaxy map | The screen the pilot opens with M: the galaxy in 3D, from one star's planets out to the whole spiral, with your ship on it. Picking a planet of your star sets a **course**; picking another star is a **warp** | star chart (old word), starmap |
| Star | One light on the galaxy map, with 0 to 4 planets; worked out from the world seed | system, sun |
| Home Cluster | Your home star and its two nearest neighbours, where the story planets are | home system, sector |
| Tide pool, sandbar (Selke), arch, catch ledge (Loft) | What stands round the Waymark on those two planets: water and dry spots to beach Undertow on, and cover from Highwing's dive with a ledge below the edge for whoever is thrown off | lagoon, platform |
| Generated planet | A planet of an ordinary star, made from the star's number when someone first lands. Read from orbit before that. Has no Waymark | random planet, procedural planet |
| People (of a planet) | The one species that lives in camps or cities on a generated planet, read from orbit as camp fires or city lights (names are placeholders) | natives, aliens, NPCs |
| Camp (of a planet's people) | Where some of a tribe world's people live: huts round a signal fire, on ground nobody but its people may change (name is a placeholder) | village, settlement, base |
| City (of a planet's people), nation | A walled city on a generated planet, and the people who hold one or more of them there under one colour. Not a rival city of the home world (names are placeholders) | faction, NPC town |
| Monolith | A dark slab three blocks tall, bought from Scholar and Builder empires, that brings a planet's people to space and makes them your town's allies | uplift device, obelisk |
| Young empire | An empire founded in this world by a planet's people who reached space | new faction |
| Mood (of a camp) | How a planet's camp feels toward a team, from Hated to Friendly: the sum of what it remembers the team did | opinion, reputation |
| Need (of a camp) | The one thing a planet's camp asks of visitors now: food, a beast driven off, peace carried to a camp it feuds with, a lost young one brought home, a thing from where its people can't go, or a plant of another land | quest, mission |
| Request (of a city) | One errand a planet city's governor gives a team: carry goods, bring something, clear a hunter pack, or side with it in a war | quest, mission |
| Tribute | What a planet city taken by a town's assault pays that town's fund each day a member is on, for ten days | loot, taxes |
| Roaming giant (of a planet) | The one giant that walks a loop round a generated planet, a day to a lap. It hunts nobody, and carries a team that has fed it | mount, world boss |
| Scavenger | A wild meat eater of a rich planet that follows hunters' kills and never hunts | vulture, carrion eater |
| Swarm, garden, night and sea worlds | Generated planets where life is arranged an odd way: one tiny species in crowds, plants and no animals, creatures that come out at dusk, or life in the sea only. Code calls them ecologies | biome type |
| Locked world | A generated planet whose sun stands still over it: always dusk, always night or never dark | tidally locked |
| Giant's moon | A generated planet that circles a giant, which fills part of its sky | gas giant moon |
| Ring (of a planet) | A band round a generated planet: an arch across its sky, edge-on at the map's middle. Not the old name of a drive level, nor a fighting ring | halo |
| Double star | A star with two suns, one of six pairs of blue giant, yellow sun and red dwarf; its planets see the second trail the first. On screen, "Twin stars" | binary |
| Storm cell | A drifting circle 150 to 300 blocks across where a planet's weather falls; clear outside it | weather zone, storm front |
| Aurora | Green curtains low in a cold planet's night sky; looks only | northern lights |
| Find | Something left on a generated planet for players to come upon: standing stones, a crashed ship, an observatory and fifteen more. One to three on a planet; a scan from orbit counts them as **signals**. Each player takes their own **share** of its chest. Code calls them sites | site, ruin, point of interest |
| Lamp pillar | The find whose cold lamp, lit with a fire, shows a team the planet's other finds for a day | beacon (that is the Waymark's banned word) |
| Giant's bone | What each hunter of a felled giant gets: a blade of a made weapon, or a bone bearer's weapon (`docs/giant-bone.md`) | trophy, relic, tusk |
| Asleep, awake (of a giant's bone) | Awake after three good deeds in a fight (parries, sidesteps, a big foe knocked down); the next Heavy move is then a giant's, and it sleeps again | charged, primed |
| Bone bearer | The one hunter or guard of a tribe whose weapon is of a giant's bone | champion (that is a struck chief), hero |
| Champion (of a ring) | The creature a fighting ring wakes when a team steps in; beating it pays everyone in the ring | guardian (that is the Keeper's), boss |
| Curtain of light | The gold shimmer that shows where an apex's arena ends, to whoever comes near it. Past it they have 30 s to turn back | border, barrier, wall |
| Lair | Where an apex lives and is fought: a wide ring in the Overworld, a ribcage in the Nether, a spot the Survey Lens points to on a generated planet | den, boss arena |
| Apex Lair Map | The painted hide that shows the way to an apex's lair (`docs/lair-maps.md`). Its totem only hints at the apex | boss map, treasure map |
| Seen, charted | A seen star is in range of one your team has been to: dim, with no name. A charted one your team has hopped to; the first pilot there is credited to everyone | discovered, explored, scanned |
| The Deep | The space ships fly in, between the planets and round every star | space dimension, void, outer space |
| Course | The planet, or the empire's station, the pilot picked on the galaxy map; gold on the strip | waypoint, target, marker |
| Autopilot | The ship flying itself to its course, or straight on, while its pilot walks about inside. Key Z, or the action wheel (`docs/autopilot.md`) | auto-fly, cruise control, self-driving |
| Travel (between Nests) | Curling up at one Nest and waking at another you have been to | fast travel, teleport, warp |
| Warp | Ten seconds that take a ship to another star. With `spaceFlight` off it is a **hop**, at once | hyperspace, fast travel |
| Belt, asteroid | A ring of rocks round some stars, and one rock of it: real blocks to mine | debris, meteor |
| In orbit | Only with `spaceFlight` off: where a hop leaves you until you jump down or fly back below the clouds | docked, parked |
| Drive level | 1 to 5: how far a drive hops. It was called a ring before 0.27.0, and still is in saved ids | ring, tier |
| Rift drive; Heart drive | The level 4 and level 5 drives. A badge puts their licences on sale at the empires' yards, and allies give them | hyperdrive |
| Heart (of the galaxy) | The inner half of the Gloam's space, round the Kiln. Only a level 4 drive or better goes further in | core |
| Spice | One of seven trade goods, one grown on each planet (Moonsalt, Brinepearl, Emberpepper, Frostclove, Glowmace, Skyanise, Dustroot); sold by the lot of 4 (names are placeholders) | resource, cargo |
| Add-on | A block that makes one room of a ship better wherever it stands aboard: the Spice Rack, Cold Box and Stock Pot are the Galley's | upgrade, module (that is a part of a ship) |
| Headquarters; Station | The one place an empire is led from, at its home star: a city on its home world, or a station, real blocks in space beside it | capital (that is a Civilization word), base, seat |
| Trade Post | The pavilion near a planet's landing zone where an empire's envoy buys and sells spice | market, shop, station |
| Empire | One of about 25 rival spacefaring peoples. The nearest four (the Vashti Exchange, the Korrund Ascendancy, the Lumen Choir, the Tessellate) run Trade Posts; each holds stars and has a standing with your town (names are placeholders) | faction, alien race |
| Envoy | The empire's person at a Trade Post; you trade, give gifts and ask for alliance, war or peace through them | ambassador, trader, merchant |
| Temperament | What an empire is like (Trader, Warlike, Devout, Builder, Scholar, Warden, Minstrel, Envoy): what warms it, what offends it and how soon it fights | trait, personality |
| Quirk | What an empire is on top of its temperament: Stingy, Generous or Accident-prone, or none (name is a placeholder) | trait |
| Arms; strength | An empire's arms are the level of its ships and turrets, 1 to 5; its strength (stars, arms and allies) settles every fight nobody watches | power, level |
| Shielded | A town an empire's turn may not act toward: nobody of it is on, or it has no colony outside its home system | protected |
| Alliance offer | A call from an empire that likes a town well: answered yes, the alliance is made on the spot | proposal |
| Developed world | A star an empire has settled and then built up; a fresh one is a raw colony until it does, and a won raid leaves it raw again | |
| Hail | To speak to an empire from your ship at a star it holds; also the screen that opens, there and at an envoy. An empire can hail you too: it waits on the HUD until you answer | call, contact |
| First words | What your town says the first time it speaks to an empire: friendly, proud or plain. Chosen once for each empire | greeting, tone |
| First contact | The first time anyone of your town speaks to an empire; it is written down with who did | discovery |
| Territory | The stars an empire or a town holds, tinted and bordered on the galaxy map | borders, space |
| Credits | The money of Civilization and Voyage: a number, never an item. Screens and messages take the word from `primordia.ui.money.name`, never write it (name is a placeholder) | coins, gold, emeralds |
| Purse | The credits a player has | wallet, account, bank |
| Town fund | The credits a town has. Anyone pays in; the leader, stewards and Treasurer spend | treasury, vault, wealth, town wealth |
| Job | Work an empire or your home town offers a pilot, for credits and standing. It waits until it is done | quest, mission, favour |
| Hunt; clue | A job that names no star: the empire gives clues (a distance from a landmark, a star's kind, which world out) and you work out on the galaxy map where they lead | riddle, puzzle, treasure map |
| Landmark | A star a clue is measured from: the centre, a black hole, a young star, a blue or red giant | beacon, waypoint |
| Lost Cargo; Ship's Log | What a hunt brings back: from a sealed case on a planet, or from a drifting ship in the Deep. Sealed to the town that hunts it | quest item, loot |
| Trade pact | An agreement that an empire pays a tenth more, and whose bar, filling each day, lets you make an offer for a star | treaty |
| Offer | A sum you name for a star or for peace, one of five; an empire weighs it against its own price | bid |
| Tribute | A sum a war-minded empire demands of a town before war; paid or withheld within 3 days played | ransom, protection money |
| Embassy | A building bought from an empire and set down by its post or city; raises your standing with it by one a day, up to 50, and an ally then fills and mends your ship from orbit | consulate |
| War party | The group an empire you are at war with sends to meet you on a planet where it has a post | raid, squad |
| The Gloam | The hostile half-machine empire round the Kiln, at war with everyone (name is a placeholder) | the enemy, the swarm |
| Cordon | The Gloam's guard at the Kiln's hearth; the hearth can't be used while one of them stands | blockade, gate |
| Kiln | The dying star forge at the centre of the galaxy map, Voyage's last place. Its hearth is used to rekindle it (name is a placeholder) | sun, core |
| The Crossing | The trip through the Gloam's space to the Kiln, and the board on the galaxy map that says what it would be like now: your drive, then Way stations, Fleet, Ship and The Gloam | readiness, checklist |
| Keeper | The Kiln's apex. It asks for Glow, Dance, Flare and Call in turn (name is a placeholder) | boss, guardian |
| Starseed | Voyage's reward: used by water on any world, it starts a new generation there. Never used up (name is a placeholder) | seed, new game |
| Forgeheart | The voice of the Kiln's forge, a being of its fire, that speaks once a town rekindles it (name is a placeholder; not the Keeper, the Kiln's apex) | god, creator |
| Kindling | The Forgeheart's gift: a belt tool that raises a planet to Living in one use, 42 uses for a town, for good (name is a placeholder) | staff, wand |
| Relic; set | A rare thing found on a planet, one of a set of five; a team finds each spot's once. A finished set pays once (names are placeholders) | artifact, collectible |
| Adventure; party, site | A small mission on foot; the town or lone player it belongs to; the ruin or ship put out for it | quest, dungeon, instance |
| Way; flooded way, way over a drop, low hole, dark way, burning or frozen way, way of bad air, heavy door, guarded front | One of the three ways into an adventure's site, each easy for a different body. Code says arm, heart and piece | route, entrance, lane |
| Guard (of a front); hollow | The hunter that watches a site's front; a place in its back wall to hide what is kept | sentry; stash |
| Captain's gear; Shield Band, Jump Pack, Glider, Striders, Mender, Pack Caller | What a captain wears on foot beside armour, one piece each in the shield, movement and helper slots, in tiers I to III | equipment, gadget, implant |
| Catalogue; card | The part of the Journal's Story with a card for everything a player has met or made; one card is one creature, outfit, hut, building, vehicle, ship, planet, star, empire or relic | Sporepedia, encyclopedia, collection |
| Shared shelf | The Catalogue's list of designs players on this server chose to share | gallery, market |
| Relic Case | The block that shows one relic | display case |
| Hidden home | The quiet overworld-like planet every galaxy hides, with an empty camp; finding it gives a badge only | Earth, easter egg |
| Kiln Fire | A block of the Kiln's fire, given for rekindling; it burns on the forge's pillars | sun block |
| Kindler | Voyage's Lineage mark, for rekindling the Kiln | |
| Philosophy | Who your four earlier stages made you, settled on entering Voyage, and changed only by a strong ally's lesson (a job that teaches its ways): Shepherd, Warden, Merchant, Scholar, Conqueror, Zealot, Bard, Knight, Diplomat or Wanderer, each one of Spore's archetypes (names are placeholders; `docs/powers.md`). Civilization's path is how most of the town's cities were won | class, alignment |
| Ship power | What a philosophy lets you do from the helm, once a day, for no fuel. Key N, or the action wheel | ability, ultimate |
| Chief's power | One of the two powers a tribe's chief has from the order wheel, once a day each, until the tribe is a town: Ripening Rain, Sea's Bounty or Pit Snare by what they ate in the Tide Pool; Sky Blossoms, Wild Kin or Ember Pots by how they played the Creature stage (names are placeholders; `docs/powers.md`) | gift (a gift is given to a rival), spell |
| Stage power | A small power each earlier stage leaves, always on, by the path taken in it: twelve in all, four held (`docs/powers.md`) | perk, trait |
| Deed | One thing done in Voyage that counts toward a badge. Also the Journal's shelf, under Space, for philosophy, rank and badges | |
| Badge; tier | A count of one kind of deed, with three tiers; each tier pays DNA once. In Voyage a tier is also worth its number in points. The stages before it have badges too, under Story in the Journal, with no points (`docs/badges.md`) | achievement, medal |
| Feat | Something hard done once, kept as a hidden advancement. It pays nothing | challenge, trophy |
| Rank | 1 to 10, from badge points; opens better ship tools (names are placeholders) | level, reputation |
| Road | A trade route's line paved in ordinary blocks by the Earthworks crew | highway, path (a path is the dirt block) |
| Earthworks | The job-board job (the shovel) whose citizens pave roads and do the Shaper's Hall's orders | road crew, diggers |
| Survey Stake | The marker every 32 blocks along a road still to be paved, in the town's colour | |
| Survey Flag | The item that moves a stretch of a road to the way you walk | |
| Shaper's Hall | The town building (Town size and up) that orders earthworks on the town's land: Level, Smooth, Raise, Lower; and road tunnels | terraformer |
| Shaper's Stake | The item that marks a site's two corners and gives the Shaper's Hall its order | wand |
| Road Marker | Where the crew stopped: a bridge site, a cutting or a hill too big to cut | |
| Crate | 16 of one item, what a city's market keeper takes or sells at a time. A city is "short of" a good or "has plenty"; it "pays" for a crate | lot (at a keeper), bundle, shipment |
| Market | A rival city's shop, opened from its market keeper. Goods are "on sale" or "yours"; the keeper "has money to spend" | store, trade screen, stock (to a player) |
| Order (of a weapon) | A weapon a city asks for at its market, by its blade. A weapon "fits" an order and "fills" it. Not the order wheel's orders to a crew | request, commission, bounty |
| Rest stop, Road outpost | A Waystation grown by the crates passing it; an outpost has a palisade, guards and a stall. | fort, camp |
| Home find, Find | A place on the home world with something for each player once: a bone field, an empty nest, a crashed ship, a giant's bone heap, an old camp (docs/home-finds.md) | landmark, point of interest, dungeon |
| Bone field | A home find: a herd guards old bones; dig four ribs, then the skull holds a fossil part | fossil site, excavation |
| Empty nest | A home find: use your call there, keep the newcomer safe for a minute, and it joins you | spawner, den |
| Crashed ship | A home find: a wreck with a den of meat-eaters; find its three plates to open the hatch | UFO, crash site |
| Giant's bone heap | A home find: a sleeping giant by its heap; take three bones without waking it, or fell it | boss lair, hoard |
| Guards | The creatures that keep a bone field or crashed ship; won over or beaten, never both | mobs, defenders |
| Sunken ribs, Shell field, Warm chimneys | Home finds on the sea floor: great bones to dig, three shells to open, three crusts to break off in warm water that heals | shipwreck, vents |
| Crystal chamber, Bone pit, Painted wall | Home finds in the caves, each in a hollow with three ways in: three ripe crystals, great bones to dig, a wall that tells an old tale | geode, dungeon, the Deep |
| Old camp | A home find for the Tribe stage: two near each tribe, with a band of outcasts and a cache that is the tribe's once (an armoury or a larder) | ruins, abandoned village |
| Outcast | One of the three creatures at an old camp; won over with food or a call, or driven off | bandit, exile |
| Spice cave | The cave deep under a Spice wellspring, with a store of its own. A rival city that holds the wellspring digs a ramp to it | spice root, mine |
| Spice wellspring | The wellspring that gives wealth (it was the Gold wellspring): a vent mound whose dawn plume stands higher the fuller its store. Not a Spice vent, which is Space's | geyser, gold wellspring |

## Messages

Every message goes through one helper (`Notify`, from step 4 of the cohesion design) and takes a lang key, never a
sentence. Pick the channel by the kind of news:

| Channel | For | Examples |
| --- | --- | --- |
| Action bar (`Notify.bar`) | What just happened to you, gone in a moment | A hit landed, a cooldown, a refusal ("Only the chief can") |
| News (`Notify.news`) | The action bar too, but kept on the Journal's News page | A festival step, a hint, a sale at the fair |
| Toast (`Notify.Toast`) | Something you earned or unlocked, grouped so repeats merge | A DNA first, a part, a level, a milestone |
| Alert (`Notify.alert`) | Danger that needs you now: a toast at the top of the screen that stays longer | Raiders coming, a siege declared, war |
| Title | Stage changes only | "Tribe" |
| Chat (`Notify.chat`) | Only other players' words and offers, server-wide news, and messages kept while you were away | A team invite with a click-to-accept button, "X founded a town" |

Chat is not for your own game events. Toasts, alerts and news lines all go on the Journal's **News** page (the last
50 this session), which is the scroll-back chat used to be. Long lists and status readouts belong on a screen or a
Journal page, not in chat.

Colour comes from the message's `Notify.Tone`, never from a chat colour: **NOTE** (grey) for detail and refusals,
**HINT** (yellow) for what to do next, **NEWS** (gold) for things that matter, **DANGER** (red) for raids, sieges and
loss. Message keys live under `primordia.msg.<package>.<file>.<words>`.

Style: one short sentence, present tense, second person, no exclamation marks except for danger. Numbers as digits.
Name keys with `[key:<id>]` so the player's own binding shows.

## Keys

| Key | Id | Does |
| --- | --- | --- |
| ` R G over Z X C | `apex_move`, `style_ability`, `display4`, `ability1` to `ability3` | The six move keys, as they stand on a keyboard: each uses the move that is on it in the set that is out. In the social set Z X C G are the displays. The ids are older than the rows, so they say nothing of what is on them |
| V | `stance` | Tap: the next set that has a move in it (Fight, Explore, Social). Hold: the Moves page. In the Tide Pool it calls a mate |
| Left Alt | `evade` | Evade: tap to sidestep, hold to brace, hold just in time to parry |
| J | `journal` | The journal |
| H | `orders` | The order wheel, held with the Bone Whistle in hand: pack orders in every stage, tribe orders in Tribe, and in Civilization any crew of the town: who on the inner ring, the order on the outer one. In a fight it opens without the whistle for the fight commands, and a tap is Focus |
| (none) | `actions` | The action wheel, held: journal, next set, the moves on ` and R, the Moves page, team, camera. For controllers, which have too few buttons; the keyboard has a key for each |

Status and the Swim Editor open from the Journal's You page, and the team sits at the end of the companions there; they had
keys B and K before 0.24.0.

Key ids are saved in players' options files: rename labels, never ids.

With Controlify, every key above has a controller binding under "Primordia" in its controls, with these defaults
(`assets/controlify/controllers/default_bind/default.json`): X, B, d-pad down and d-pad left the moves on Z, X, C and G, d-pad up the order wheel (hold), left bumper Evade, View/Back the action wheel (hold), so the next set, the moves on ` and R,
the Moves page, journal, team and camera are on the action wheel. Wheels point with either stick and give on letting go,
or A; B closes. In a ship's crew seat d-pad left swaps the tool belt and your own hotbar instead (`swap_belt`), and the
bumpers pick a tool (`belt_back` is the left one there); either bumper goes round the whole belt. Evade takes the left bumper from
Controlify's "previous slot", so on foot the right bumper goes round the hotbar. Chat moves to Controlify's own radial menu (d-pad right), where it already is.
At a ship's helm or its engine station the d-pad shares out power instead: left goes to the next system, up and down give and take a
pip. The pilot also has X boost and B mark, holds the left bumper to look around without steering, and the action wheel cuts the throttle, turns the autopilot on and off, docks, goes inside, changes seat and swaps the belt.
In the Shipyard's Walk mode X turns the module, B flips it, d-pad up is the next of its kind, d-pad down the mirror, d-pad left picks up
what you look at, the bumpers change slot, Y opens the list, and the action wheel has the dark yard.
While a controller is in use every hint names its button. Splitscreen: `docs/controllers.md`.

## Sound palette

Interface, reward and stage-change sounds are one family (`tools/sounds/palette.py`): a plucked "shell" note in D
major pentatonic. A button is one quiet note (`ui.click`), a reward a short rising run (`reward.chime`,
`goal.complete`, `reward.milestone`), and a stage change the full run over a low drum (`stage.*`). New interface or
reward sounds use this voice and scale; play them through `PrimordiaSounds`, never a vanilla `SoundEvents` constant.

## Pacing targets

| Stage | Target |
| --- | --- |
| Tide Pool | 30 to 60 minutes |
| Creature | About 8 hours to level 5 |
| Tribe | About 3 hours from the Totem to the Town Hall |
| Civilization | About 6 hours from the Town Hall to the Star Core |

Tribe and Civilization targets are starting values, not playtested. Measure the first full playthrough against
them before tuning.

## Banned words

A lang value may not contain these words (whole words, any case). Use the word on the right. Only
a value whose key has `villager` or `pillager` in it may say villager, for Minecraft's own.

| Banned | Use instead |
| --- | --- |
| follower | companion |
| followers | pack |
| pet | companion |
| pets | pack |
| tamed | befriended |
| minion | companion |
| minions | pack |
| villager | citizen |
| villagers | citizens |
| townsfolk | citizens |
| tribesman | kin |
| tribesmen | kin |
| clan | team or tribe |
| settlement | village, town or city |
| reputation | standing |
| creature journal | journal |
| evo points | DNA |
| perk | lineage mark |
