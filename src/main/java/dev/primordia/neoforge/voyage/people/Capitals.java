package dev.primordia.neoforge.voyage.people;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.people.CampKit;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityLook;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.voyage.headquarters.CapitalSites;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.StarWars;
import dev.primordia.neoforge.voyage.headquarters.Capital;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.worldgen.FreshGround;
import dev.primordia.neoforge.worldgen.PlanetChanges;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.Util;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Empires' headquarters that are cities ({@link HqKind}): the first city of an empire's home world, on the plan of its
 * kind in place of a common city's. Its record is that city's still ({@link PlanetCities}), so it is seen, warned of,
 * bombed, taken and paid for as one. What differs is here: its ground, how it is laid, where its guns are and who
 * stands in it.
 *
 * <p>In an old world the common city may stand already. It grows into a capital the first time somebody comes near, if
 * nothing of anybody's is on the ground that takes. Otherwise it stays as it is, for good.
 */
public final class Capitals {
    private Capitals() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Ticks between passes of laying, how long one may take, and the most chunks it lays. */
    private static final int PERIOD = 5, MOST = 3;
    private static final long NANOS = 6_000_000;
    /** In blocks: how near its middle somebody is before its ground is looked at, and how far round its ground the land is graded. */
    private static final int COMES = 320, BANK = 24;
    /** In blocks: its people are there this near a player, and go again past the second. */
    private static final int SHOWN = 64, GONE = 80;
    /** Ticks a plan's blocks are kept after they were last needed: a large one is tens of megabytes. */
    private static final int KEPT = 60 * 20;
    private static final TicketType<ChunkPos> LOOK = TicketType.create("primordia_capital", Comparator.comparingLong(ChunkPos::toLong), 100);

    /** A plan turned the way it stands. Its blocks are kept apart, as they are only needed while it is laid. */
    private record Drawn(HqPlan plan, HqPlan.Box ground) {}

    private static final class Laying {
        final CompletableFuture<CityBuilder.Plan> plan;
        long used;

        Laying(CompletableFuture<CityBuilder.Plan> plan) {
            this.plan = plan;
        }
    }

    private static final ServerScoped<Map<String, Drawn>> drawn = ServerScoped.of(HashMap::new); // memory-only: worked out from the model, by planet
    private static final ServerScoped<Map<String, Laying>> blocks = ServerScoped.of(HashMap::new); // memory-only: worked out from the model, by planet and ruin
    private static final ServerScoped<Map<String, Map<Integer, UUID>>> people = ServerScoped.of(HashMap::new); // memory-only: entities shown now, by city key and spot
    private static final ServerScoped<Map<String, Long>> fallen = ServerScoped.of(HashMap::new); // memory-only: a day long, by city key|spot

    private static final ServerScoped<Map<String, Map<ChunkPos, CompletableFuture<ChunkAccess>>>> fresh = ServerScoped.of(HashMap::new); // memory-only: ground made again to look for builds, by planet, while it is looked at

