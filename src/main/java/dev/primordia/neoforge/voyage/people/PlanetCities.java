package dev.primordia.neoforge.voyage.people;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.people.Cities;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityLook;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.CitySim;
import dev.primordia.core.galaxy.people.PeopleMemory;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.galaxy.people.UpliftRules;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.CityEngines;
import dev.primordia.neoforge.civ.war.EngineShots;
import dev.primordia.neoforge.civ.war.SiegeEngineEntity;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.TerraChunks;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.worldgen.PlanetChanges;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The cities of a planet's people in the world (docs/planet-peoples.md, "Cities"; brief P6-a). The record in
 * {@link PlanetPeoplesData} is the truth: a city is stamped a few rows a pass once a player comes near, its citizens
 * ({@link PlanetCitizens}) and its carts and war parties ({@link PlanetRoads}) are views of it. The home world's rival
 * cities lend their plans and their townsfolk's day, and nothing here reads or writes their data.
 */
public final class PlanetCities {
    private PlanetCities() {}

    /** In blocks: how far a wall engine reaches at a ship, and how far off engines are shown. */
    static final int GUN_RANGE = 64, GUNS_SHOWN = 160;
    /** In blocks: how far out a wall engine's shot leaves, past a tower's battlements. */
    private static final double MUZZLE_OUT = 3.5;
    /** Ticks a city stares at a ship, or stays indoors after a fright. */
    static final int STARES = 60 * 20, HIDES = 60 * 20;

    /** A ship by a city now: since when, how long it has hung low over it, and whether its crew has been told. */
    private static final class Visit {
        long since;
        int low;
    }

    /** What a city is doing about ships, until a tick: staring at one, or indoors. */
    record Mood(CityRules.Welcome how, @Nullable UUID ship, long until, @Nullable Vec3 at) {
        Mood(CityRules.Welcome how, @Nullable UUID ship, long until) {
            this(how, ship, until, null);
        }
    }

    /** Everyone comes out for a while: to watch a ship, or to stand round a place outside if there is one. */
    static void gather(ServerLevel level, PlanetPeople p, City c, UUID ship, @Nullable Vec3 at, int ticks) {
        moods.get().put(key(p, c), new Mood(CityRules.Welcome.CROWD, ship, level.getGameTime() + ticks, at));
    }

    /** A city's fright is over. */
    static void calm(PlanetPeople p, City c) {
        moods.get().remove(key(p, c));
    }

    private record Built(int nation, CityBuilder.Plan plan) {}

