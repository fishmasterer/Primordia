# Primordia roadmap

Last updated: 28 Dec 2026, with the small fixes from the cohesion report (https://claude.ai/artifact/19zEPoaFMkVdkqs9nSnALG).
The top of this file describes the game on main now. The creature-stage release notes further down are history,
kept for the reasoning behind the numbers.

Primordia is an evolution game inside Minecraft 1.21.1 (NeoForge), inspired by Spore but with original names, art
and mechanics. You play as the creature you design. Stages build on each other, and each one plugs into
Minecraft's own systems instead of being a separate minigame.

**Where this file and a design doc disagree, this file wins.** The design docs are listed at the end, with the
parts of each that are out of date.

## Design rules

1. **It must still feel like Minecraft.** Survival first: everything is reached by crafting, mining, exploring,
   fighting and farming. Systems are crafted blocks and items, not menus. Wild creatures spawn naturally by
   biome. Materials, food and loot are vanilla. The look is blocky, with vanilla-style textures and sounds.
2. **Commands are only for testing and server admins.** No feature may need a command to use. This includes
   teams (see 0.9.0).
3. **You are the creature.** Your design is your body. Other players see it, its stats replace yours, and its
   parts give you abilities and a diet. Every body can still mine, place, craft, eat, wear armour and carry an
   inventory. Parts make you better or worse at those things but never lock you out.
4. **Multiplayer-safe.** The server checks every change. Each player owns their own body, DNA and progress.
5. **Original.** No Spore or EA names, logos, art, sounds or recognisable creatures.
6. **Data-driven.** Parts and later content are datapack JSON. Core logic stays free of Minecraft code, with tests.
7. **Played before it is built on.** Each release below ends with a play-test checkpoint for the owner. The next
   release does not start until the checkpoint is done and its findings are in the plan.

## How the game works now

Four stages are playable, and the first step of the fifth. Each player moves through them on their own.

| Stage | How it works | Ends |
| --- | --- | --- |
| Tide Pool (optional, chosen at a Nest by water) | You are a tiny Spawnling. Eat plants or meat to grow, hide from hunters in kelp, find a mate. What you ate sets your mouth and your mark (Grazer, Forager or Stalker). | Crawl ashore at full size. Skipping the stage gives the Landborn mark. |
| Creature | You are your body. Evolve at your Nest with DNA from firsts, kills, meals, biomes, fossils, Daily Instincts and befriending. Impress or hunt wild species; standing with each species sets how it treats you. Befriended creatures form your pack, the rest live at the Nest. Alphas, giants, raids and migrations along the way. | Level 5 and the apex dealt with. Your play style (Kindred, Adaptive or Hunter) gives a lasting ability. |
| Tribe (starts when you place a Totem) | You are chief. Kin hatch at the Totem, take roles, eat from its stores and live in huts you stake. Five rival tribes nearby are won one of two ways: befriended by music (play the instruments their chief calls for: Hide Drum, Reed Flute, Tusk Horn) or conquered (break their Totem, beat their chief). Kin who Follow you to the rival's Totem play along as a band (3 make a good performance count double), and friends made by music bring food each dusk. Trade deliveries still befriend one too. Each tribe won adds a carving to your Totem and room for one more member, and makes the tribes still unwon 10% stronger; from the second win their raiders burn a hut if they reach your Totem. | All five rivals won and 14 members. The route you won most sets your mark (Welcoming, Industrious or Aggressive). |
| Civilization (starts when the chief places a Town Hall) | Your town turns items in Town Chests into food, materials and wealth, lays streets, raises buildings and grows from village to town to city. Citizens take jobs; you build vehicles. Rival cities on the Atlas are won by influence, trade or force. | The last banner at the Unity Spire; a star falls and leaves the Star Core. Taking it finishes the stage. The way you won most cities sets your mark (Uniter, Broker, Victor, or Settler for none). |
| Voyage (starts when you place the Launch Pad, crafted from the Star Core, in your town) | Steps 1 and 2 (0.25.0, 0.25.1): the pad makes your ship, a Dart, and calls it back and refuels it. Climb above the clouds to open the galaxy map and jump to Hush (an airless low-gravity moon), Selke (a storm ocean) or the End, and with a stronger drive to Scald (lava and ash), Brumal (heavy ice), Verdance (overgrown, always dusk), Loft (islands over an endless drop) and Fallow (a dead world); landing on two planets of a drive's level teaches the next drive, and first landings pay DNA; going home is free. The map holds about 300 stars from the world seed: a hop within your drive's range charts a star, and the server remembers who charted it first. Only the Home Cluster's planets can be landed on so far. Planets have hazards that fill an exposure meter unless your body's parts or a worn piece cover them; a Landing Beacon marks where you land, shelters you and is your respawn point there. Alien life, more planets, colonies and the Kiln follow `research/space-stage-plan.md`. | Rekindling the Kiln (the Kindler mark). The galaxy stays open to play in. |

Shared by every stage: DNA to grow the body with, credits to buy things with (from Tribe on), one sheet of 15 skills, the journal (J), one goal tracker on the HUD, lineage marks, land
claims, the world clock and one UI kit with a skin per stage. Words, path colours, message channels and keys are in
`docs/glossary.md`.

### Stage length targets

| Stage | Target |
| --- | --- |
| Tide Pool | 12 to 16 minutes (what its numbers give, `docs/tide-pool.md`) |
| Creature | About 8 hours to level 5 (measured by the balance model) |
| Tribe | About 3 hours from the Totem to the Town Hall |
| Civilization | About 6 hours from the Town Hall to the Star Core |

The Tribe and Civilization targets are starting values set in the cohesion pass, not playtested. The first full
playthrough is measured against them before anything is tuned.

## Where things stand

| Version | What | State |
| --- | --- | --- |
| 0.1.0 to 0.1.x | Walking prototype, blocky bodies from the design | Done, checked in game |
| 0.2.0 | Creature editor | Built, screen not yet checked in game |
| 0.3.0 | Progression: DNA, diets, fossils, samples | Built, passes game tests, not yet played |
| 0.4.0 | Abilities, Bone Whistle, wild creatures, befriending, downed and revive | Built, passes game tests |
| 0.5.0 | Rework: you play as your creature | Built, checked in a game client |
| 0.6.0 | 34 parts, Species Cards, server config, player data for later stages | Built, not yet played |
| 0.7.0 | Body gaps: first person, armour, held items, name tags, step height, arms | Built, checked in a game client |
| 0.8.0 | Social path, reputation, levels, combat feel, movement feel, balance pass | Built and merged (PRs 1 to 4), passes game tests, not yet played |
| 0.8.1 | Tuning from the first play test, part costs, full balance model | Model, part costs and gear balance built; play-test fixes still to come |
| 0.9.0 | Nest, teams without commands, journal | Nest (PR 6), teams (PR 8) and journal data (PR 9) built; journal screen planned |
| 0.10.0 | Creature-stage goal: alphas, one apex, play style, completion | Built, passes tests, not yet played |
| 0.11.0 | Nest migration and raids | Built (PR 12: Migration Scent, raids on the Nest food store), passes core and game tests, not yet played |
| 0.12.0 | Long-play balance pass, creature stage signed off | Planned |
| 0.13.0 | Look and editor foundation | Planned |
| (next) | Voyage: a colony on a galaxy planet sends home one piece a dawn of that planet's own mineral among its raw iron (`docs/colonies.md`, "Local minerals") | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: cargo links between a town's colonies and home (`docs/colonies.md`, "Cargo links"), after Starfield's outposts: barrels by an Outpost send, chests take, on the lots of the route there already is | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: colony buildings built by hand (`docs/colonies.md`, "Built by hand"), after No Man's Sky's bases with Spore's colony rules unchanged. A House, Workshop or other colony building you put up yourself on a plot counts, and a colony raises your town's own designs | Built, passes core and game tests, not yet seen in the client |
| (next) | Tide Pool stage: Spawnling, Drift Food, micro-swimmers, Swim Editor, crawling ashore | Built (Tide Pool PRs 1 to 5), passes core and game tests, not yet played |
| 0.12.0 to 0.23.0 | Shared foundations, Tribe, Civilization, combat depth, bond, Nether life, onboarding | Built and merged; see the pull requests for each release. Most of it not yet played |
| (next) | Fairer boss fights: a wild alpha, giant or apex recovers to full in 10 seconds once nobody has traded blows with it for 15 seconds, or at once when the last one fighting it dies, so it can't be worn down by respawning beside it. A pack creature downed near such a fight gets back up on its own when its clock runs out instead of dying | Built, passes core and game tests, not yet played |
| (next) | Voyage, Shipyard step 1 (`docs/shipyard.md`): ships are built from modules on a grid. 35 modules as data files, snapping with Mirror, live numbers and a flight check, items back in full for what comes off. Every older ship becomes the same ship in modules | Built, passes core and game tests, screen seen in screenshots, not yet played |
| (next) | Voyage, Shipyard step 2 (`docs/shipyard.md`): ship classes A to C from the reactor, up to 14 by 18 blocks; cells of two blocks; bodies hit and boarded by their parts; power shared out in flight; an engine station; seats you can change; gear and ramps that move. Every older ship flies as it did | Built, passes core and game tests, screens seen in screenshots, not yet played |
| (next) | Voyage, Shipyard step 3 (`docs/shipyard.md`): the dry dock builds a ship module by module from the chests beside the pad, and gives everything back when it is stopped; Ship Plans to write, copy and give away; a hangar of 3 to 5 ships, each with its own cargo; who else may fly or rebuild a ship | Built, passes core and game tests, screens seen in screenshots, not yet played |
| (next) | Voyage, Shipyard step 4 (`docs/shipyard.md`): five makers with 26 module variants, each better at one thing and worse at another; a Shipyard in the hail screen that sells licences and whole ships for emeralds; beaten Corsairs and Gloam ships sometimes left as hulks, to claim as a wreck or strip for a module | Built, passes core and game tests, screens seen in screenshots, not yet played |
| (next) | Voyage, Shipyard step 5 (`docs/ship-interiors.md`): rooms inside every ship that follow its design, to furnish with ordinary blocks, that travel with the ship; a helm, an engine console and the hold to use from inside; docking collars that join two friends' ships so their crews can cross; every way of losing the ship has a safe way out | Built, passes core and game tests, rooms seen in screenshots, not yet played |
| (next) | Voyage, Shipyard step 5b (`docs/ship-interiors.md`): the inside of a ship feels like the ship. Part 1: doors that go dark for a moment with no loading screen, the engines, wind, rain and hits heard and felt inside. Part 2: the real sky in its windows, and the crew seen at the helm. Part 3: the land below as a coarse model, and other ships outside. Round two: panelled rooms with a deck for each kind, a cockpit with seats, live screens and a map, and a view that leans as the ship turns and climbs | Built, pass core and game tests, doors and views seen in screenshots, sounds not yet heard, not yet played |
| (next) | Voyage, Shipyard step 6a (`docs/shipyard.md`): a new ship builder screen after Starfield's. Straight-on views, decks, joining faces lit up, each number before and after and why it is what it is, a fix for each line of the flight check, moving a group at once, search, and a controller with no pointer | Built, pass core and game tests, seen in screenshots, not yet played |
| (next) | Voyage, Shipyard steps 6b and 6c (`docs/shipyard.md`, "Paint" and "Walk mode"): three colours and a paint of its own for any section, eight kept paints and a Test button; building the ship in first person round the pad, in a dark yard, on one plan that the Shipyard's screen and every builder with the right share, checked by the server | Built, pass core and game tests, seen in headless screenshots, not yet played |
| (next) | Voyage, piloting (`docs/shipyard.md`, "Flying"): the ship turns to where you look; a cockpit round you in first person, with live screens; a camera behind the whole ship; getting up from your seat into the cockpit, and passages between rooms that only meet through other parts | Built, passes core and game tests, seen in screenshots, not yet played |
| (next) | Voyage, landing deck (`docs/shipyard.md`, "The landing deck"): ships are built over a deck of plates round the Launch Pad, 7, 11 or 15 blocks a side by class, the first one free; a ship with no room comes down beside the pad, and trees are no longer cut for it | Built, passes core and game tests, seen in screenshots, not yet played |
| (next) | Voyage, learning the Shipyard (`docs/shipyard.md`): the First ship guide in nine steps, "What do you want?" with what helps this ship, why each line of the flight check matters, New marks on what was just opened, and your creature in the cockpit | Built, passes core and game tests, seen in screenshots, not yet played |
| (next) | Both editors: each part's picture in the lists is drawn once and reused, and stays still while a slider is dragged; the creature editor's parts come in 14 kinds in place of 9, and parts of other planets are listed from the Space stage on | Built, passes core tests, seen in screenshots, not yet played |
| (next) | Voyage: credits in place of emeralds (`docs/empires-and-spice.md`, "Credits"). A purse for each player and a fund for each town, both numbers and never items; every spice, job, licence, ship, embassy and star is priced in them (since raised by 50, to Spore's Civilization scale); pay a player near you; change emeralds at a Trade Post, 64 a day. Civilization's market keepers and Fair use them too, and a keeper also changes emeralds | Built, passes core and game tests, screens not yet seen in the client, not yet played |
| (next) | Voyage: sick planets and four more empire jobs (`docs/empires-and-spice.md`, "Jobs" and "Sick planets"), Spore first. A planet with life in your reach may fall sick: sick creatures in several herds, a number to destroy with the ship's weapons or lift away before 4 days are out, and a cap on healthy ones killed. Fail and the species is gone from that planet, its empire thinks less of you, and a colony world drops a level. Empires ask you to raise one of their worlds to Living in two steps, cure a planet, bring them a creature, plant or spice, or escort their ship past a Corsair ambush | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: climate tools for the ship (`docs/planet-tools.md`). Four belt tools push a planet's air or heat by 4, once a day for each team, with rain, a shimmer, falling embers or an ice comet over the land below. From rank 3, or sooner by licence from a Builder or Warden empire | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity E3 (`docs/young-worlds.md`): a town may keep one Living planet as a sanctuary, declared at its Outpost block. Every species set down there from another world counts; 5, 10 and 20 earn a badge tier with its DNA and standing, and Scholar and Warden empires visit and pay. Creatures brought to a planet by ship no longer despawn | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore's ships and turret (`docs/empires-and-spice.md`, "Empires' own ships"; `docs/colonies.md`, "Uber Turret"): three interceptors meet you at a hostile empire's star, each empire's planet has ships that circle and defend it, merchants fly between planets, and an Uber Turret keeps raids off a colony | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore's tools for peoples and creatures (`docs/planet-tools.md`, "Peoples and creatures"): cheer rays, fireworks, crop circles, mind wipes, an Enlarger, a Species ender, two tools that make a species aboard a ship, all opened by badges; and the Embassy is a building at an empire's post or city | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore's Planet Buster as the World breaker (`docs/planet-tools.md`, "The World breaker"): one bought charge and ten seconds from orbit end a planet for good; never one where anybody has built, lives, stands or left a ship | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore's opening story jobs (`docs/first-flights.md`): flight school over your town, a wreck that holds the first drive, the star it names and its drones, then a first colony, empire and sale, for each pilot | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, taking a star by war (`docs/empires-and-spice.md`, "Taking a star by war"): empires live in cities on their stars' worlds; bomb them to a white flag, spare or destroy them, and the star is your town's. A bought star keeps half its cities. Raids between empires can be seen and stopped | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore's own sums (`docs/empires-and-spice.md`, `docs/colonies.md`, "Water"): posts draw three spices and their prices anew each day, peace and paid strikes cost what Spore's code says, water follows air and heat and sets no level, empires have no purse and no limit on stars, look 4 jumps out and raise the worlds they live on, and raids, ships and drops grow with the highest rank present | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity C3: every galaxy hides a quiet overworld-like world at its farthest quiet yellow star, with an empty camp, a jukebox and a sign; finding the camp gives a badge and a Journal line | Built, passes core and game tests, not yet seen in the client |
| (next) | Spore parity F3 (`docs/adventures.md`): ten adventures on foot, two of them aboard a ship that came down; taken from an empire's Missions or found at a relic site; shared by the party, at a site of its own that is taken away after | Built, passes core and game tests, not yet seen in the client |
| (next) | Borrowed features, step 9 (`docs/adventures.md`, "Three ways in"): every adventure's site is a closed ruin with three ways in for different bodies, every goal can be met by charm, wit or force, friends open ways, and finishing teaches what the planet's hunter wears. Peoples on planets asking for help waits for the city asks | Built, passes core and game tests, not yet seen in the client |
| (next) | Spore parity F2 (`docs/captains-gear.md`): captain's gear worn beside armour in three slots: a Shield Band, a Jump Pack, Glider or Striders, and a Mender or Pack Caller, in three tiers from badges or empires. Weapons are body parts of their own (the space weapon parts) | Built, passes core and game tests, not yet seen in the client |
| (next) | Spore parity F1 (`docs/catalogue.md`): the journal's Catalogue tab, a card with a turning model for every creature, outfit, hut, building, vehicle, ship, planet, star, empire and relic a player has met or made; filters, search, favourites, share codes, Ship Plans from a card, and an opt-in shared shelf for the server | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, the allied fleet as Spore's (`docs/empires-and-spice.md`): an ally sends a ship by itself, room by master badges up to 5, strength by the empire's size, on planets and in space, eight about one place | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, philosophies as Spore gives them (`docs/powers.md`): Spore's own table of paths, Cash Infusion for the Merchant, no power for the Wanderer, two minutes of Static Cling, and a strong ally's lesson that makes you one of its own | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity D1 (`docs/powers.md`): ten philosophies, each one of Spore's archetypes with its power (Safari Vacuum, Return Ticket, Summon Mini-U, Static Cling, Raider Rally; Cash Infusion, Gravitation Wave, Fanatical Frenzy and Soothing Song to follow with standing and deals), and twelve stage powers, four held | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity C2 (`docs/relics.md`): 50 relics in 10 sets, found once for each team at generated planets' sites, Waymarks and buried spots the Survey Lens points to; kept, shown in a Relic Case, given to empires as rare gifts or sold; a finished set pays DNA, a badge tier and a licence or a Forgeheart line; a Journal Relics tab | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity C1 (`docs/empires-and-spice.md`, "What waits at the Kiln"): the Forgeheart speaks to the town that rekindles the Kiln, by its philosophy, worlds raised and how it dealt with the Gloam, and gives the Kindling, a belt tool with 42 uses for the town that raises a planet to Living at once. The map says who lit the Kiln | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: shaping the ground from the ship (`docs/planet-tools.md`, "Shaping the ground"). The Shaper raises, lowers, levels and smooths, and the River line digs a river from a spring or the sea. Never what anybody built, claimed or settled | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, Spore parity E2: Monoliths (`docs/planet-peoples.md`, "Monoliths" and "Reaching space"). Bought from a Scholar or Builder empire and set down by hand or from the ship, one raises a camp to a village, a town, a walled city and an empire in 13 dawns, a city in 7. That empire is the ally of the town that did it. Peoples who reach space by themselves found one too | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, planets P6-a: city and nation worlds have walled cities (`docs/planet-peoples.md`, "Cities"), built of the planet's own blocks the first time a player comes near. Citizens live by day, carts run between cities at trade, war parties besiege a gate at night, and a city that falls changes colour. One nation left builds a launch tower. A city answers a ship by what that team did: a crowd, panic and bells, or its wall engines | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, planets P6-b: dealing with a planet's cities on foot (`docs/planet-peoples.md`, "Dealing with a city"). A gate that opens to the unarmed and shuts on a team the city hates, a chief with requests and terms of peace, a market keeper, rewards up to allies, an assault that takes tribute, and Spore's memories of harm (a building burnt, a flood, a citizen lifted, spice stolen, a climate tool's push) | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, planets P5-b: dealing with a tribe world's camps on foot (`docs/planet-peoples.md`, "Mood" to "Trade, rewards and raids"). Each camp has a mood toward each team, the sum of what it remembers on brief G's memory engine: gifts by the fire or to the chief, music at their fire at night, needs met (food, a beast, peace with a feuding camp, a lost young one, a plant of another land), and the harm of strikes, kills, raids, stolen young and harm to huts. Good done to one camp is taken badly by the camp it feuds with. Liked: trade, the people's part and the planet's finds marked; Friendly: a member joins you and counts as a House for your colony; all Friendly: allies for good, DNA and a badge. Beating a chief raids half its store and leaves the camp fearing you. A camp Liked by one team is shielded from another's harm unless they are at war. |
| (next) | Voyage, planets P5-a: tribe worlds have camps (`docs/planet-peoples.md`). Built of the planet's own blocks the first time a player comes near, with a signal fire seen from afar and ground nobody can break. Members gather, hunt, party and have babies, feuding camps raid each other, and all of it passes only while someone is in the star system. A team's first ship down is met with awe, fear or spears by the camp's temper; the Lift beam can take one of them, and setting it down at home takes half the grudge back | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, planets P1: each planet has a character, dealt round the stars so near planets differ (`docs/generated-planets.md`, "Character"). Who lives there (wild, a tribe's camps, a city, warring nations, with where they live), the day (long, short, or locked at dusk, night or noon), moons, rings, a second sun, a giant overhead, weather, grade of life, a roaming giant and odd ecologies, all kept in the recipe; heat, cold, pressure and dark are dealt as well as no air. Read from orbit and in the Journal; a star whose people were seen is marked on the map. Planets landed on before gain people, day, sky and weather once, clear of anything built. Nothing is drawn or peopled yet: P4 to P7 do that | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: colouring planets (`docs/planet-tools.md`, "Colouring"). The Tinter paints the biome of the land under a ship, and a team alone on a Living planet chooses the colours of its sky and water | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: a galaxy of Spore's size, steps 1 to 4 (`docs/big-galaxy.md`). A world's galaxy can go on past its core to 42,010 stars or more, and nothing in an old world moves. Step 2 fills it with about 3,500 empires, which only live while somebody is near. The star map shows it out to the rim. On for every world, old ones too (`galaxyReach`) | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: star systems like Spore's (`docs/star-systems.md`). Gas giants, their moons to land on, a few more planets and comets: about 123,000 worlds and 31,000 giants in all. The planets there were stay as they were | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage: worlds that react (`docs/planet-tools.md`, "The marks"; `docs/colonies.md`, "Water"). Water is a planet's third gauge, with two devices and two ship tools; it brings rain, dry grass, floods on the shore, and a sea that stands higher or lower in land nobody has seen yet. Weapons and tools leave small marks on the climate that add up | Built, passes core and game tests, not yet seen in the client |
| next | Vehicle sieges, step 1: walled cities have ballistae, wall catapults and fire pots worked by their own people, each with a warning before it hits; catapults silence and knock them out; towns hang the same engines on Guard Posts; a vehicle beaten in a siege or raid is knocked out, towed home and mended for a quarter of its cost | Built, passes core and game tests, not yet played |
| next | Vehicle sieges, step 2: a siege camp at the War Banner assembles the war party's three vehicles by day while catapults and the city's engines duel; a bolt thrower and a siege tower; a crewed war vehicle holds the square; the city sends out its war wagon once a night; at most two engines aim at one person | Built, passes core and game tests, not yet played |
| next | Vehicle sieges, step 3: a walled city with open water by a gate has a harbour in a siege, with a chain across it, two ballistae on the docks and two patrol skiffs; a ram fits a boat and breaks the chain in place of the gate; a barge puts its party ashore on the docks | Built, passes core and game tests, not yet played |
| next | Sieges after playtest: a besieged city's market keeper and workers trade with nobody, its chief won't talk and fights by the bell, everyone but the defenders goes indoors on a siege night, and the square takes half as long to hold | Built, passes core and game tests, not yet played |
| next | Force, part 1: camp and assault (`docs/sieges.md`). A siege camp has four plots for ladders, a ram, a siege tower or a catapult, paid from the town's stockpile; the leader or a steward sounds the assault, day or night, and it lasts 15 minutes; gates have health; ladders go up against the wall and guards push them off; three waves hold the square, two of them led by captains, before the chief does. Defenders wind up their blows, use their parts' moves, and dodge or brace like wild creatures. Raids on towns and wars between towns keep their night. Not in it yet: breaches in walls, a citizen levy, starvation and terms | Built, passes core and game tests, not yet played |
| next | Your town's wall follows the land (`docs/city-look.md`, "The wall"). It steps up and down with the ground on a stone footing instead of standing on banks of dirt or stopping at hills. A village's fence becomes a stone and hedge wall with roofed gates, a town's palisade gets towers and gatehouses. Walls in older worlds are swapped over. Rival cities keep theirs | Built, passes core and game tests, not yet seen in the client |
| next | Rival cities: one new city in three stands by the sea when there is a shore near, so harbours turn up more often. Cities already in a world stay where they are | Built, passes core and game tests, not yet played |
| next | Voyage, Galaxy phase 3: land on any generated planet. The map reads a star's planets from orbit (kind, gravity, hazards against your body, life) and Jump lands there. About 4 in 10 are dead; the rest have 2 to 4 species of one part family, some with an apex. Each has its own sky, water and ores. Only chunks people changed are kept, and a server opens 6 planets at once unless its config says otherwise (`docs/runtime-planets.md`) | Built, passes core and game tests, not yet played in a real client |
| Next (Galaxy track D) | Voyage: colonies, climate and food webs. Each planet has air and heat gauges moved by four devices, a level held by rows of plants and animals, and ground and air that turn with it; 1 to 3 colonies a planet across teams with Works, Halls and Turrets; spice on every planet, spice vents, routes that sell for you, and raids you can answer (`docs/colonies.md`) | Built, passes core and game tests, seen in screenshots, not yet played |
| (next) | Voyage, Galaxy phase 5: ships run on energy, carry a tool belt the hotbar shows to the crew, fire a Pulse cannon, Beam, Seeker or Ground bomb, raise a Ward shield, and lift creatures aboard with the Lift beam; gunner and operator seats | Built, passes core and game tests, belt and editor seen in screenshots, not yet played |
| 0.27.0 | Voyage, Galaxy phase 2: about 300 stars from the world seed with a 3D map (one zoom from a star's planets to the whole spiral, your own ship flying across it), drive range, hops to stars, charting with first-charter credit. The old planets are the Home Cluster | Built, passes core and game tests, map seen in screenshots, not yet played |
| next | Voyage, Galaxy phase 4: ships fly in the Deep. Climb out of a planet's sky, fly to another planet of the star, warp to other stars, go through black holes with a Wormhole Key, and mine asteroid belts outside the ship (`docs/the-deep.md`). `spaceFlight = false` keeps the 0.27.0 jumps | Built, passes core and game tests, sky seen in screenshots, not yet played |
| (next) | Voyage, Galaxy phase 8: philosophies from the four earlier stages, each with one ship power, 24 badges in three tiers, ten ranks, the journal's Deeds tab. Badges replace the DNA for your first 10 stars | Built, passes core and game tests, Deeds tab seen in screenshots, not yet played |
| 0.25.15 | Civilization playtest fixes: chief and market keeper talk on their own screens with the speaker drawn, trade routes open only at the market keeper and never at negative relations, players can fight a siege's guards, city folk keep a night watch and go in from the rain, city edges bank into water, hills over a city are cut away, and the Town Blueprint turns a building and cancels a plan | Built, passes core and game tests, not yet played |
| 0.25.13 | Voyage: the Ship Editor rebuilt on the creature editor's layout (part list with pictures, parts snap onto mounts on the 3D ship, inspector, stat bars, undo) and ship paint for plates and trim | Built, passes core and game tests, seen in client screenshots, not yet played |
| 0.25.0 | Voyage step 1: Launch Pad, entering the stage, the ship record and the Dart flying at home | Built, passes core and game tests, not yet played |
| 0.25.4 | Voyage: terraforming (Emitters by an outpost move its land from Barren to Living; the biome shifts, the ground greens, the colony makes more, and a Living outpost is safe with no gear) | Built, passes core and game tests, not yet played |
| 0.25.3 | Voyage: Ship Editor (design your ship from a hull, drive, tank, bay and two tools) and outposts (colonies built with the Town Blueprint, a route home, free refuelling) | Built, passes core and game tests, not yet played |
| 0.25.2 | Voyage: Selke, Scald and Brumal as worlds, drives tuned by landings, first-landing DNA | Built, passes core and game tests, not yet played |
| 0.25.1 | Voyage step 2: star chart, fuel, jumps to Hush and the End, gravity, hazards and exposure, Landing Beacons | Built, passes core and game tests, not yet played |
| (next) | Voyage: talking with empires (`docs/empires-and-spice.md`, "Talking with empires"). The hail screen is a conversation: a live speaker in six moods, 525 lines as data in each temperament's voice, first words chosen once, topics (Trade, Jobs, Diplomacy, Shipyard, Ask), a standing bar that shows what is next and what they remember, and empires that hail you, with a warning a day before any war | Built, passes core and game tests, not yet seen in a client |
| (next) | Going down as a team (`form/Forms`): when the last teammate standing falls, everyone down near them dies at once instead of waiting out the clock, unless a Loyal packmate stands over one of them or one lies by a Nest. Within 16 blocks of a Nest they may use, a downed player gets up in 10 seconds at half health. Holding X (a key of its own) for 2 seconds gives up. The marker over a downed ally says the seconds left and the blocks away on lines of their own | Built, passes core and game tests, not yet played |
| (next) | Creature editor: a click takes the part under the mouse, eyes and mouths move over the face, Size works on horns, spikes and plates, and on a sculpted home body eyes, mouth and girth can be changed; the body holds still while a part is pointed at | Built, passes core tests, dragged with the game's own mouse input in a client, not yet played |
| (next) | Voyage, how space looks (`docs/the-deep.md`, "How it looks"): planets as balls of blocks in their own ground's colours with seas, ice, cloud, craters and a night side, boiling suns, a black hole's disc, belts seen from afar, a painted galaxy behind each star, and dust that streams past the ship | Built, passes core tests; the real client draws it from the title screen, not yet seen in flight |
| next | Voyage: pins on the planets' globes (`docs/star-systems.md`, "On the galaxy map"), on the map and in flight: your Launch Pad, your town, your outposts and the finds you have been to, each where it is. Finds you haven't been to stay a signal count | Built, passes core and game tests, not yet seen in the client |
| next | Voyage: the galaxy map redrawn (`docs/star-systems.md`, "On the galaxy map"). Suns, planets, ringed giants and belts look as they do from a ship, over the star's own nebulae; the galaxy is a painted spiral with dust lanes, and empires' space is tinted with soft borders. A new glass side panel shows a picture of what is picked and its facts | Built, passes core tests, seen in client screenshots, not yet played |
| (next) | Civilization, rival cities that come to you (`docs/city-dealings.md`): a city offers a pact against an enemy you share, or demands you stop trading with its own; accept, refuse or bargain. Fighting a city's enemy pleases it, and damaged vehicles mend at home (`docs/vehicles.md`) | Built, passes core and game tests, not yet seen in the real client |
| (next) | Civilization, Great City (`docs/great-city.md`): a fourth size for your own town, at level 5 with 80 citizens, 4 districts and 2 Temples. Twenty more wards round the City (138 plots), a wall further out, more land and a taller Hall. Rival cities keep their size | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, families (`docs/townsfolk.md`), after Spore's houses: a finished House has room for a family. Food, chest caps, mood, raids and guards rebalanced for towns of up to 200, and gatherers share one look for food | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, citizens that react (`docs/scenes.md`, "Fire, rubble and capture"): two of them put out a fire with a pump and a bucket, they look over buildings in ruins, and they bow and lie down when force takes their city | Built, passes core and game tests, not yet seen in the client |
| (next) | Voyage, real land and city lights on the globes (`docs/the-deep.md`, "How it looks"): a made planet's ball shows its own canyons, craters, peaks and seas where they are, and cities shine on the night side in their owner's colour, more as they grow; moons in planets' skies are cratered, icy, volcanic, cracked or lumpy | Built, passes core tests; drawn by the preview, not yet seen in flight |
| (next) | Voyage, finer planets in the sky (`docs/planet-sky.md`, "Drawn in pixels"): the giant over a moon, and every moon, is a real ball with pixels as fine as nearby blocks', and stands still in the world instead of facing you; crossing the map shows it from another side. Rings are finer too | Built, passes core tests; drawn by the preview, not yet seen in the client |
| (next) | Voyage, the globes joined to the ground (`docs/the-deep.md`, "How it plays"): home and the story's planets show their real land from space, a ship comes down where it was aimed over sea too, a mark on the planet shows that spot on the way in, and the air closes round the ship to hide the change between space and sky | Built, passes core and game tests; drawn by the preview, not yet seen in flight |
| (next) | Civilization, playing for the crowd (`docs/preaching.md`): a vehicle that preaches wins half as much by itself, and a player aboard plays sets of four calls made of the city's own anthem, on the Tribe stage's rhythm game. Stars win citizens at once, less each time that day. From half the Influence bar the city's performer comes out to answer. The crowd's temper can be seen, in place of the hidden coin toss that drove preachers off | Built, passes core and game tests, not yet played |
| next | Voyage: the galaxy's empires. About 25 from the world seed, in eight temperaments, each holding stars it settles and fights over; hailed from the galaxy map at their stars for trade, gifts, jobs, pacts, embassies, stars, alliances with a ship lent to you, demands, war and peace (`docs/empires-and-spice.md`) | Built, passes core and game tests, hail screen and map seen in client screenshots, not yet played |
| next | Voyage: spice, rival empires and the Gloam (`docs/empires-and-spice.md`). Each planet grows a spice; outposts gather it, and an empire's envoy at a Trade Post near each landing zone pays that day's price (dearer rings away, cheaper when glutted). Four empires are befriended with gifts, allied or fought through the relations meter, and ally, fight and take posts from each other each dawn. The Gloam hold the Kiln: their cordon bars the hearth until it is beaten or peace is made | Built, passes core and game tests, not yet played |
| next | Voyage step 3: life on Hush. Four Lithic species from the species generator, the Survey Lens and the Journal's Planets tab, Hush's apex (fight it or calm it with Glow), the Lithic part family and the Waymark | Built, passes core and game tests, not yet played |
| next | Voyage step 3, the other planets: life on Selke (Abyssal parts, apex answers Dance), Scald (Scoria, Flare) and Brumal (Mammoth, Call). Each family has a part that covers its planet's hazard, and vanilla mobs no longer spawn there | Built, passes core and game tests, not yet played |
| next | Voyage's ending, Spore's way (`docs/empires-and-spice.md`, "Earning the last two drives"): Waymarks no longer open the Kiln. The heart of the Gloam's space takes a level 4 drive, whose licence a badge for 25 stars puts on sale at the empires' yards, or an ally gives. The Kindling is put on your ship when the Kiln burns, and the tracker goes on after it. Teams that had opened the Kiln with marks are given the licence | Built, passes core and game tests, not yet played |
| next | Voyage step 9, the ending: the Kiln opens at the centre of the galaxy map when your team holds the Waymarks' marks. The Keeper asks for all four displays or a fight, the hearth rekindles the Kiln, and you get the Starseed (a new generation by any water, on any world), a Kiln Fire and the Kindler Lineage mark | Built, passes core and game tests, not yet played |
| next | Planet terrain, regions on the other five planets: Selke (Open Sea, Deeps, Reef Shallows, Storm Isles), Brumal (Tundra, Frozen Sea, Crevasse Fields, Glacier Plateau), Fallow (Waste, Dune Sea, Mesa Country), Verdance (Canopy, Bog, Fungal Hollows, Root Heights) and Loft (Meadow, Stone and High Isles) | Built, passes core and game tests, not yet played |
| next | Planet terrain, regions: Hush and Scald each have four regions that lie on their own shapes (Hush: Dust Plains, Calcite Highlands, Spire Reaches, Basin Floors; Scald: Ash Wastes, Ash Tables, Lava Basins, Cinder Slopes), each with its own ground, fog and sky. A planet's species are the same in every region | Built, passes core and game tests, not yet played |
| next | Planet terrain, stamp materials: each terrain stamp is made of its own blocks (Hush's dark crater floors and pale rims, white spires; Scald's lava-filled volcano bowls and obsidian rims; Brumal's blue-ice cliffs; Fallow's terracotta mesas and cracked river beds; Verdance's flooded sinkholes) | Built, passes core and game tests, not yet played |
| next | Planet terrain, step 1 (`docs/planet-terrain-plan.md`): Hush, Selke, Scald, Brumal, Fallow and Verdance each have ground of their own and no longer share the home world's hills. A stamp engine lays designed shapes from each planet's terrain script: Hush has impact basins, craters, rilles and spire fields; Scald volcanoes and lava channels; Selke cone islands, reefs and sea stacks; Brumal glacier plateaus and crevasses; Fallow mesas, dry rivers and dunes; Verdance root domes and sinkholes. Every landing zone and Waymark stands on a level pad. Scald now has ores and carved caves | Built, passes core and game tests, not yet played |
| next | Voyage step 8, the outer planets: life on Verdance (Mycel parts, apex asks for Glow and Flare) and Loft (Aerial parts, Dance and Call). Fallow has no life and no apex: its Waymark wakes when the land round your outpost there is Living. Seven planets now have a Waymark, so the Kiln asks for five | Built, passes core and game tests, not yet played |
| (next) | Civilization, town people (`docs/jobs.md`): crews by share with a befriended leader, an order wheel for each crew, name tags over your friends, and a Citizens page with friends as cards and families by House | Built, passes crew, core and game tests, looked at in the real client |
| (next) | Civilization, crew goals and specialities (`docs/jobs.md`): one crew a day can have a goal for 1 Cheer and a better next day, and ten goals met under a leader earn it one of two specialities | Built, passes crew and game tests, not yet played |
| (next) | Civilization, trade by body (`docs/city-prices.md`, "Whose body"): cities buy, sell and make goods by what their people eat, wear and do, beef and porkchops are traded, a town's Workers grow a good on their bodies, caravans are as good as the bodies that walk with them, hunters pay a little more among plant eaters, and spice posts lean to what comes from unlike worlds | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, home markets (`docs/doors.md`): wing people's cities have a Roost market up a tower of perches and burrowers' a Burrow market under a mound, without the toll that then costs a tenth in their streets; a caravan's cart shows how much it carries | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, peoples, step 1 (`docs/peoples.md`): a rival city's people are its wild species, grown up. Its body says how they live, what they respect, when they are awake and what they like, on the Atlas and the city's sheet. Trade, battles, how far their parties see and what they ask go by it | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, peoples, lords and politics, first half (`docs/peoples.md`, "The food chain"): who could prey on whom moves Standing and alliances, a people's way of life decides who begins a war and how long it lasts, a talk with a ruler or lord opens with a display, and a gift of their favourite food counts double | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, peoples, step 7 (`docs/battle-ai.md`, "Bodies, ground and hour"): on a battlefield each people fights best in its own hours and on ground that suits its body, and holds and breaks in its own way. The talk before a battle says all three | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, peoples, step 10, the troops (`docs/battle-ai.md`, "Fliers, diggers and swimmers", and `docs/sieges.md`, "Over the wall and under it"): three new lines of troops for bodies with wings, digging claws or fins. On a battlefield fliers cross over a line and diggers under it, and at a siege over and under the wall, where each people has its own answer: nets, roofs or winged guards. A player's own wings open at an assault too | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, peoples, hunger in a siege (`docs/sieges.md`, "What it eats"): grazers hold out long on pasture inside their walls, meat-eaters run out fast, and burrowers are fed by a tunnel until somebody who digs finds it. A people of the night sallies in the dark. In an assault each side keeps or loses heart as its people does | Built, passes core and game tests, not yet seen in the client |
| (next) | Creature, pillagers as a people (`docs/pillagers.md`): patrols and outposts hunt a small body, hold back from a big one and respect whoever beats their captain alone. Friends of villagers are Wary to them at best. Raids stay Minecraft's | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, scouting by senses (`docs/scouting.md`): what a party sees, hears, smells and reads comes from the bodies in it. Keen and night eyes see further, ears hear who nobody sees, a nose follows scent in the dark, heat shows who is near at night. Small or hidden bodies are noticed later, and a night people's lords see further by night | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, asks for what a people can't do (`docs/city-missions.md`): a rival city asks for a thing from where its people's body can't go, for one of theirs who is lost, or to be rid of a hunter. Each can be done by any body and three ways, and the first time teaches a step to one of that people's parts | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, championships by people (`docs/championships.md`, "The contest"): a city holds its championship at what its people respect: a stand in a ring, a bout that goes on longer, or a race through the air or the sea. The champion learns from their bodies, and a lord met on the road can be challenged at their people's contest | Built, passes core and game tests, not yet seen in the client |
| (next) | Creature, what villagers ask (`docs/villagers.md`, "What they ask"): Minecraft's villagers ask at their bell for what hands alone can't do: a night's watch, a thing from the deep or the dark, a parcel for the next villagers, or a lost one brought home. Any body can do each, for emeralds, standing and steps to the Grasping arms | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, crowds that talk (`docs/city-sheet.md`): a rival city's people tell true things about it, three a day make its numbers known, and a few may ask to come home with you | Built, passes core and game tests, not yet played |
| (next) | Civilization, complete wards (`docs/planner.md`): a ward with all four plots finished and suited gets a name, a sign and a help by its purpose | Built, passes core and game tests, not yet played |
| (next) | Civilization, bodies and classes in championships (`docs/championships.md`, "What a body is worth" and "Classes"): a fighter's own health, attack and defence shape what their grade gives them, armour braces in the ring, and each championship is for light, middle or heavy bodies. A player with a heavier one may enter at a cost | Built, passes core and game tests, not yet seen in the client. Packs and herds win fewer of their own contests than they should |
| (next) | Civilization, heroes and guests in championships (`docs/championships.md`, "A hero in your place" and "Guests"): a hero beside you can enter in your place while you watch and bet, and each choice says how that body suits the contest. Other players' creatures come as guests, and their owners hear how they did | Built, passes core and game tests, not yet seen in the client |
| (next) | Civilization, newcomers (`docs/townsfolk.md`): people come to live in empty Houses by themselves, more to a happy town with comfortable Houses; five days at a job make them skilled, and a level 3 building helps its own kind of work. In place of families that were bought | Built, passes core and game tests, not yet seen in the client |
| (next) | Sound, voices, fights and places (`docs/ambience.md`): new voices for all seven land mouths with their own hurt, death and happy sounds, a bite for each mouth, blows that sound like claws, shells and bone, and background sound for 17 kinds of place with far-off animals | Built, passes core and game tests, not yet heard in the game |
| (next) | Vehicles and ships built around the body inside (`docs/vehicles.md`, `docs/shipyard.md`): seats and cockpits in sizes, with your creature and a Worker in them while you build; a bad fit turns slower and never stops you. Spare arms work more stations, sharp eyes and echo sense show more on a ship's map, a kin can pull a cart in a harness, and gliders, swimmers and diggers get out of a wreck their own way. Each people's carts, boats and ships follow its body | Built, passes core and game tests, not yet seen in the game |

Later stages get version numbers when they start.

## The creature stage, release by release

Each release is sized to be about one focused piece of work. If one grows past its list, it is split, not
stretched.

### Checkpoint A: first real play test (before 0.8.1)

Nothing since 0.5.0 has been played for more than a few minutes, and the balance numbers come from a simulation
with an assumed play pattern. The owner plays a new survival world on 0.8.0 for two to three hours and notes:

- DNA earned by the end of hour 1 and hour 2, and how many parts were affordable.
- Whether the editor screen works end to end: add, move, paint, save, cost shown correctly.
- A first befriend through social stance: was it clear what to press, and how long did it take?
- One fight with each of Lunge, Roar and Dash, and one fight using a sword or axe.
- Walking a tall body (2.5 blocks) through a door and a 2-high tunnel, and a tiny body up stairs.
- Sleeping, a boat, a minecart, swimming, a shield and a bow as a creature.
- Anything that felt confusing, slow or unfair.

### 0.8.1: tuning, part costs and a full balance model

No new systems. This release makes the numbers honest.

- **Fix what Checkpoint A found.**
- **Complete the DNA-per-hour model** (`DnaPerHourSim`). It currently leaves out impressing, the 20 DNA
  new-species bonus (up to three species per new biome) and gifts. Add them, and add the later sources
  (alphas, apex, migration, raids) as each one is built. The target stays 400 to 700 DNA an hour from all
  sources together.
- **Raise part costs.** All 34 parts cost 1,255 DNA today against 4,000 lifetime DNA at level 5, so DNA piles up
  from about hour 3. Target: all parts together cost about 2,000, and a full 100-complexity body costs about
  500 to 700. Keep the cheapest parts at 5 to 15 so starter DNA (100) still buys one or two. Raise fossil,
  biome-native and strong late parts the most. The price check in the core tests moves from 2.5 to 5.5 DNA per
  complexity point to whatever range the new prices give.
- **Count vanilla gear in combat numbers.** Body attack adds on top of a held weapon and body defence on top of
  armour. Balance wild creatures against a player in iron, and the apex against a player in diamond. The core
  `hitsToKill` helper takes a weapon and an armour value.
- **Decide the body height cap** from the play test (see Decisions for the owner).
- **Rename** `core/companion` to match what it holds now (player and pack rules). Rename only, no behaviour change.

**Checkpoint B (30 to 60 minutes):** a fresh world on 0.8.1. Hour-1 DNA is inside 400 to 700, there is always a
part worth saving for, and a sword fight against a same-tier wild creature takes 3 to 6 hits.

### 0.9.0: Nest, teams and journal

The foundation the rest of the creature stage and every later stage stand on.

- **Nest block entity.** The Nest is a plain block today. It gains:
  - An owner (the player who hatched there) and access for the owner's team.
  - A food store with ordinary inventory slots, so hoppers work.
  - A herd: befriended creatures beyond your pack slots live at the Nest instead of being refused. Capacity
    starts at 4 and is the cap on how many a Nest holds.
  - Swapping pack members with the herd at the Nest.
  - Upgrades for herd capacity and food slots, paid in DNA plus vanilla materials. This is the second DNA sink.
  - Old Nests in existing worlds keep working and take their first user as owner.
- **Teams without commands.** Primordia keeps its own teams in world saved data.
  - A crafted item invites another player when used on them, and they accept the same way.
  - A team screen on a key lists members with their level and state, and has a leave button.
  - Co-op revive, shared team DNA and pack defence read Primordia teams. A server config lets admins mirror
    vanilla scoreboard teams instead.
  - Team size has a server cap (default 8).
- **Rules for groups**, which were never written down:
  - A teammate's matching display adds to the same Impress encounter. The creature joins the player who
    started it.
  - A hit from anyone ends the encounter. Only the player who hit loses reputation.
  - A wild creature reacts to each player by that player's own reputation.
  - Pack members defend any teammate.
- **Journal.** A craftable book, also given on first hatch, with short pages for the Nest, the editor, diet,
  abilities, social stance and the pack. There are now six keys to learn and no tutorial.

**Checkpoint C (about an hour, needs a second player or a second client):** form a team with the item, revive
each other, impress one creature together, fill the pack and send extras to the Nest, feed the Nest with a
hopper, and have a new player read only the journal and befriend a creature within five minutes.

### 0.10.0: the creature-stage goal

- **Alphas.** Each wild herd of three or more has one alpha: 1.25 times the size and health, one extra part
  from its biome's fossil list, slower to impress. Defeating or impressing an alpha gives a Genetic Sample of
  that part the first time for each species, and a 25% chance after that, so alphas do not replace fossils.
- **Play style.** Counters for social acts and predator acts (wild creatures only) give a result at stage end:
  Kindred, Adaptive or Hunter, each with one extra ability (Lullaby Call, Rally Cry, Dread Roar). The status
  screen shows progress.
- **One apex creature.** The badlands apex with its charge, in a generated lair, found by a lair map from
  fossils at level 3. A fixed design from `data/primordia/apex/`. Health and damage come from the gear-aware
  model, aiming at a 60 to 120 second fight for a level-4 player in diamond with a pack. Calming it needs
  Allied standing with a species of its biome. The reward is once per player.
- **Stage completion.** Level 5 and one apex dealt with, by either route. The status screen shows "Ready to
  found a tribe". Nothing is forced, and the creature stage stays playable.
- The other four apexes (jungle, snowy peaks, deep dark, deep ocean) are content added one at a time after
  0.12.0. They are not needed to finish the stage.

**Checkpoint D (one to two hours, from a prepared level-3 save):** find and deal with an alpha by each route,
follow a lair map, fight the apex once in iron and once in diamond, and try calming it.

### 0.11.0: Nest migration and raids

Both need the 0.9.0 Nest.

- **Migration.** On reaching levels 2, 3 and 4 you get a Migration Scent, a compass to a site 300 to 600 blocks
  away in a biome that fits your diet. Arrive with half your pack and place a Nest there within three days for
  DNA and more herd capacity. Ignoring it costs nothing. The old Nest stays where it is as a second Nest, so a
  base built around it is not abandoned. Only one Nest is your respawn point at a time.
- **Raids.** From level 2, a 10% chance each night, never two nights running, only while the Nest's owner is
  online and within 128 blocks. Raiders come from a species you have Wary or Hostile standing with, are
  announced 30 seconds ahead, and take one stack from the food store if they reach the Nest. No block damage.
  Impressing the leader ends the raid. Allied species nearby help. Server config can turn raids off.
- Both go into the DNA model before their rewards are final.

**Checkpoint E (about an hour):** one migration from start to finish, one raid defended by fighting and one
ended by impressing.

### 0.12.0: long-play balance pass

- The owner, or the owner and a friend, plays a new world to stage completion. The target is 8 to 10 hours, a
  new level every 1 to 3 hours, and hunting and impressing within 20% of each other.
- Tune from that run. No new systems.
- Done ahead of the run, in 0.11.1 (model side only): migration DNA cut from 100/150/200 to 50/75/100, which
  removes the spikes in hours 2, 3 and 5 (herd capacity stays the real reward). Level thresholds moved to
  500 / 1,350 / 2,950 / 4,950 so the model reaches levels at 0.7, 2.0, 4.6 and 8.0 hours. The route check now
  counts the sample a kill can drop, and the impress multiplier went from 3 to 4 to keep the two routes level
  (ratio 1.0). The model now checks every one of 12 hours stays between 400 and 700 DNA (lowest 540, highest
  699). The last level gap is 3.4 hours, a little over "1 to 3"; the run decides whether that matters.
- Check the "no frustration" list for wild creatures: readable wind-ups, one hook per part.
  Wind-ups done in 0.11.6: a wild creature growls and shows angry puffs for 0.4 s before each strike, and misses
  if you step back in time. Tamed pack members still strike at once.
  One hook per part, done in 0.11.7: quills prick whoever hits them, a tail club swipes attackers behind it, jumper
  legs crouch and pounce from 4 to 9 blocks, and glowing eyes spot you from further at night (and give a player
  night vision in the dark). Other parts' hooks are their stats and existing abilities.

**Checkpoint F:** the run above. When it passes, the creature stage is signed off and public alpha testing can
start.

## Balance targets

These are targets for tuning. The model in the core tests checks them, and the checkpoints confirm them.

- **Income:** 400 to 750 DNA an hour from all sources together (Daily Instincts included since 0.18), falling
  slowly as new biomes run out.
- **Where it comes from (0.18):** firsts, not repeats. Kills, meals and repeat impresses stay under a quarter of
  the DNA; the study ladder (five firsts per species), new biomes and Daily Instincts carry the stage.
- **Levels:** level 2 at about 45 minutes, level 3 at 2 hours, level 4 at 4.5 hours, level 5 at 8 hours.
- **Spending:** all parts about 2,000 DNA, a full body 500 to 700, Nest upgrades and later the Totem on top.
  Re-editing charges only for parts you add.
- **Routes:** allying and dominating a species pay within a ratio of 0.8 to 1.25 a minute. A focused pacifist
  and a focused hunter both take 5+ hours to level 5 and land within an hour of each other (0.17.5 let a
  pacifist reach level 5 in about 3 hours on 150 DNA bonds).
- **Fights:** a same-tier wild creature takes 3 to 6 hits with tier-appropriate gear, and a same-tier carnivore
  takes 8 to 12 hits to defeat the player. No single hit takes more than 40% of the player's health.
- **Wild creature strength** comes from the biome's tier, not from the nearest player's stage.
- **Farming:** a mob farm earns under 20 DNA an hour (0.18). Fossil parts take about 9 hours to collect.
- **Health:** the player cap stays at 60 half-hearts unless the complexity decision below changes it.

### Known balance issue: part size is free (noted 0.16.0)

Sky found in play that making a part bigger in the editor raises its stats but costs no DNA or complexity. The code
confirms it: `StatCalculator.profile` multiplies each part's stats by its scale (0.5 to 1.5), while complexity and
`editCost` ignore scale. So every part at 1.5x gives up to 50% more stats for free. In Spore, part size was cosmetic
and stats came only from the part itself. **Fixed in 0.16.2:** size is cosmetic, as in Spore. The same release
re-priced every non-starter part at about 15 DNA and 2.2 complexity per stat point (abilities counted by worth,
glide highest), and removing a part refunds its price up to the DNA spent on that body (Spore gives a full refund
for parts sold off a creature).

## 0.13.0: look and editor foundation

The owner finds the creatures ugly and the editor basic, and the editor is the mod's main hook. This comes
before any new stage, because every later stage adds parts and reuses the editor, and a new part format after
that would mean redoing them all.

Scope for 0.13.0:

1. An art bible and three or four reference parts, so every part follows the same shape language. Quality
   target: Book of Dragons, which reads as a designed creature and as Minecraft at once.
2. The part format: each part a small Blockbench bone group (Bedrock geometry JSON, read by our own loader),
   snapped to sockets on the procedural body. The existing 34 parts move to it.
3. Editor picking and dragging: point at a part to select it, drag it over the body surface, symmetry on by
   default, undo and redo.
   Done early in 0.11.2 on the current box parts, along with resize handles and scroll, a spine stretch from
   either end, per-section body thickness by scroll, and a test pen (walk the draft with W/A/S/D and Space).
   Visuals stay plain until the UI sprite kit lands.

Later, in this order, fitted between stages: grayscale part textures recoloured by the genome's paint,
generated body patterns, joint caps and tapering, per-part animation clips, part handles and spine dragging,
a parts palette with icons and unlock hints, live stat preview, paint tab, test pen, level of detail for far
creatures. Still to do for the body: the rest of your body when you look down in first person, armour trims,
elytra and capes.

Details are in the creatures and editor research doc.

## Later stages (brief)

The full design is in the later evolution stages doc. Only the order and the corrections are here. Detailed
planning goes one stage ahead and no further.

1. **Tribe foundations.** Totem, the player as chief, pack and herd members becoming the tribe, food, roles,
   three hut templates. It comes first because it proves the species record everything later depends on.
   It also needs, and must build:
   - A claim and protection system for the Totem area. Protected homes and "do not build over player-built
     blocks" both depend on it.
   - Its own small raid manager. Vanilla raids are tied to raider mobs and village centres and cannot be
     reused. Hostile creatures count as enemies so iron golems still defend villages.
   - Orders through the Bone Whistle. There is no radial menu.
2. **Tribe world.** Wild tribes, trade and raids, the Outfit Editor. Befriending a tribe reuses the Impress
   encounter, not a rhythm prompt.
3. **Tide Pool: built (Tide Pool PRs 1 to 5), ahead of Tribe at the owner's request (15 Dec).** It is optional
   and takes 12 to 16 minutes. It starts from a choice at a crafted Nest with water nearby. A Spawnling keeps its
   inventory and hunger, but its gear does nothing, and it respawns in the pool by its Nest. How it plays, the
   numbers and how it shares the world with other stages: docs/tide-pool.md. Not yet played in a real client.
4. **Civilization** and **Voyage** are a vision, not a schedule. Each holds several large systems (citizens
   who build, a vehicle editor, rival towns, planets, terraforming), and the milestones in the design doc are
   much bigger than they say. Each gets a cut-down first version when its turn comes, for example prefab
   buildings before a building editor. Rival towns and trade routes are simulated as saved data, because they
   sit far outside loaded chunks.

Settled for all stages: one jar built from modules, each player moves through stages on their own, the final
stage is called Voyage, and it has a hand-tuned set of 6 to 10 planets.

## Decisions for the owner

Each has a recommendation, and the plan above assumes it.

1. **Body height cap.** Settled: players got stuck at doors and ladders, so a player's hitbox is never bigger than
   a human's (0.6 by 1.8). Bodies are still drawn, and still fight, up to 2.5 blocks tall.
2. **Should levels change your body?** Today stats come only from parts under a fixed complexity cap of 100, so
   a level-5 body is no stronger than a level-2 body with the same parts. Recommended: keep the cap at 100 for
   now and revisit at Checkpoint F. Raising the cap with level is the alternative, and it would weaken bodies in
   existing saves.
3. **New-species bonus.** With three species per biome, 20 DNA each is a large reward for exploring.
   Recommended: keep it and let the full model in 0.8.1 set the number.
4. **Tide Pool after Tribe.** Settled: the owner asked for the Tide Pool first, and it is built.

## Decided, not started

Agreed with the owner, and to be built only when they say so.

- **A Peaceful town in the conquest can lose places too** (decided 29 Dec 2026). Today a town set Peaceful can go for the conquest and
  take places, while rivals spare it unless it wronged them (`RivalMinds`, `TownSides`), so it never loses one. That makes Peaceful the
  safest way to conquer. How it loses them is still to be designed. See `docs/town-wars.md`.
- **Creatures glide as you do** (decided 30 Dec 2026: "lets put that into the plans, not for now"). Winged creatures glide on purpose
  today, but by an older, simpler rule: a push towards a spot and a fixed slow fall (`CreatureMoves.glideTick`, `CompanionRules.GLIDE_MAX_FALL`).
  They have none of the player's flight (`WingRules`, `docs/gliding.md`): no speed out of a dive, no height out of speed, no three wingbeats.
  - *When they glide now:* wild fliers between perches, when hurt or scared, along cave roofs and over Nether lava (`GliderGoal`, `RoofGoal`). Any
    winged hunter leaps off a ledge at prey 6 to 20 blocks off and 2 or more lower. The pack flies beside its gliding owner, and leaps off a ledge to one
    below. Nest kin, tribe and city creatures have only the hunting leap.
  - *What is missing:* nobody flees off a cliff, and no hunter flies up to its prey.
  - *Proposed order:* (1) wild creatures and the pack fly by `WingRules`, with a pilot that picks where to look and when to beat; (2) they slow
    down and land on a spot; (3) one that flees leaps off a ledge when there is one; (4) hunters climb and swoop; (5) perhaps kin, tribes and
    cities. Slower wings must still keep up with their owner in a glide, as they do now.
  - *Left alone:* apexes. Highwing's dive (`ApexRush`) and the Ribwalker's gliding leaps are what their fights are balanced around.
  - *Tests to keep green:* `WingsGameTests`, the glider and roof tests in `WildSpawnGameTests` and `CaveLifeGameTests`, and `wingedHunterGlidesOffALedge`.
    Not tested yet: the Nether circling, flights set off by fright, and the pack's leap in a world.

## Unplanned ideas

Kept so they are not lost. None is scheduled.

- From the similar-mods research, written when the creature was a companion, so each needs rethinking for the
  pack: bond levels with pack members, an item that carries a pack member
  between dimensions, growth stages for hatched creatures.
- A fossil revival machine that turns fossils and samples into rare parts.
- Breeding and mutations. This needs a design for what breeding means when you are the creature.
- Creature export as a blueprint item, and a server gallery of designs.
- Details from Spore's code (30 Dec 2026). Sky doesn't want these built for now, and none is decided. The full list of 28, with
  how each differs from ours: https://claude.ai/artifact/H5gVRtxdtAahh4gj2Ua98X
  - Feet that tip and bend, and bodies that lean as they start, stop and turn. Built but not merged: draft PR #1265.
  - Young that hide behind a fighting parent and cheer when it is winning; play-fights near home; a lone creature that calls for its herd.
  - Creatures in front of the third-person camera that fade; a spark that jumps from one victim to the next; an audience that scores the music.

## Design docs

| Doc | Use it for | Out of date in it |
| --- | --- | --- |
| Later evolution stages design, https://claude.ai/artifact/QbET4B3XxRgXYfAcUPCu4N | Stage designs and multiplayer rules | Version numbers for M6 to M14, milestone sizes, the stage order, "reach follows scale", the radial menu, vanilla raids, the rhythm prompt, the first-join choice screen, scaling to the nearest player's stage |
| Creature stage specs, https://claude.ai/artifact/1JovrmG5uigWBqAFZH1ihw | Impress, reputation, levels, alphas, apex, migration, raids, play style | The daily kill rule, part cost and health tables, apex health of 200, alphas always dropping a sample, five apexes in one release, the old Nest dropping on migration |
| Spore mechanics, https://claude.ai/artifact/VEEPRZCQadL7JKSZPv2bVe | What to keep and fix from the source game | Companion slots from a cunning stat |
| Similar mods, https://claude.ai/artifact/M1sw9GoLgDoAiLsUNXWB3q | Player bodies, armour, first person, pitfalls | The "ideas mapped to the roadmap" table assumes a companion |
| Creatures and editor, https://claude.ai/artifact/91BjhH8miJgbqowS5JFJC9 | Art pipeline and editor techniques | Its priority order, replaced by 0.13.0 above |
| Scouting, `docs/scouting.md` | What a party notices and reads by the senses of its bodies, and who notices it | |
| What cities ask, `docs/city-missions.md` | What a city's governor and a town's own citizens ask, what each pays and how it ends | |
| Peoples, `docs/peoples.md` | What a city's people are like by their species' body, and where it is shown | |
