package dev.primordia.neoforge.save;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.save.Migrations;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Every Primordia save format and its upgrade steps, in one place. Each chain's {@code current()} is the version
 * written today. To change a format: append a step (never edit an old one), then add a game test in
 * {@code SaveGameTests} that loads data written in the old shape.
 *
 * <p>Genomes carry their own {@code format} field ({@code Genome.CURRENT_FORMAT}); the part-format change in
 * 0.13.0 goes there.
 */
public final class SaveFormats {
    private SaveFormats() {}

    /**
     * Player attachment {@code primordia:form}: body, stage, species, founder.
     * v2 (elements): {@code born}, the element the species was born to. Without it that is land, so nothing changes;
     * the step is there so that an older game warns before it drops the field.
     */
    public static final Migrations<Dynamic<?>> FORM = Versioned.dynamic("form")
            .step(0, Versioned.introduced())
            .step(1, d -> d)
            .build();

    /**
     * Player attachment {@code primordia:evolution}.
     * v1 (0.12.0): creature-only progress moves from the top level into {@code stages.creature}.
     * v2 (0.12.0): species reputation moves out to the world's relations ledger. The step can't reach world data,
     * so it parks the map at {@code legacy_reputation}; {@code Relations.adoptLegacy} moves it into the ledger
     * the next time the player is seen.
     */
    public static final Migrations<Dynamic<?>> EVOLUTION = Versioned.dynamic("evolution")
            .step(0, SaveFormats::creatureFieldsIntoStage)
            .step(1, SaveFormats::reputationToLedger)
            .build();

