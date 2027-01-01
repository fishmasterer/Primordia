package dev.primordia.neoforge.save;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import dev.primordia.core.save.Migrations;
import dev.primordia.neoforge.Primordia;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every file and player attachment Primordia saves, with the upgrade chain and the loader for each. The golden
 * save corpus ({@code src/test/resources/save-corpus}) is checked against this list, so a new saved format has to
 * be added here (and to the corpus) or the save tests fail.
 */
public final class SaveFiles {
    private SaveFiles() {}

    /** A {@code primordia_*} world data file in the overworld's {@code data} folder. */
    public record WorldFile(String name, Migrations<CompoundTag> migrations, SavedData.Factory<? extends SavedData> factory) {}

    /**
     * A player attachment. {@code migrations} is null for an attachment saved with a plain codec and no version
     * field (the home Nest list, which is a vanilla {@code GlobalPos} list).
     */
    public record PlayerFile(String name, Migrations<Dynamic<?>> migrations, Codec<?> codec) {}

    /**
     * An entity's own save data, read through a chain. The corpus keeps saved entities of each kind under
     * {@code <set>/<folder>/*.snbt}, the whole entity tag as the game saves it.
     */
    public record EntityFile(String folder, Migrations<Dynamic<?>> migrations) {}

    public static final Map<String, WorldFile> WORLD = new LinkedHashMap<>();
    public static final Map<String, EntityFile> ENTITY = new LinkedHashMap<>();
    public static final Map<String, PlayerFile> PLAYER = new LinkedHashMap<>();
    /** Chunk attachments, listed as a player's are. The corpus keeps each as {@code <set>/chunks/<name>.snbt}. */
    public static final Map<String, PlayerFile> CHUNK = Map.of(
            "turned_ground", new PlayerFile("turned_ground", SaveFormats.TURNED_GROUND, dev.primordia.neoforge.voyage.TerraChunks.savedAs()),
            "painted_biomes", new PlayerFile("painted_biomes", SaveFormats.PAINTED_BIOMES, dev.primordia.neoforge.voyage.Tinting.savedAs()),
            "planet_chunk", new PlayerFile("planet_chunk", SaveFormats.PLANET_CHUNK, dev.primordia.neoforge.worldgen.PlanetChanges.CODEC),
            "cave_gardens", new PlayerFile("cave_gardens", SaveFormats.CAVE_GARDENS, dev.primordia.neoforge.worldgen.CaveGardensFeature.CODEC),
            "station_chunk", new PlayerFile("station_chunk", SaveFormats.STATION_CHUNK, dev.primordia.neoforge.voyage.headquarters.Stations.CODEC),
            "crew_work", new PlayerFile("crew_work", SaveFormats.CREW_WORK, dev.primordia.neoforge.civ.road.CrewWork.CODEC));

    private static void world(String name, Migrations<CompoundTag> m, SavedData.Factory<? extends SavedData> f) {
        if (WORLD.put(name, new WorldFile(name, m, f)) != null) throw new IllegalStateException("Listed twice: " + name);
    }

    private static void player(String name, Migrations<Dynamic<?>> m, Codec<?> codec) {
        if (PLAYER.put(name, new PlayerFile(name, m, codec)) != null) throw new IllegalStateException("Listed twice: " + name);
    }