    static void register() {
        WorldClock.every(PERIOD, Capitals::build);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (!(e.getEntity().level() instanceof PlanetLevel level) || !PlanetCitizens.isCitizen(e.getEntity())) return;
            people.get().forEach((key, out) -> out.entrySet().removeIf(x -> {
                if (!x.getValue().equals(e.getEntity().getUUID())) return false;
                fallen.get().put(key + "|" + x.getKey(), WorldClock.day(level.getServer()));
                return true;
            }));
        });
    }

    // ---- which city is one ------------------------------------------------------------------------------------

    /** The capital a planet has on a plan of its own, if it does. Lean, as fluids ask it. */
    @Nullable
    public static Capital on(String planet) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : HeadquartersData.get(server).capital(planet).filter(Capital::grown).orElse(null);
    }

    /** As above, if it is this city of the planet's. */
    @Nullable
    static Capital of(String planet, City c) {
        Capital cap = on(planet);
        return cap != null && cap.city() == c.index() ? cap : null;
    }

    /** The empire whose capital a planet is to have, and of what kind. */
    static Optional<Map.Entry<String, HqKind>> due(MinecraftServer server, String planet) {
        int star = StarWars.star(server, planet);
        return star < 0 ? Optional.empty() : Stations.due(server, star, HqKind.Form.CITY);
    }

    /**
     * Whether a city that isn't begun must wait: it is to be a capital, and its ground is still being looked at. One that
     * stands goes on as it is until that is done.
     */
    static boolean waits(PlanetLevel level, PlanetPeople p, City c, double near) {
        MinecraftServer server = level.getServer();
        HeadquartersData data = HeadquartersData.get(server);
        if (c.index() != 0 || data.capital(p.planet()).isPresent()) return false;
        var due = due(server, p.planet()).filter(d -> StarWars.builder(server, p.planet()).filter(d.getKey()::equals).isPresent()).orElse(null);
        if (due == null || c.size() != dev.primordia.core.civ.CitySize.CITY) return false;
        if (near > COMES) return true;
        // A town's own, or a ruin: whoever has it keeps it as they know it.
        if (c.book().ruin() || c.book().owner().isPresent()) {
            data.put(p.planet(), Capital.kept(due.getKey(), due.getValue(), c.index()));
            return false;
        }
        for (CapitalSites.Spot s : CapitalSites.at(level.recipe(), c.x(), c.z())) {
            HqPlan.Box room = HqPlan.CITY.turned(s.turn());
            Boolean free = free(level, p, c, room);
            if (free == null) return true;
            if (!free) continue;
            BlockPos at = new BlockPos(c.x(), c.started() ? c.y() : CapitalSites.height(level.recipe(), s), c.z());
            fresh.get().remove(p.planet());
            data.put(p.planet(), new Capital(due.getKey(), due.getValue(), c.index(), at, s.turn(), room));
            PlanetCities.edit(server, p.planet(), c.index(), x -> x.builtTo(at.getY(), City.DONE));
            PlanetCities.relaid(level, p, c);
            return false;
        }
        fresh.get().remove(p.planet());
        LOG.info("Primordia: the headquarters of {} on {} stays the size it is: there is no free ground round it", due.getKey(), p.planet());
        data.put(p.planet(), Capital.kept(due.getKey(), due.getValue(), c.index()));
        return false;
    }

    /** Whether nobody has anything on the ground a capital takes; null while some of it isn't loaded. */
    @Nullable
    private static Boolean free(PlanetLevel level, PlanetPeople p, City c, HqPlan.Box room) {
        HqPlan.Box b = room.moved(c.x(), 0, c.z());
        MinecraftServer server = level.getServer();
        List<LevelChunk> chunks = new ArrayList<>();
        boolean all = true;
        for (int x = b.x0() >> 4; x <= b.x1() >> 4; x++) for (int z = b.z0() >> 4; z <= b.z1() >> 4; z++) {
            if (Claims.map(server).ownerAt(new ChunkRef(p.planet(), x, z)).isPresent()) return no(p, "a claim", x << 4, z << 4);
            ChunkPos at = new ChunkPos(x, z);
            level.getChunkSource().addRegionTicket(LOOK, at, 0, at);
            LevelChunk now = level.getChunkSource().getChunkNow(x, z);
            if (now == null) all = false;
            else chunks.add(now);
        }
        if (!all) return null;
        for (LevelChunk ch : chunks) if (!level.areEntitiesLoaded(ch.getPos().toLong())) return null;
        // Things that stand there and are no blocks: an armor stand, a picture, a chest cart.
        AABB box = new AABB(b.x0(), level.getMinBuildHeight(), b.z0(), b.x1() + 1, level.getMaxBuildHeight(), b.z1() + 1);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> e instanceof ArmorStand || e instanceof BlockAttachedEntity || e instanceof AbstractMinecart || e instanceof Boat))
            if (!c.started() || !CityRules.held(c, e.getX(), e.getZ())) return no(p, "something left there", e.getBlockX(), e.getBlockZ());
        int held = CityRules.held(c);
        List<LevelChunk> rim = new ArrayList<>();
        for (LevelChunk ch : chunks) {
            if (!PlanetChanges.maybeSomebodys(ch) || Stations.laid(ch) != 0) continue; // as the planet made it, or this capital's own, from before a crash lost its place
            // A chunk of the city that stands is changed by the city itself: nobody can build on its ground, but beyond that they can.
            int x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ();
            if (!c.started() || x0 > c.x() + held || x0 + 15 < c.x() - held || z0 > c.z() + held || z0 + 15 < c.z() - held) return no(p, "changed ground", x0, z0);
            for (BlockPos at : ch.getBlockEntities().keySet()) if (!CityRules.held(c, at.getX() + 0.5, at.getZ() + 0.5)) return no(p, "a block with something in it", at.getX(), at.getZ());
            if (x0 < c.x() - held || x0 + 15 > c.x() + held || z0 < c.z() - held || z0 + 15 > c.z() + held) rim.add(ch);
        }
        // The city laid nothing past its own ground, so there each block must be what the planet makes there.
        Map<ChunkPos, CompletableFuture<ChunkAccess>> made = fresh.get().computeIfAbsent(p.planet(), k -> new HashMap<>());
        for (LevelChunk ch : rim) made.computeIfAbsent(ch.getPos(), at -> FreshGround.make(level, at));
        for (LevelChunk ch : rim) if (!made.get(ch.getPos()).isDone()) return null;
        for (LevelChunk ch : rim) {
            ChunkAccess was;
            try {
                was = made.get(ch.getPos()).join();
            } catch (RuntimeException e) {
                LOG.error("Primordia: the ground at {} on {} could not be made again to look for builds", ch.getPos(), p.planet(), e);
                return no(p, "ground that can't be told", ch.getPos().getMinBlockX(), ch.getPos().getMinBlockZ());
            }
            BlockPos hit = built(ch, was, c, b);
            if (hit != null) return no(p, "something built or dug (" + ch.getBlockState(hit).getBlock() + " for " + was.getBlockState(hit).getBlock() + ")", hit.getX(), hit.getZ());
        }
        return true;
    }

    private static boolean no(PlanetPeople p, String what, int x, int z) {
        LOG.info("Primordia: no headquarters is laid on {} over {} at {}, {}", p.planet(), what, x, z);
        return false;
    }

    /** Somebody's work in a chunk, past the ground a city holds and within a box; null for none. */
    @Nullable
    private static BlockPos built(LevelChunk now, ChunkAccess was, City c, HqPlan.Box b) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = now.getPos().getMinBlockX(); x <= now.getPos().getMaxBlockX(); x++) for (int z = now.getPos().getMinBlockZ(); z <= now.getPos().getMaxBlockZ(); z++) {
            if (!b.holds(x, 0, z) || CityRules.held(c, x + 0.5, z + 0.5)) continue;
            for (int y = now.getMinBuildHeight(); y < now.getMaxBuildHeight(); y++) if (FreshGround.somebodys(now.getBlockState(at.set(x, y, z)), was.getBlockState(at))) return at.immutable();
        }
        return null;
    }

    /** The capital a player is in, while an empire lives in it and no white flag is up. */
    public static Optional<HqVisits.Here> here(ServerPlayer p) {
        if (!(p.level() instanceof PlanetLevel level)) return Optional.empty();
        String planet = level.dimension().location().toString();
        Capital cap = on(planet);
        if (cap == null || !cap.holds(p.getX(), p.getZ())) return Optional.empty();
        PlanetPeople pp = PlanetPeoples.of(p.server, planet).orElse(null);
        if (pp == null || pp.cities().isEmpty() || pp.cities().get().cities().size() <= cap.city()) return Optional.empty();
        City c = PlanetCities.now(p.server, pp, cap.city());
        boolean taken = c.book().owner().isPresent() && dev.primordia.neoforge.voyage.Homes.conqueror(p.server, cap.empire()).isPresent();
        if (!taken && EmpireCities.holder(p.server, pp, c).filter(cap.empire()::equals).isEmpty() || EmpireCities.flagged(pp, c)) return Optional.empty();
        HqPlan plan = plan(p.server, planet, cap);
        LevelChunk ch = level.getChunkSource().getChunkNow(p.getBlockX() >> 4, p.getBlockZ() >> 4);
        return plan == null || ch == null || Stations.laid(ch) == 0 ? Optional.empty() : Optional.of(new HqVisits.Here(cap.empire(), cap.kind(), StarWars.star(p.server, planet), plan, cap.at(), taken));
    }

    /** A capital as a place to fight for, while its world is open and its plan is ready. */
    public static Optional<dev.primordia.neoforge.voyage.HqFights.Field> field(MinecraftServer server, String planet) {
        Capital cap = on(planet);
        HqPlan plan = cap == null ? null : plan(server, planet, cap);
        if (plan == null) return Optional.empty();
        for (var l : server.getAllLevels()) if (l instanceof PlanetLevel level && level.dimension().location().toString().equals(planet))
            return Optional.of(new dev.primordia.neoforge.voyage.HqFights.Field(level, cap.empire(), StarWars.star(server, planet), planet, plan, cap.at(), cap.room(), true));
        return Optional.empty();
    }

    /** The empire on whose capital's ground a ship stands. */
    public static Optional<String> port(net.minecraft.server.level.ServerLevel level, ShipEntity ship) {
        Capital cap = lies(level, ship).isEmpty() ? null : on(level.dimension().location().toString());
        if (cap == null) return Optional.empty();
        PlanetPeople pp = PlanetPeoples.of(level.getServer(), level.dimension().location().toString()).orElse(null);
        if (pp == null || pp.cities().isEmpty() || pp.cities().get().cities().size() <= cap.city()) return Optional.empty();
        return EmpireCities.holder(level.getServer(), pp, PlanetCities.now(level.getServer(), pp, cap.city())).filter(cap.empire()::equals);
    }

    /** Whose capital a ship is landed at, whoever holds it now. */
    public static Optional<String> lies(net.minecraft.server.level.ServerLevel level, ShipEntity ship) {
        Capital cap = ship.onGround() && level instanceof PlanetLevel ? on(level.dimension().location().toString()) : null;
        return cap == null || !cap.holds(ship.getX(), ship.getZ()) ? Optional.empty() : Optional.of(cap.empire());
    }

    /** Whether an empire has its capital on its home world, or will: not where the common city stays, is a ruin or is somebody else's. */
    public static boolean comes(MinecraftServer server, int star, String empire) {
        if (Stations.due(server, star, HqKind.Form.CITY).filter(d -> d.getKey().equals(empire)).isEmpty()) return false;
        int world = dev.primordia.neoforge.voyage.Galaxies.galaxy(server).star(star).map(dev.primordia.core.galaxy.EmpireLand::raisedPlanet).orElse(-1);
        if (world < 0) return false;
        String planet = dev.primordia.core.galaxy.StarPlanets.id(star, world).dimension();
        Capital cap = HeadquartersData.get(server).capital(planet).orElse(null);
        if (cap != null && !cap.grown()) return false;
        // Nobody has landed there yet: its cities are founded when somebody does.
        String builder = StarWars.builder(server, planet).or(() -> StarWars.plan(server, planet).filter(x -> x.grown() && x.team().isEmpty()).map(StarWars.Plan::empire)).orElse("");
        if (!builder.equals(empire)) return false;
        PlanetPeople pp = PlanetPeoples.of(server, planet).orElse(null);
        if (pp == null || pp.cities().isEmpty()) return true;
        int at = cap == null ? 0 : cap.city();
        City c = pp.cities().get().cities().size() <= at ? null : pp.cities().get().cities().get(at);
        return c != null && c.size() == dev.primordia.core.civ.CitySize.CITY && !c.book().ruin() && c.book().owner().isEmpty();
    }

    // ---- its plan ---------------------------------------------------------------------------------------------

    /** Its spots and boxes as it stands, or null while they are worked out. */
    @Nullable
    static HqPlan plan(MinecraftServer server, String planet, Capital cap) {
        Drawn d = drawn.get().get(planet);
        if (d == null) laying(server, planet, cap, false);
        return d == null ? null : d.plan();
    }

    /** The blocks to lay, or null while they are worked out. */
    @Nullable
    private static CityBuilder.Plan laying(MinecraftServer server, String planet, Capital cap, boolean ruin) {
        dev.primordia.neoforge.voyage.Homes.Look look = dev.primordia.neoforge.voyage.Homes.look(server, cap.empire(), cap.kind());
        String key = planet + "|" + ruin + "|" + look.code();
        Laying b = blocks.get().get(key);
        if (b == null) {
            if (Empires.get(cap.empire()).isEmpty()) return null; // a data pack took the empire away: what stands stays
            HqModels.Dress dress = Stations.dress(server, cap.empire());
            Map<String, Drawn> into = drawn.get();
            CompletableFuture<HqPlan> made = CompletableFuture.supplyAsync(() -> HqModels.plan(cap.kind(), dress, look.other(), look.state(), java.util.Set.of()).turned(cap.turn(), s -> turned(s, cap.turn())), Util.backgroundExecutor());
            CompletableFuture<CityBuilder.Plan> plan = made.thenApply(whole -> {
                Drawn d = new Drawn(new HqPlan(whole.form(), new CityBuilder.Plan(whole.blocks().half), whole.spots(), whole.places(), whole.air()), whole.ground());
                server.execute(() -> into.put(planet, d));
                CityBuilder.Plan lays = ruin ? CityLook.ruin(whole.blocks(), dress.seed()) : whole.blocks();
                lays.forEach(0, 0, (x, y, z, id) -> {}); // sorts them by row, here and not on the server's thread
                return lays;
            }).exceptionally(e -> {
                LOG.error("Primordia: the model of the headquarters of {} could not be made", cap.empire(), e);
                return null;
            });
            blocks.get().put(key, b = new Laying(plan));
        }
        b.used = server.getTickCount();
        return drawn.get().containsKey(planet) ? b.plan.getNow(null) : null;
    }

    /** A block's state after quarter turns clockwise. */
    private static String turned(String block, int turns) {
        Rotation r = Rotation.values()[Math.floorMod(turns, 4)];
        return Building.stateOf(block).map(s -> s.rotate(r)).map(BlockStateParser::serialize).orElse(block);
    }

    // ---- laying it --------------------------------------------------------------------------------------------

    private static int version(Capital cap, City c) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return HqModels.version(cap.kind()) * 2 + (c.book().ruin() ? 1 : 1000 * dev.primordia.neoforge.voyage.Homes.look(server, cap.empire(), cap.kind()).code());
    }

    /** Lays the chunks nearest to each player that aren't laid yet, on every world with a capital somebody is on. */
    private static void build(MinecraftServer server) {
        fresh.get().keySet().removeIf(k -> java.util.stream.StreamSupport.stream(server.getAllLevels().spliterator(), false).noneMatch(l -> !l.players().isEmpty() && l.dimension().location().toString().equals(k)));
        blocks.get().values().removeIf(b -> server.getTickCount() - b.used > KEPT && b.plan.isDone());
        for (var l : server.getAllLevels()) {
            if (!(l instanceof PlanetLevel level) || level.players().isEmpty() || !PlanetPeoples.on()) continue;
            String planet = level.dimension().location().toString();
            Capital cap = on(planet);
            PlanetPeople p = cap == null ? null : PlanetPeoples.of(server, planet).orElse(null);
            if (p == null || p.cities().isEmpty() || p.cities().get().cities().size() <= cap.city()) continue;
            City c = PlanetCities.now(server, p, cap.city());
            if (!c.started()) { // the city's own record was lost in a crash, or made afresh
                PlanetCities.edit(server, planet, cap.city(), x -> x.builtTo(cap.at().getY(), City.DONE));
                continue;
            }
            if (c.book().ruin() && c.built()) continue; // its ground is anybody's
            long until = System.nanoTime() + NANOS;
            for (int i = 0; i < MOST && System.nanoTime() < until; i++) if (!lay(level, p, c, cap)) break;
        }
    }

    /** Lays the nearest chunk to any player that isn't laid yet. Whether there was one. */
    private static boolean lay(PlanetLevel level, PlanetPeople p, City c, Capital cap) {
        int version = version(cap, c);
        HqPlan.Box b = cap.room().moved(cap.at().getX(), 0, cap.at().getZ()).wider(BANK);
        List<LevelChunk> next = new ArrayList<>();
        Map<LevelChunk, Double> far = new HashMap<>();
        boolean all = true;
        for (int x = b.x0() >> 4; x <= b.x1() >> 4; x++) for (int z = b.z0() >> 4; z <= b.z1() >> 4; z++) {
            // A ruin's ground is free once all of it is down, so all of it is loaded, however near players see.
            if (!c.built()) level.getChunkSource().addRegionTicket(LOOK, new ChunkPos(x, z), 1, new ChunkPos(x, z));
            LevelChunk ch = level.getChunkSource().getChunkNow(x, z);
            if (ch != null && Stations.laid(ch) == version) continue;
            all = false;
            if (ch == null) continue;
            double best = Double.MAX_VALUE;
            for (ServerPlayer pl : level.players()) best = Math.min(best, Math.hypot(pl.getX() - (x << 4) - 8, pl.getZ() - (z << 4) - 8));
            far.put(ch, best);
            next.add(ch);
        }
        if (all && !c.built()) PlanetCities.edit(level.getServer(), p.planet(), c.index(), x -> x.builtTo(x.y(), City.DONE)); // all of a ruin has come down: its ground is free
        if (next.isEmpty()) return false;
        CityBuilder.Plan plan = laying(level.getServer(), p.planet(), cap, c.book().ruin());
        if (plan == null) return false;
        Drawn d = drawn.get().get(p.planet());
        next.sort(Comparator.comparingDouble(far::get));
        for (LevelChunk ch : next) {
            if (!clear(level, cap, plan, ch.getPos())) continue;
            // As the planet's own doing: a tree felled across the edge doesn't make the next chunk somebody's.
            PlanetChanges.byItself(level, () -> lay(level, c, cap, d, plan, ch));
            if (cap.room().moved(cap.at().getX(), 0, cap.at().getZ()).meets(new HqPlan.Box(ch.getPos().getMinBlockX(), 0, ch.getPos().getMinBlockZ(), ch.getPos().getMaxBlockX(), 0, ch.getPos().getMaxBlockZ()))) PlanetChanges.changed(level, ch);
            Stations.laid(ch, version);
            return true;
        }
        return false;
    }

    /** Whether a chunk can be laid now: those round it are loaded, as blocks look at their neighbours, and nobody and nobody's ship would be walled in or lose the ground under them. */
    private static boolean clear(PlanetLevel level, Capital cap, CityBuilder.Plan plan, ChunkPos c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (level.getChunkSource().getChunkNow(c.x + dx, c.z + dz) == null) return false;
        if (!level.areEntitiesLoaded(c.toLong())) return false;
        AABB box = new AABB(c.getMinBlockX(), level.getMinBuildHeight(), c.getMinBlockZ(), c.getMaxBlockX() + 1, cap.at().getY() + cap.room().y1() + 1, c.getMaxBlockZ() + 1);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> e instanceof ShipEntity || e instanceof VehicleEntity || e instanceof CreatureEntity m && m.isTame() || e instanceof Player pl && !pl.isSpectator())) {
            if (e.getY() < cap.at().getY() + 14) return false;
            AABB in = e.getBoundingBox().inflate(1).intersect(box);
            for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(in.minX, in.minY, in.minZ), BlockPos.containing(in.maxX, in.maxY, in.maxZ)))
                if (plan.get(at.getX() - cap.at().getX(), at.getY() - cap.at().getY(), at.getZ() - cap.at().getZ()) != null) return false;
        }
        return true;
    }

    private static void lay(PlanetLevel level, City c, Capital cap, Drawn d, CityBuilder.Plan plan, LevelChunk ch) {
        PlanetRecipe planet = level.recipe();
        BlockPos o = cap.at();
        // The land round it is graded once, and never where somebody has been at work.
        boolean first = Stations.laid(ch) == 0, wild = first && !PlanetChanges.maybeSomebodys(ch) && Claims.map(level.getServer()).ownerAt(new ChunkRef(level.dimension().location().toString(), ch.getPos().x, ch.getPos().z)).isEmpty();
        BlockState top = state(CampKit.ground(planet, o.getX(), o.getZ()), Blocks.GRASS_BLOCK), under = state(planet.palette().under(), Blocks.DIRT);
        var ground = new RivalCityWorld.Ground(o.getX(), o.getY(), o.getZ(), (x, z) -> {
            if (x >> 4 == ch.getPos().x && z >> 4 == ch.getPos().z || cap.holds(x, z)) return true;
            LevelChunk beside = level.getChunkSource().getChunkNow(x >> 4, z >> 4); // a tree that reaches there
            return beside != null && !PlanetChanges.maybeSomebodys(beside);
        }, top, under);
        HqPlan.Box g = d.ground();
        int x0 = ch.getPos().getMinBlockX() - o.getX(), z0 = ch.getPos().getMinBlockZ() - o.getZ();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            // What stood higher than levelling the ground clears: the common city's towers, or an older model's.
            if (!first && cap.holds(x + o.getX(), z + o.getZ()) || first && CityRules.held(c, x + o.getX() + 0.5, z + o.getZ() + 0.5) && c.started())
                for (int y = 1; y <= cap.room().y1(); y++)
                    if (plan.get(x, y, z) == null && !level.getBlockState(at.set(x + o.getX(), y + o.getY(), z + o.getZ())).isAir())
                        level.setBlock(at.immutable(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            double out = Math.hypot(Math.max(0, Math.max(g.x0() - x, x - g.x1())), Math.max(0, Math.max(g.z0() - z, z - g.z1())));
            if (out == 0 && plan.get(x, 0, z) == null) RivalCityWorld.levelColumn(level, x + o.getX(), o.getY(), z + o.getZ(), top, under);
            else if (out > 0 && out <= BANK && (wild || first && CityRules.held(c, x + o.getX() + 0.5, z + o.getZ() + 0.5)))
                RivalCityWorld.taper(level, ground, o.getY(), x + o.getX(), z + o.getZ(), out, BANK, (tx, tz) -> !cap.holds(tx, tz));
        }
        RivalCityWorld.stampRows(level, ground, plan, x0 + plan.half, x0 + 16 + plan.half, z0, z0 + 15);
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++)
            if (cap.holds(x + o.getX(), z + o.getZ())) dev.primordia.neoforge.voyage.TerraChunks.used(level, at.set(x + o.getX(), o.getY(), z + o.getZ()).immutable());
    }

    private static BlockState state(String id, Block otherwise) {
        return Building.stateOf(id).orElse(otherwise.defaultBlockState());
    }

    // ---- its guns and its flag --------------------------------------------------------------------------------

    /** Where one of its great guns stands, or null while its plan is worked out. */
    @Nullable
    static Vec3 gun(String planet, Capital cap, int i) {
        HqPlan plan = plan(ServerLifecycleHooks.getCurrentServer(), planet, cap);
        return plan == null ? null : plan.all(HqPlan.Use.GUN).skip(i).findFirst().map(s -> in(cap, s)).orElse(null);
    }

    /** Where its white flag goes up. */
    static BlockPos flag(MinecraftServer server, String planet, Capital cap) {
        HqPlan plan = plan(server, planet, cap);
        return plan == null ? cap.at().above(3) : BlockPos.containing(in(cap, plan.all(HqPlan.Use.FLAG).findFirst().orElseThrow()));
    }

    private static Vec3 in(Capital cap, HqPlan.Spot s) {
        return new Vec3(cap.at().getX() + s.x(), cap.at().getY() + s.y(), cap.at().getZ() + s.z());
    }

    // ---- who stands in it -------------------------------------------------------------------------------------

    /** Once a second: everyone whose place is near a player is at it, but for those a fright keeps indoors. */
    static void people(PlanetLevel level, PlanetPeople p, City c, Capital cap, boolean indoors) {
        String key = PlanetCities.key(p, c);
        HqPlan plan = plan(level.getServer(), p.planet(), cap);
        if (plan == null) return;
        for (ServerPlayer pl : level.players()) free(level, cap, plan, pl);
        if (!dev.primordia.neoforge.voyage.HqFights.flagged(cap.empire())) EmpireCities.flag(level, p.planet(), false); // one left from before a restart
        Map<Integer, UUID> out = people.get().computeIfAbsent(key, k -> new HashMap<>());
        int envoy = 0;
        for (int i = 0; i < plan.spots().size(); i++) {
            HqPlan.Spot s = plan.spots().get(i);
            HqPlan.Use u = s.use();
            if (c.book().owner().isPresent() && !HqVisits.stays(s, plan)) { // a town's now: its leader, envoys and guards are gone
                if (out.remove(i) instanceof UUID id && level.getEntity(id) instanceof CreatureEntity m) PlanetCitizens.discard(m);
                if (u == HqPlan.Use.ENVOY) envoy++;
                continue;
            }
            boolean passer = u == HqPlan.Use.PERSON || u == HqPlan.Use.ENVOY;
            String of = u == HqPlan.Use.ENVOY ? HqVisits.envoyAt(level.getServer(), cap.empire(), envoy++) : null;
            UUID guest = u == HqPlan.Use.EMBASSY ? dev.primordia.neoforge.voyage.EnvoysRow.guest(level.getServer(), cap.empire()).orElse(null) : null;
            if (u == HqPlan.Use.EMBASSY && guest == null) { // closed again
                if (out.remove(i) instanceof UUID id && level.getEntity(id) instanceof CreatureEntity m) PlanetCitizens.discard(m);
                continue;
            }
            if (!passer && guest == null && u != HqPlan.Use.LEADER && u != HqPlan.Use.KEEPER && u != HqPlan.Use.GUARD) continue;
            Vec3 at = in(cap, s);
            CreatureEntity m = out.get(i) != null && level.getEntity(out.get(i)) instanceof CreatureEntity x && x.isAlive() ? x : null;
            double near = level.players().stream().filter(pl -> !pl.isSpectator()).mapToDouble(pl -> pl.position().distanceTo(at)).min().orElse(Double.MAX_VALUE);
            if (near > (m == null ? SHOWN : GONE) || passer && indoors) {
                if (m != null) PlanetCitizens.discard(m);
                out.remove(i);
                continue;
            }
            BlockPos foot = BlockPos.containing(at);
            if (m != null) {
                double far = m.position().distanceTo(at);
                if (far > 24) m.teleportTo(at.x, at.y, at.z);
                else if (far > (passer && !dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.stands(plan, i) ? 6 : 1.5)) m.getNavigation().moveTo(at.x, at.y, at.z, 0.9);
                else if (!passer && m.getNavigation().isDone()) m.setYRot(Mth.approachDegrees(m.getYRot(), s.yaw(), 30));
                continue;
            }
            LevelChunk ch = level.getChunkSource().getChunkNow(foot.getX() >> 4, foot.getZ() >> 4);
            Long day = fallen.get().get(key + "|" + i);
            if (ch == null || Stations.laid(ch) != version(cap, c) || day != null && day >= WorldClock.day(level.getServer())) continue;
            m = PlanetCitizens.spawn(level, p, c, foot);
            if (m == null) continue;
            m.moveTo(at.x, at.y, at.z, s.yaw(), 0);
            m.setYHeadRot(s.yaw());
            m.restrictTo(foot, passer && !dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.stands(plan, i) ? 6 : 1);
            String role = u == HqPlan.Use.LEADER ? CityVisits.CHIEF : u == HqPlan.Use.GUARD ? CityVisits.GUARD
                    : u == HqPlan.Use.KEEPER ? plan.placeAt(s.x(), s.y(), s.z()).map(x -> switch (x) {
                        case EXCHANGE -> CityVisits.KEEPER;
                        case YARD -> CityVisits.YARD;
                        case OWN -> CityVisits.OWN;
                        case ROW -> CityVisits.ROW;
                        default -> "";
                    }).orElse("") : "";
            if (of != null) {
                role = CityVisits.ENVOY;
                m.setGenome(dev.primordia.neoforge.voyage.EmpireRealms.body(level, of));
                m.setCustomName(dev.primordia.neoforge.util.Notify.text("voyage.empire.envoy_name", dev.primordia.neoforge.voyage.Empires.get(of).map(dev.primordia.core.voyage.Empire::name).orElse("?")));
                m.getPersistentData().getCompound(PlanetCitizens.TAG).putString(CityVisits.OF, of);
            } else if (guest != null) {
                m.setGenome(dev.primordia.neoforge.voyage.EnvoysRow.body(level.getServer(), guest).orElseThrow());
                m.setCustomName(dev.primordia.neoforge.voyage.EnvoysRow.name(level.getServer(), guest));
            }
            if (u == HqPlan.Use.PERSON) role = CityVisits.FOLK;
            if (u != HqPlan.Use.LEADER && guest == null) dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.dress(m, cap.kind(), plan, i, of == null ? cap.empire() : of, cap.empire());
            if (u == HqPlan.Use.LEADER) {
                m.setCustomName(dev.primordia.neoforge.util.Notify.text("voyage.headquarters.leader", dev.primordia.neoforge.voyage.Empires.get(cap.empire()).map(dev.primordia.core.voyage.Empire::name).orElse("?")));
                dev.primordia.neoforge.tribe.RivalLife.regent(m, cap.kind(), cap.empire());
            }
            if (!role.isEmpty()) m.getPersistentData().getCompound(PlanetCitizens.TAG).putString(CityVisits.ROLE, role);
            out.put(i, m.getUUID());
        }
    }

    /** Someone who logs in where a newer model has a wall is set down on a landing pad: they couldn't break their way out. */
    private static void free(PlanetLevel level, Capital cap, HqPlan plan, ServerPlayer p) {
        if (p.isPassenger() || p.isSpectator() || p.noPhysics || !cap.holds(p.getX(), p.getZ()) || level.noBlockCollision(p, p.getBoundingBox().deflate(0.1))) return;
        LevelChunk ch = level.getChunkSource().getChunkNow(p.blockPosition().getX() >> 4, p.blockPosition().getZ() >> 4);
        if (ch == null || Stations.laid(ch) == 0) return;
        plan.all(HqPlan.Use.PAD).findFirst().ifPresent(s -> p.teleportTo(cap.at().getX() + s.x(), cap.at().getY() + s.y(), cap.at().getZ() + s.z()));
    }

    static void hide(PlanetLevel level, String key) {
        Map<Integer, UUID> out = people.get().remove(key);
        if (out != null) for (UUID id : out.values()) if (level.getEntity(id) instanceof CreatureEntity m) PlanetCitizens.discard(m);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<Capital> forTestsAt(MinecraftServer server, String planet) {
        return HeadquartersData.get(server).capital(planet);
    }

    @Nullable
    public static HqPlan forTestsPlan(MinecraftServer server, String planet) {
        return plan(server, planet, on(planet));
    }

    /** How many chunks of a planet's capital, and of the land graded round it, aren't laid. */
    public static int forTestsLeft(PlanetLevel level) {
        Capital cap = on(level.dimension().location().toString());
        if (cap == null) return 0;
        int n = 0;
        HqPlan.Box b = cap.room().moved(cap.at().getX(), 0, cap.at().getZ()).wider(BANK);
        for (int x = b.x0() >> 4; x <= b.x1() >> 4; x++) for (int z = b.z0() >> 4; z <= b.z1() >> 4; z++) if (Stations.laid(level.getChunk(x, z)) == 0) n++;
        return n;
    }

    public static void forTestsForget(MinecraftServer server, String planet) {
        HeadquartersData.get(server).forget(planet);
        fresh.get().remove(planet);
        drawn.get().remove(planet);
        blocks.get().keySet().removeIf(k -> k.startsWith(planet + "|"));
    }

    public static List<CreatureEntity> forTestsShown(PlanetLevel level, City c) {
        return people.get().getOrDefault(PeopleMembers.key(level.dimension().location().toString(), c.index()), Map.of()).values().stream()
                .map(level::getEntity).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).toList();
    }
}