    private static final ServerScoped<Map<String, Visit>> visits = ServerScoped.of(HashMap::new); // memory-only: which ship is where now, by city|ship
    private static final ServerScoped<Map<String, Mood>> moods = ServerScoped.of(HashMap::new); // memory-only: a minute's behaviour
    private static final ServerScoped<Map<String, Built>> plans = ServerScoped.of(HashMap::new); // memory-only: a cache of plans being stamped
    private static final ServerScoped<Map<String, List<UUID>>> engines = ServerScoped.of(HashMap::new); // memory-only: engines shown now, never saved
    private static final ServerScoped<Map<String, Integer>> towers = ServerScoped.of(HashMap::new); // memory-only: how much of a tower was last seen to stand
    private static final ServerScoped<Set<String>> skipped = ServerScoped.of(HashSet::new); // memory-only: a log line each
    private static final ServerScoped<Map<String, Integer>> alarms = ServerScoped.of(HashMap::new); // memory-only: a day's count, by city|team|day
    /** Times a day one team's frights send a city indoors. */
    static final int ALARMS = 3;
    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    static void register() {
        dev.primordia.neoforge.clock.WorldClock.every(10, PeopleTools::light);
        Capitals.register();
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (PeopleTools.show(e.getSource())) e.setCanceled(true); // a show is only light
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            visits.get().clear();
            moods.get().clear();
            plans.get().clear();
            engines.get().clear();
            towers.get().clear();
            skipped.get().clear();
            alarms.get().clear();
            EmpireCities.clear();
            PeopleTools.clear();
        });
    }

    static String key(PlanetPeople p, City c) {
        return PeopleMembers.key(p.planet(), c.index());
    }

    /** Changes one city of a planet, if there is such a city. */
    static void edit(MinecraftServer server, String planet, int city, UnaryOperator<City> change) {
        PlanetPeoples.of(server, planet).filter(p -> p.cities().isPresent() && city >= 0 && city < p.cities().get().cities().size())
                .ifPresent(p -> PlanetPeoples.put(server, p.withCities(p.cities().get().city(city, change))));
    }

    static City now(MinecraftServer server, PlanetPeople p, int city) {
        return PlanetPeoples.of(server, p.planet()).flatMap(PlanetPeople::cities).orElseThrow().cities().get(city);
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    static void tick(PlanetLevel level, PlanetPeople p) {
        MinecraftServer server = level.getServer();
        if (level.players().isEmpty()) {
            for (City c : p.cities().orElseThrow().cities()) hide(level, p, c);
            PlanetRoads.hide(level);
            return;
        }
        for (int i = 0; i < p.cities().orElseThrow().cities().size(); i++) city(level, p, now(server, p, i));
        p = PlanetPeoples.of(server, p.planet()).orElseThrow();
        if (PlanetPeoples.on()) {
            tower(level, p);
            PlanetRoads.tick(level, p);
        } else PlanetRoads.hide(level);
    }

    private static void city(PlanetLevel level, PlanetPeople p, City c) {
        double near = nearestPlayer(level, c);
        boolean waits = PlanetPeoples.on() && Capitals.waits(level, p, c, near);
        c = now(level.getServer(), p, c.index());
        dev.primordia.neoforge.voyage.headquarters.Capital capital = Capitals.of(p.planet(), c);
        if (!c.built() && !waits && capital == null && PlanetPeoples.on() && near <= CityRules.BUILD_RANGE) {
            stamp(level, p, c);
            c = now(level.getServer(), p, c.index());
        }
        if (!c.built() || !PlanetPeoples.on() || c.book().ruin()) {
            hide(level, p, c);
            return;
        }
        EmpireCities.second(level, p, c);
        c = now(level.getServer(), p, c.index());
        for (ServerPlayer pl : level.players()) {
            String team = PlanetPeoples.team(level.getServer(), pl.getUUID());
            if (out(p, c, pl.getX(), pl.getZ()) > CityRules.SHOW || c.seen().contains(team)) continue;
            c = c.seenBy(team);
            edit(level.getServer(), p.planet(), c.index(), x -> x.seenBy(team));
            Notify.bar(pl, Notify.Tone.NEWS, "voyage.people.city_seen", c.name(), people(p.cities().orElseThrow(), c.nation()));
        }
        ships(level, p, c);
        Mood mood = moods.get().get(key(p, c));
        if (capital != null) {
            Capitals.people(level, p, now(level.getServer(), p, c.index()), capital, mood != null && mood.how() != CityRules.Welcome.CROWD && level.getGameTime() <= mood.until());
            return;
        }
        PlanetCitizens.tick(level, p, now(level.getServer(), p, c.index()), near, mood);
        CityVisits.tick(level, p, now(level.getServer(), p, c.index()), near);
    }

    static double nearestPlayer(ServerLevel level, City c) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer pl : level.players()) if (!pl.isSpectator()) best = Math.min(best, Math.hypot(pl.getX() - c.x() - 0.5, pl.getZ() - c.z() - 0.5));
        return best;
    }

    private static void hide(PlanetLevel level, PlanetPeople p, City c) {
        PlanetCitizens.hide(level, key(p, c));
        CityVisits.hide(level, key(p, c));
        Capitals.hide(level, key(p, c));
        lower(level, key(p, c));
        moods.get().remove(key(p, c));
        visits.get().keySet().removeIf(k -> k.startsWith(key(p, c) + "|"));
    }

    /** What the people of a nation are called: by its first city, whoever holds that now. */
    static String people(Cities all, int nation) {
        return all.cities().stream().filter(c -> c.founder() == nation).findFirst().map(City::name).orElse("");
    }

    /** Tells everyone in the star system what a dawn, or a fight, brought. */
    static void tell(PlanetLevel level, PlanetPeople p, List<CitySim.Event> events) {
        if (events.isEmpty()) return;
        MinecraftServer server = level.getServer();
        String star = PlanetId.ofDimension(p.planet()).map(PlanetId::star).orElse("");
        List<UUID> here = server.getPlayerList().getPlayers().stream().filter(pl -> Integer.toString(Galaxies.at(pl).address()).equals(star)).map(ServerPlayer::getUUID).toList();
        Cities all = p.cities().orElseThrow();
        for (CitySim.Event e : events) {
            String from = e.from() < all.cities().size() ? all.cities().get(e.from()).name() : "", to = e.to() < all.cities().size() ? all.cities().get(e.to()).name() : "";
            switch (e.kind()) {
                case CART -> {}
                case MARCH -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.war_party", e.amount(), from, to);
                case HELD -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.city_stood", to, from);
                case FELL -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.city_fell", to, people(all, all.cities().get(e.to()).nation()));
                case WAR -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.nations_fall_out", people(all, e.from()), people(all, e.to()));
                case UNITED -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.united", people(all, e.from()));
                case PROGRAM -> Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.program", from);
                case SPACE -> {
                    Notify.newsAll(server, here, Notify.Tone.NEWS, "voyage.people.reached_space", from);
                    Monoliths.space(level, p);
                }
            }
        }
    }

    // ---- building ---------------------------------------------------------------------------------------------

    /**
     * Lays the next rows of a city, west to east across its held ground, as far as it is loaded: the plan's own rows,
     * and round them the ring it keeps. Every chunk of it becomes somebody's for prune, and every column is marked as
     * used, so neither a ship's sculpting nor a colony's turning ground touches it.
     */
    static void stamp(PlanetLevel level, PlanetPeople p, City c) {
        int held = CityRules.held(c), rows = 2 * held + 1;
        if (!c.started()) {
            for (ChunkRef ch : RivalCityWorld.chunks(p.planet(), c.x(), c.z(), held))
                if (Claims.map(level.getServer()).ownerAt(ch).isPresent()) {
                    if (skipped.get().add(key(p, c))) LOG.warn("Primordia: city {} of {} is not built: claimed land lies under it (chunk {}, {})", c.index(), p.planet(), ch.x(), ch.z());
                    return;
                }
            // An empire's city may come to a world somebody has already built on: it is never laid over that.
            if (dev.primordia.neoforge.voyage.StarWars.builder(level.getServer(), p.planet()).isPresent() && level.recipe().character().people().isEmpty()) {
                if (!RivalCityWorld.loaded(level, c.x(), c.z(), held)) return;
                for (ChunkRef ch : RivalCityWorld.chunks(p.planet(), c.x(), c.z(), held))
                    if (PlanetChanges.changedHere(level.getChunk(ch.x(), ch.z()))) {
                        edit(level.getServer(), p.planet(), c.index(), x -> dev.primordia.core.galaxy.people.CityDeals.ruined(x).builtTo(level.getSeaLevel(), City.DONE));
                        return;
                    }
            }
            c = c.builtTo(ground(level, c), 0);
        }
        int from = c.rows(), x0 = c.x() - held;
        // Its last pass grades the land round it, which takes all of that loaded.
        if (from >= rows) {
            int half = RivalCityLayout.footprint(c.size()) - 1;
            if (!RivalCityWorld.loaded(level, c.x(), c.z(), half + RivalCityLayout.TAPER)) return;
            RivalCityWorld.taper(level, blocks(level, p, c), half);
            done(level, p, c, City.DONE);
            plans.get().remove(key(p, c));
            return;
        }
        boolean watched = nearestPlayer(level, c) <= RivalCityLayout.WATCHED;
        int to = from, most = Math.min(rows, from + RivalCityLayout.rowsPerPass(watched) / 2);
        while (to < most && strip(level, x0 + to, c.z(), held)) to++;
        if (to == from) return;
        City now = c;
        Built b = plans.get().get(key(p, c));
        if (b == null || b.nation() != c.nation())
        {
            CityBuilder.Plan plan = CityLook.plan(p.cities().orElseThrow().city(c.index(), x -> now), c, level.recipe(), p.seed());
            plans.get().put(key(p, c), b = new Built(c.nation(), c.book().ruin() ? CityLook.ruin(plan, p.seed() + c.index()) : plan));
        }
        int half = b.plan().half;
        int first = Math.max(0, from - (held - half)), last = Math.min(2 * half + 1, to - (held - half));
        if (first < last) RivalCityWorld.stampRows(level, blocks(level, p, c), b.plan(), first, last);
        if (from <= held && held < to && !c.book().ruin()) bell(level, c);
        for (int r = from; r < to; r++)
            for (int z = c.z() - held; z <= c.z() + held; z++) {
                BlockPos at = new BlockPos(x0 + r, c.y(), z);
                TerraChunks.used(level, at);
                if (r == from || ((x0 + r) & 15) == 0) if (z == c.z() - held || (z & 15) == 0) PlanetChanges.changed(level, level.getChunkAt(at));
            }
        done(level, p, c, to);
    }

    /** A city changed hands or fell while its rows were being laid, or after: they are laid from a new plan. */
    static void relaid(PlanetLevel level, PlanetPeople p, City c) {
        plans.get().remove(key(p, c));
        hide(level, p, c);
    }

    private static void done(PlanetLevel level, PlanetPeople p, City c, int rows) {
        edit(level.getServer(), p.planet(), c.index(), x -> x.builtTo(c.y(), rows));
    }

    /** Whether one row of a city's held ground is loaded. */
    private static boolean strip(ServerLevel level, int x, int z, int held) {
        for (int cz = (z - held) >> 4; cz <= (z + held) >> 4; cz++) if (!level.hasChunk(x >> 4, cz)) return false;
        return true;
    }

    /** The height of a city's square, from the recipe alone: its ground need not be loaded to know it. */
    static int ground(PlanetLevel level, City c) {
        Ground ground = new Ground(level.recipe().script());
        List<RivalCityLayout.Sample> samples = new ArrayList<>();
        for (int[] o : RivalCityLayout.sampleOffsets(RivalCityLayout.footprint(c.size())))
            samples.add(new RivalCityLayout.Sample(o[0], o[1], (int) Math.floor(ground.height(c.x() + o[0], c.z() + o[1])), false));
        return RivalCityLayout.plazaY(samples);
    }

    private static RivalCityWorld.Ground blocks(PlanetLevel level, PlanetPeople p, City c) {
        BlockState top = state(dev.primordia.core.galaxy.people.CampKit.ground(level.recipe(), c.x(), c.z()), Blocks.GRASS_BLOCK);
        return new RivalCityWorld.Ground(c.x(), c.y(), c.z(), (x, z) -> !Monoliths.spared(level, p, x, z), top, state(level.recipe().palette().under(), Blocks.DIRT));
    }

    private static BlockState state(String id, Block otherwise) {
        return Building.stateOf(id).orElse(otherwise.defaultBlockState());
    }

    private static void bell(ServerLevel level, City c) {
        BlockPos at = new BlockPos(c.x(), c.y() + 1, c.z());
        level.setBlockAndUpdate(at, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(at.above(), Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR));
    }

    /** The launch tower of a people on its way to space, in the ring beside its largest city, as tall as its dawns make it. */
    private static void tower(PlanetLevel level, PlanetPeople p) {
        Cities all = p.cities().orElseThrow();
        if (all.program().stage() == Cities.Stage.NONE) return;
        boolean done = all.program().stage() == Cities.Stage.SPACE;
        City c = UpliftRules.launches(p);
        int stage = done ? CityRules.TO_SPACE + 1 : all.program().dawns();
        if (!c.built() || Capitals.of(p.planet(), c) != null || towers.get().getOrDefault(p.planet(), -1) == stage) return;
        int x = c.x() + RivalCityLayout.footprint(c.size()) + CityLook.TOWER_OUT, z = c.z();
        if (!RivalCityWorld.loaded(level, x, z, 5)) return;
        for (var e : CityLook.tower(all.program().dawns(), done, all.nationOf(c).colour()).entrySet()) {
            BlockPos at = new BlockPos(x + e.getKey().get(0), c.y() + e.getKey().get(1), z + e.getKey().get(2));
            BlockState want = state(e.getValue(), Blocks.SMOOTH_STONE);
            if (!level.getBlockState(at).is(want.getBlock())) level.setBlockAndUpdate(at, want);
        }
        towers.get().put(p.planet(), stage);
    }

    // ---- held ground ------------------------------------------------------------------------------------------

    /**
     * The city whose held ground this is, or null. Lean, as fluids ask it. A city holds nothing until its first row is
     * down: one left unbuilt because somebody had claimed its land first never takes that land from them.
     */
    @Nullable
    static City at(PlanetPeople p, double x, double z) {
        if (p.cities().isEmpty()) return null;
        for (City c : p.cities().get().cities()) if (c.started() && !(c.book().ruin() && c.built()) && holds(p, c, x, z)) return c;
        return null;
    }

    /** Whether a spot is on a city's ground: the square and ring of a common one, or all a capital keeps. */
    private static boolean holds(PlanetPeople p, City c, double x, double z) {
        var capital = Capitals.of(p.planet(), c);
        return capital == null ? CityRules.held(c, x, z) : capital.holds(x, z);
    }

    public static Optional<City> cityAt(Level level, double x, double z) {
        if (!(level instanceof PlanetLevel) || level.getServer() == null) return Optional.empty();
        return PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).map(p -> at(p, x, z));
    }

    /** Whether any city's held ground comes within {@code range} blocks of a rectangle. */
    static boolean near(PlanetPeople p, int minX, int minZ, int maxX, int maxZ, int range) {
        if (p.cities().isEmpty()) return false;
        for (City c : p.cities().get().cities()) {
            int h = CityRules.held(c);
            var capital = Capitals.of(p.planet(), c);
            var g = (capital == null ? new dev.primordia.core.voyage.headquarters.HqPlan.Box(-h, 0, -h, h, 0, h) : capital.room()).moved(c.x(), 0, c.z());
            int dx = Math.max(0, Math.max(minX - g.x1(), g.x0() - maxX)), dz = Math.max(0, Math.max(minZ - g.z1(), g.z0() - maxZ));
            if (dx * dx + dz * dz <= range * range) return true;
        }
        return false;
    }

    /** How far a spot is outside a city, 0 within it: from a common one's wall, or from the edge of all a capital keeps. */
    static double out(PlanetPeople p, City c, double x, double z) {
        var capital = Capitals.of(p.planet(), c);
        return capital == null ? out(c, x, z) : capital.out(x, z);
    }

    /** How far a spot is outside a common city's wall, 0 within it. */
    static double out(City c, double x, double z) {
        int half = RivalCityLayout.footprint(c.size());
        double dx = Math.max(0, Math.abs(x - c.x() - 0.5) - half), dz = Math.max(0, Math.abs(z - c.z() - 0.5) - half);
        return Math.hypot(dx, dz);
    }

    // ---- a ship comes near ------------------------------------------------------------------------------------

    /** Every team's ship by a city with somebody aboard: greeted once as it comes, and watched while it stays. */
    private static void ships(PlanetLevel level, PlanetPeople p, City c) {
        String key = key(p, c);
        double r = CityRules.SHIP_RANGE;
        Set<String> here = new HashSet<>();
        ShipEntity foe = null;
        for (ShipEntity ship : level.getEntitiesOfClass(ShipEntity.class, new AABB(c.x() - r, level.getMinBuildHeight(), c.z() - r, c.x() + r, level.getMaxBuildHeight() + 256, c.z() + r),
                s -> s.isAlive() && s.owner() != null && Math.hypot(s.getX() - c.x(), s.getZ() - c.z()) <= r && s.getPassengers().stream().anyMatch(ServerPlayer.class::isInstance))) {
            String at = key + "|" + ship.getUUID();
            here.add(at);
            Visit v = visits.get().get(at);
            if (v == null) {
                visits.get().put(at, v = new Visit());
                v.since = level.getGameTime();
                greet(level, p, c, ship);
            }
            hover(level, p, c, ship, v);
            String team = PlanetPeoples.team(level.getServer(), ship.owner());
            City now = now(level.getServer(), p, c.index());
            // A crippled ship is out of the fight: nothing shoots at it.
            if (!ship.crippled() && welcome(level.getServer(), p, now, team) == CityRules.Welcome.GUNS
                    && (foe == null || ship.distanceToSqr(c.x(), c.y(), c.z()) < foe.distanceToSqr(c.x(), c.y(), c.z()))) foe = ship;
        }
        visits.get().keySet().removeIf(k -> k.startsWith(key + "|") && !here.contains(k));
        guns(level, p, c, foe);
    }

    private static dev.primordia.core.civ.rival.RivalTrait trait(PlanetPeople p, City c) {
        return p.cities().orElseThrow().nationOf(c).trait();
    }

    /** An empire's city goes by how the empire stands with the team; a people's own by what it remembers. */
    private static CityRules.Welcome welcome(MinecraftServer server, PlanetPeople p, City c, String team) {
        return EmpireCities.welcome(server, p, c, team).orElseGet(() -> CityRules.welcome(c, trait(p, c), team, WorldClock.day(server)));
    }

    /** A team's ship has come near a city: the city answers by what it thinks of that team, and remembers the first time. */
    static CityRules.Welcome greet(PlanetLevel level, PlanetPeople p, City c, ShipEntity ship) {
        MinecraftServer server = level.getServer();
        String team = PlanetPeoples.team(server, ship.owner());
        long day = WorldClock.day(server);
        City now = now(server, p, c.index());
        CityRules.Welcome how = welcome(server, p, now, team);
        if (!now.remembers(team, PeopleMemory.FROM_SKY)) edit(server, p.planet(), c.index(), x -> x.remember(team, PeopleMemory.FROM_SKY, day));
        moods.get().put(key(p, c), new Mood(how, ship.getUUID(), level.getGameTime() + STARES));
        crew(ship, how == CityRules.Welcome.CROWD ? Notify.Tone.NEWS : Notify.Tone.DANGER, switch (how) {
            case CROWD -> "voyage.people.city_crowd";
            case INDOORS -> "voyage.people.city_indoors";
            case GUNS -> "voyage.people.city_guns";
        }, c);
        return how;
    }

    private static void crew(ShipEntity ship, Notify.Tone tone, String line, City c) {
        for (var e : ship.getPassengers()) if (e instanceof ServerPlayer pl) Notify.bar(pl, tone, line, c.name());
    }

    /** Low and slow over the roofs for half a minute frightens a city. */
    private static void hover(PlanetLevel level, PlanetPeople p, City c, ShipEntity ship, Visit v) {
        boolean low = out(p, c, ship.getX(), ship.getZ()) == 0 && ship.getY() - c.y() <= CityRules.LOW && ship.getDeltaMovement().length() <= CityRules.SLOW;
        v.low = low ? v.low + PlanetPeoples.PERIOD : 0;
        if (v.low < CityRules.HOVER) return;
        v.low = 0;
        panic(level, p, c, ship);
    }

    /** Spore's "city panicked": the bells ring, everyone runs in, and it is remembered of the ship's team. */
    static void panic(PlanetLevel level, PlanetPeople p, City c, ShipEntity ship) {
        String team = PlanetPeoples.team(level.getServer(), ship.owner());
        long day = WorldClock.day(level.getServer());
        edit(level.getServer(), p.planet(), c.index(), x -> x.remember(team, PeopleMemory.PANICKED, day));
        EmpireCities.felt(level.getServer(), p, c, team, dev.primordia.core.voyage.EmpireDeeds.CITY_PANICKED);
        alarm(level, p, c, team);
        crew(ship, Notify.Tone.DANGER, "voyage.people.city_panic", c);
    }

    /**
     * The bells ring and everyone goes in for a while, for a fright a team gave. One team sends a city indoors at most
     * {@link #ALARMS} times a day, so it can't keep the city hidden from another team: after that it is only remembered.
     */
    static void alarm(ServerLevel level, PlanetPeople p, City c, String team) {
        String k = key(p, c) + "|" + team + "|" + WorldClock.day(level.getServer());
        int n = alarms.get().merge(k, 1, Integer::sum);
        if (n > ALARMS) return;
        alarm(level, p, c);
    }

    /** The bells ring and everyone goes in for a while. */
    static void alarm(ServerLevel level, PlanetPeople p, City c) {
        Mood m = moods.get().get(key(p, c));
        long now = level.getGameTime();
        if (m == null || m.how() == CityRules.Welcome.CROWD || m.until() - now < HIDES / 2)
            level.playSound(null, new BlockPos(c.x(), c.y() + 2, c.z()), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 6f, 1f);
        moods.get().put(key(p, c), new Mood(CityRules.Welcome.INDOORS, null, now + HIDES));
    }

    /** A ship's tool was used: a city it is near takes fright, and water or lava it lets loose is laid at its team's door. */
    public static void toolUsed(ShipEntity ship) {
        if (!(ship.level() instanceof PlanetLevel level) || ship.owner() == null) return;
        PlanetPeople p = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElse(null);
        if (p == null || p.cities().isEmpty()) return;
        CityVisits.pouredNear(level, PlanetPeoples.team(level.getServer(), ship.owner()), ship.getX(), ship.getZ());
        for (City c : p.cities().get().cities()) if (c.built() && holds(p, c, ship.getX(), ship.getZ())) panic(level, p, c, ship);
    }

    /** A ship's bomb came down here, or its crew did a city harm: it is remembered, and the wall engines answer it for days. */
    public static void struck(ServerLevel in, double x, double z, ServerPlayer by) {
        if (!(in instanceof PlanetLevel level)) return;
        PlanetPeople p = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElse(null);
        City c = p == null ? null : at(p, x, z);
        if (c == null || !c.built() || by.gameMode.isCreative() || EmpireCities.bombed(level, p, c, new Vec3(x, 0, z), by)) return;
        CityVisits.bombed(level, p, c, by);
        harmed(level, p, c, by);
    }

    /** Whether this is an empire's city, or one that was: bombs wear it down as a whole, and break no block there. */
    public static boolean empires(ServerLevel in, double x, double z) {
        if (!(in instanceof PlanetLevel level)) return false;
        PlanetPeople p = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElse(null);
        return p != null && at(p, x, z) != null && dev.primordia.neoforge.voyage.StarWars.builder(level.getServer(), p.planet()).isPresent();
    }

    static void harmed(ServerLevel level, PlanetPeople p, City c, ServerPlayer by) {
        if (by.gameMode.isCreative()) return;
        String team = PlanetPeoples.team(level.getServer(), by.getUUID());
        long day = WorldClock.day(level.getServer());
        var last = now(level.getServer(), p, c.index()).of(team).get(PeopleMemory.CITY_HARMED);
        boolean first = last == null || last.day() != day;
        edit(level.getServer(), p.planet(), c.index(), x -> x.remember(team, PeopleMemory.CITY_HARMED, day));
        if (first) Notify.bar(by, Notify.Tone.DANGER, "voyage.people.city_harmed", c.name());
        alarm(level, p, c, team);
    }

    // ---- the wall engines -------------------------------------------------------------------------------------

    /** Where a wall engine stands: one on each corner tower, or a capital's great guns. */
    static Vec3 corner(PlanetPeople p, City c, int i) {
        var capital = Capitals.of(p.planet(), c);
        Vec3 gun = capital == null ? null : Capitals.gun(p.planet(), capital, i);
        if (gun != null) return gun;
        Cities all = p.cities().orElseThrow();
        int r = dev.primordia.core.civ.CityGrid.WALL;
        var look = CityLook.look(all, c);
        int up = CityBuilder.perch(look, dev.primordia.core.civ.CityKit.of(look, look.defaultWood, look.defaultColour).wallHeight(), c.size(), false);
        return new Vec3(c.x() + 0.5 + (i % 2 == 0 ? -r : r), c.y() + up, c.z() + 0.5 + (i < 2 ? -r : r));
    }

    /** Where a shot at a target leaves a corner: past the battlements on the target's side, or straight up at one overhead. */
    private static Vec3 muzzle(PlanetPeople p, City c, int i, LivingEntity at) {
        Vec3 v = corner(p, c, i).add(0, 1.4, 0);
        double dx = at.getX() - v.x, dz = at.getZ() - v.z, far = Math.max(Math.abs(dx), Math.abs(dz));
        return far <= MUZZLE_OUT ? v : v.add(dx / far * MUZZLE_OUT, 0, dz / far * MUZZLE_OUT);
    }

    /** Shows the engines that stand, and has them shoot at what the city is fighting. */
    private static void guns(PlanetLevel level, PlanetPeople p, City c, @Nullable ShipEntity foe) {
        var capital = Capitals.of(p.planet(), c);
        if (capital != null && Capitals.plan(level.getServer(), p.planet(), capital) == null) return; // where they stand isn't known yet
        String key = key(p, c);
        List<UUID> up = engines.get().getOrDefault(key, List.of());
        boolean near = nearestPlayer(level, c) <= GUNS_SHOWN && RivalCityWorld.loaded(level, c.x(), c.z(), RivalCityLayout.footprint(c.size()));
        int standing = 0;
        for (int i = 0; i < c.engines(); i++) if (EmpireCities.stands(level, p, c, i)) standing++;
        if (!near || up.size() != standing || up.stream().anyMatch(id -> level.getEntity(id) == null)) {
            lower(level, key);
            if (!near) return;
            List<UUID> now = new ArrayList<>();
            for (int i = 0; i < c.engines(); i++) {
                if (!EmpireCities.stands(level, p, c, i)) continue;
                SiegeEngineEntity e = CityEngines.ENGINE.get().create(level);
                if (e == null) continue;
                Vec3 at = corner(p, c, i);
                e.setKind(EngineRules.Kind.BALLISTA);
                e.moveTo(at.x, at.y, at.z, i % 2 == 0 ? 90 : -90, 0);
                if (level.addFreshEntity(e)) now.add(e.getUUID());
            }
            engines.get().put(key, now);
        }
        if (foe != null) shoot(level, p, c, foe, GUN_RANGE);
    }

    /** Each engine that can see a target and is loaded shoots at it, one after another. Returns how many did. */
    static int shoot(PlanetLevel level, PlanetPeople p, City c, LivingEntity at, double range) {
        int shot = 0, beat = (int) (level.getGameTime() / PlanetPeoples.PERIOD);
        for (int i = 0; i < c.engines(); i++) {
            if (!EmpireCities.stands(level, p, c, i)) continue;
            if ((beat + i) % (EngineRules.Kind.BALLISTA.reload / PlanetPeoples.PERIOD) != 0) continue;
            Vec3 from = muzzle(p, c, i, at);
            if (at.distanceToSqr(from) > range * range || !EngineShots.clear(level, from, at)) continue;
            EngineShots.aim(level, EngineRules.Kind.BALLISTA, null, from, at, e -> e == at, at::isAlive, () -> {});
            shot++;
        }
        return shot;
    }

    private static void lower(ServerLevel level, String key) {
        List<UUID> up = engines.get().remove(key);
        if (up != null) for (UUID id : up) if (level.getEntity(id) instanceof SiegeEngineEntity e) e.discard();
    }

    // ---- the Survey Lens --------------------------------------------------------------------------------------

    /** Points to the nearest city a player's team hasn't seen. Whether there was one. */
    static boolean point(ServerPlayer pl, PlanetLevel level, String team) {
        Optional<City> next = PlanetPeoples.ensure(level).flatMap(PlanetPeople::cities).flatMap(a -> a.cities().stream().filter(c -> !c.seen().contains(team) && !c.book().ruin())
                .min(java.util.Comparator.comparingDouble(c -> out(c, pl.getX(), pl.getZ()))));
        if (next.isEmpty()) return false;
        double dx = next.get().x() + 0.5 - pl.getX(), dz = next.get().z() + 0.5 - pl.getZ();
        Notify.bar(pl, Notify.Tone.HINT, "voyage.people.lens_city", (int) Math.round(Math.hypot(dx, dz)), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
        return true;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Lays a whole city now, with its ground loaded. */
    public static void forTestsBuild(PlanetLevel level, int city) {
        for (int i = 0; i < 400; i++) {
            PlanetPeople p = PlanetPeoples.ensure(level).orElseThrow();
            City c = now(level.getServer(), p, city);
            if (c.built()) return;
            stamp(level, p, c);
        }
    }

    public static CityRules.Welcome forTestsGreet(PlanetLevel level, int city, ShipEntity ship) {
        PlanetPeople p = PlanetPeoples.ensure(level).orElseThrow();
        return greet(level, p, now(level.getServer(), p, city), ship);
    }

    public static int forTestsEngines(PlanetLevel level, int city) {
        return engines.get().getOrDefault(PeopleMembers.key(level.dimension().location().toString(), city), List.of()).size();
    }
}