    /**
     * Player attachment {@code primordia:journal}.
     * v2 (onboarding): {@code learned}, the instinct prompts a player has outgrown and the field notes they have met.
     * Older journals start with none, so every prompt and page is still ahead of them.
     * v3 (chronicle): {@code chronicle}, the player's dated story. Older journals start with an empty one; what
     * happened before is not made up.
     * Also since v3, with no step of their own because a journal without them loads as it is: {@code bodies}
     * (the bodies the player has worn; the body worn now joins the list the next time it is set) and each
     * species' {@code last_seen}, and {@code extras} (what is new to the player, their notes, pins and counts).
     */
    public static final Migrations<Dynamic<?>> JOURNAL = Versioned.dynamic("journal")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::journalLearned)
            .step(2, SaveFormats::journalChronicle)
            .build();

    /** Player attachment {@code primordia:eaten}: the meal a player ate in a ship's Galley. */
    public static final Migrations<Dynamic<?>> EATEN = Versioned.dynamic("eaten")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:left_things}: what waits in the Nest for a player the ship took. */
    public static final Migrations<Dynamic<?>> LEFT_THINGS = Versioned.dynamic("left_things")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:old_bones}: where a player died and what they carried. */
    public static final Migrations<Dynamic<?>> OLD_BONES = Versioned.dynamic("old_bones")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:clamped}: the chest a player carries, with what is in it. */
    public static final Migrations<Dynamic<?>> CLAMPED = Versioned.dynamic("clamped")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:mob_powers}: the mob's power that is ready, and how long they all rest. */
    public static final Migrations<Dynamic<?>> MOB_POWERS = Versioned.dynamic("mob_powers")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:move_keys}: which move is on which key. An older save has none, and its moves go on the keys they had. */
    public static final Migrations<Dynamic<?>> MOVE_KEYS = Versioned.dynamic("move_keys")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:party_goods}: what the player's party carries. */
    public static final Migrations<Dynamic<?>> PARTY_GOODS = Versioned.dynamic("party_goods")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:captain_gear}: the gear worn, and the tiers badges have given. */
    public static final Migrations<Dynamic<?>> CAPTAIN_GEAR = Versioned.dynamic("captain_gear")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:elements} (ElementsData): how dried out a body is, and whether it was given its free gills. */
    public static final Migrations<Dynamic<?>> ELEMENTS = Versioned.dynamic("elements")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:battle_trip} (FieldTrip): where someone on a battlefield goes back to. */
    public static final Migrations<Dynamic<?>> BATTLE_TRIP = Versioned.dynamic("battle_trip")
            .step(0, Versioned.introduced())
            .build();

    /** Player attachment {@code primordia:nest_progress}: migration scents and raid days. */
    public static final Migrations<Dynamic<?>> NEST_PROGRESS = Versioned.dynamic("nest_progress")
            .step(0, Versioned.introduced())
            .build();

    /** Chunk attachment {@code primordia:planet_chunk}: whether people have changed a chunk of a generated planet. */
    public static final Migrations<Dynamic<?>> PLANET_CHUNK = Versioned.dynamic("planet_chunk")
            .step(0, Versioned.introduced())
            .build();

    /** Chunk attachment {@code primordia:cave_gardens}: whether a chunk has had its gardens. */
    public static final Migrations<Dynamic<?>> CAVE_GARDENS = Versioned.dynamic("cave_gardens")
            .step(0, Versioned.introduced())
            .build();

    /** Chunk attachment {@code primordia:crew_work}: where a road crew's blocks stand. */
    public static final Migrations<Dynamic<?>> CREW_WORK = Versioned.dynamic("crew_work")
            .step(0, Versioned.introduced())
            .build();

    /**
     * Player attachment {@code primordia:tide_pool}: a Spawnling's growth, food, pool and parent.
     * v2 (the size ladder): growing takes 600 in all, not 750, so growth becomes the same step and share of the new steps.
     */
    public static final Migrations<Dynamic<?>> TIDE_POOL = Versioned.dynamic("tide_pool")
            .step(0, Versioned.introduced())
            .step(1, d -> d.get("growth").result().isEmpty() ? d // left out at 0
                    : d.set("growth", d.createInt(dev.primordia.core.tidepool.TidePoolRules.fromOldGrowth(d.get("growth").asInt(0)))))
            .build();

    /** World data {@code primordia_work}: building work orders (0.12.0). */
    public static final Migrations<CompoundTag> WORK = Versioned.nbt("work")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_kings}: the roll of kings (docs/crowns.md). */
    public static final Migrations<CompoundTag> KINGS = Versioned.nbt("kings")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_teams}. */
    public static final Migrations<CompoundTag> TEAMS = Versioned.nbt("teams")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_species}. Version 0 never existed on disk; raid species are imported instead. */
    public static final Migrations<CompoundTag> SPECIES = Versioned.nbt("species")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_relations}: the relations ledger and team loyalty. */
    public static final Migrations<CompoundTag> RELATIONS = Versioned.nbt("relations")
            .step(0, Versioned.introduced())
            // v2 (one standing for each nation): what a civilization thinks of a town is one number, a "nation" side, where every "city"
            // had its own. Which city is in which civilization is in another file, so the step leaves them and Opinions.gather
            // averages them once both are read. The version warns an older release, which would know no city's number.
            .step(1, tag -> tag)
            .build();

    /** World data {@code primordia_groups}: off-screen tribes and rival towns, with their stores. */
    public static final Migrations<CompoundTag> GROUPS = Versioned.nbt("groups")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_claims}: chunk owners and their policies (0.12.0). */
    public static final Migrations<CompoundTag> CLAIMS = Versioned.nbt("claims")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_clock}: saved world-clock jobs (0.12.0). */
    public static final Migrations<CompoundTag> CLOCK = Versioned.nbt("clock")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_nests}: every owned Nest's place and last-known state, for the journal. */
    public static final Migrations<CompoundTag> NESTS = Versioned.nbt("nests")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::nestsLevelAndForm)
            .build();

    /**
     * v2 (Nest levels): each Nest gains {@code Level} (0 until the Nest loads and sets it from its owner's evolution
     * level) and {@code Form} ("nest"; a camp later). The herd's {@code Waiting} and {@code WaitCap} go: storage
     * replaced the herd.
     */
    static CompoundTag nestsLevelAndForm(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Nests", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            c.remove("Waiting");
            c.remove("WaitCap");
            if (!c.contains("Level")) c.putInt("Level", 0);
            if (!c.contains("Form")) c.putString("Form", "nest");
        }
        return in;
    }

    /** World data {@code primordia_creature_storage}: each player's stored creatures, shared by all their Nests. */
    public static final Migrations<CompoundTag> CREATURE_STORAGE = Versioned.nbt("creature_storage")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_ownership}: owned creatures and settlements. v1 is the first version (0.12.0). */
    public static final Migrations<CompoundTag> OWNERSHIP = Versioned.nbt("ownership")
            .step(0, Versioned.introduced())
            .build();

    // ---- Tribe and civilization world data (versioned from 0.22.x; older files have no DataVersion, which reads as v0) ----------
    // Influence already wrote DataVersion 1 by hand, which matches v1 here.

    /** World data {@code primordia_tide_pool} (OldOne.Data): the day each pool last beat the Old One. */
    public static final Migrations<CompoundTag> TIDE_POOL_WORLD = Versioned.nbt("tide_pool_world")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_planet_days} (PlanetDays.Data): game ticks slept through on each planet. */
    public static final Migrations<CompoundTag> PLANET_DAYS = Versioned.nbt("planet_days")
            .step(0, Versioned.introduced())
            .build();

    /**
     * World data {@code primordia_home_finds} (HomeFindsData): each player's and tribe's bits at each find on the home
     * world, the day each heap's giant fell and each nest went quiet, and where the old camps were put.
     */
    public static final Migrations<CompoundTag> HOME_FINDS = Versioned.nbt("home_finds")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_early_peoples} (EarlyPeoples.Data): whether this world's early peoples were placed, and its early cities. */
    public static final Migrations<CompoundTag> EARLY_PEOPLES = Versioned.nbt("early_peoples")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_creature_deeds} (EarlyDeeds.Data): what each player did as a creature to each free tribe and to each civilization's carts. */
    public static final Migrations<CompoundTag> CREATURE_DEEDS = Versioned.nbt("creature_deeds")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_contracts} (TribeContracts.Data): each tribe's contract, and what each player's tribe has earned by them. */
    public static final Migrations<CompoundTag> CONTRACTS = Versioned.nbt("contracts")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_meeting_stones} (MeetingStones.Data): where each tribe of the sea and the caves comes to trade. */
    public static final Migrations<CompoundTag> MEETING_STONES = Versioned.nbt("meeting_stones")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_doors} (Doors.Data): the crates that went through the door of each city below, and how much of it is up. */
    public static final Migrations<CompoundTag> DOORS = Versioned.nbt("doors")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_villages} (Villages.Data): the tribes that belong to each rival city, and how many were looked for round it. */
    public static final Migrations<CompoundTag> VILLAGES = Versioned.nbt("villages")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_pledges} (Pledges.Data): what each town has done to win the tribes of rival cities over. */
    public static final Migrations<CompoundTag> PLEDGES = Versioned.nbt("pledges")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_safety} (Safety.Data): what robberies, and robbers beaten, did to each rival city, and the day it was so. */
    public static final Migrations<CompoundTag> CITY_SAFETY = Versioned.nbt("city_safety")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_troubles} (Troubles.Data): what is wrong in each rival city, for how many days, and who put the last ones right. */
    public static final Migrations<CompoundTag> CITY_TROUBLES = Versioned.nbt("city_troubles")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_unrest} (Unrest.Data): how each rival city that is ruled from another stands by its ruler, and whom it was conquered from. */
    public static final Migrations<CompoundTag> CITY_UNREST = Versioned.nbt("city_unrest")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_start} (StartWorld.Data): the valley a new world began in, and whether its first herd came. */
    public static final Migrations<CompoundTag> START = Versioned.nbt("start")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_sanctuaries} (Sanctuaries.Data): each town's sanctuary planet and what lives in it. */
    public static final Migrations<CompoundTag> SANCTUARIES = Versioned.nbt("sanctuaries")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_space_beats} (SpaceGoals.Data): the furthest beat of the Voyage stage each town has reached. */
    public static final Migrations<CompoundTag> SPACE_BEATS = Versioned.nbt("space_beats")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_gloam_raids} (GloamRaids.Data): each town's raids beaten, and the one that is called. */
    public static final Migrations<CompoundTag> GLOAM_RAIDS = Versioned.nbt("gloam_raids")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_depots} (Depots.Data): how each colony's Depot stands, and which ships were served. */
    public static final Migrations<CompoundTag> DEPOTS = Versioned.nbt("depots")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_colony_moods} (ColonyMoods.Data): how each colony's people feel. */
    public static final Migrations<CompoundTag> COLONY_MOODS = Versioned.nbt("colony_moods")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_adventures} (Adventures.Data): the adventures on now, the ground to put back, and who has finished what. */
    public static final Migrations<CompoundTag> ADVENTURES = Versioned.nbt("adventures")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_catalogue} (Catalogues.Data): the cards each player wrote down, their favourites, and the shared shelf. */
    public static final Migrations<CompoundTag> CATALOGUE = Versioned.nbt("catalogue")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_cheer} (Cheer). */
    public static final Migrations<CompoundTag> CHEER = Versioned.nbt("cheer")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::cheerIsMoney)
            .build();

    /**
     * v1 to v2: Cheer stopped being a currency. The file was one number for each town at its root; those move under
     * "Banked", where {@code Cheer.fold} finds them and pays each town once.
     */
    static CompoundTag cheerIsMoney(CompoundTag in) {
        CompoundTag banked = new CompoundTag();
        for (String k : java.util.List.copyOf(in.getAllKeys())) {
            if (k.equals(Versioned.TAG) || k.equals("Banked")) continue;
            banked.putLong(k, in.getLong(k));
            in.remove(k);
        }
        in.put("Banked", banked);
        return in;
    }

    /** World data {@code primordia_job_boards} (JobBoards). */
    public static final Migrations<CompoundTag> JOB_BOARDS = Versioned.nbt("job_boards")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::jobBoardsHoldTools)
            .build();

    /** v2 (job system step 7): a board holds up to six tools, so its one "Hung" tool becomes a "Tools" list. */
    static CompoundTag jobBoardsHoldTools(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Boards", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c) || c.contains("Tools")) continue;
            net.minecraft.nbt.ListTag tools = new net.minecraft.nbt.ListTag();
            if (c.contains("Hung")) tools.add(c.get("Hung"));
            c.remove("Hung");
            c.put("Tools", tools);
        }
        return in;
    }

    /** World data {@code primordia_skyfall} (Skyfall). */
    public static final Migrations<CompoundTag> SKYFALL = Versioned.nbt("skyfall")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_empires} (Empires): Trade Posts, gluts, wars with empires, spice stores and the news. */
    public static final Migrations<CompoundTag> EMPIRES = Versioned.nbt("empires")
            .step(0, Versioned.introduced())
            .build();

    /**
     * World data {@code primordia_realms} (EmpireRealms): who holds which star, and each town's pacts, embassies, contacts and jobs.
     * v2 (clue hunts): a job may carry {@code Clues} (each {@code Clues.Clue#encode}) and {@code Hop}, and kinds
     * {@code fetch} and {@code seek} are offered. Kinds are saved by id, never by place. Older jobs have neither field
     * and load as they are, so the step changes nothing.
     */
    public static final Migrations<CompoundTag> REALMS = Versioned.nbt("realms")
            .step(0, Versioned.introduced())
            .step(1, tag -> tag)
            .step(2, SaveFormats::realmsMemories)
            .step(3, SaveFormats::realmsMinds)
            .step(4, SaveFormats::realmsPactBars)
            .step(5, SaveFormats::realmsYoung)
            // Empires have no treasury any more (Spore's spend nothing): what they had is dropped.
            .step(6, tag -> {
                tag.remove("Treasury");
                return tag;
            })
            // v8 (empires in the Reach): Land leaves out the Reach's stars that are still their first holder's, and optional
            // Freed lists those nobody holds. An older world has no Reach, so the step changes nothing.
            .step(7, tag -> tag)
            .step(8, SaveFormats::realmsFiftyfold)
            .build();

    /**
     * v4 (deals and demands): a pact's number was lots sold toward a star ({@code 30} bought one); it is now a bar that
     * fills a little each day, in hundredths. What was sold carries over as that share of the bar, full at most.
     */
    static CompoundTag realmsPactBars(CompoundTag in) {
        CompoundTag pacts = in.getCompound("Pacts"), out = new CompoundTag();
        for (String k : pacts.getAllKeys())
            out.putInt(k, (int) Math.max(0, Math.min(10000, Math.round(pacts.getInt(k) * 10000.0 / dev.primordia.core.voyage.EmpireRules.LOTS_FOR_STAR))));
        if (in.contains("Pacts")) in.put("Pacts", out);
        return in;
    }

    /**
     * v3 (standing that fades): what an empire remembers of a town becomes {@code Memories}, the memories its standing
     * is made of. The old {@code Heard} list was only for show and the {@code Deeds} days only kept each kind to once a
     * day, so both go. A pair's meter is in the relations ledger, which this step can't reach: it becomes one slowly
     * fading memory the first time the pair is next asked for ({@code Standing.bond}).
     */
    static CompoundTag realmsMemories(CompoundTag in) {
        in.remove("Heard");
        in.remove("Deeds");
        return in;
    }

    /**
     * v4 (empires with minds): optional {@code Raw} (stars of empires settled and not yet developed), {@code Minds}
     * (what one empire remembers of another, keyed {@code who>of}, rows as in {@code Memories}),
     * {@code Means} (each empire's quirk, arms and what follows from them) and {@code Raids}. A {@code Treasury} that older
     * saves hold is passed over: empires have no purse, as in Spore. An older world has none of
     * them: every empire's means come from the seed the first time it is asked for, its stars all count as
     * developed, and a pair of empires brings its meter in as one memory each way the first time it is touched, so the
     * step changes nothing.
     */
    static CompoundTag realmsMinds(CompoundTag in) {
        return in;
    }

    /** v6 (Monoliths): optional {@code Young}, the empires that began in this world. An older world has none, so the step changes nothing. */
    static CompoundTag realmsYoung(CompoundTag in) {
        return in;
    }

    /** v2 (the Reach): optional {@code Reach}, how many shells of stars lie past the core. An older world has none, so the step changes nothing. */
    static CompoundTag galaxyReach(CompoundTag in) {
        return in;
    }

    /** v3: optional {@code EmpiresVary}, whether the written empires' names and bodies come from the seed. An older world has none and keeps the ones it had, so the step changes nothing. */
    static CompoundTag galaxyEmpires(CompoundTag in) {
        return in;
    }

    /** World data {@code primordia_galaxy} (Galaxies): the galaxy's size, the stars each team charted and who was first. */
    public static final Migrations<CompoundTag> GALAXY = Versioned.nbt("galaxy")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::galaxyReach)
            .step(2, SaveFormats::galaxyEmpires)
            .build();

    /** World data {@code primordia_deep} (DeepShips): where each pilot's ship was last flown in the Deep. */
    public static final Migrations<CompoundTag> DEEP = Versioned.nbt("deep")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_headquarters} (HeadquartersData): where each empire's station stands. */
    public static final Migrations<CompoundTag> HEADQUARTERS = Versioned.nbt("headquarters")
            .step(0, Versioned.introduced())
            .build();

    /** Chunk attachment {@code primordia:station_chunk}: which version of a station's model is laid in a chunk of the Deep. */
    public static final Migrations<Dynamic<?>> STATION_CHUNK = Versioned.dynamic("station_chunk")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_wild_events} (WildEventData): cooldowns by area and kind, events in progress, Starfall Shards. */
    public static final Migrations<CompoundTag> WILD_EVENTS = Versioned.nbt("wild_events")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_weapons} (WeaponsData): every player's weapons, what they know of carving, and the chiefs whose weapon is won. */
    public static final Migrations<CompoundTag> WEAPONS = Versioned.nbt("weapons")
            .step(0, Versioned.introduced())
            // v2 (skills): how good each player is at carving, 20 to 100 in {@code Skill} of their book, is 0 to 300 on their sheet now
            // ({@link #SKILLS}). A step can't reach another file, so it parks it at {@code Carving}; {@code Skills.adopt} takes it from there.
            .step(1, SaveFormats::carvingToSheet)
            .build();

    /** World data {@code primordia_colosseums} (Colosseums): where each rival city's colosseum stands outside its wall, and how much of it is built. */
    public static final Migrations<CompoundTag> COLOSSEUMS = Versioned.nbt("colosseums")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_colosseum_gates} (Colosseums): the same of the gatehouses that cities build instead since their fights moved. */
    public static final Migrations<CompoundTag> COLOSSEUM_GATES = Versioned.nbt("colosseum_gates")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_championships} (ChampionshipsData): the championship each city holds, how many each player has won, and when they were last paid for practice. */
    public static final Migrations<CompoundTag> CHAMPIONSHIPS = Versioned.nbt("championships")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_contests} (ContestsData): each chief's open championship, or the day the next is announced. */
    public static final Migrations<CompoundTag> CONTESTS = Versioned.nbt("contests")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_money} (MoneyData): every purse and town fund, and the emeralds each player changed last. */
    public static final Migrations<CompoundTag> MONEY = Versioned.nbt("money")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::moneyFiftyfold)
            .build();

    /**
     * What money was multiplied by when it took Spore's own numbers (Spore's 1,000 had been 20 here). Part of two old steps,
     * so it never changes, whatever prices do.
     */
    private static final int FIFTYFOLD = 50;

    /** An amount of money from before that, as it is now: no more than a purse holds, either way. */
    private static int fiftyfold(long was) {
        long most = dev.primordia.core.money.Purse.MAX, held = Math.max(-most, Math.min(most, was));
        return (int) Math.max(-most, Math.min(most, held * FIFTYFOLD));
    }

    /** v2 (Spore's numbers): every purse, every town fund and every move in its log is 50 times as much. Emeralds changed are still emeralds. */
    static CompoundTag moneyFiftyfold(CompoundTag in) {
        CompoundTag purses = in.getCompound("Purses"), funds = in.getCompound("Funds");
        for (String k : purses.getAllKeys()) purses.putInt(k, fiftyfold(purses.getInt(k)));
        for (String k : funds.getAllKeys()) {
            CompoundTag f = funds.getCompound(k);
            f.putInt("Balance", fiftyfold(f.getInt("Balance")));
            for (net.minecraft.nbt.Tag t : f.getList("Log", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag move = (CompoundTag) t;
                move.putInt("Amount", fiftyfold(move.getInt("Amount")));
            }
        }
        return in;
    }

    /**
     * v9 (Spore's numbers): the money empires had already named is 50 times as much, as every purse is ({@link #moneyFiftyfold}):
     * what an open job pays, a tribute demanded, a gift offered, the sum in a waiting call about any of those, and what an
     * empire sues for peace with.
     */
    static CompoundTag realmsFiftyfold(CompoundTag in) {
        CompoundTag boards = in.getCompound("Boards"), marks = in.getCompound("Marks"), calls = in.getCompound("Calls"), means = in.getCompound("Means");
        for (String k : boards.getAllKeys())
            for (net.minecraft.nbt.Tag t : boards.getCompound(k).getList("Open", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag job = (CompoundTag) t;
                job.putInt("Pay", fiftyfold(job.getInt("Pay")));
            }
        for (String k : marks.getAllKeys())
            if (k.startsWith("tribute_sum|") || k.startsWith("purse_sum|")) marks.putLong(k, fiftyfold(marks.getLong(k)));
        for (String k : calls.getAllKeys())
            for (net.minecraft.nbt.Tag t : calls.getList(k, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag call = (CompoundTag) t;
                // A sum alone, or sum|planet when they sue. Any other call's words are about something else.
                if (!java.util.Set.of("sue", "demand", "purse").contains(call.getString("Kind"))) continue;
                String[] arg = call.getString("Arg").split("\\|", 2);
                if (!arg[0].matches("\\d{1,10}")) continue;
                call.putString("Arg", fiftyfold(Long.parseLong(arg[0])) + (arg.length > 1 ? "|" + arg[1] : ""));
            }
        for (String k : means.getAllKeys()) {
            CompoundTag m = means.getCompound(k);
            m.putInt("SueSum", fiftyfold(m.getInt("SueSum")));
        }
        return in;
    }

    /** World data {@code primordia_deeds} (Deeds): each player's philosophy, badge counts and tiers paid. */
    public static final Migrations<CompoundTag> DEEDS = Versioned.nbt("deeds")
            .step(0, Versioned.introduced())
            // The philosophy follows Spore's own table of paths; the paths themselves were always kept.
            .step(1, tag -> {
                CompoundTag all = tag.getCompound("Players");
                for (String id : all.getAllKeys()) {
                    CompoundTag t = all.getCompound(id);
                    var paths = t.getList("Paths", net.minecraft.nbt.Tag.TAG_STRING).stream().map(x -> dev.primordia.core.lineage.Path.valueOf(x.getAsString())).toList();
                    String was = t.getString("Philosophy");
                    if (was.isEmpty() || paths.isEmpty()) continue;
                    String is = dev.primordia.core.voyage.Philosophy.of(paths).id();
                    t.putString("Philosophy", is);
                    if (!is.equals(was)) t.putString("Was", was); // told at their next login
                }
                return tag;
            })
            // v3 (dearer drives): the drives alliances give take more of them now, and whoever had one so keeps it.
            .step(2, tag -> {
                CompoundTag all = tag.getCompound("Players");
                for (String id : all.getAllKeys()) {
                    CompoundTag t = all.getCompound(id);
                    int allies = t.getCompound("Subjects").getList("alliance", net.minecraft.nbt.Tag.TAG_STRING).size();
                    var kept = new net.minecraft.nbt.ListTag();
                    for (String drive : dev.primordia.core.voyage.DriveLicences.oldGifts(allies)) kept.add(net.minecraft.nbt.StringTag.valueOf(drive));
                    if (!kept.isEmpty()) t.put("Drives", kept);
                }
                return tag;
            })
            .build();

    /** World data {@code primordia_voyage} (Voyage): each town's Launch Pad and each player's ship record. */
    public static final Migrations<CompoundTag> VOYAGE = Versioned.nbt("voyage")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::voyageEnergyAndBelt)
            .step(2, SaveFormats::voyageClimates)
            .step(3, SaveFormats::voyageModules)
            .step(4, SaveFormats::voyageHangars)
            .step(5, SaveFormats::voyagePushes)
            .step(6, SaveFormats::voyageKiln)
            .step(7, SaveFormats::voyageTints)
            .step(8, SaveFormats::voyageCrippled)
            .step(9, SaveFormats::voyageRelics)
            .step(10, SaveFormats::voyageWater)
            .step(11, SaveFormats::voyageRooms)
            .step(12, SaveFormats::voyageOldMarks)
            .step(13, SaveFormats::voyageLedger)
            .step(14, SaveFormats::voyageKilnTowns)
            .step(15, SaveFormats::voyageWoken)
            .build();

    /** Chunk attachment {@code primordia:painted_biomes} (Tinting): the biomes a ship painted, by cells four blocks square. */
    public static final Migrations<Dynamic<?>> PAINTED_BIOMES = Versioned.dynamic("painted_biomes")
            .step(0, Versioned.introduced())
            .build();

    /** Chunk attachment {@code primordia:turned_ground} (TerraChunks): the ground a chunk had before its planet's level turned it. */
    public static final Migrations<Dynamic<?>> TURNED_GROUND = Versioned.dynamic("turned_ground")
            .step(0, Versioned.introduced())
            // v2 (sculpting): "shaped", one bit a column, for ground a ship shaped last. Older chunks have none.
            .step(1, in -> in.get("shaped").result().isPresent() ? in : in.set("shaped", in.createLongList(java.util.stream.LongStream.of(0, 0, 0, 0))))
            .build();

    /**
     * v2 (the ship's tool belt): a ship's {@code Fuel} is called {@code Energy}, the same number, and the tools its design
     * had on a mount move to its belt.
     */
    static CompoundTag voyageEnergyAndBelt(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Ships", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            c.putInt("Energy", c.getInt("Fuel"));
            c.remove("Fuel");
            dev.primordia.core.voyage.ShipDesign.decode(c.getString("Design")).ifPresent(d -> c.putString("Design", d.encode()));
        }
        return in;
    }

    /**
     * v3 (planet climates): the land round one outpost becomes the planet's own level, shared by all teams. Each
     * outpost's {@code Terra} and {@code Emitters} move to a list of {@code Climates}, one for a planet, at the best
     * level any outpost there had reached and rooted at it, so nobody's green land dies for want of a food web. The
     * gauges are left out: they are worked out from the planet when it is first looked at.
     */
    static CompoundTag voyageClimates(CompoundTag in) {
        java.util.Map<String, CompoundTag> planets = new java.util.LinkedHashMap<>();
        for (net.minecraft.nbt.Tag t : in.getList("Outposts", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            String planet = o.getString("Planet");
            CompoundTag c = planets.computeIfAbsent(planet, k -> {
                CompoundTag n = new CompoundTag();
                n.putString("Planet", k);
                n.putLong("Day", o.getLong("Day"));
                n.put("Devices", new net.minecraft.nbt.ListTag());
                return n;
            });
            c.putInt("Level", Math.max(c.getInt("Level"), dev.primordia.core.voyage.TerraRules.oldStage(o.getInt("Terra"))));
            for (long pos : o.getLongArray("Emitters")) {
                CompoundTag d = new CompoundTag();
                d.putLong("Pos", pos);
                d.putString("Kind", "emitter");
                if (o.hasUUID("Town")) d.putUUID("Town", o.getUUID("Town"));
                c.getList("Devices", net.minecraft.nbt.Tag.TAG_COMPOUND).add(d);
            }
            o.remove("Terra");
            o.remove("Emitters");
            o.remove("Shifted");
            o.putInt("Number", 1);
        }
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        list.addAll(planets.values());
        in.put("Climates", list);
        return in;
    }

    /**
     * v4 (the Shipyard): a ship is built of modules. Its {@code Design} becomes the layout its hull and parts stand for,
     * which has every number the old ship had, and {@code Hull} goes. A design nobody can read becomes its hull's starter ship.
     */
    static CompoundTag voyageModules(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Ships", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            c.putString("Design", dev.primordia.core.voyage.ship.ShipLayout.decode(c.getString("Design"))
                    .orElseGet(() -> dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.byId(c.getString("Hull"))
                            .orElse(dev.primordia.core.voyage.Hull.DART))).encode());
            c.remove("Hull");
        }
        return in;
    }

    /**
     * v5 (hangars): a player may own a few ships. Each owner's one ship becomes a list {@code Hangar} with that ship in
     * it, and {@code Out} says which of them is out in the world.
     */
    static CompoundTag voyageHangars(CompoundTag in) {
        net.minecraft.nbt.ListTag owners = new net.minecraft.nbt.ListTag();
        for (net.minecraft.nbt.Tag t : in.getList("Ships", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag ship = ((CompoundTag) t).copy(), owner = new CompoundTag();
            if (!ship.hasUUID("Owner")) continue;
            owner.putUUID("Owner", ship.getUUID("Owner"));
            ship.remove("Owner");
            owner.putInt("Out", 0);
            net.minecraft.nbt.ListTag hangar = new net.minecraft.nbt.ListTag();
            hangar.add(ship);
            owner.put("Hangar", hangar);
            owners.add(owner);
        }
        in.put("Ships", owners);
        return in;
    }

    /** v6 (climate tools): a planet's climate keeps the {@code Pushes} of teams' ships, a day for each team and gauge. */
    static CompoundTag voyagePushes(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Climates", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (!((CompoundTag) t).contains("Pushes")) ((CompoundTag) t).put("Pushes", new net.minecraft.nbt.ListTag());
        return in;
    }

    /**
     * v11 (water): a planet's gauges gain water, now and where it began. It starts at its best and the record is marked
     * not {@code Wet}, so that the first look at the planet, which knows what kind of planet it is, gives it its own water
     * without taking a level from it ({@code Climate.watered}). {@code Owed}, {@code Marks} and {@code Marked} are what
     * fighting has done to the gauges: what waits, each team's day, and the last dawn's.
     */
    /**
     * v12 (interiors brief R1): each ship's inside keeps lockers, a larder and a log of changes ({@code Rooms}, by plot), lockers
     * taken back wait for their players ({@code Returns}), and
     * its crew rights gain who may furnish it and berth crew. Older saves have none of either: no rooms kept, and furnishing
     * and crew for the owner's team, which is what a missing right reads as.
     */
    static CompoundTag voyageRooms(CompoundTag in) {
        if (!in.contains("Rooms")) in.put("Rooms", new net.minecraft.nbt.ListTag());
        if (!in.contains("Returns")) in.put("Returns", new net.minecraft.nbt.ListTag());
        return in;
    }

    /**
     * v13 (the Chart room's Ledger): each player's memory of the posts and colonies they visited. Older saves have none:
     * nobody has seen a price yet, which is what an empty Ledger reads as.
     */
    static CompoundTag voyageLedger(CompoundTag in) {
        if (!in.contains("Ledger")) in.put("Ledger", new net.minecraft.nbt.ListTag());
        return in;
    }

    /**
     * v15 (lighting the Kiln is each town's own): the {@code Kiln} keeps the towns that {@code Lit} it. Lit by anyone before, it
     * was lit for all, so every town there is keeps that: the towns are in another file, so the step marks {@code EveryTown} and
     * {@code Kiln.settle} writes them down as the world opens.
     */
    static CompoundTag voyageKilnTowns(CompoundTag in) {
        boolean lit = in.getList("Firsts", net.minecraft.nbt.Tag.TAG_COMPOUND).stream().map(t -> (CompoundTag) t).anyMatch(e -> e.getString("Planet").equals("primordia:kiln")
                && e.getList("Firsts", net.minecraft.nbt.Tag.TAG_STRING).stream().anyMatch(x -> x.getAsString().equals(dev.primordia.core.voyage.SurveyRules.WAYMARK)));
        CompoundTag kiln = in.getCompound("Kiln");
        if (!kiln.contains("Lit")) kiln.put("Lit", new net.minecraft.nbt.ListTag());
        if (!kiln.contains("EveryTown")) kiln.putBoolean("EveryTown", lit);
        in.put("Kiln", kiln);
        return in;
    }

    /** v16 (the last goal): the {@code Kiln} keeps the Gloam's worlds each town has {@code Woken}. None were written down before, and whoever had finished the stage has. */
    static CompoundTag voyageWoken(CompoundTag in) {
        CompoundTag kiln = in.getCompound("Kiln");
        if (!kiln.contains("Woken")) kiln.put("Woken", new CompoundTag());
        in.put("Kiln", kiln);
        return in;
    }

    static CompoundTag voyageWater(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Climates", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            int[] g = c.getIntArray("Gauges");
            if (g.length == 4) c.putIntArray("Gauges", new int[]{g[0], g[1], 50, g[2], g[3], 50});
            c.putBoolean("Wet", false);
            c.put("Owed", doubles(new double[3]));
            c.put("Marks", new net.minecraft.nbt.ListTag());
            c.putIntArray("Marked", new int[3]);
        }
        return in;
    }

    /** Numbers as a list, which is how the game's own data keeps doubles. */
    public static net.minecraft.nbt.ListTag doubles(double[] of) {
        net.minecraft.nbt.ListTag out = new net.minecraft.nbt.ListTag();
        for (double d : of) out.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        return out;
    }

    /** v8 (colouring): a planet's climate keeps the {@code Tint} its team chose: sky, water and strength, which is 0 for none; and the day they chose. */
    static CompoundTag voyageTints(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Climates", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (!((CompoundTag) t).contains("Tint")) {
                ((CompoundTag) t).putIntArray("Tint", new int[]{210, 220, 0});
                ((CompoundTag) t).putLong("TintDay", -1);
            }
        return in;
    }

    /**
     * v13 (the Kiln opens to a drive, not to marks): the marks each player holds are kept among their finds too, so a team
     * that had opened the Kiln, or lit it, is given the drive it asks for now ({@code Deeds.oldMarks}). Marks taken after
     * this count for nothing there.
     */
    static CompoundTag voyageOldMarks(CompoundTag in) {
        CompoundTag drives = in.getCompound("Drives");
        for (net.minecraft.nbt.Tag t : in.getList("Firsts", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            if (!e.hasUUID("Player") || e.getList("Firsts", net.minecraft.nbt.Tag.TAG_STRING).stream().noneMatch(x -> x.getAsString().equals(dev.primordia.core.voyage.SurveyRules.WAYMARK))) continue;
            String who = e.getUUID("Player").toString();
            net.minecraft.nbt.ListTag l = drives.getList(who, net.minecraft.nbt.Tag.TAG_STRING);
            l.add(net.minecraft.nbt.StringTag.valueOf(dev.primordia.core.voyage.DriveLicences.OLD_MARK + e.getString("Planet")));
            drives.put(who, l);
        }
        in.put("Drives", drives);
        return in;
    }

    /**
     * v7 (Spore parity C1): the {@code Kiln}: who first lit it and when, and the Kindling's pools of charges: the pool
     * each player and each town draws on, and what each pool has used. Nobody had one before.
     */
    static CompoundTag voyageKiln(CompoundTag in) {
        if (!in.contains("Kiln")) {
            CompoundTag k = new CompoundTag();
            k.putString("LitBy", "");
            k.putLong("LitDay", -1);
            k.put("Players", new CompoundTag());
            k.put("Towns", new CompoundTag());
            k.put("Used", new CompoundTag());
            in.put("Kiln", k);
        }
        return in;
    }

    /**
     * v9 (ships are never destroyed): a wreck waiting to be made again is a crippled ship, which its owner's pad brings out
     * with everything built inside it, and what a wreck owed is cancelled. A dock at work on a wreck finishes at once and
     * gives back what it took.
     */
    static CompoundTag voyageCrippled(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Ships", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag owner = (CompoundTag) t, job = owner.getCompound("Job");
            boolean remade = job.getString("Kind").equals("WRECK");
            net.minecraft.nbt.ListTag hangar = owner.getList("Hangar", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < hangar.size(); i++) {
                CompoundTag ship = hangar.getCompound(i);
                boolean wreck = ship.getBoolean("Wrecked");
                ship.remove("Wrecked");
                ship.putBoolean("Crippled", wreck);
                if (wreck || remade && i == owner.getInt("Out")) ship.remove("Owed");
            }
            if (remade) {
                job.putString("Kind", "REFIT");
                job.putString("From", job.getString("To"));
                job.putInt("Done", 0);
            }
        }
        return in;
    }

    /** v10 (Spore parity C2): {@code Relics}: each team's relics found with where, the spots it has given up, and the sets that paid. */
    static CompoundTag voyageRelics(CompoundTag in) {
        if (!in.contains("Relics")) {
            CompoundTag r = new CompoundTag();
            r.put("Found", new CompoundTag());
            r.put("Spots", new CompoundTag());
            r.put("Paid", new CompoundTag());
            in.put("Relics", r);
        }
        return in;
    }

    /** World data {@code primordia_spire} (Spire). */
    public static final Migrations<CompoundTag> SPIRE = Versioned.nbt("spire")
            .step(0, Versioned.introduced())
            // Version 2: how each stage ended, and which members were away. A town that finished before has neither, which is how
            // Endings knows it: whether it used a last act tells which ending it was, and that is kept in another file.
            .step(1, d -> d)
            .build();

    /** World data {@code primordia_towns} (TownSavedData). */
    public static final Migrations<CompoundTag> TOWNS = Versioned.nbt("towns")
            .step(0, Versioned.introduced())
            // Version 2: town moods. Towns from before start a little happy, so none finds itself unhappy on the first load.
            .step(1, t -> {
                net.minecraft.nbt.ListTag moods = new net.minecraft.nbt.ListTag();
                for (net.minecraft.nbt.Tag town : t.getList("Towns", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                    net.minecraft.nbt.Tag id = ((CompoundTag) town).get("Id");
                    if (id == null) continue;
                    CompoundTag m = new CompoundTag();
                    m.put("Town", id.copy());
                    m.putDouble("Mood", 60);
                    for (String count : new String[] {"Angry", "Low", "Civic", "CivicCount"}) m.putInt(count, 0);
                    m.putBoolean("Walls", false);
                    CompoundTag timed = new CompoundTag();
                    for (String day : new String[] {"FestivalDay", "PartyDay", "RaidDay"}) timed.putLong(day, -1);
                    timed.putInt("FestivalStars", 0);
                    timed.putBoolean("RaidBeaten", false);
                    m.put("Timed", timed);
                    CompoundTag unrest = new CompoundTag();
                    unrest.putString("Kind", "CALM");
                    unrest.putLong("Since", -1);
                    unrest.putInt("Days", 0);
                    unrest.putBoolean("Held", false);
                    unrest.putString("Cause", "FOOD");
                    unrest.putInt("Value", 0);
                    m.put("Unrest", unrest);
                    moods.add(m);
                }
                t.put("Moods", moods);
                return t;
            })
            // Version 3: each building has a level. All that stood before are at the first.
            .step(2, t -> {
                for (net.minecraft.nbt.Tag b : t.getList("Buildings", net.minecraft.nbt.Tag.TAG_COMPOUND)) ((CompoundTag) b).putInt("Level", 1);
                return t;
            })
            // Version 4: one money. What the chests took in of wealth today counts as the money it is worth now. The stock of
            // wealth itself is folded into the town's fund when the server starts (TownStores.fold), as that is another file.
            .step(3, t -> {
                for (net.minecraft.nbt.Tag l : t.getList("Ledgers", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                    CompoundTag ledger = (CompoundTag) l;
                    for (String when : new String[] {"Today", "Over"}) {
                        if (!ledger.contains("Wealth" + when)) continue;
                        ledger.putInt("Money" + when, dev.primordia.core.civ.rival.RivalCityRules.worth(ledger.getInt("Wealth" + when)));
                        ledger.remove("Wealth" + when);
                    }
                }
                return t;
            })
            // Version 5: a mood comes from Spore's six sources. The number is kept, and drifts. Walls no longer make it, and nobody
            // protests for work: whoever did goes home, and a promise of it counts as kept.
            .step(4, SaveFormats::sixSources)
            .build();

    static CompoundTag sixSources(CompoundTag t) {
        for (net.minecraft.nbt.Tag m : t.getList("Moods", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag mood = (CompoundTag) m, unrest = mood.getCompound("Unrest");
            mood.remove("Walls");
            if (mood.getCompound("Promise").getString("Source").equals("WORK")) mood.remove("Promise");
            if (!unrest.getString("Cause").equals("WORK")) continue;
            unrest.putString("Cause", "FOOD");
            unrest.putInt("Value", 0);
            if (!unrest.getString("Kind").equals("PROTEST")) continue; // a riot runs its length
            unrest.putString("Kind", "CALM");
            unrest.putLong("Since", -1);
            unrest.putInt("Days", 0);
            unrest.putBoolean("Held", false);
            mood.putInt("Angry", 0);
            mood.putInt("Low", 0);
        }
        return t;
    }

    /** World data {@code primordia_influence} (InfluenceData). */
    public static final Migrations<CompoundTag> INFLUENCE = Versioned.nbt("influence")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_rival_acts} (RivalActs). */
    public static final Migrations<CompoundTag> RIVAL_ACTS = Versioned.nbt("rival_acts")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::rivalMinds)
            .step(2, SaveFormats::rivalPlans)
            .build();

    /** v2 (rival cities choose whom to go for): {@code Minds}, the side each went for last and its nemesis. Nobody has one until the next dawn. */
    static CompoundTag rivalMinds(CompoundTag in) {
        in.put("Minds", new CompoundTag());
        return in;
    }

    /** v3 (moves are chosen days ahead, and cities shore up): {@code Shores} and {@code Plans}, none yet. {@code Old} says that towns which hold a city by now need no introduction to them. */
    static CompoundTag rivalPlans(CompoundTag in) {
        CompoundTag plans = new CompoundTag();
        plans.putBoolean("Old", true);
        in.put("Plans", plans);
        in.put("Shores", new CompoundTag());
        return in;
    }

    /** World data {@code primordia_rival_cities} (RivalCityData). */
    public static final Migrations<CompoundTag> RIVAL_CITIES = Versioned.nbt("rival_cities")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::rivalCitiesBars)
            // v3 (city sheet): each city has a Garrison (squads, SquadNbt) and its four Voices. An older city has neither
            // and is given both from its id and size as it is read, the same every time, so the step changes nothing: the
            // version is there so that a release from before them warns before it saves a v3 file and drops them.
            .step(2, tag -> tag)
            // v4 (city prices): what a city has more or less of than usual ({@code Shelves}) says what it pays. The day each
            // want was first filled goes: it only kept the old double pay to once a day, so every good starts even.
            .step(3, tag -> {
                tag.remove("WantFilled");
                tag.put("Shelves", new CompoundTag());
                return tag;
            })
            // v5 (experience): what a squad has learnt is one number, {@code Xp}, and no longer fights won and days drilled; what kind it is, its troop says.
            .step(4, SaveFormats::squadsLearn)
            // v6 (rival armies): a city may have an {@code Army} out, and {@code Wounds} its squads took in the field. An older
            // one has neither, so the step changes nothing: it warns an older release before it drops them.
            .step(5, tag -> tag)
            .step(6, SaveFormats::squadsAreWhoTheyAre)
            // v8 (big cities): a city laid on a plan has a {@code Ground}. One without is the square city every city was, so the
            // step changes nothing: it warns an older release, which would build a square city into the middle of a big one.
            .step(7, tag -> tag)
            // v9 (castles): {@code Castles}, and how wide the ground of each place is ({@code Halves}). An older world has no castles, and its
            // cities get the width all of them had as it is read, so the step changes nothing: it warns an older release before it drops them.
            .step(8, tag -> tag)
            // v10 (conquest): {@code Conquest}, the places that came with the conquest of the world. No older world has any, so the step changes
            // nothing: it warns an older release, which would run 53 cities by the rules for seven.
            .step(9, tag -> tag)
            // v11 (cities below): the first cities of the sea floor and the caves ({@code Dwelling}). No older world has one, so the step
            // changes nothing: it warns an older release, which would never build them and lead their people out onto land.
            .step(10, tag -> tag)
            // v12 (far cities): {@code Far}, the cities past each town's ring, with {@code FarCastles} and {@code FarOn}. An older world has none and
            // gets none, so the step changes nothing: it warns an older release, which would ask a town to win them for its stage.
            .step(11, tag -> tag)
            // v13 (one race a city): Force, Influence and Trade belong to the city, each with one leader ({@code Races}).
            .step(12, SaveFormats::rivalCitiesRaces)
            .build();

    /**
     * v13: each town had three bars of its own at a city. Now the town that was furthest along on a bar leads it with what it had (the
     * one first in the file on a tie). A town that had something on a bar another leads is noted in {@code RacesMoved}, to be told once.
     * What a town that holds the city had on its bars goes, as nothing read it.
     */
    static CompoundTag rivalCitiesRaces(CompoundTag in) {
        java.util.Map<java.util.UUID, java.util.List<CompoundTag>> at = new java.util.LinkedHashMap<>();
        for (net.minecraft.nbt.Tag t : in.getList("Standings", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (t instanceof CompoundTag c && c.hasUUID("City") && c.hasUUID("Town")) at.computeIfAbsent(c.getUUID("City"), k -> new java.util.ArrayList<>()).add(c);
        net.minecraft.nbt.ListTag races = new net.minecraft.nbt.ListTag();
        CompoundTag moved = new CompoundTag();
        at.forEach((city, all) -> {
            CompoundTag race = new CompoundTag();
            java.util.Set<java.util.UUID> behind = new java.util.LinkedHashSet<>();
            java.util.Map.of("TradeBar", "TRADE", "SwayBar", "SWAY", "ForceBar", "FORCE").forEach((was, bar) -> {
                CompoundTag best = null;
                for (CompoundTag s : all) if (!s.contains("Held") && s.getInt(was) > (best == null ? 0 : best.getInt(was))) best = s;
                if (best == null) return;
                CompoundTag lead = new CompoundTag();
                lead.putUUID("Who", best.getUUID("Town"));
                lead.putInt("At", Math.min(100, best.getInt(was)) * 100);
                race.put(bar, lead);
                for (CompoundTag s : all) if (s != best && !s.contains("Held") && s.getInt(was) > 0) behind.add(s.getUUID("Town"));
            });
            if (!race.isEmpty()) {
                race.putUUID("City", city);
                races.add(race);
            }
            for (java.util.UUID town : behind) {
                net.minecraft.nbt.ListTag l = moved.getList(town.toString(), net.minecraft.nbt.Tag.TAG_STRING);
                l.add(net.minecraft.nbt.StringTag.valueOf(city.toString()));
                moved.put(town.toString(), l);
            }
        });
        for (net.minecraft.nbt.Tag t : in.getList("Standings", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (t instanceof CompoundTag c) for (String bar : java.util.List.of("TradeBar", "SwayBar", "ForceBar")) c.remove(bar);
        in.put("Races", races);
        in.put("RacesMoved", moved);
        return in;
    }

    /**
     * v7 (real garrisons): a city's squads say who it has, and no longer follow a number worked out from its size. They were
     * saved in line with that number, with everyone who was down or whose place was empty in their {@code Hurt}, so the
     * counts beside them ({@code GuardsDown}, {@code GuardsDownUntil}, {@code Wounds}) go. A city from before squads keeps its own: the loader makes them the hurt of the squads it is given.
     */
    static CompoundTag squadsAreWhoTheyAre(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Cities", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.contains("Garrison")) for (String key : java.util.List.of("GuardsDown", "GuardsDownUntil", "Wounds")) c.remove(key);
        }
        return in;
    }

    /** v5: each squad of a city's has learnt as much of what its rank takes as it had won or drilled towards the next one. */
    static CompoundTag squadsLearn(CompoundTag in) {
        java.util.List<String> ranks = java.util.List.of("LEVY", "GUARD", "VETERAN");
        int[] fights = {1, 3, 5}, takes = {2400, 4400, 7200};
        for (net.minecraft.nbt.Tag c : in.getList("Cities", net.minecraft.nbt.Tag.TAG_COMPOUND))
            for (net.minecraft.nbt.Tag x : ((CompoundTag) c).getList("Garrison", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag s = (CompoundTag) x;
                int rank = Math.max(0, ranks.indexOf(s.getString("Rank")));
                double way = Math.max((double) s.getInt("Wins") / fights[rank], rank == 0 ? s.getInt("Drill") / 3.0 : 0);
                s.putInt("Xp", (int) Math.round(takes[rank] * Math.max(0, Math.min(1, way))));
                s.remove("Wins");
                s.remove("Drill");
                s.remove("Kind"); // its troop, worked out from its people's body, says it now
            }
        return in;
    }

    /**
     * v2 (three bars): a town's one {@code Loyalty} at a city it doesn't hold becomes one of {@code TradeBar},
     * {@code SwayBar} and {@code ForceBar}; the other two start empty, so nobody loses what they had. It goes to the
     * route that brought in the most, by what its kept counts were worth in loyalty; with no counts, to the route of the
     * newest gain in the card's log; with none, to trade. A city the town holds keeps its loyalty, with its bars empty.
     * The count of contracts finished on time goes: it only took money off the old fixed price.
     */
    static CompoundTag rivalCitiesBars(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Standings", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            CompoundTag trade = c.getCompound("Progress").getCompound("trade");
            trade.remove("contractsOnTime");
            for (String bar : java.util.List.of("TradeBar", "SwayBar", "ForceBar")) c.putInt(bar, 0);
            if (c.contains("Held")) continue;
            CompoundTag influence = c.getCompound("Progress").getCompound("influence"), force = c.getCompound("Progress").getCompound("force");
            // A crate gave about 4 loyalty, an impressed visitor 2 and a festival 10; a city that rebelled kept 25.
            int byTrade = trade.getInt("deliveries") * 4, bySway = influence.getInt("impressed") * 2 + influence.getInt("festivals") * 10,
                    byForce = force.getInt("unrestUntil") > 0 ? 25 : 0;
            String bar = "TradeBar";
            if (byTrade + bySway + byForce > 0) {
                if (bySway > byTrade && bySway >= byForce) bar = "SwayBar";
                else if (byForce > byTrade) bar = "ForceBar";
            } else {
                for (net.minecraft.nbt.Tag e : c.getList("Events", net.minecraft.nbt.Tag.TAG_COMPOUND)) { // newest first
                    CompoundTag x = (CompoundTag) e;
                    String of = x.getBoolean("Relation") || x.getInt("Amount") <= 0 ? null : RIVAL_CITY_GAINS_V1.get(x.getString("What"));
                    if (of == null) continue;
                    bar = of;
                    break;
                }
            }
            c.putInt(bar, c.getInt("Loyalty"));
            c.putInt("Loyalty", 0);
        }
        return in;
    }

    /** The words v1's log used for each gain, and the bar that gain fills since v2. Never changes with the words in use now. */
    private static final java.util.Map<String, String> RIVAL_CITY_GAINS_V1 = java.util.Map.ofEntries(
            java.util.Map.entry("a delivery", "TradeBar"), java.util.Map.entry("a bulk delivery", "TradeBar"), java.util.Map.entry("a Fair", "TradeBar"),
            java.util.Map.entry("a citizen's request filled", "TradeBar"), java.util.Map.entry("a Feast", "SwayBar"),
            java.util.Map.entry("a Song festival", "SwayBar"), java.util.Map.entry("the Games", "SwayBar"), java.util.Map.entry("your landmark", "SwayBar"),
            java.util.Map.entry("an impressed visitor", "SwayBar"), java.util.Map.entry("your banner mast", "SwayBar"),
            java.util.Map.entry("the siege", "ForceBar"), java.util.Map.entry("won a siege", "ForceBar"));

    /**
     * World data {@code primordia_runtime_planets} (RuntimePlanetData): the recipe of every planet made while the server ran.
     * v2 (planet character): a recipe may carry {@code character} (who lives there, its day, sky, weather and life's
     * grade). A v1 recipe has none and reads as {@code PlanetCharacter.none}; with {@code upgradeSavedPlanets} on it
     * is dealt people, day, sky and weather the next time it opens (never hazards, land or finds). The step changes
     * nothing on disk: the version is there so that a release from before characters warns before it saves a v2 file
     * and drops them.
     * v3 (land forms): a recipe's {@code land} may carry {@code form} (a rift, a basin...). A recipe without one is plain
     * ground, as before. Nothing changes on disk: the version is there so that a release from before forms warns before
     * it saves a v3 file, which would drop the form and make the planet's new chunks plain beside the ones already made.
     * v4 (life in grades): a character's {@code grade}, {@code giant} and {@code ecology} now decide what lives on the
     * planet. Until v4 they were dealt and saved but read by nothing, so a kept planet has been fair and plain with no
     * giant, and the step takes the three out for it to stay so.
     * v5 (planet depth): a recipe may carry {@code depth} (caves of its own). One without it keeps the caves it had.
     * Nothing changes on disk: the version is there so that a release from before warns before it saves a v5 file, which
     * would drop the depth and make the planet's new chunks meet the old ones badly.
     * v6 (rises): a {@code depth} may carry {@code rises} (isles, arches and tables over its ground). As v5: nothing
     * changes on disk, and a release from before warns instead of cutting them in half.
     */
    public static final Migrations<CompoundTag> RUNTIME_PLANETS = Versioned.nbt("runtime_planets")
            .step(0, Versioned.introduced())
            .step(1, Versioned.introduced())
            .step(2, Versioned.introduced())
            .step(3, SaveFormats::planetsKeepTheirLife)
            .step(4, Versioned.introduced())
            .step(5, Versioned.introduced())
            .build();

    /** World data {@code primordia_planet_peoples} (PlanetPeoplesData): every tribe world's camps and city world's cities, by planet (0.31.x, P5-a). Version 3 may hold cities (P6-a), which an older one would drop. */
    public static final Migrations<CompoundTag> PLANET_PEOPLES = Versioned.nbt("planet_peoples")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::campsRememberByKind)
            .step(2, Versioned.introduced())
            .step(3, SaveFormats::monolithsAtWork)
            .build();

    /** v4 (Monoliths): {@code uplift} says which camp or city a Monolith raises, where it stands and how far it is. Nothing ever wrote the shape from before. */
    static CompoundTag monolithsAtWork(CompoundTag in) {
        CompoundTag peoples = in.getCompound("peoples");
        for (String planet : peoples.getAllKeys()) {
            CompoundTag none = new CompoundTag();
            none.putString("team", "");
            none.putInt("camp", -1);
            none.putInt("city", -1);
            for (String zero : new String[]{"x", "y", "z", "dawns"}) none.putInt(zero, 0);
            none.putBoolean("done", false);
            none.putInt("away", 0);
            none.putString("lapsed", "");
            peoples.getCompound(planet).put("uplift", none);
        }
        return in;
    }

    /**
     * P5-b: a camp keeps one memory a kind for each team, as brief G's engine does, where P5-a kept a list of events.
     * Events of a kind are summed into one, and {@code weight} becomes {@code value}.
     */
    static CompoundTag campsRememberByKind(CompoundTag in) {
        CompoundTag peoples = in.getCompound("peoples");
        for (String planet : peoples.getAllKeys()) {
            CompoundTag people = peoples.getCompound(planet);
            // Nobody is uplifting a people yet.
            if (!people.contains("uplift")) {
                CompoundTag up = new CompoundTag();
                up.putString("team", "");
                up.putLong("day", -1);
                people.put("uplift", up);
            }
            net.minecraft.nbt.ListTag camps = people.getList("camps", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (net.minecraft.nbt.Tag ct : camps) {
                if (!(ct instanceof CompoundTag camp)) continue;
                // No young counted apart, no harm, and no need yet.
                if (!camp.contains("life")) {
                    CompoundTag need = new CompoundTag();
                    need.putString("kind", "NONE");
                    need.putLong("since", 0);
                    need.putInt("other", -1);
                    need.putString("item", "");
                    need.putInt("progress", 0);
                    need.putLong("met_day", -1);
                    need.put("paid", new net.minecraft.nbt.ListTag());
                    CompoundTag life = new CompoundTag();
                    life.putInt("young", 0);
                    life.putInt("harm", 0);
                    life.put("need", need);
                    camp.put("life", life);
                }
                if (!camp.contains("teams", net.minecraft.nbt.Tag.TAG_COMPOUND)) continue;
                CompoundTag memories = camp.getCompound("teams").getCompound("memories");
                for (String team : memories.getAllKeys()) {
                    java.util.Map<String, CompoundTag> byKind = new java.util.LinkedHashMap<>();
                    for (net.minecraft.nbt.Tag mt : memories.getList(team, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                        if (!(mt instanceof CompoundTag m)) continue;
                        String kind = m.getString("kind");
                        double value = m.contains("value") ? m.getDouble("value") : m.getInt("weight");
                        CompoundTag into = byKind.computeIfAbsent(kind, k -> {
                            CompoundTag t = new CompoundTag();
                            t.putString("kind", k);
                            t.putDouble("value", 0);
                            t.putLong("day", 0);
                            t.putInt("times", 1);
                            t.putString("by", "");
                            return t;
                        });
                        into.putDouble("value", into.getDouble("value") + value);
                        into.putLong("day", Math.max(into.getLong("day"), m.getLong("day")));
                    }
                    net.minecraft.nbt.ListTag out = new net.minecraft.nbt.ListTag();
                    for (CompoundTag t : byKind.values()) {
                        // Within the kind's caps, as the engine keeps it.
                        var row = dev.primordia.core.galaxy.people.PeopleMemory.row(t.getString("kind"));
                        t.putDouble("value", Math.max(row.min(), Math.min(row.max(), t.getDouble("value"))));
                        if (t.getDouble("value") != 0) out.add(t);
                    }
                    memories.put(team, out);
                }
            }
        }
        return in;
    }

    static CompoundTag planetsKeepTheirLife(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("planets", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag planet) || !planet.contains("character", net.minecraft.nbt.Tag.TAG_COMPOUND)) continue;
            CompoundTag character = planet.getCompound("character");
            for (String unread : java.util.List.of("grade", "giant", "ecology")) character.remove(unread);
        }
        return in;
    }

    /** World data {@code primordia_wild_looks} (WildLooks): which way the world's wild species are made. */
    public static final Migrations<CompoundTag> WILD_LOOKS = Versioned.nbt("wild_looks")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_seas} (Seas): how high the sea stands in each chunk of a planet with one. */
    public static final Migrations<CompoundTag> SEAS = Versioned.nbt("seas")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_kin_stories} (KinStories): the deeds told of each creature, by its id. */
    public static final Migrations<CompoundTag> KIN_STORIES = Versioned.nbt("kin_stories")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_heroes} (Heroes): each player's kin and companions with a name, what they learnt and chose. */
    public static final Migrations<CompoundTag> HEROES = Versioned.nbt("heroes")
            .step(0, Versioned.introduced())
            // v2 (captains and governors): optional {@code Duty} of each, and {@code SetOut} of one who leads. An older world has none, so the step changes nothing: it
            // warns an older release before it drops them.
            .step(1, tag -> tag)
            // v3 (skills): what each learnt is a {@code Sheet} like a player's: 0 to 300 of a skill for what was points, five times the
            // square of 0 to 100. Governing is Providing. Fighting is one of three skills by the body they have, which a step can't
            // see, so it waits at {@code Fought}; {@code Heroes.settle} puts it where it belongs. What the day taught is forgotten.
            .step(2, SaveFormats::heroSheets)
            // v4 (talents): what each chose is in their {@code Sheet} too, as a player's is.
            .step(3, SaveFormats::heroTalents)
            // v5 (hearts): optional {@code Heart} of each: what they care for and how they feel. One without it gets theirs by their id ({@code Hero}).
            .step(4, tag -> tag)
            // v6 (sent to a city): a {@code Duty} may be {@code trade}, {@code perform} or {@code keep}. An older world has none, so the step changes nothing: it
            // warns an older release, which would take such a hero for one it can't read.
            .step(5, tag -> tag)
            // v7 (techniques): the talents of Tail and horns are techniques now. What a hero chose of the old ones is let go of, so that they choose again.
            .step(6, tag -> heroesWithout(tag, dev.primordia.core.skill.Talent.BEFORE_TAIL_TECHNIQUES))
            // v8 (techniques): the same for Claws and jaws. A hero had one way of fighting, so with v7 this lets go of all a hero chose in a fight.
            .step(7, tag -> heroesWithout(tag, dev.primordia.core.skill.Talent.BEFORE_CLAWS_TECHNIQUES))
            // v9 (techniques): and for Shooting. Heroes don't learn Running or Evading.
            .step(8, tag -> heroesWithout(tag, dev.primordia.core.skill.Talent.BEFORE_SHOOTING_TECHNIQUES))
            .build();

    /** World data {@code primordia_skills} (SkillsData): what each player has learnt. */
    public static final Migrations<CompoundTag> SKILLS = Versioned.nbt("skills")
            .step(0, Versioned.introduced())
            // v2 (talents): what somebody chose. An older world has none, so the step changes nothing: it warns an older release before it drops them.
            .step(1, tag -> tag)
            // v3 (techniques): the talents of Tail and horns are techniques now (docs/skills.md). What a player chose of the old ones is let go of: their
            // points stay, so each is offered again at once, from the techniques. They are taken out here and not just left unread, so that the file
            // says what the player has.
            .step(2, tag -> sheetsWithout(tag, dev.primordia.core.skill.Talent.BEFORE_TAIL_TECHNIQUES))
            // v4 (techniques): the same for Claws and jaws.
            .step(3, tag -> sheetsWithout(tag, dev.primordia.core.skill.Talent.BEFORE_CLAWS_TECHNIQUES))
            // v5 (techniques): and for Shooting, Running and Evading, which are all the skills of the body.
            .step(4, tag -> sheetsWithout(sheetsWithout(sheetsWithout(tag, dev.primordia.core.skill.Talent.BEFORE_SHOOTING_TECHNIQUES),
                    dev.primordia.core.skill.Talent.BEFORE_RUNNING_TECHNIQUES), dev.primordia.core.skill.Talent.BEFORE_EVADING_TECHNIQUES))
            .build();

    /** World data {@code primordia_roamers} (Roamers): the lords and robbers on the roads, what each is about, and what lords know of trouble on them. */
    public static final Migrations<CompoundTag> ROAMERS = Versioned.nbt("roamers")
            .step(0, Versioned.introduced())
            // v2 (stops): each lord's {@code Pack} of money, goods and captives, and the parties at {@code Home}. An older world has neither, so the step
            // changes nothing: it warns an older release before it drops them.
            .step(1, tag -> tag)
            .build();
    /** World data {@code primordia_hideouts} (Hideouts): the robbers' hideouts by the roads, who and what is in each, and the roads kept quiet where one fell. */
    public static final Migrations<CompoundTag> HIDEOUTS = Versioned.nbt("hideouts")
            .step(0, Versioned.introduced())
            .build();
    /** The leader of each rival city (docs/leaders.md). */
    public static final Migrations<CompoundTag> LEADERS = Versioned.nbt("leaders")
            .step(0, Versioned.introduced())
            // v2 (docs/clans.md): the families whose lord has no city. A save from before has none, and every lord of its keeps their city.
            .step(1, tag -> tag)
            .build();
    /** War and peace between rival civilizations (docs/wars.md). */
    public static final Migrations<CompoundTag> REALM_WARS = Versioned.nbt("realm_wars")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_lord_captives} (LordCaptives): the leaders of rival cities whom a town holds (docs/leaders.md). */
    public static final Migrations<CompoundTag> LORD_CAPTIVES = Versioned.nbt("lord_captives")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_oaths} (Oaths): the towns of players in the service of a ruler (docs/serving-a-ruler.md). */
    public static final Migrations<CompoundTag> OATHS = Versioned.nbt("oaths")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_won_over} (WonOver): when each lord last refused a town, and which heroes were lords (docs/winning-a-lord-over.md). */
    public static final Migrations<CompoundTag> WON_OVER = Versioned.nbt("won_over")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_town_names} (TownNames): what each town is known for by its deeds (docs/town-name.md). */
    public static final Migrations<CompoundTag> TOWN_NAMES = Versioned.nbt("town_names")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_march_events} (MarchTalk): what came up in each player's party on the road (docs/march-events.md). */
    public static final Migrations<CompoundTag> MARCH_EVENTS = Versioned.nbt("march_events")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_realm_pacts} (RealmPacts): which rival civilizations are allies, and who fights for whom (docs/alliances.md). */
    public static final Migrations<CompoundTag> REALM_PACTS = Versioned.nbt("realm_pacts")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_city_captives} (CityCaptives): a town's troops whom a rival city holds (docs/town-wars.md). */
    public static final Migrations<CompoundTag> CITY_CAPTIVES = Versioned.nbt("city_captives")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_war_payments} (WarPayments): money a peace carries, from the side behind to the side ahead (docs/wars.md). */
    public static final Migrations<CompoundTag> WAR_PAYMENTS = Versioned.nbt("war_payments")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_held_towns} (HeldTowns): towns of players a rival ruler took and holds (docs/held-towns.md). */
    public static final Migrations<CompoundTag> HELD_TOWNS = Versioned.nbt("held_towns")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_sides} (TownSides): what is remembered of the wars players' towns are in (docs/town-wars.md). */
    public static final Migrations<CompoundTag> TOWN_SIDES = Versioned.nbt("town_sides")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_lord_armies} (LordArmies): the armies rival lords have gathered (docs/lord-armies.md). */
    public static final Migrations<CompoundTag> LORD_ARMIES = Versioned.nbt("lord_armies")
            .step(0, Versioned.introduced())
            .build();

    /** Trade agreements between lands (docs/trade-agreements.md). */
    public static final Migrations<CompoundTag> TRADE_AGREEMENTS = Versioned.nbt("trade_agreements")
            .step(0, Versioned.introduced())
            .build();
    /** World data {@code primordia_lord_sieges} (LordSieges): the camps of rival lords before enemy cities (docs/sieges.md, "Lords who besiege"). */
    public static final Migrations<CompoundTag> LORD_SIEGES = Versioned.nbt("lord_sieges")
            .step(0, Versioned.introduced())
            // v2 (creatures ram by themselves): no rams in a camp's plan.
            .step(1, SaveFormats::lordsCampsHaveNoRams)
            .build();

    /** What a camp still has of its rams is gone, and whatever it was making comes next. One that had nothing else makes a catapult. */
    static CompoundTag lordsCampsHaveNoRams(CompoundTag in) {
        for (net.minecraft.nbt.Tag x : in.getList("Camps", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            var plan = t.getList("Plan", net.minecraft.nbt.Tag.TAG_STRING);
            var kept = new net.minecraft.nbt.ListTag();
            int made = Math.max(0, t.getInt("Built") - 1), gone = 0;
            for (int i = 0; i < plan.size(); i++) {
                if (!plan.getString(i).equals("ram")) kept.add(plan.get(i).copy());
                else if (i < made) gone++;
                else if (i == made) t.putInt("Work", 0);
            }
            if (kept.size() == plan.size()) continue;
            if (kept.isEmpty()) kept.add(net.minecraft.nbt.StringTag.valueOf("catapult"));
            t.putInt("Built", t.getInt("Built") - gone);
            t.put("Plan", kept);
        }
        return in;
    }

    /** World data {@code primordia_fiefs} (Fiefs): the places a town's leader gave to its members (docs/castles.md). */
    public static final Migrations<CompoundTag> FIEFS = Versioned.nbt("fiefs")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_recruits} (Recruits): the troops each city, village and tribe has on offer. */
    public static final Migrations<CompoundTag> RECRUITS = Versioned.nbt("recruits")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_errands} (Errands): the empires' freighters under way, and the posts that ran short. */
    public static final Migrations<CompoundTag> ERRANDS = Versioned.nbt("errands")
            .step(0, Versioned.introduced())
            .step(1, tag -> tag) // trips of other kinds than freight, losses and captains: nothing to change, but an older build says it can't read them
            .build();

    /** World data {@code primordia_robbery} (Robbery). */
    public static final Migrations<CompoundTag> ROBBERY = Versioned.nbt("robbery")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_tribe_offers} (TribeOffers). */
    public static final Migrations<CompoundTag> TRIBE_OFFERS = Versioned.nbt("tribe_offers")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_wellsprings} (WellspringWorld). */
    public static final Migrations<CompoundTag> WELLSPRINGS = Versioned.nbt("wellsprings")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::wellspringStores)
            .step(2, SaveFormats::spiceRoots)
            .step(3, SaveFormats::spiceBelow)
            .build();

    /**
     * v2 (wellsprings worked like Spore's sites): each has a {@code Store}, and a list of the towns winning it from its city.
     * An old one starts a dawn short of full, so that the town holding it hears the next morning that there is something to fetch.
     */
    static CompoundTag wellspringStores(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sites", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            c.putInt("Store", 48);
            c.put("Claims", new net.minecraft.nbt.ListTag());
        }
        in.put("Loads", new net.minecraft.nbt.ListTag());
        in.put("Bribed", new net.minecraft.nbt.ListTag());
        return in;
    }

    /**
     * v3 (caves under spice wellsprings): each has a {@code Root}. A spice wellspring's is full and is carved when its land is next
     * loaded; a city that holds one already has had its days to dig down.
     */
    static CompoundTag spiceRoots(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sites", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            boolean spice = c.getString("Kind").equals("gold");
            CompoundTag root = new CompoundTag();
            root.putString("State", spice ? "waiting" : "none");
            root.putInt("Y", 0);
            root.putInt("Store", spice ? 40 : 0);
            root.putBoolean("Reached", false);
            root.putInt("Dug", spice && c.getString("State").equals("city") ? 3 : 0);
            root.putInt("Spin", -1);
            root.putInt("Steps", 0);
            root.putInt("Cut", 0);
            c.put("Root", root);
        }
        return in;
    }

    /**
     * v4 (spice only from the caves): a spice wellspring gives what is in its cave and nothing above. One a town holds and whose cave
     * nobody has reached keeps its store above, and {@code Surface} says that it fills up as before until then. What the others had above is gone.
     */
    static CompoundTag spiceBelow(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sites", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c) || !c.getString("Kind").equals("gold") || c.getCompound("Root").getString("State").equals("none")) continue;
            if (!c.getString("State").equals("town")) c.putInt("Store", 0);
            else if (!c.getCompound("Root").getBoolean("Reached")) c.putBoolean("Surface", true);
        }
        return in;
    }

    /** World data {@code primordia_signal_posts} (SignalPosts). */
    public static final Migrations<CompoundTag> SIGNAL_POSTS = Versioned.nbt("signal_posts")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_waystations} (Waystations). */
    public static final Migrations<CompoundTag> WAYSTATIONS = Versioned.nbt("waystations")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_roads} (Roads): each road's line, surveyed ground and how far it is paved. */
    public static final Migrations<CompoundTag> ROADS = Versioned.nbt("roads")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_shaping} (Shaping): the Shaper's Halls' orders, and the day of each town's last. */
    public static final Migrations<CompoundTag> SHAPING = Versioned.nbt("shaping")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_grand_acts} (GrandActs): each town's rests, the acts that wait for a siege, and its last act. */
    public static final Migrations<CompoundTag> GRAND_ACTS = Versioned.nbt("grand_acts")
            .step(0, Versioned.introduced())
            .build();

    /**
     * World data {@code primordia_vehicles} (VehicleSavedData). From v2 a design in the book may be a {@code v3} line, one
     * built from parts; older lines stay as they were written and are read as before.
     * From v3 it says which vehicles harvest and what is being built, for the limit on a town's vehicles.
     * From v4 a design is an entry with an id and who saved it, players have garages of their own, a vehicle knows the
     * design it was built from, and lost vehicles are remembered.
     * From v5 a wreck holds its cargo here ({@code Wrecks}) in place of things on the ground, and a lost vehicle's plate counts more.
     * From v7 each vehicle, and each being built, says whether it goes on land, on water or in the air ({@code Domain}), as each has a limit of its own.
     */
    public static final Migrations<CompoundTag> VEHICLES = Versioned.nbt("vehicles")
            .step(0, Versioned.introduced())
            .step(1, t -> t)
            .step(2, t -> t) // which vehicles harvest is seen again when each loads; builds under way before this aren't counted
            .step(3, SaveFormats::bookToShelf)
            .step(4, t -> t) // nothing lay about before
            .step(5, t -> t) // nobody had vehicles of their own
            .step(6, t -> t) // what each goes on is taken from its design as the file is read, and seen again when it loads
            .build();

    /** vehicles v3 -> v4: each line of a town's book is a design on its shelf, in order, and a vehicle is matched to one by name until it loads and shows its own. */
    private static CompoundTag bookToShelf(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Towns", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag town = (CompoundTag) t;
            net.minecraft.nbt.ListTag shelf = new net.minecraft.nbt.ListTag();
            java.util.Map<String, java.util.UUID> names = new java.util.HashMap<>();
            String of = town.hasUUID("Town") ? town.getUUID("Town").toString() : "";
            for (net.minecraft.nbt.Tag line : town.getList("Book", net.minecraft.nbt.Tag.TAG_STRING)) {
                String code = line.getAsString();
                String[] f = code.split("\\|", 4);
                int at = f[0].equals("v3") ? 2 : 1;
                String name = f.length > at ? f[at] : "";
                // The same id however often the same file is read.
                java.util.UUID id = java.util.UUID.nameUUIDFromBytes((of + "/" + shelf.size() + "/" + code).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                CompoundTag d = new CompoundTag();
                d.putUUID("Id", id);
                d.putString("Name", name);
                d.putString("Code", code);
                d.putString("Author", ""); // the town
                d.putLong("Created", 0);
                d.putLong("Updated", 0);
                d.putBoolean("Locked", false);
                shelf.add(d);
                names.putIfAbsent(name.toLowerCase(java.util.Locale.ROOT), id);
            }
            town.remove("Book");
            town.put("Shelf", shelf);
            for (net.minecraft.nbt.Tag v : town.getList("Fleet", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag craft = (CompoundTag) v;
                java.util.UUID design = names.get(craft.getString("Name").toLowerCase(java.util.Locale.ROOT));
                if (design != null) craft.putUUID("Design", design);
                craft.putBoolean("Adopt", true); // a name is a guess: a vehicle keeps its own where the book gave its design a number
            }
        }
        return in;
    }

    /** World data {@code primordia_city_markets} (Markets): each rival city's stock and purse, the caravans on the road and the prices each player saw. */
    public static final Migrations<CompoundTag> CITY_MARKETS = Versioned.nbt("city_markets")
            .step(0, Versioned.introduced())
            // v2 (trade rank): optional {@code Traders}, each player's profit and the crates they bought. An older world has
            // none, so the step changes nothing: it warns an older release before it drops them. In the same release each city got
            // an optional {@code Supply}, what it is used to having: without it that is what it has.
            .step(1, tag -> tag)
            // v3 (skills): the profit each player made, which gave their trade rank, is their Trading, 0 to 300 on their sheet
            // ({@link #SKILLS}). The step parks it at {@code Trading}; {@code Skills.adopt} takes it from there.
            .step(2, SaveFormats::profitToSheet)
            .build();

    /** World data {@code primordia_city_looks} (CityLooks): the look each piece of a held city stands in. */
    public static final Migrations<CompoundTag> CITY_LOOKS = Versioned.nbt("city_looks")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_hands} (CityHands): where those who hold a city placed or broke blocks in it. */
    public static final Migrations<CompoundTag> CITY_HANDS = Versioned.nbt("city_hands")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_civilizations} (Civilizations): which rival cities stand under which ruler. */
    public static final Migrations<CompoundTag> CIVILIZATIONS = Versioned.nbt("civilizations")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_conquest} (Conquest): how far the conquest of the world is, all its places, and the towns in it. */
    public static final Migrations<CompoundTag> CONQUEST = Versioned.nbt("conquest")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_war_maps} (WarMaps): the plans a town's members pinned on its war map, and who has seen them. */
    public static final Migrations<CompoundTag> WAR_MAPS = Versioned.nbt("war_maps")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_walls} (TownWallLayer): the land each town's wall was fitted to. */
    public static final Migrations<CompoundTag> TOWN_WALLS = Versioned.nbt("town_walls")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_places} (TownPlaceLayer): how high the places of each Capital stand. */
    public static final Migrations<CompoundTag> TOWN_PLACES = Versioned.nbt("town_places")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_ground} (TownGroundLayer): whether each town's citizens may level it, the land at its gates, and how far they are. */
    public static final Migrations<CompoundTag> TOWN_GROUND = Versioned.nbt("town_ground")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_own_plans} (OwnPlans): the buildings towns have copied, and which kinds they raise to them. */
    public static final Migrations<CompoundTag> OWN_PLANS = Versioned.nbt("own_plans")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_drafts} (TownDrafts): what each town has pencilled in on its plan, and whether its builders work through it. */
    public static final Migrations<CompoundTag> TOWN_DRAFTS = Versioned.nbt("town_drafts")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_plans} (CityPlanning): what a town has had put in the wards of a city it holds. */
    public static final Migrations<CompoundTag> CITY_PLANS = Versioned.nbt("city_plans")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_scenes} (SceneStands): each Scene Stand, what it plays and when. */
    public static final Migrations<CompoundTag> SCENES = Versioned.nbt("scenes")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_missions} (CityAsks): each town's answered asks, and how each stands. */
    public static final Migrations<CompoundTag> MISSIONS = Versioned.nbt("missions")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_atlas_land} (AtlasLands): the land each town's members have explored, for its Atlas. */
    public static final Migrations<CompoundTag> ATLAS_LAND = Versioned.nbt("atlas_land")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_crews} (Crews): each town's crew shares and who leads each group. */
    public static final Migrations<CompoundTag> TOWN_CREWS = Versioned.nbt("town_crews")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_families} (Townsfolk): each town's people, the names of its Houses and those on their way to it. */
    public static final Migrations<CompoundTag> TOWN_FAMILIES = Versioned.nbt("town_families")
            .step(0, Versioned.introduced())
            // Version 2: towns fill by themselves. A family's House keeps its name, a settled family's people the trade they learnt,
            // a Rooted one's trade its help for good, and one on its way comes as four newcomers. Offers and orders are gone.
            .step(1, SaveFormats::withoutFamilies)
            .build();

    private static CompoundTag withoutFamilies(CompoundTag root) {
        Map<String, String> helps = Map.of("gatherer", "feed", "hunter", "feed", "fisher", "feed", "builder", "mend", "miner", "dig", "trader", "stall", "healer", "heal", "crier", "cheer");
        CompoundTag towns = root.getCompound("Towns");
        for (String id : List.copyOf(towns.getAllKeys())) {
            CompoundTag was = towns.getCompound(id), homes = was.getCompound("Homes"), cities = was.getCompound("Cities");
            CompoundTag now = new CompoundTag(), names = new CompoundTag(), lived = new CompoundTag();
            net.minecraft.nbt.ListTag kept = new net.minecraft.nbt.ListTag(), waiting = new net.minecraft.nbt.ListTag();
            for (String plot : homes.getAllKeys()) {
                CompoundTag f = homes.getCompound(plot), name = new CompoundTag(), had = new CompoundTag();
                name.putString("Word", f.getString("Name"));
                name.putInt("Nth", f.contains("Nth") ? f.getInt("Nth") : 1);
                names.put(plot, name);
                String step = f.getString("Step"), help = helps.get(f.getString("Trade"));
                boolean settled = step.equals("SETTLED") || step.equals("ROOTED");
                had.putString("Job", settled ? f.getString("Trade") : "");
                if (f.contains("City")) had.putString("City", f.getString("City"));
                if (settled || f.contains("City")) lived.put(plot, had);
                net.minecraft.nbt.StringTag gives = help == null ? null : net.minecraft.nbt.StringTag.valueOf(help);
                if (step.equals("ROOTED") && gives != null && !kept.contains(gives)) kept.add(gives);
            }
            for (net.minecraft.nbt.Tag x : was.getList("Coming", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                CompoundTag f = ((CompoundTag) x).getCompound("Family"), group = new CompoundTag();
                if (f.contains("City")) group.putString("City", f.getString("City"));
                group.putInt("Count", 4);
                waiting.add(group);
            }
            now.put("Names", names);
            now.put("Lived", lived);
            now.put("Kept", kept);
            now.put("Waiting", waiting);
            if (cities.getAllKeys().stream().anyMatch(c -> cities.getCompound(c).getInt("Order") > 0)) now.putBoolean("Ordered", true);
            towns.put(id, now);
        }
        root.put("Towns", towns);
        return root;
    }

    /** World data {@code primordia_anthems} (Anthems): each town's tune and who wrote it, and when each player was last at home. */
    public static final Migrations<CompoundTag> ANTHEMS = Versioned.nbt("anthems")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_roles} (Roles): stewards, offices, saved homes and when each leader was last seen. */
    public static final Migrations<CompoundTag> TOWN_ROLES = Versioned.nbt("town_roles")
            .step(0, Versioned.introduced())
            // Version 2: each town's saved member list (civ.Residents). Nobody has a saved home in an older world: everyone
            // lives where the old rule puts them (the team's oldest town) until they pick a town or their team changes.
            .step(1, t -> {
                if (!t.contains("Residents")) t.put("Residents", new net.minecraft.nbt.ListTag());
                return t;
            })
            // Version 3: the three offices (TownRoles.Office). Nobody holds one in an older world.
            .step(2, t -> {
                if (!t.contains("Offices")) t.put("Offices", new net.minecraft.nbt.ListTag());
                return t;
            })
            // Version 4: who has come to Civilization (RivalCities.grown). They are noted as they come on; an Atlas never gets shorter meanwhile.
            .step(3, t -> {
                if (!t.contains("Grown")) t.put("Grown", new net.minecraft.nbt.ListTag());
                return t;
            })
            .build();

    /** World data {@code primordia_town_diplomacy} (Diplomacy): rivals, alliance offers, Peaceful or Open, truces. */
    public static final Migrations<CompoundTag> TOWN_DIPLOMACY = Versioned.nbt("town_diplomacy")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_free_cities} (FreeCities): the free cities, the town pairs that raised them, holders. */
    public static final Migrations<CompoundTag> FREE_CITIES = Versioned.nbt("free_cities")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_city_contests} (Contest): who is ahead at each held city, each town's first wins. */
    public static final Migrations<CompoundTag> CITY_CONTESTS = Versioned.nbt("city_contests")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_wars} (TownWars): wars between player towns, their aims, peace offers. */
    public static final Migrations<CompoundTag> TOWN_WARS = Versioned.nbt("town_wars")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_player_sieges} (PlayerSieges): sieges set for dusk and each town's safe days. */
    public static final Migrations<CompoundTag> PLAYER_SIEGES = Versioned.nbt("player_sieges")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_town_trade} (TownTrade): routes between player towns, day counters, set wants. */
    public static final Migrations<CompoundTag> TOWN_TRADE = Versioned.nbt("town_trade")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_garrisons} (Garrisons): each town's troops, and the bodies of their species. */
    public static final Migrations<CompoundTag> GARRISONS = Versioned.nbt("garrisons")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::squadsAreTroops)
            .step(2, in -> in)
            .build();

    /** World data {@code primordia_armies} (Armies): the troops who are out, with whom and where. */
    public static final Migrations<CompoundTag> ARMIES = Versioned.nbt("armies")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::squadsAreTroops)
            .step(2, in -> in)
            .build();

    /**
     * v2 of garrisons and armies: squads were citizens, and are troops now. Who they were takes other files to tell, so what
     * was saved is put aside as it is for OldSquads, which reads it once the world is open.
     * v3: {@code Captives} and {@code Willing} beside the stacks of a garrison or party. Without them nobody is held; the step
     * is there so that an older game warns before it drops them.
     */
    static CompoundTag squadsAreTroops(CompoundTag in) {
        for (String key : java.util.List.of("Towns", "Parties", "Bodies")) {
            net.minecraft.nbt.Tag was = in.get(key);
            if (was == null) continue;
            in.remove(key);
            in.put("Old" + key, was);
        }
        return in;
    }

    /** World data {@code primordia_guard_posts} (GuardPosts). */
    public static final Migrations<CompoundTag> GUARD_POSTS = Versioned.nbt("guard_posts")
            .step(0, Versioned.introduced())
            .build();

    /**
     * World data {@code primordia_sieges} (Sieges). Since v2 also, with no step of their own because a siege without
     * them loads as it is: {@code Camp} and {@code Ladders}. A gate was always saved as the
     * share of it that is broken, so its old meter is the same share of its health.
     */
    public static final Migrations<CompoundTag> SIEGES = Versioned.nbt("sieges")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::siegeCampsHavePlots)
            // v3 (sieges in phases): what the walls have lost, how long the camp stood and was manned, a sally, and who leads it. An older siege has
            // none of it, so the step changes nothing.
            .step(2, tag -> tag)
            // v4 (sieges by Bannerlord's rules): a breach with what stood there, and the walls that mend after a siege. An older siege has neither.
            .step(3, SaveFormats::siegesHaveNoSallyDay)
            // v5: an assault has no time limit and its defenders no waves. One that was being fought begins again.
            .step(4, SaveFormats::siegesHaveNoWaves)
            // v6 (creatures climb by themselves): the town is owed the materials of each ladder it had at a wall.
            .step(5, SaveFormats::siegesHaveNoLadders)
            .build();

    static CompoundTag siegesHaveNoLadders(CompoundTag in) {
        for (net.minecraft.nbt.Tag x : in.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            int ladders = t.getList("Ladders", net.minecraft.nbt.Tag.TAG_COMPOUND).size();
            if (ladders > 0) t.putInt("Owed", 5 * ladders);
            t.remove("Ladders");
        }
        return in;
    }

    static CompoundTag siegesHaveNoWaves(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND)) for (String k : java.util.List.of("Assault", "Wave")) ((CompoundTag) t).remove(k);
        return in;
    }

    /** v4: a garrison comes out whenever it is strong enough, so the day it last did is no longer kept. */
    static CompoundTag siegesHaveNoSallyDay(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND)) ((CompoundTag) t).remove("SallyDay");
        return in;
    }

    /** v2 (the camp's plots): what a camp was assembling, in the order it was started, takes a plot each. */
    static CompoundTag siegeCampsHavePlots(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Sieges", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            int plot = 0;
            for (net.minecraft.nbt.Tag b : ((CompoundTag) t).getList("Builds", net.minecraft.nbt.Tag.TAG_COMPOUND))
                if (b instanceof CompoundTag c && !c.contains("Plot")) c.putInt("Plot", plot++);
        }
        return in;
    }

    /** World data {@code primordia_town_raids} (TownRaids). */
    public static final Migrations<CompoundTag> TOWN_RAIDS = Versioned.nbt("town_raids")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_alliances} (AllianceSavedData). */
    public static final Migrations<CompoundTag> ALLIANCES = Versioned.nbt("alliances")
            .step(0, Versioned.introduced())
            .build();

    /**
     * World data {@code primordia_rivals} (RivalSavedData).
     * v3 (early peoples, {@code docs/early-peoples.md}): a rival's {@code Tribe} may be all zeroes, a free tribe that
     * faces nobody yet. Older files have none, so the step changes nothing.
     */
    public static final Migrations<CompoundTag> RIVALS = Versioned.nbt("rivals")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::rivalTradePoints)
            .step(2, tag -> tag)
            .step(3, SaveFormats::rivalMeetings)
            .step(4, tag -> tag) // v5: the first tribes of the sea and the caves (Dwelling), which an older game would put on land
            .step(5, SaveFormats::rivalNames)
            .step(6, SaveFormats::rivalMarket)
            .build();

    /**
     * v7 (Dec 2026, {@code docs/tribe-market.md}): tribes swap goods now, and there are no requests, Trader runs or price for a pact.
     * A rival that had been traded with is marked to have its request called off, and one whose pact waited for its price to have
     * that honoured; both happen when its chief is next there ({@code Rivals.check}). A won rival keeps only that it was traded with.
     */
    public static CompoundTag rivalMarket(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c) || !c.contains("Trade")) continue;
            CompoundTag was = c.getCompound("Trade"), now = new CompoundTag();
            if (was.contains("Settle")) continue;
            boolean started = was.getBoolean("Started") || was.getInt("Deliveries") > 0;
            now.putBoolean("Started", started);
            now.putString("Settle", (!started || c.contains("WonBy") ? dev.primordia.core.tribe.RivalTribe.Settle.NOTHING
                    : was.getInt("Deliveries") >= 4 && !c.getCompound("Meeting").getBoolean("Pact") ? dev.primordia.core.tribe.RivalTribe.Settle.PACT
                    : dev.primordia.core.tribe.RivalTribe.Settle.REQUEST).name());
            c.put("Trade", now);
        }
        return in;
    }

    /** v6 (Dec 2026): no two rivals of a tribe have the same name. The first keeps it, and the others get one of their own. */
    static CompoundTag rivalNames(CompoundTag in) {
        java.util.Map<java.util.UUID, java.util.Set<String>> names = new java.util.HashMap<>();
        var list = in.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (boolean first : new boolean[]{true, false}) for (net.minecraft.nbt.Tag t : list) { // every name in use is known before a new one is given
            if (!(t instanceof CompoundTag c) || !c.hasUUID("Tribe") || c.getUUID("Tribe").equals(dev.primordia.core.tribe.RivalTribe.NOBODY)) continue;
            var used = names.computeIfAbsent(c.getUUID("Tribe"), k -> new java.util.HashSet<>());
            if (first) {
                if (!used.add(c.getString("Name").toLowerCase(java.util.Locale.ROOT))) c.putBoolean("SameName", true);
            } else if (c.contains("SameName")) {
                c.remove("SameName");
                String name = dev.primordia.core.tribe.RivalTribe.otherName(c.getLong("Seed"), n -> used.contains(n.toLowerCase(java.util.Locale.ROOT)));
                used.add(name.toLowerCase(java.util.Locale.ROOT));
                c.putString("Name", name);
            }
        }
        return in;
    }

    /**
     * v4 (Tribe plan, step 7): a rival is won on its relation meter, not by counting three performances or twelve route
     * points. What an unwon rival had come to is written down as meter it is owed, which it gets when its tribe next
     * looks at it ({@code Rivals.check}); the counts themselves stay.
     */
    static CompoundTag rivalMeetings(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c) || c.contains("WonBy") || c.contains("Meeting")) continue;
            int owed = dev.primordia.core.tribe.RivalWants.cameTo(c.getInt("TrialsPassed"), c.getCompound("Trade").getInt("Deliveries"));
            if (owed == 0) continue;
            CompoundTag m = new CompoundTag();
            m.putInt("Owed", owed);
            c.put("Meeting", m);
        }
        return in;
    }

    /**
     * v2 (Dec 2026, trade deals and the pact, gone again in v7): a trade route's "Deliveries" counted
     * deliveries, six to a win; it is route points now, twelve to the pact. Each delivery becomes two points, so a route
     * keeps its share of the way, and the route has no deal posted yet.
     */
    public static CompoundTag rivalTradePoints(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Rivals", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c) || !c.contains("Trade")) continue;
            CompoundTag tr = c.getCompound("Trade");
            if (tr.contains("Deal")) continue;
            tr.putInt("Deliveries", Math.min(12, tr.getInt("Deliveries") * 2));
            tr.putInt("Deal", 0);
            tr.putLong("DealDay", -1);
        }
        return in;
    }

    /** World data {@code primordia_tribe_cards} (TribeCards). */
    public static final Migrations<CompoundTag> TRIBE_CARDS = Versioned.nbt("tribe_cards")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_tribes} (TribeSavedData). */
    public static final Migrations<CompoundTag> TRIBES = Versioned.nbt("tribes")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_tribe_upgrades} (TribeUpgradeData). */
    public static final Migrations<CompoundTag> TRIBE_UPGRADES = Versioned.nbt("tribe_upgrades")
            .step(0, Versioned.introduced())
            // v2 (colonist training): {@code ColonistTier} of each. An older world has none, so the step changes nothing: it
            // warns an older release before it drops what was bought.
            .step(1, tag -> tag)
            .step(2, SaveFormats::trainingToRefund)
            .build();

    /**
     * v3 (bodies for jobs): kin training and job mastery are gone, and what they had cost waits as {@code Refund} until the
     * tribe's chief is seen ({@code TribeUpgradeData.refund}). A colony's training stays.
     */
    static CompoundTag trainingToRefund(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Tribes", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            CompoundTag ranks = c.getCompound("Mastery");
            Map<String, Integer> mastery = new java.util.HashMap<>();
            for (String job : ranks.getAllKeys()) mastery.put(job, ranks.getInt(job));
            int back = dev.primordia.core.tribe.TrainingRefund.dna(c.getInt("KinTier"), mastery);
            c.remove("KinTier");
            c.remove("Mastery");
            if (back > 0) c.putInt("Refund", back);
        }
        return in;
    }

    /** World data {@code primordia_tribe_bodies} (JobBodyData): the bodies designed for a tribe's jobs. */
    public static final Migrations<CompoundTag> TRIBE_BODIES = Versioned.nbt("tribe_bodies")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_tribe_work} (TribeWorkData). */
    public static final Migrations<CompoundTag> TRIBE_WORK = Versioned.nbt("tribe_work")
            .step(0, Versioned.introduced())
            .step(1, SaveFormats::tribeWorkAutoOff)
            .step(2, SaveFormats::tribeWorkFreeSpear)
            .step(3, SaveFormats::tribeWorkArmoury)
            .build();

    /**
     * v4 (Tribe plan, step 6): one Armoury in place of three weapon racks, and a Drum Circle with a place for each
     * instrument in place of three stands. The first rack that stands (or is being mended) becomes the tribe's Armoury and
     * the first such stand its Drum Circle, if it has none yet; they keep their work orders, so every block stays where it
     * is. The rest stay the tribe's as they were, and so does one still being raised. Whom each rack armed becomes which
     * weapon each job takes. The jobs themselves are read as the six by {@link dev.primordia.core.job.JobFold}, since a
     * town keeps all of them.
     */
    static CompoundTag tribeWorkArmoury(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            net.minecraft.nbt.ListTag huts = c.getList("Huts", net.minecraft.nbt.Tag.TAG_COMPOUND);
            java.util.Set<String> had = new java.util.LinkedHashSet<>();
            for (net.minecraft.nbt.Tag h : huts)
                if (h instanceof CompoundTag ht && (ht.getBoolean("Done") || ht.getBoolean("Repair")) && ht.getString("Kind").startsWith("rack_")) had.add(ht.getString("Kind").substring(5));
            firstBecomes(huts, "rack_", "armoury");
            firstBecomes(huts, "stand_", "drum_circle");
            if (!c.contains("Gear")) continue;
            CompoundTag gear = c.getCompound("Gear");
            if (gear.getBoolean("FreeSpear")) had.add("spear");
            CompoundTag arms = gear.getCompound("Arms");
            gear.remove("Arms");
            CompoundTag jobs = new CompoundTag();
            pick(jobs, "hunter", "hunters", "guards", "spear", had, arms);
            pick(jobs, "guard", "guards", "hunters", "axe", had, arms);
            if (!jobs.isEmpty()) gear.put("Jobs", jobs);
        }
        return in;
    }

    /** The first standing hut whose kind begins with {@code old} becomes {@code kind}; else the first being mended. Not if there is one already. */
    private static void firstBecomes(net.minecraft.nbt.ListTag huts, String old, String kind) {
        CompoundTag best = null;
        for (net.minecraft.nbt.Tag h : huts) {
            if (!(h instanceof CompoundTag ht)) continue;
            if (kind.equals(ht.getString("Kind"))) return;
            if (!ht.hasUUID("Order") || !ht.getString("Kind").startsWith(old)) continue;
            if (ht.getBoolean("Done") && (best == null || !best.getBoolean("Done")) || best == null && ht.getBoolean("Repair")) best = ht;
        }
        if (best != null) best.putString("Kind", kind);
    }

    /**
     * The weapon a job takes from now on, where the chief had set a rack to arm only one of the two: one kept for this
     * job, else one that wasn't kept for the other. Nothing is written while the usual weapon will do.
     */
    private static void pick(CompoundTag jobs, String job, String mine, String theirs, String usual, java.util.Set<String> had, CompoundTag arms) {
        java.util.List<String> own = new java.util.ArrayList<>(), any = new java.util.ArrayList<>();
        for (String w : had) {
            String a = arms.getString(w);
            if (a.equals(mine)) own.add(w);
            else if (!a.equals(theirs)) any.add(w);
        }
        java.util.List<String> from = own.isEmpty() ? any : own;
        if (own.isEmpty() && any.size() == had.size()) return; // no rack was set for one of the two: the hardest hitter they have, as before
        if (!from.isEmpty() && !from.contains(usual)) jobs.putString(job, from.get(0));
    }

    /**
     * v3 (tribe tools, brief T1): the spear a Watch Post gave hunters moves to its own rack. A tribe saved with a Watch
     * Post, standing or being repaired, owns a spear rack that needs no building, so nothing gets weaker.
     */
    static CompoundTag tribeWorkFreeSpear(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (!(t instanceof CompoundTag c)) continue;
            boolean post = false;
            for (net.minecraft.nbt.Tag h : c.getList("Huts", net.minecraft.nbt.Tag.TAG_COMPOUND))
                if (h instanceof CompoundTag ht && "watch_post".equals(ht.getString("Kind")) && (ht.getBoolean("Done") || ht.getBoolean("Repair"))) post = true;
            if (!post) continue;
            CompoundTag gear = c.getCompound("Gear");
            gear.putBoolean("FreeSpear", true);
            c.put("Gear", gear);
        }
        return in;
    }

    /**
     * v2 (job system redesign): Auto head counts, locked counts, pins and the job order. A tribe saved before keeps the
     * counts its chief set: Auto starts off for it (new tribes start with it on).
     */
    static CompoundTag tribeWorkAutoOff(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Work", net.minecraft.nbt.Tag.TAG_COMPOUND))
            if (t instanceof CompoundTag c && !c.contains("Auto")) c.putBoolean("Auto", false);
        return in;
    }

    // ---- State under way, saved from foundations step 4 (each file is new, so v1 is its first version) -------------

    /** World data {@code primordia_tribe_moves} (TribeMoves): tribes that packed up their camp to live elsewhere. */
    public static final Migrations<CompoundTag> TRIBE_MOVES = Versioned.nbt("tribe_moves")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_notices} (Notices): messages kept for a player's next login. */
    public static final Migrations<CompoundTag> NOTICES = Versioned.nbt("notices")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_player_siege_fights} (PlayerSieges): sieges between player towns being fought tonight. */
    public static final Migrations<CompoundTag> PLAYER_SIEGE_FIGHTS = Versioned.nbt("player_siege_fights")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_siege_nights} (Sieges): how far tonight has got at each besieged rival city. */
    public static final Migrations<CompoundTag> SIEGE_NIGHTS = Versioned.nbt("siege_nights")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_tribe_rivalry} (TribeRivalry): open challenges and friendship offers between tribes. */
    public static final Migrations<CompoundTag> TRIBE_RIVALRY = Versioned.nbt("tribe_rivalry")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_colony_posts} (ColonyPosts): the soldiers each town has at its colonies, those on the way, and their food. */
    public static final Migrations<CompoundTag> COLONY_POSTS = Versioned.nbt("colony_posts")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_colony_vehicles} (ColonyVehicles): what each colony's Works builds, and the vehicles built there with what they haul. */
    public static final Migrations<CompoundTag> COLONY_VEHICLES = Versioned.nbt("colony_vehicles")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_wagers} (Wagers): what two players put into a song match, until each has what is theirs. */
    public static final Migrations<CompoundTag> WAGERS = Versioned.nbt("wagers")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_battlefields} (FieldBook): what each square of the map a battle was fought on is like. */
    public static final Migrations<CompoundTag> BATTLEFIELDS = Versioned.nbt("battlefields")
            .step(0, Versioned.introduced())
            .build();

    /** World data {@code primordia_sickness} (Sicknesses): the sick planets, and when each town's reach last fell sick. */
    public static final Migrations<CompoundTag> SICKNESS = Versioned.nbt("sickness")
            .step(0, Versioned.introduced())
            .build();

    // ---- Entities ---------------------------------------------------------------------------------------------

    /**
     * A creature's own save data, {@code CreatureRecord} under {@code PrimordiaCreature} in the entity tag (and in the
     * roster's saved copies of unloaded companions, which are the same tag).
     * v1 (after 0.24.10): the loose keys every earlier release wrote at the top level of the entity tag ({@code Genome},
     * {@code Order}, {@code PrimordiaBond}, {@code Job} and the rest) are gathered into the record, grouped into
     * combat, wild, bond and work. {@code WildSpawnVersion} folds into {@code wild.pre_spawner}. Step 0's input is the
     * whole v0 entity tag.
     * v2 (job system redesign): the creature-stage "gatherer" job is renamed "hauler", to end the clash with the tribe
     * gatherer role.
     */
    public static final Migrations<Dynamic<?>> CREATURE = Versioned.dynamic("creature")
            .step(0, SaveFormats::creatureLooseKeys)
            .step(1, SaveFormats::creatureHauler)
            .build();

    static Dynamic<?> creatureHauler(Dynamic<?> in) {
        return renameJob(in);
    }

    private static <T> Dynamic<T> renameJob(Dynamic<T> in) {
        Optional<Dynamic<T>> work = in.get("work").result();
        if (work.isEmpty()) return in;
        String job = work.get().get("job").asString("");
        if (!job.equals(dev.primordia.core.work.Job.LEGACY_GATHERER)) return in;
        return in.set("work", work.get().set("job", work.get().createString(dev.primordia.core.job.JobCatalogue.HAULER)));
    }

    static Dynamic<?> creatureLooseKeys(Dynamic<?> in) {
        return dev.primordia.neoforge.entity.CreatureRecord.fromLooseKeys(in);
    }

    static final String[] CREATURE_FIELDS = {"reputation", "social_acts", "predator_acts", "goals"};

    /** 0.11.x kept creature progress at the top level of the evolution data. */
    static Dynamic<?> journalLearned(Dynamic<?> in) {
        return addEmptyList(in, "learned");
    }

    static Dynamic<?> journalChronicle(Dynamic<?> in) {
        return addEmptyList(in, "chronicle");
    }

    private static <T> Dynamic<T> addEmptyList(Dynamic<T> in, String field) {
        if (in.get(field).result().isPresent()) return in;
        return in.set(field, in.createList(java.util.stream.Stream.empty()));
    }

    static Dynamic<?> creatureFieldsIntoStage(Dynamic<?> in) {
        return moveInto(in);
    }

    private static <T> Dynamic<T> moveInto(Dynamic<T> in) {
        Dynamic<T> stages = in.get("stages").result().orElseGet(in::emptyMap);
        Dynamic<T> creature = stages.get("creature").result().orElseGet(in::emptyMap);
        Dynamic<T> out = in;
        for (String f : CREATURE_FIELDS) {
            Optional<Dynamic<T>> v = in.get(f).result();
            if (v.isPresent()) {
                creature = creature.set(f, v.get());
                out = out.remove(f);
            }
        }
        return out.set("stages", stages.set("creature", creature));
    }

    /** 0.12 before the ledger kept species reputation in {@code stages.creature.reputation}. */
    static Dynamic<?> reputationToLedger(Dynamic<?> in) {
        return parkReputation(in);
    }

    private static <T> Dynamic<T> parkReputation(Dynamic<T> in) {
        Optional<Dynamic<T>> stages = in.get("stages").result();
        if (stages.isEmpty()) return in;
        Optional<Dynamic<T>> creature = stages.get().get("creature").result();
        if (creature.isEmpty()) return in;
        Optional<Dynamic<T>> rep = creature.get().get("reputation").result();
        if (rep.isEmpty()) return in;
        return in.set("legacy_reputation", rep.get())
                .set("stages", stages.get().set("creature", creature.get().remove("reputation")));
    }

    // ---- one sheet for what somebody has learnt. The sums are those of the day it came, so they stay as they are here. ----

    private static CompoundTag carvingToSheet(CompoundTag in) {
        CompoundTag books = in.getCompound("Books"), carving = new CompoundTag();
        for (String player : books.getAllKeys()) {
            CompoundTag book = books.getCompound(player);
            double skill = book.getDouble("Skill");
            book.remove("Skill");
            if (Double.isFinite(skill) && skill > 20) carving.putDouble(player, (Math.min(100, skill) - 20) * 3.75);
        }
        if (!carving.isEmpty()) in.put("Carving", carving);
        return in;
    }

    private static final double[] RANKS_V2 = {0, 500, 2_500, 6_000, 12_000};

    private static CompoundTag profitToSheet(CompoundTag in) {
        CompoundTag traders = in.getCompound("Traders"), trading = new CompoundTag();
        for (String player : traders.getAllKeys()) {
            CompoundTag trader = traders.getCompound(player);
            double profit = trader.getDouble("Profit");
            trader.remove("Profit");
            if (!Double.isFinite(profit) || profit <= 0) continue;
            int rank = 0;
            while (rank < 4 && profit >= RANKS_V2[rank + 1]) rank++;
            trading.putDouble(player, rank == 4 ? 300 : 75 * (rank + (profit - RANKS_V2[rank]) / (RANKS_V2[rank + 1] - RANKS_V2[rank])));
        }
        if (!trading.isEmpty()) in.put("Trading", trading);
        return in;
    }

    /** Every player's sheet without the talents of these ids. */
    private static CompoundTag sheetsWithout(CompoundTag in, java.util.Collection<String> ids) {
        CompoundTag sheets = in.getCompound("Sheets");
        for (String player : sheets.getAllKeys()) without(sheets.getCompound(player), ids);
        return in;
    }

    /** The same for every hero's. */
    private static CompoundTag heroesWithout(CompoundTag in, java.util.Collection<String> ids) {
        for (net.minecraft.nbt.Tag t : in.getList("Heroes", net.minecraft.nbt.Tag.TAG_COMPOUND)) without(((CompoundTag) t).getCompound("Sheet"), ids);
        return in;
    }

    /** Takes talents out of a sheet that is in its file: a tag that {@code getCompound} made up because there was none is changed for nothing. */
    private static void without(CompoundTag sheet, java.util.Collection<String> ids) {
        if (sheet.get("Talents") instanceof net.minecraft.nbt.ListTag chosen) chosen.removeIf(t -> ids.contains(t.getAsString()));
    }

    private static CompoundTag heroTalents(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Heroes", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag hero = (CompoundTag) t, sheet = hero.getCompound("Sheet");
            net.minecraft.nbt.Tag chosen = hero.get("Perks");
            hero.remove("Perks");
            if (!(chosen instanceof net.minecraft.nbt.ListTag list) || list.isEmpty()) continue;
            sheet.put("Talents", list);
            hero.put("Sheet", sheet);
        }
        return in;
    }

    private static CompoundTag heroSheets(CompoundTag in) {
        for (net.minecraft.nbt.Tag t : in.getList("Heroes", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag hero = (CompoundTag) t, points = hero.getCompound("Points"), skills = new CompoundTag(), sheet = new CompoundTag();
            for (String skill : points.getAllKeys()) {
                double value = 3 * Math.min(100, Math.sqrt(Math.max(0, points.getInt(skill)) / 5.0));
                if (value == 0) continue;
                if (skill.equals("fighting")) hero.putDouble("Fought", value);
                else skills.putDouble(skill.equals("governing") ? "providing" : skill, value);
            }
            sheet.put("Skills", skills);
            hero.put("Sheet", sheet);
            for (String gone : java.util.List.of("Points", "Day", "Today")) hero.remove(gone);
        }
        return in;
    }
}
