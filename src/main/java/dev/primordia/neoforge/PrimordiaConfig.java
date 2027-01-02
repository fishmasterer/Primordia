package dev.primordia.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings (config/primordia-server.toml; a copy in a world's serverconfig folder overrides it for that world). All default to peaceful co-op. */
public final class PrimordiaConfig {
    private PrimordiaConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<dev.primordia.core.team.Hostility> HOSTILITY;
    public static final ModConfigSpec.BooleanValue CREATURE_PVP;
    public static final ModConfigSpec.BooleanValue TEAM_SHARED_DNA;
    public static final ModConfigSpec.IntValue MAX_PACK;
    public static final ModConfigSpec.BooleanValue SCOREBOARD_TEAMS;
    public static final ModConfigSpec.IntValue MAX_TEAM_SIZE;
    public static final ModConfigSpec.IntValue DOWNED_SECONDS;
    public static final ModConfigSpec.DoubleValue WILD_PLAYER_DESIGNS;
    public static final ModConfigSpec.IntValue FIELD_PLACES;
    public static final ModConfigSpec.IntValue ARENAS;
    public static final ModConfigSpec.IntValue COLOSSEUMS;
    public static final ModConfigSpec.BooleanValue CHAMPIONSHIP_GUESTS;
    public static final ModConfigSpec.DoubleValue WILD_DENSITY;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> WILD_BUCKET_ODDS;
    public static final ModConfigSpec.BooleanValue ROAMING_GIANTS;
    public static final ModConfigSpec.BooleanValue NEW_GENERATIONS;
    public static final ModConfigSpec.BooleanValue RAIDS, OLD_BONES;
    public static final ModConfigSpec.BooleanValue BOARDING;
    public static final ModConfigSpec.IntValue BOARDINGS;
    public static final ModConfigSpec.IntValue PERSONAL_VEHICLES;
    public static final ModConfigSpec.BooleanValue RIVALS;
    public static final ModConfigSpec.BooleanValue EARLY_PEOPLES, VILLAGES, START_VALLEY;
    public static final ModConfigSpec.BooleanValue ALLIANCES;
    public static final ModConfigSpec.BooleanValue RIVAL_CITY_BUILDS;
    public static final ModConfigSpec.BooleanValue CITY_DEALINGS, CITY_OFFERS;
    /** Earthworks crews and rival cities pave roads (docs/roads.md). */
    public static final ModConfigSpec.BooleanValue ROADS;
    public static final ModConfigSpec.BooleanValue WILD_VANILLA_LIFE, CAVE_GARDENS_IN_OLD_LAND, REEFS, MONSTERS_READ_BODIES, VILLAGERS_READ_BODIES, PILLAGERS_READ_BODIES;
    public static final ModConfigSpec.BooleanValue TOWN_SHAPING;
    public static final ModConfigSpec.BooleanValue GRAND_ACTS;
    public static final ModConfigSpec.BooleanValue LAND_CLAIMS;
    public static final ModConfigSpec.BooleanValue TOWN_WAR;
    public static final ModConfigSpec.BooleanValue TOWN_MOODS;
    public static final ModConfigSpec.BooleanValue PREACHING, TUNNEL_BORING, VEHICLE_PENS, VEHICLE_FARMING, VEHICLE_SAWS, VEHICLE_TRAWLING, VEHICLE_PAVING, VEHICLE_BUNKS, VEHICLE_LIMITS, VEHICLE_ORDERS, VEHICLE_MENDING;
    public static final ModConfigSpec.BooleanValue WELLSPRING_STORES, RIVAL_AIMS, RIVAL_ROADS, ROAMING_PARTIES, REALM_WARS, LEADERS_FALL, TOWN_WARS, TOWNS_TAKEN, CONQUEST, JOIN_BATTLES;
    public static final ModConfigSpec.BooleanValue TOWN_LOOKS;
    public static final ModConfigSpec.BooleanValue BUILDING_LEVELS;
    public static final ModConfigSpec.IntValue GALAXY_SIZE, GALAXY_REACH;
    public static final ModConfigSpec.IntValue OPEN_PLANETS;
    public static final ModConfigSpec.BooleanValue PLANET_PEOPLES;
    public static final ModConfigSpec.BooleanValue PEOPLES_REACH_SPACE;
    public static final ModConfigSpec.DoubleValue PEOPLE_SHARE;
    public static final ModConfigSpec.BooleanValue UPGRADE_SAVED_PLANETS;
    public static final ModConfigSpec.BooleanValue PLANET_HAZARDS;
    public static final ModConfigSpec.BooleanValue PLANET_WEATHER;
    public static final ModConfigSpec.IntValue DRY_DOCK_SECONDS;
    public static final ModConfigSpec.IntValue EMERALDS_A_DAY;
    public static final ModConfigSpec.BooleanValue SPACE_FLIGHT;
    public static final ModConfigSpec.BooleanValue COLONY_FULL_STAKES;
    public static final ModConfigSpec.BooleanValue SHIP_WEAPONS_BREAK_BLOCKS;
    public static final ModConfigSpec.BooleanValue SHIP_LIFTS_VILLAGERS;
    public static final ModConfigSpec.BooleanValue RELAXED_FIGHTS;
    public static final ModConfigSpec.BooleanValue CAMP_LOOK;
    public static final ModConfigSpec.BooleanValue ELEMENTS, RELAXED_ELEMENTS;
    public static final ModConfigSpec.BooleanValue SHIP_SCULPTING;
    public static final ModConfigSpec.BooleanValue WORLD_BREAKER;
    public static final ModConfigSpec.BooleanValue SHIP_FAR_LAND;
    public static final ModConfigSpec.BooleanValue WILD_EVENTS;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_NIGHT_LURKER;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_TIDEMAW;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_STARFALL;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_VISITORS;
    public static final ModConfigSpec.BooleanValue TIDE_POOL_BOSS;
    public static final ModConfigSpec.BooleanValue CLUE_HUNTS;
    public static final ModConfigSpec.BooleanValue CLUE_HELP;
    public static final ModConfigSpec.BooleanValue SHARED_SHELF;
    /** Whether towns may build what flies. */
    public static final ModConfigSpec.BooleanValue CIV_AIR;
    /** Whether a hero who is knocked out may die of it. */
    public static final ModConfigSpec.BooleanValue HERO_DEATH;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_RAIN_STORM;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_CREATURE_ATTACK;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_SUMMON_HELP;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_TRIBE_RAID;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_NIGHT_PROWLERS;
    public static final ModConfigSpec.BooleanValue WILD_EVENT_FOOD_THIEF;
    public static final ModConfigSpec.BooleanValue CHIEF_POWERS;
    public static final ModConfigSpec.EnumValue<dev.primordia.core.tribe.RivalRaidRules.Level> TRIBE_RAID_LEVEL;
    public static final ModConfigSpec.EnumValue<dev.primordia.core.wild.events.RainStormRules.Setting> WILD_EVENTS_WEATHER;

    public static final ModConfigSpec.BooleanValue TOWN_ANTHEMS, POSTCARDS;
    public static final ModConfigSpec.BooleanValue CITY_MISSIONS;
    public static final ModConfigSpec.BooleanValue TOWN_SCENES, TOWN_NEWCOMERS;
    public static final ModConfigSpec.IntValue TOWN_NEWCOMERS_MOST;
    public static final ModConfigSpec.EnumValue<dev.primordia.core.civ.CivDifficulty.Setting> CIV_DIFFICULTY;
    public static final ModConfigSpec.DoubleValue LEARNING_SPEED;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        HOSTILITY = b.comment("How hostile players may be to each other. One setting for the mod's two fighting switches:",
                "CO_OP: nobody can hurt another player's pack, Nest or eggs, and towns can't go to war.",
                "RIVALS: pack creatures may attack other players and their creatures. Towns compete without war.",
                "WAR: as RIVALS, and Open towns may declare war and besiege each other.",
                "Players, ships, colonies and monoliths can only be hurt by another player if pvp is also true in server.properties.")
                .defineEnum("hostility", dev.primordia.core.team.Hostility.CO_OP);
        CREATURE_PVP = b.comment("Let pack creatures attack other players and their creatures.",
                "Kept so older configs still work: prefer hostility. True here turns it on whatever hostility says.").define("creaturePvp", false);
        TEAM_SHARED_DNA = b.comment("Split DNA a player earns evenly with their online teammates.")
                .define("teamSharedDna", false);
        MAX_PACK = b.comment("Most befriended creatures that can follow one player (your evolution level allows 2 to 5).").defineInRange("maxPack", 5, 0, 12);
        SCOREBOARD_TEAMS = b.comment("Use vanilla scoreboard teams (/team) instead of Primordia's own teams, formed with a handshake.",
                "Co-op revive, shared DNA, Nest access and pack defence then follow the scoreboard.").define("scoreboardTeams", false);
        MAX_TEAM_SIZE = b.comment("Most players on one Primordia team.").defineInRange("maxTeamSize", 8, 2, 64);
        LEARNING_SPEED = b.comment("How fast players and their heroes learn skills and gain levels: 1 is normal, 2 is twice as fast.").defineInRange("learningSpeed", 1.0, 0.1, 10.0);
        DOWNED_SECONDS = b.comment("How long a downed player or pack creature waits for a revive. The clock stops while an ally",
                        "stands close, and if it runs out with no enemy near, they get up on their own instead of dying.")
                .defineInRange("downedSeconds", 60, 5, 300);
        WILD_PLAYER_DESIGNS = b.comment("Share of natural wild herds that are players' own designs (species at the creature stage or later).",
                "0 turns it off. At most 0.75, so built-in wild species always remain.")
                // A new name since 0.46: a saved config keeps its old number, and the old default (0.25) was far too many.
                .defineInRange("wildPlayerSpecies", dev.primordia.core.wild.PlayerDesigns.DEFAULT_CHANCE, 0.0, dev.primordia.core.wild.PlayerDesigns.MAX_CHANCE);
        FIELD_PLACES = b.comment("Most troops on one battlefield at once, both armies together. The rest wait, and come in as others fall.",
                        "All battlefields of a server together never hold more than 400.")
                .defineInRange("battlefieldTroops", dev.primordia.core.field.FieldPlaces.USUAL, dev.primordia.core.field.FieldPlaces.LEAST, dev.primordia.core.field.FieldPlaces.MOST);
        ARENAS = b.comment("Most challenges of apexes at once on this server, each in an arena of its own. Others wait their turn.")
                .defineInRange("apexArenas", dev.primordia.core.crown.ArenaRules.USUAL, 1, dev.primordia.core.crown.ArenaRules.MOST);
        COLOSSEUMS = b.comment("Most fights in colosseums at once on this server, each in one of its own. Others wait their turn.")
                .defineInRange("colosseumFights", dev.primordia.core.contest.ColosseumRules.USUAL_FIGHTS, 1, dev.primordia.core.contest.ColosseumRules.MOST_FIGHTS);
        CHAMPIONSHIP_GUESTS = b.comment("Up to two other players' creatures, or designs from the shared shelf if there is nobody to ask, enter each championship as guests.",
                        "The game fights with them, and their owners hear how they did. Off: soldiers keep those places.").define("championshipGuests", true);
        WILD_DENSITY = b.comment("How much wildlife Primordia's spawner keeps around each player: scales the herd caps.",
                "1 is normal, 0 turns wild spawning off, up to 3.").defineInRange("wildDensity", 1.0, 0.0, 3.0);
        WILD_BUCKET_ODDS = b.comment("Chance, in percent, of a new herd coming from each rarity bucket: common, uncommon, rare, very rare.")
                // A new name since 0.46, so that saved configs take the new odds (the old ones were 75, 20, 4.5, 0.5).
                .defineList("wildRarityOdds", java.util.List.of(60.0, 30.0, 8.5, 1.5), () -> 10.0,
                        o -> o instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() <= 100);
        ROAMING_GIANTS = b.comment("Let rare giant creatures roam the overworld near players at evolution level 2 or above.")
                .define("roamingGiants", true);
        TIDE_POOL_BOSS = b.comment("Send the Old One, the Tide Pool's optional boss, past Spawnlings at step 3 and up. Off: it never comes.")
                .define("tidePoolBoss", true);
        NEW_GENERATIONS = b.comment("Let creature-stage players start a new generation at their Nest: hatch again as a Spawnling in",
                "the pool by it, grow up, and crawl back ashore in their own body.").define("newGenerations", true);
        RAIDS = b.comment("Night raids on Nests and tribes (wild packs and hostile rivals). Also off on Peaceful or with doMobSpawning false.")
                .define("raids", true);
        OLD_BONES = b.comment("A player who dies leaves a skeleton that keeps what they carried until they dig it up. Off: it drops, as in the plain game.")
                .define("oldBones", true);
        BOARDING = b.comment("Boarding AI ships that are adrift. Off: an adrift ship only offers terms (cargo for passage).")
                .define("boarding", true);
        BOARDINGS = b.comment("Boardings that can be on at once. Each draws an adrift ship's rooms in a plot of its own until it ends.")
                .defineInRange("boardings", 4, 1, 64);
        TRIBE_RAID_LEVEL = b.comment("How hard rival tribes raid a camp at night. GENTLE: about one night in five, one raider fewer. NORMAL: about one in three.",
                "FIERCE: one in two, two raiders more. The world's difficulty still adds or takes one raider.")
                .defineEnum("tribeRaidLevel", dev.primordia.core.tribe.RivalRaidRules.Level.NORMAL);
        RIVALS = b.comment("Rival tribes settle near a founded tribe. Off: no new rivals or camps appear.").define("rivals", true);
        EARLY_PEOPLES = b.comment("A world starts with a few peoples of its own: three small tribes and a civilization of two villages, which keep",
                "to themselves until a player's tribe or town settles near them. Placed once, when the server starts, and only on land nobody has explored. Off: none are placed. Needs rivals.")
                .define("earlyPeoples", true);
        VILLAGES = b.comment("Each rival city has two or three tribes of its own round it, which feed it, send it goods and give it recruits, and go with it",
                "when it changes hands. Placed only on land nobody has explored. Off: no more are placed, and cities feed themselves. Needs rivals.")
                .define("villages", true);
        START_VALLEY = b.comment("A new world begins on a ledge over a valley: water, great bones, a herd and a path down, a little before dawn.",
                "Read once, when a world is made. Off: a new world begins where the game puts it.").define("startValley", true);
        ALLIANCES = b.comment("Allied rival tribes send fighters when you are raided, join your raids when you call your team with the Bone Whistle, and call for help.")
                .define("rivalAlliances", true);
        CHIEF_POWERS = b.comment("A tribe's chief has two powers from how they ate in the Tide Pool and played the Creature stage, each once a day",
                "on the order wheel. Off: neither can be used.").define("chiefPowers", true);
        RIVAL_CITY_BUILDS = b.comment("Rival cities are built in the world, levelling ground for their plaza, streets and plots",
                "(never on claimed land or near anyone's builds). Off: no blocks are changed, and new rival cities stay on the Atlas as records only.")
                .define("rivalCityBuilds", true);
        CITY_DEALINGS = b.comment("Towns can deal with a rival city's governor: gifts, words, pacts against another city, paid raids, stopping trade, and tribute",
                "that hostile cities demand (never with raids off or on Peaceful). Off: the governor only talks, and pacts already made do nothing.")
                .define("cityDealings", true);
        CITY_OFFERS = b.comment("Rival cities come to a town by themselves to offer a pact against a city both dislike, or to demand that it stop trading with their enemy.",
                "Needs cityDealings. Off: nothing new is asked, and an offer that waits is dropped.").define("cityOffers", true);
        ROADS = b.comment("Towns' Earthworks crews, and rival cities, pave roads in the world along their trade routes, on natural ground nobody else has claimed.",
                "Off: nobody paves, and no road, bridge or road outpost is built or mended. Roads already laid stay.").define("roads", true);
        TOWN_SHAPING = b.comment("Let a town with a Shaper's Hall order its Earthworks crew to level, raise, lower or smooth ground on its own claimed land, once a day.",
                "Off: no new orders, and those under way wait. Road tunnels go by the roads setting.").define("townShaping", true);
        GRAND_ACTS = b.comment("Let a town call grand acts at its Unity Spire: strikes in its own sieges, a calm at home, a push for trade, and, once ever and by a vote of",
                "the members online, one that takes every city on its Atlas that nobody holds. A city another town holds can only be struck in a war for it (townWar).",
                "Off: none can be called, and one that waits for a siege is paid back.").define("grandActs", true);
        LAND_CLAIMS = b.comment("Nest and tribe land protects blocks, containers and animals from outsiders, mobs and explosions.")
                .define("landClaims", true);
        TOWN_WAR = b.comment("Let player towns declare war on each other and besiege each other (both towns must be Open, and rivals for a day).",
                "Town Halls, buildings, chests, land and home cities can never be taken. Players can only hurt each other if the server allows PvP.",
                "Off by default: towns then compete by trade, festivals and loyalty only.",
                "Kept so older configs still work: prefer hostility. True here turns it on whatever hostility says.").define("townWar", false);
        TOWN_MOODS = b.comment("Player towns have a mood: what they lack or have sets their daily money and how fast citizens work, and an unhappy",
                "town protests. Off: every town stays content, nothing changes its money or work, and nobody protests.").define("townMoods", true);
        TOWN_NEWCOMERS = b.comment("People come to live in a town's empty Houses by themselves, some every dawn.",
                "Off: a town only grows by the creatures its players bring and hatch.").define("townNewcomers", true);
        TOWN_NEWCOMERS_MOST = b.comment("Nobody else comes once a town has this many citizens. Lower it if a big town runs slowly.").defineInRange("townNewcomersMost", 200, 0, 500);
        TOWN_ANTHEMS = b.comment("Towns can write a tune of their own, which plays when the bell rings, a festival opens or a member comes home, and rival cities have theirs.",
                "Off: none are played or written, and those written are kept.").define("townAnthems", true);
        POSTCARDS = b.comment("Players can turn a picture of their creature into a postcard, for a paper and at most one a minute. Each is a map of its own in the world's data.",
                "Off: no more can be made, and those there are stay.").define("postcards", true);
        CITY_MISSIONS = b.comment("Rival cities ask towns for deliveries, an escort, a festival or a war on a third city, and unhappy citizens ask for what they miss.",
                "Off: nothing new is asked, and missions already taken on wait until it is on again.").define("cityMissions", true);
        TOWN_SCENES = b.comment("Citizens with nothing to do act out small scenes that show how a town, a camp or a city is doing. Off: they only go about their day.").define("townScenes", true);
        CIV_DIFFICULTY = b.comment("How much rival cities pay a town, and how much it gets back for buildings and vehicles it sells: EASY all of it, NORMAL three quarters,",
                "HARD half. It also sets how much they resent a town that holds many cities: a third as much on EASY, half as much again on HARD.",
                "WORLD goes by the world's own difficulty, where peaceful counts as easy.").defineEnum("civDifficulty", dev.primordia.core.civ.CivDifficulty.Setting.WORLD);
        PREACHING = b.comment("Crewed vehicles with a horn, drum, harp or stage win over the citizens of rival cities they are parked by. Player towns are never preached at.",
                "Off: nobody listens, and nobody drifts back either.").define("preaching", true);
        TUNNEL_BORING = b.comment("A vehicle with a bore head digs tunnels wherever its driver could dig by hand: only natural ground, never near anybody else's land or anything built.",
                "Off: bore heads dig nothing. Tunnels already dug stay.").define("tunnelBoring", true);
        VEHICLE_PENS = b.comment("A vehicle with a pen takes up to 4 animals or villagers aboard. Off: none get in. Those aboard can still be let out.").define("vehiclePens", true);
        VEHICLE_FARMING = b.comment("Reapers cut ripe crops and plant them again, and seed drills till and sow, on nobody's land and their owner's. Off: they do nothing.").define("vehicleFarming", true);
        VEHICLE_SAWS = b.comment("A vehicle with a saw fells the tree it drives into, on nobody's land and its owner's. Off: it does nothing.").define("vehicleSaws", true);
        VEHICLE_TRAWLING = b.comment("A boat with a trawl net catches fish as it goes. Off: its net stays empty.").define("vehicleTrawling", true);
        VEHICLE_PAVING = b.comment("A vehicle with a paver lays a road 3 wide from its hold, and planks over gaps of up to 8 blocks, on nobody's land and its owner's. Off: it lays nothing.").define("vehiclePaving", true);
        VEHICLE_BUNKS = b.comment("Riders can sleep through the night in a vehicle's bunk. Off: nobody can. Beds and Nests are as before.").define("vehicleBunks", true);
        VEHICLE_LIMITS = b.comment("A town may have only so many land, sea and air vehicles for each city and house it has (and 2 a city that harvest, unless a data pack says otherwise).",
                "Off: as many as it can pay for.").define("vehicleLimits", true);
        PERSONAL_VEHICLES = b.comment("How many vehicles of their own a player may have, built at a Field Workshop with no town needed. They cost no upkeep, carry no weapons",
                "and don't count for the town's limit. 0: Field Workshops build nothing, and vehicles there are stay.").defineInRange("personalVehicles", 2, 0, 64);
        VEHICLE_MENDING = b.comment("A town's damaged vehicles mend by themselves on its own land and in cities it holds, for nothing, while nobody fights there.",
                "Off: only a refit makes one whole. A knocked-out vehicle always has to be mended at a Workshop.").define("vehicleMending", true);
        VEHICLE_ORDERS = b.comment("Guards crewing a vehicle can be sent places on their own: to a city to preach, trade, attack or defend, or wherever they are shown.",
                "Vehicles on the road or preaching with nobody near keep the chunk they are in loaded while a member of their town is on.",
                "Off: the whistle only has a crew follow, park and work, or climb down.").define("vehicleOrders", true);
        WELLSPRING_STORES = b.comment("A wellspring gives only what a town's vehicles fetch from it, and one a city holds can be bought, had by bribing its guards, or won by preaching.",
                "Off: a Claim Post on a wellspring pays 8 a day by itself, and only beating the guards takes one from a city.").define("wellspringStores", true);
        RIVAL_AIMS = b.comment("Rival cities weigh up whom to raid or send preachers to, keep a nemesis, and like a town less the more cities it holds.",
                "Off: a Martial city raids the weakest neighbour it dislikes, a Devout one holds festivals and a Merchant trades.").define("rivalAims", true);
        RIVAL_ROADS = b.comment("Rival cities' traders, preachers and raiders cross the land in vehicles you can meet and stop, and do what they were sent for when they arrive.",
                "Off: nobody is seen on the way, and it is done at dawn.").define("rivalRoads", true);
        ROAMING_PARTIES = b.comment("Rival cities' lords travel the roads with troops of their own, each for a reason: keeping a road, guarding traders, going after robbers,",
                "standing by a city raiders are coming to, or fetching food and troops. Robbers wait by roads nobody keeps. Ten parties in a world at most.",
                "Off: none set out, and those on the road stay where they are, unseen.").define("roamingParties", true);
        REALM_WARS = b.comment("Rival civilizations go to war with a neighbour when what they could win outweighs what they risk, and make peace when it no longer does.",
                "Their lords then go for each other and raid the other's cities. Off: none begins, and those under way stand still. Needs roamingParties.").define("realmWars", true);
        TOWN_WARS = b.comment("A town of players, with its allies, is a side in those wars: rivals may declare war on it while one of its players is on,",
                "its leader may declare war at a chief's, and rivals raid a town or its cities only in a war. Off: towns stand outside the wars, and are raided as before. Needs realmWars.").define("townWars", true);
        TOWNS_TAKEN = b.comment("In a war a rival ruler may besiege a town of players and hold it: nothing built is touched, but its people can't build there and its own income",
                "goes to the ruler until they retake it, buy it back, make peace, or 20 days played have passed. Off: a ruler at a town only raids it. Needs townWars.").define("townsCanBeTaken", true);
        CONQUEST = b.comment("The leader of a town that has finished its Civilization stage may open the conquest of the world: about 46 more cities and 64 castles",
                "under eight empires, up to 4,500 blocks away, once in a world. Off: nobody can open or join it; one that is open stays as it is.").define("conquest", true);
        JOIN_BATTLES = b.comment("When two rival lords are about to fight and a town is at war with one of them, its players near may fight beside the other:",
                "the two wait half a minute for them, and it is then fought on a battlefield. Off: lords settle it among themselves, as when nobody is near. Needs townWars.").define("joinRivalBattles", true);
        LEADERS_FALL = b.comment("A rival lord or ruler who goes down in battle may die of it, about 1 time in 70, and somebody else then leads their city.",
                "Off: no leader ever dies. Nobody dies of age either way.").define("leadersFallInBattle", true);
        TOWN_LOOKS = b.comment("Citizens raise their town's Hall, pave its square, line its avenues with kerbs, lamps and trees, and rebuild it in the palette",
                "its leader picks; a city that joins a town changes to that town's look, a building a day. Off: none of these change any blocks.").define("townLooks", true);
        BUILDING_LEVELS = b.comment("A town's leader and stewards may raise its buildings to levels 2 and 3 for iron and diamonds. Off: none can be raised;",
                "those already raised keep their level.").define("buildingLevels", true);
        GALAXY_SIZE = b.comment("How many stars the galaxy of a new world has. A world keeps the size it was first opened with.")
                .defineInRange("galaxySize", dev.primordia.core.galaxy.Galaxy.DEFAULT_SIZE, dev.primordia.core.galaxy.Galaxy.MIN_SIZE, dev.primordia.core.galaxy.Galaxy.MAX_SIZE);
        GALAXY_REACH = b.comment("How many stars the galaxy has in all, with those past its core: as many as Spore's unless this says otherwise. 0: only the core.",
                "A world can be given more at any time, older worlds too, and nothing in it moves. It never loses any, so more can't be undone.")
                .defineInRange("galaxyReach", dev.primordia.core.galaxy.Galaxy.SPORE, 0, dev.primordia.core.galaxy.Galaxy.MOST);
        OPEN_PLANETS = b.comment("How many generated planets may be open at once. Each one with players on it costs memory, about 100 MB or more.",
                "6, the usual, lets a server with the memory open more by itself: up to 16 with 4 GB at view distance 10. Any other number is exact.",
                "A landing on one more is refused, and the pilot stays on the map. Planets close by themselves soon after everyone leaves.")
                .defineInRange("openPlanets", dev.primordia.core.galaxy.PlanetRoom.USUAL, 1, 64);
        PLANET_PEOPLES = b.comment("Generated planets may have people: tribes, a city or warring nations. Off: no planet nobody has landed on gets any.")
                .define("planetPeoples", true);
        PEOPLES_REACH_SPACE = b.comment("A planet of warring nations that has come under one of them begins a space program after 20 days somebody was there for. Off: it never does by itself.")
                .define("peoplesReachSpace", true);
        PEOPLE_SHARE = b.comment("How many living generated planets have people, 1 being the usual (about one in four). 2 doubles it, 0.5 halves it.",
                "A planet already landed on keeps its people, and a star already marked on the map as peopled stays marked.")
                .defineInRange("peopleShare", 1.0, 0.0, 4.0);
        UPGRADE_SAVED_PLANETS = b.comment("A planet landed on before planets had people, days, skies and weather of their own is given them the next time it opens, once.",
                "Its ground, hazards and finds never change, and no people settle within 64 blocks of a claim, a colony, an outpost or anything built there.")
                .define("upgradeSavedPlanets", true);
        PLANET_HAZARDS = b.comment("Generated planets may be hot, cold, crushing or dark, not only airless, so the body you bring matters.",
                "A planet somebody has landed on keeps the hazards it had.").define("planetHazards", true);
        PLANET_WEATHER = b.comment("Generated planets have storms that drift over them: rain, snow, dust, ash, fog or thunder, each with one small rule.",
                "Off, every planet is clear. The sky and the day are not a setting.").define("planetWeather", true);
        DRY_DOCK_SECONDS = b.comment("Seconds the dry dock takes to put one module on a ship or take one off. 0 builds a ship at once.")
                .defineInRange("dryDockSeconds", 2, 0, 60);
        EMERALDS_A_DAY = b.comment("Emeralds each player may change into money at a Trade Post in each 20 minutes played (sleeping doesn't count). 0 turns it off.")
                .defineInRange("emeraldsADay", dev.primordia.core.money.MoneyRules.EMERALDS_A_DAY, 0, 100000);
        SPACE_FLIGHT = b.comment("Ships fly in space: climb out of a planet's sky into the Deep, fly between its star's planets and warp to other stars.",
                "Off: the galaxy map opens above the clouds and ships jump straight to a planet.").define("spaceFlight", true);
        COLONY_FULL_STAKES = b.comment("Colonies on planets play for full stakes: raids and blights come even while the whole team is offline,",
                "and can take all the spice in the store. Off: they never come while you are all away, and take a quarter at most.")
                .define("colonyFullStakes", false);
        SHIP_WEAPONS_BREAK_BLOCKS = b.comment("Let a ship's Ground bomb break blocks. Never on the home world, and never on claimed land, whoever owns it.")
                .define("shipWeaponsBreakBlocks", false);
        SHIP_SCULPTING = b.comment("Let ships shape the ground of planets with the Shaper and the River line. Never another team's land, nor near its colonies.")
                .define("shipSculpting", true);
        WORLD_BREAKER = b.comment("Let ships break planets for good with the World breaker. Never one where anybody has built, lives, stands or has left a ship.")
                .define("worldBreaker", true);
        SHIP_FAR_LAND = b.comment("Show the land beyond the loaded chunks from inside a ship, worked out from the world's terrain function on another thread.",
                        "Turn it off if a mod or data pack's world generation can't be asked from there: then there is haze past the loaded land.")
                .define("shipFarLand", true);
        SHIP_LIFTS_VILLAGERS = b.comment("Let a ship's Lift beam pick up villagers.").define("shipLiftsVillagers", false);
        CAMP_LOOK = b.comment("A tribe's camp dresses itself as it grows: feet wear the ground round the Totem, and torches, racks, a fence and a gate go up. Its kin level the ground there.",
                "It only touches natural ground in the tribe's own land. Off, nothing new is worn, dug or put out; what is there stays.")
                .define("campLook", true);
        RELAXED_FIGHTS = b.comment("Relaxed fights: wild creatures wind up 25% longer before they strike, and Evade costs 30% less stamina.")
                .define("relaxedFights", false);
        ELEMENTS = b.comment("Water, dry land, the dark and the sun are hard on bodies not made for them: fins hold your breath for two",
                "minutes and only gills let you stay under. Off, any fin means you never drown, and light changes nothing.")
                .define("elements", true);
        RELAXED_ELEMENTS = b.comment("Relaxed elements: breath under water, and time out of it for a body with no lungs, last twice as long.")
                .define("relaxedElements", false);
        b.push("wildEvents");
        WILD_EVENTS = b.comment("Things that happen in the wild: set pieces near Creature-stage (and some Tribe-stage) players, with a",
                "warning first. They belong to a place: everyone near sees the same one, and they never come to claimed land.",
                "Tribe raids and night prowlers keep their own switches below and are not turned off by this one.").define("wildEvents", true);
        WILD_EVENT_NIGHT_LURKER = b.comment("The Night Lurker: a big hunter that comes out of the dark away from Nests. Light and fire hold it off.")
                .define("nightLurker", true);
        WILD_EVENT_TIDEMAW = b.comment("The Tidemaw: a huge swimmer that lunges at the shore from deep water three times, then sinks.")
                .define("tidemaw", true);
        WILD_EVENT_STARFALL = b.comment("Starfall: shooting stars on a clear night; a few come down, never on claimed land or by builds, and leave a shard.")
                .define("starfall", true);
        WILD_EVENT_VISITORS = b.comment("The Visitors: a ship with nobody at the helm lifts one grown wild creature from a herd. Hit it to drive it off.")
                .define("visitors", true);
        WILD_EVENT_RAIN_STORM = b.comment("Rain storms: herds take cover and their young huddle; with wildEventsWeather it brings its own rain.")
                .define("rainStorm", true);
        WILD_EVENT_CREATURE_ATTACK = b.comment("Creature attacks: hungry hunters of the area's meat-eaters closes on one player in the open from two sides.")
                .define("creatureAttack", true);
        WILD_EVENT_SUMMON_HELP = b.comment("Summoned help: an Allied species' herd close by comes, unasked, to a player losing a fight, once a day.")
                .define("summonHelp", true);
        WILD_EVENT_TRIBE_RAID = b.comment("Tribe food raids: a rival tribe may raid a camp at night (also needs raids on).")
                .define("tribeRaid", true);
        WILD_EVENT_NIGHT_PROWLERS = b.comment("Night prowlers: wild creatures come for a camp's food at nightfall; campfires keep them off.")
                .define("nightProwlers", true);
        WILD_EVENT_FOOD_THIEF = b.comment("Food thieves: a rival tribe gone cold on a camp may send one of its own to steal food by day.")
                .define("foodThief", true);
        WILD_EVENTS_WEATHER = b.comment("Whether a rain storm may start the rain itself. Weather is the whole world's, so AUTO lets it in single player",
                "and not on a dedicated server, where a storm then waits for real rain. ON or OFF to choose.")
                .defineEnum("wildEventsWeather", dev.primordia.core.wild.events.RainStormRules.Setting.AUTO);
        b.pop();
        CLUE_HUNTS = b.comment("Empires offer hunts found by clues: something they lost on a planet, or a ship adrift at a star.",
                "Off: no new hunts are offered; hunts already open stay until they are handed in.").define("clueHunts", true);
        CLUE_HELP = b.comment("The galaxy map dims the stars a hunt's clues rule out, from what your team has charted.",
                "Off: only the clues' words, to work out yourself.").define("clueHelp", true);
        SHARED_SHELF = b.comment("The journal's Catalogue has a shared shelf: creature, vehicle and ship designs players chose to share, for others to copy.",
                "Off: nothing can be shared and the shelf is not shown. What is on it is kept.").define("sharedShelf", true);
        WILD_VANILLA_LIFE = b.comment("Primordia's wild life and vanilla's share one food chain: wild meat-eaters hunt wild cows, sheep, pigs, chickens and rabbits,",
                "vanilla wolves and foxes hunt small wild plant-eaters, and grazing herds crop grass. Never animals that are tamed, named, leashed or on claimed land.",
                "Off: each side lives as if the other weren't there.").define("wildVanillaLife", true);
        CAVE_GARDENS_IN_OLD_LAND = b.comment("Caves explored before there were cave gardens get theirs too, once, when that land next loads: patches of fungus, moss and roots with grub nests.",
                "Never on claimed land or near anything built. Off: gardens grow only in land nobody has been to yet.").define("caveGardensInOldLand", false);
        REEFS = b.comment("The seas of the home world have reefs: rock with arches and caves, coral, kelp, sponges and anemones that glow at night.",
                "Off: sea nobody has been to yet is made without them. Reefs that are there stay.").define("reefs", true);
        MONSTERS_READ_BODIES = b.comment("Minecraft's monsters read a player's creature body: small ones are noticed later, and a lone monster holds back from one too big for it.",
                "Off: they treat every body as they treat a human.").define("monstersReadBodies", true);
        VILLAGERS_READ_BODIES = b.comment("Minecraft's villagers read a player's creature body: they are wary of a big meat-eater, and come round by gifts of their food, nights watched over and standing your ground. They also ask for things at their bell.",
                "Trading stays as it is for every body. Off: they treat every body as they treat a human.").define("villagersReadBodies", true);
        PILLAGERS_READ_BODIES = b.comment("Minecraft's pillagers read a player's creature body: patrols and outposts hold back from one too big for them, and respect whoever beats their captain alone.",
                "Raids and Bad Omen stay as they are. Off: they attack every body on sight, as they do a human.").define("pillagersReadBodies", true);
        b.push("civ");
        CIV_AIR = b.comment("A town that holds " + dev.primordia.core.civ.vehicle.VehicleTuning.AIR_CITIES + " cities, its own counted, may build balloons and planes.",
                "Off: none can be built and their parts are not shown. Those that were built stay, and fly.").define("air", true);
        HERO_DEATH = b.comment("One in ten heroes nobody gets up in time dies for good. Off: they always recover.",
                "Always on in a Hardcore world, and where companions die for good (permanentDeath).").define("heroDeath", false);
        b.pop();
        SPEC = b.build();
    }

    /**
     * Whether hostile events (raids, giants) may happen in this world: not on Peaceful, and not with the vanilla
     * {@code doMobSpawning} rule off, so the mod follows the same switches as Minecraft's own monsters and pillager raids.
     */
    public static boolean hostileAllowed(net.minecraft.server.MinecraftServer server) {
        return server.getWorldData().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL
                && server.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
    }

    /**
     * Raid size for the world's difficulty, as Minecraft's pillager raids send fewer waves on Easy and more on Hard:
     * one fewer raider on Easy, one more on Hard, never under one.
     */
    public static int raidSizeFor(net.minecraft.server.MinecraftServer server, int normal) {
        return Math.max(1, switch (server.getWorldData().getDifficulty()) {
            case EASY -> normal - 1;
            case HARD -> normal + 1;
            default -> normal;
        });
    }

    /** Whether pack creatures may attack other players and their creatures: the {@code hostility} preset, or the old switch. */
    public static boolean creaturePvp() {
        return get(HOSTILITY).creaturePvp(get(CREATURE_PVP));
    }

    /** Whether player towns may declare war on each other: the {@code hostility} preset, or the old switch. */
    public static boolean townWar() {
        return get(HOSTILITY).townWar(get(TOWN_WAR));
    }

    /** Reads a value, falling back to its default before the config is loaded (e.g. very early, or in tests). */
    public static <T> T get(ModConfigSpec.ConfigValue<T> v) {
        try {
            return v.get();
        } catch (IllegalStateException e) {
            return v.getDefault();
        }
    }
}