    static {
        ENTITY.put("creatures", new EntityFile("creatures", SaveFormats.CREATURE));
        world(dev.primordia.neoforge.work.WorkData.NAME, SaveFormats.WORK, dev.primordia.neoforge.work.WorkData.FACTORY);
        world(dev.primordia.neoforge.progress.KingsData.NAME, SaveFormats.KINGS, dev.primordia.neoforge.progress.KingsData.FACTORY);
        world(dev.primordia.neoforge.team.TeamSavedData.NAME, SaveFormats.TEAMS, dev.primordia.neoforge.team.TeamSavedData.FACTORY);
        world(dev.primordia.neoforge.species.SpeciesRegistry.NAME, SaveFormats.SPECIES, dev.primordia.neoforge.species.SpeciesRegistry.FACTORY);
        world(dev.primordia.neoforge.faction.RelationsData.NAME, SaveFormats.RELATIONS, dev.primordia.neoforge.faction.RelationsData.FACTORY);
        world(dev.primordia.neoforge.sim.GroupRegistry.NAME, SaveFormats.GROUPS, dev.primordia.neoforge.sim.GroupRegistry.FACTORY);
        world(dev.primordia.neoforge.claim.ClaimData.NAME, SaveFormats.CLAIMS, dev.primordia.neoforge.claim.ClaimData.FACTORY);
        world(dev.primordia.neoforge.clock.ClockData.NAME, SaveFormats.CLOCK, dev.primordia.neoforge.clock.ClockData.FACTORY);
        world(dev.primordia.neoforge.worldgen.PlanetDays.Data.NAME, SaveFormats.PLANET_DAYS, dev.primordia.neoforge.worldgen.PlanetDays.Data.FACTORY);
        world(dev.primordia.neoforge.home.HomeFindsData.NAME, SaveFormats.HOME_FINDS, dev.primordia.neoforge.home.HomeFindsData.FACTORY);
        world(dev.primordia.neoforge.tribe.EarlyPeoples.Data.NAME, SaveFormats.EARLY_PEOPLES, dev.primordia.neoforge.tribe.EarlyPeoples.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.EarlyDeeds.Data.NAME, SaveFormats.CREATURE_DEEDS, dev.primordia.neoforge.tribe.EarlyDeeds.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.TribeContracts.Data.NAME, SaveFormats.CONTRACTS, dev.primordia.neoforge.civ.rival.TribeContracts.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Safety.Data.NAME, SaveFormats.CITY_SAFETY, dev.primordia.neoforge.civ.rival.Safety.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Troubles.Data.NAME, SaveFormats.CITY_TROUBLES, dev.primordia.neoforge.civ.rival.Troubles.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Unrest.Data.NAME, SaveFormats.CITY_UNREST, dev.primordia.neoforge.civ.rival.Unrest.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.Villages.Data.NAME, SaveFormats.VILLAGES, dev.primordia.neoforge.tribe.Villages.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.Pledges.Data.NAME, SaveFormats.PLEDGES, dev.primordia.neoforge.tribe.Pledges.Data.FACTORY);
        world(dev.primordia.neoforge.start.StartWorld.Data.NAME, SaveFormats.START, dev.primordia.neoforge.start.StartWorld.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Sanctuaries.Data.NAME, SaveFormats.SANCTUARIES, dev.primordia.neoforge.voyage.Sanctuaries.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.SpaceGoals.Data.NAME, SaveFormats.SPACE_BEATS, dev.primordia.neoforge.voyage.SpaceGoals.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.GloamRaids.Data.NAME, SaveFormats.GLOAM_RAIDS, dev.primordia.neoforge.voyage.GloamRaids.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Depots.Data.NAME, SaveFormats.DEPOTS, dev.primordia.neoforge.voyage.Depots.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.ColonyMoods.Data.NAME, SaveFormats.COLONY_MOODS, dev.primordia.neoforge.voyage.ColonyMoods.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Adventures.Data.NAME, SaveFormats.ADVENTURES, dev.primordia.neoforge.voyage.Adventures.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Catalogues.Data.NAME, SaveFormats.CATALOGUE, dev.primordia.neoforge.voyage.Catalogues.Data.FACTORY);
        world(dev.primordia.neoforge.nest.NestLedger.NAME, SaveFormats.NESTS, dev.primordia.neoforge.nest.NestLedger.FACTORY);
        world(dev.primordia.neoforge.nest.CreatureStorage.NAME, SaveFormats.CREATURE_STORAGE, dev.primordia.neoforge.nest.CreatureStorage.FACTORY);
        world(dev.primordia.neoforge.ownership.OwnershipData.NAME, SaveFormats.OWNERSHIP, dev.primordia.neoforge.ownership.OwnershipData.FACTORY);
        world("primordia_cheer", SaveFormats.CHEER, dev.primordia.neoforge.civ.Cheer.Data.FACTORY);
        world(dev.primordia.neoforge.tidepool.OldOne.Data.NAME, SaveFormats.TIDE_POOL_WORLD, dev.primordia.neoforge.tidepool.OldOne.Data.FACTORY);
        world("primordia_job_boards", SaveFormats.JOB_BOARDS, dev.primordia.neoforge.civ.JobBoards.Data.FACTORY);
        world("primordia_skyfall", SaveFormats.SKYFALL, dev.primordia.neoforge.civ.Skyfall.Data.FACTORY);
        world("primordia_spire", SaveFormats.SPIRE, dev.primordia.neoforge.civ.Spire.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.headquarters.HeadquartersData.NAME, SaveFormats.HEADQUARTERS, dev.primordia.neoforge.voyage.headquarters.HeadquartersData.FACTORY);
        world("primordia_voyage", SaveFormats.VOYAGE, dev.primordia.neoforge.voyage.Voyage.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Galaxies.Data.NAME, SaveFormats.GALAXY, dev.primordia.neoforge.voyage.Galaxies.Data.FACTORY);
        world(dev.primordia.neoforge.worldgen.RuntimePlanetData.NAME, SaveFormats.RUNTIME_PLANETS, dev.primordia.neoforge.worldgen.RuntimePlanetData.FACTORY);
        world(dev.primordia.neoforge.voyage.people.PlanetPeoplesData.NAME, SaveFormats.PLANET_PEOPLES, dev.primordia.neoforge.voyage.people.PlanetPeoplesData.FACTORY);
        world(dev.primordia.neoforge.worldgen.Seas.NAME, SaveFormats.SEAS, dev.primordia.neoforge.worldgen.Seas.FACTORY);
        world(dev.primordia.neoforge.progress.WildLooks.NAME, SaveFormats.WILD_LOOKS, dev.primordia.neoforge.progress.WildLooks.FACTORY);
        world(dev.primordia.neoforge.voyage.space.DeepShips.NAME, SaveFormats.DEEP, dev.primordia.neoforge.voyage.space.DeepShips.FACTORY);
        world(dev.primordia.neoforge.weapon.WeaponsData.NAME, SaveFormats.WEAPONS, dev.primordia.neoforge.weapon.WeaponsData.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Colosseums.Data.NAME, SaveFormats.COLOSSEUMS, dev.primordia.neoforge.civ.rival.Colosseums.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Colosseums.Gates.NAME, SaveFormats.COLOSSEUM_GATES, dev.primordia.neoforge.civ.rival.Colosseums.Gates.FACTORY);
        world(dev.primordia.neoforge.contest.ChampionshipsData.NAME, SaveFormats.CHAMPIONSHIPS, dev.primordia.neoforge.contest.ChampionshipsData.FACTORY);
        world(dev.primordia.neoforge.contest.ContestsData.NAME, SaveFormats.CONTESTS, dev.primordia.neoforge.contest.ContestsData.FACTORY);
        world(dev.primordia.neoforge.money.MoneyData.NAME, SaveFormats.MONEY, dev.primordia.neoforge.money.MoneyData.FACTORY);
        world(dev.primordia.neoforge.voyage.Deeds.Data.NAME, SaveFormats.DEEDS, dev.primordia.neoforge.voyage.Deeds.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Empires.Data.NAME, SaveFormats.EMPIRES, dev.primordia.neoforge.voyage.Empires.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.EmpireRealms.Data.NAME, SaveFormats.REALMS, dev.primordia.neoforge.voyage.EmpireRealms.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Sicknesses.Data.NAME, SaveFormats.SICKNESS, dev.primordia.neoforge.voyage.Sicknesses.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownSavedData.NAME, SaveFormats.TOWNS, dev.primordia.neoforge.civ.TownSavedData.FACTORY);
        world(dev.primordia.neoforge.civ.influence.InfluenceData.NAME, SaveFormats.INFLUENCE, dev.primordia.neoforge.civ.influence.InfluenceData.FACTORY);
        world("primordia_rival_acts", SaveFormats.RIVAL_ACTS, dev.primordia.neoforge.civ.rival.RivalActs.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.RivalCityData.NAME, SaveFormats.RIVAL_CITIES, dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Markets.Data.NAME, SaveFormats.CITY_MARKETS, dev.primordia.neoforge.civ.rival.Markets.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.KinStories.Data.NAME, SaveFormats.KIN_STORIES, dev.primordia.neoforge.tribe.KinStories.Data.FACTORY);
        world(dev.primordia.neoforge.skill.SkillsData.NAME, SaveFormats.SKILLS, dev.primordia.neoforge.skill.SkillsData.FACTORY);
        world(dev.primordia.neoforge.civ.hero.Heroes.Data.NAME, SaveFormats.HEROES, dev.primordia.neoforge.civ.hero.Heroes.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Roamers.Data.NAME, SaveFormats.ROAMERS, dev.primordia.neoforge.civ.war.Roamers.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Hideouts.Data.NAME, SaveFormats.HIDEOUTS, dev.primordia.neoforge.civ.war.Hideouts.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Leaders.Data.NAME, SaveFormats.LEADERS, dev.primordia.neoforge.civ.war.Leaders.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.RealmWars.Data.NAME, SaveFormats.REALM_WARS, dev.primordia.neoforge.civ.war.RealmWars.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.LordCaptives.Data.NAME, SaveFormats.LORD_CAPTIVES, dev.primordia.neoforge.civ.war.LordCaptives.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Oaths.Data.NAME, SaveFormats.OATHS, dev.primordia.neoforge.civ.war.Oaths.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.WonOver.Data.NAME, SaveFormats.WON_OVER, dev.primordia.neoforge.civ.war.WonOver.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.TownNames.Data.NAME, SaveFormats.TOWN_NAMES, dev.primordia.neoforge.civ.rival.TownNames.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.MarchTalk.Data.NAME, SaveFormats.MARCH_EVENTS, dev.primordia.neoforge.civ.war.MarchTalk.Data.FACTORY);
        world(dev.primordia.neoforge.voyage.Errands.Data.NAME, SaveFormats.ERRANDS, dev.primordia.neoforge.voyage.Errands.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.RealmPacts.Data.NAME, SaveFormats.REALM_PACTS, dev.primordia.neoforge.civ.war.RealmPacts.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.CityCaptives.Data.NAME, SaveFormats.CITY_CAPTIVES, dev.primordia.neoforge.civ.war.CityCaptives.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.WarPayments.Data.NAME, SaveFormats.WAR_PAYMENTS, dev.primordia.neoforge.civ.war.WarPayments.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.HeldTowns.Data.NAME, SaveFormats.HELD_TOWNS, dev.primordia.neoforge.civ.war.HeldTowns.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.TownSides.Data.NAME, SaveFormats.TOWN_SIDES, dev.primordia.neoforge.civ.war.TownSides.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.LordArmies.Data.NAME, SaveFormats.LORD_ARMIES, dev.primordia.neoforge.civ.war.LordArmies.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.TradeAgreements.Data.NAME, SaveFormats.TRADE_AGREEMENTS, dev.primordia.neoforge.civ.rival.TradeAgreements.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Fiefs.Data.NAME, SaveFormats.FIEFS, dev.primordia.neoforge.civ.rival.Fiefs.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.LordSieges.Data.NAME, SaveFormats.LORD_SIEGES, dev.primordia.neoforge.civ.war.LordSieges.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Recruits.Data.NAME, SaveFormats.RECRUITS, dev.primordia.neoforge.civ.war.Recruits.Data.FACTORY);
        world("primordia_robbery", SaveFormats.ROBBERY, dev.primordia.neoforge.civ.rival.Robbery.Data.FACTORY);
        world("primordia_tribe_offers", SaveFormats.TRIBE_OFFERS, dev.primordia.neoforge.tribe.TribeOffers.Data.FACTORY);
        world("primordia_wellsprings", SaveFormats.WELLSPRINGS, dev.primordia.neoforge.civ.rival.WellspringWorld.Data.FACTORY);
        world("primordia_signal_posts", SaveFormats.SIGNAL_POSTS, dev.primordia.neoforge.civ.travel.SignalPosts.Data.FACTORY);
        world("primordia_waystations", SaveFormats.WAYSTATIONS, dev.primordia.neoforge.civ.travel.Waystations.Data.FACTORY);
        world("primordia_roads", SaveFormats.ROADS, dev.primordia.neoforge.civ.road.Roads.Data.FACTORY);
        world(dev.primordia.neoforge.civ.road.Shaping.Data.NAME, SaveFormats.SHAPING, dev.primordia.neoforge.civ.road.Shaping.Data.FACTORY);
        world(dev.primordia.neoforge.civ.act.GrandActs.Data.NAME, SaveFormats.GRAND_ACTS, dev.primordia.neoforge.civ.act.GrandActs.Data.FACTORY);
        world(dev.primordia.neoforge.civ.vehicle.VehicleSavedData.NAME, SaveFormats.VEHICLES, dev.primordia.neoforge.civ.vehicle.VehicleSavedData.FACTORY);
        world(dev.primordia.neoforge.civ.Roles.Data.NAME, SaveFormats.TOWN_ROLES, dev.primordia.neoforge.civ.Roles.Data.FACTORY);
        world(dev.primordia.neoforge.civ.Diplomacy.Data.NAME, SaveFormats.TOWN_DIPLOMACY, dev.primordia.neoforge.civ.Diplomacy.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Doors.Data.NAME, SaveFormats.DOORS, dev.primordia.neoforge.civ.rival.Doors.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.FreeCities.Data.NAME, SaveFormats.FREE_CITIES, dev.primordia.neoforge.civ.rival.FreeCities.Data.FACTORY);
        world(dev.primordia.neoforge.civ.Crews.Data.NAME, SaveFormats.TOWN_CREWS, dev.primordia.neoforge.civ.Crews.Data.FACTORY);
        world(dev.primordia.neoforge.civ.Townsfolk.Data.NAME, SaveFormats.TOWN_FAMILIES, dev.primordia.neoforge.civ.Townsfolk.Data.FACTORY);
        world(dev.primordia.neoforge.civ.Anthems.Data.NAME, SaveFormats.ANTHEMS, dev.primordia.neoforge.civ.Anthems.Data.FACTORY);
        world(dev.primordia.neoforge.civ.SceneStands.Data.NAME, SaveFormats.SCENES, dev.primordia.neoforge.civ.SceneStands.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.CityAsks.Data.NAME, SaveFormats.MISSIONS, dev.primordia.neoforge.civ.rival.CityAsks.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.AtlasLands.Data.NAME, SaveFormats.ATLAS_LAND, dev.primordia.neoforge.civ.rival.AtlasLands.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Civilizations.Data.NAME, SaveFormats.CIVILIZATIONS, dev.primordia.neoforge.civ.rival.Civilizations.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Conquest.Data.NAME, SaveFormats.CONQUEST, dev.primordia.neoforge.civ.rival.Conquest.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.WarMaps.Data.NAME, SaveFormats.WAR_MAPS, dev.primordia.neoforge.civ.rival.WarMaps.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.CityLooks.Data.NAME, SaveFormats.CITY_LOOKS, dev.primordia.neoforge.civ.rival.CityLooks.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.CityHands.Data.NAME, SaveFormats.CITY_HANDS, dev.primordia.neoforge.civ.rival.CityHands.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownWallLayer.Data.NAME, SaveFormats.TOWN_WALLS, dev.primordia.neoforge.civ.TownWallLayer.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownPlaceLayer.Data.NAME, SaveFormats.TOWN_PLACES, dev.primordia.neoforge.civ.TownPlaceLayer.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownGroundLayer.Data.NAME, SaveFormats.TOWN_GROUND, dev.primordia.neoforge.civ.TownGroundLayer.Data.FACTORY);
        world(dev.primordia.neoforge.civ.OwnPlans.Data.NAME, SaveFormats.OWN_PLANS, dev.primordia.neoforge.civ.OwnPlans.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownDrafts.Data.NAME, SaveFormats.TOWN_DRAFTS, dev.primordia.neoforge.civ.TownDrafts.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.CityPlanning.Data.NAME, SaveFormats.CITY_PLANS, dev.primordia.neoforge.civ.rival.CityPlanning.Data.FACTORY);
        world(dev.primordia.neoforge.civ.rival.Contest.Data.NAME, SaveFormats.CITY_CONTESTS, dev.primordia.neoforge.civ.rival.Contest.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.TownWars.Data.NAME, SaveFormats.TOWN_WARS, dev.primordia.neoforge.civ.war.TownWars.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.PlayerSieges.Data.NAME, SaveFormats.PLAYER_SIEGES, dev.primordia.neoforge.civ.war.PlayerSieges.Data.FACTORY);
        world(dev.primordia.neoforge.civ.TownTrade.Data.NAME, SaveFormats.TOWN_TRADE, dev.primordia.neoforge.civ.TownTrade.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Garrisons.Data.NAME, SaveFormats.GARRISONS, dev.primordia.neoforge.civ.war.Garrisons.Data.FACTORY);
        world(dev.primordia.neoforge.civ.war.Armies.Data.NAME, SaveFormats.ARMIES, dev.primordia.neoforge.civ.war.Armies.Data.FACTORY);
        world("primordia_guard_posts", SaveFormats.GUARD_POSTS, dev.primordia.neoforge.civ.war.GuardPosts.Data.FACTORY);
        world("primordia_sieges", SaveFormats.SIEGES, dev.primordia.neoforge.civ.war.Sieges.Data.FACTORY);
        world("primordia_town_raids", SaveFormats.TOWN_RAIDS, dev.primordia.neoforge.civ.war.TownRaids.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.AllianceSavedData.NAME, SaveFormats.ALLIANCES, dev.primordia.neoforge.tribe.AllianceSavedData.FACTORY);
        world(dev.primordia.neoforge.tribe.RivalSavedData.NAME, SaveFormats.RIVALS, dev.primordia.neoforge.tribe.RivalSavedData.FACTORY);
        world(dev.primordia.neoforge.tribe.MeetingStones.Data.NAME, SaveFormats.MEETING_STONES, dev.primordia.neoforge.tribe.MeetingStones.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeCards.NAME, SaveFormats.TRIBE_CARDS, dev.primordia.neoforge.tribe.TribeCards.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeSavedData.NAME, SaveFormats.TRIBES, dev.primordia.neoforge.tribe.TribeSavedData.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeUpgradeData.NAME, SaveFormats.TRIBE_UPGRADES, dev.primordia.neoforge.tribe.TribeUpgradeData.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeMove.STORE, SaveFormats.TRIBE_MOVES, dev.primordia.neoforge.tribe.TribeMove.FACTORY);
        world(dev.primordia.neoforge.tribe.JobBodyData.NAME, SaveFormats.TRIBE_BODIES, dev.primordia.neoforge.tribe.JobBodyData.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeWorkData.NAME, SaveFormats.TRIBE_WORK, dev.primordia.neoforge.tribe.TribeWorkData.FACTORY);

        world(dev.primordia.neoforge.wild.events.WildEventData.NAME, SaveFormats.WILD_EVENTS, dev.primordia.neoforge.wild.events.WildEventData.FACTORY);
        world(dev.primordia.neoforge.util.Notices.NAME, SaveFormats.NOTICES, dev.primordia.neoforge.util.Notices.FACTORY);
        world(dev.primordia.neoforge.civ.war.PlayerSieges.Fights.NAME, SaveFormats.PLAYER_SIEGE_FIGHTS, dev.primordia.neoforge.civ.war.PlayerSieges.Fights.FACTORY);
        world(dev.primordia.neoforge.civ.war.Sieges.Nights.NAME, SaveFormats.SIEGE_NIGHTS, dev.primordia.neoforge.civ.war.Sieges.Nights.FACTORY);
        world(dev.primordia.neoforge.tribe.TribeRivalry.Open.NAME, SaveFormats.TRIBE_RIVALRY, dev.primordia.neoforge.tribe.TribeRivalry.Open.FACTORY);
        world(dev.primordia.neoforge.civ.war.ColonyPosts.Data.NAME, SaveFormats.COLONY_POSTS, dev.primordia.neoforge.civ.war.ColonyPosts.Data.FACTORY);
        world(dev.primordia.neoforge.civ.vehicle.ColonyVehicles.Data.NAME, SaveFormats.COLONY_VEHICLES, dev.primordia.neoforge.civ.vehicle.ColonyVehicles.Data.FACTORY);
        world(dev.primordia.neoforge.tribe.Wagers.NAME, SaveFormats.WAGERS, dev.primordia.neoforge.tribe.Wagers.FACTORY);
        world(dev.primordia.neoforge.civ.field.FieldBook.NAME, SaveFormats.BATTLEFIELDS, dev.primordia.neoforge.civ.field.FieldBook.FACTORY);

        player("form", SaveFormats.FORM, dev.primordia.neoforge.form.PlayerForm.CODEC);
        player("evolution", SaveFormats.EVOLUTION, dev.primordia.neoforge.data.EvolutionData.CODEC);
        player("journal", SaveFormats.JOURNAL, dev.primordia.neoforge.data.JournalCodecs.JOURNAL);
        player("nest_progress", SaveFormats.NEST_PROGRESS, dev.primordia.neoforge.nest.NestProgress.CODEC);
        player("tide_pool", SaveFormats.TIDE_POOL, dev.primordia.neoforge.tidepool.SpawnlingData.CODEC);
        player("left_things", SaveFormats.LEFT_THINGS, dev.primordia.neoforge.moment.LeftThings.CODEC);
        player("old_bones", SaveFormats.OLD_BONES, dev.primordia.neoforge.remains.OldBones.CODEC);
        player("clamped", SaveFormats.CLAMPED, dev.primordia.neoforge.apexmove.Clamped.CODEC);
        player("mob_powers", SaveFormats.MOB_POWERS, dev.primordia.neoforge.mobpower.MobPowers.Kept.CODEC);
        player("move_keys", SaveFormats.MOVE_KEYS, dev.primordia.neoforge.moves.PlayerMoves.CODEC);
        player("party_goods", SaveFormats.PARTY_GOODS, dev.primordia.neoforge.civ.war.GoodsStore.CODEC);
        player("eaten", SaveFormats.EATEN, dev.primordia.neoforge.voyage.Galleys.EATEN);
        player("captain_gear", SaveFormats.CAPTAIN_GEAR, dev.primordia.neoforge.voyage.CaptainGear.WORN_CODEC);
        player("elements", SaveFormats.ELEMENTS, dev.primordia.neoforge.dwell.ElementsData.CODEC);
        player("battle_trip", SaveFormats.BATTLE_TRIP, dev.primordia.neoforge.civ.field.FieldTrip.CODEC);
        player("home", null, net.minecraft.core.GlobalPos.CODEC.listOf());
    }

    /** The attachment id a player file is saved under, as in a player's {@code neoforge:attachments} tag. */
    public static String attachmentId(String name) {
        return Primordia.MODID + ":" + name;
    }
}
