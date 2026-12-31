package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A besieged city's own engines ({@link EngineRules}): ballistae on its gatehouses and corner towers, catapults behind
 * its wall, fire pots over its gates. Each is worked by crew out of the city's own people, and falls silent with them.
 */
public final class CityEngines {
    private CityEngines() {}

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Primordia.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<SiegeEngineEntity>> ENGINE = ENTITIES.register("siege_engine",
            () -> EntityType.Builder.<SiegeEngineEntity>of(SiegeEngineEntity::new, MobCategory.MISC)
                    .sized(1.2f, 1.2f).clientTrackingRange(8).updateInterval(10).fireImmune().noSave().build("siege_engine"));
    public static final DeferredHolder<EntityType<?>, EntityType<SiegeLadderEntity>> LADDER = ENTITIES.register("siege_ladder",
            () -> EntityType.Builder.<SiegeLadderEntity>of(SiegeLadderEntity::new, MobCategory.MISC)
                    .sized(1, 1).clientTrackingRange(10).updateInterval(1).fireImmune().noSave().noSummon().build("siege_ladder"));

    static void register(IEventBus modBus) {
        Harbours.register();
        ENTITIES.register(modBus);
        EngineShots.register();
    }

    /** An engine up tonight: its place, what shows it, and who works it (fire pots share the ballista's crew). */
    static final class Engine {
        final EngineRules.Place place;
        final BlockPos at;
        final UUID seen, crew;
        long readyAt;
        /** Who it last aimed at; it is still busy with them until it has loaded again. */
        UUID aimedAt;

        Engine(EngineRules.Place place, BlockPos at, UUID seen, UUID crew) {
            this.place = place;
            this.at = at;
            this.seen = seen;
            this.crew = crew;
        }
    }

    /** Every engine the city has for this siege. The one it rushes up is there from the first assault. */
    static List<EngineRules.Place> places(Sieges.Siege s, RivalCity c, Sieges.Geo g) {
        if (!g.walled()) return List.of();
        List<EngineRules.Place> out = new ArrayList<>(EngineRules.places(g.line(), c.trait(), s.fighting() || s.nights > 0, s.banner.getX() - g.x(), s.banner.getZ() - g.z()));
        if (s.harbour != null) out.addAll(EngineRules.docks(s.harbour, g.ring()));
        return out;
    }

    /**
     * Sets up the night's engines with their crews. Crew come from {@code wall}, the garrison's share for the wall,
     * then from the city's other citizens. Returns how many of the wall's guards went to the engines.
     */
    static int raise(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n, CityKit kit, int wall, int garrison) {
        List<EngineRules.Place> places = places(s, c, g), manned = manned(places);
        int crews = EngineRules.crews(manned.size(), wall, c.citizens(), garrison);
        java.util.Map<EngineRules.Place, UUID> by = new java.util.HashMap<>();
        for (int i = 0; i < crews; i++) {
            EngineRules.Place p = manned.get(i);
            BlockPos at = spot(level, c, g, kit, p);
            // A step in toward the city from the engine.
            BlockPos stand = at.offset(-Integer.signum(p.dx()), 0, p.dx() != 0 ? 0 : -Integer.signum(p.dz()));
            CreatureEntity e = CityGuards.post(level, c, g, n, Sieges.GUARD, GuardRules.Kit.WATCHER, p.gate(), GuardRules.Line.WALL, stand);
            if (e == null) continue;
            CityGuards.toEngine(e);
            by.put(p, e.getUUID());
        }
        for (EngineRules.Place p : places) {
            BlockPos at = spot(level, c, g, kit, p);
            SiegeEngineEntity seen = ENGINE.get().create(level);
            if (seen == null) continue;
            seen.setKind(p.kind());
            seen.setOut(s.engine(p.key()).out());
            seen.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw(p.gate().dx, p.gate().dz), 0);
            level.addFreshEntity(seen);
            UUID crew = by.get(p);
            if (crew == null) crew = ballistaBy(places, p).map(by::get).orElse(null);
            n.engines.add(new Engine(p, at, seen.getUUID(), crew));
        }
        return Math.min(wall, crews);
    }

    /** The engines that need a crew of their own: a gate's fire pots are thrown by the crew of the ballista over it. */
    private static List<EngineRules.Place> manned(List<EngineRules.Place> places) {
        return places.stream().filter(p -> p.kind() != EngineRules.Kind.FIRE_POTS || ballistaBy(places, p).isEmpty()).toList();
    }

    /** How many of a garrison its engines ask for. */
    static int crews(Sieges.Siege s, RivalCity c, Sieges.Geo g) { return manned(places(s, c, g)).size(); }

    private static Optional<EngineRules.Place> ballistaBy(List<EngineRules.Place> places, EngineRules.Place pots) {
        if (pots.kind() != EngineRules.Kind.FIRE_POTS) return Optional.empty();
        return places.stream().filter(p -> p.kind() == EngineRules.Kind.BALLISTA && p.onGatehouse() && p.gate() == pots.gate()).findFirst();
    }

    private static float yaw(double dx, double dz) {
        return dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(dx, dz);
    }

    /** Where an engine stands in the world. */
    static BlockPos spot(ServerLevel level, RivalCity c, Sieges.Geo g, CityKit kit, EngineRules.Place p) {
        if (p.kind() == EngineRules.Kind.WALL_CATAPULT || p.onDocks()) return CityGuards.ground(level, new Vec3(g.x() + p.dx() + 0.5, g.y(), g.z() + p.dz() + 0.5));
        return new BlockPos(g.x() + p.dx(), g.y() + g.line().perch(kit, p.onGatehouse()), g.z() + p.dz());
    }

    /** Takes the night's engines out of the world. */
    static void lower(ServerLevel level, Sieges.Night n) {
        for (Engine e : n.engines) if (level.getEntity(e.seen) instanceof SiegeEngineEntity x) x.discard();
        n.engines.clear();
    }

    // ---- the night ---------------------------------------------------------------------------------------------

    /** Who an engine may shoot at: the besiegers on foot, and the vehicles that are theirs or carry them. */
    static Predicate<LivingEntity> foe(Sieges.Siege s, Sieges.Geo g, Sieges.Night n) {
        return e -> {
            if (!e.isAlive() || g.out(e.getX() - g.x() - 0.5, e.getZ() - g.z() - 0.5) < 0) return false;
            if (e instanceof VehicleEntity v)
                return !v.knockedOut() && (s.town.equals(v.town()) || v.getPassengers().stream().anyMatch(p -> n.attackers.contains(p.getUUID())));
            return n.attackers.contains(e.getUUID());
        };
    }

    /** Besiegers' camps lie up to {@link SiegeRules#BANNER_RANGE} from a gate: someone this far off brings the crews to their engines by day. */
    private static final int WATCHED = SiegeRules.BANNER_RANGE;

    /**
     * One second of the day before a night of siege: with besiegers about, the engines' crews are at their posts. They
     * shoot at vehicles only, and nobody else of the city comes out. With nobody about they go home.
     */
    static void day(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, dev.primordia.core.civ.Town t) {
        Sieges.Geo g = Sieges.Geo.of(server, c);
        if (!g.walled()) return;
        List<UUID> members = dev.primordia.neoforge.civ.rival.RivalCities.members(server, t);
        var around = g.area().inflate(WATCHED, 0, WATCHED);
        List<UUID> here = level.players().stream().filter(p -> members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator() && around.contains(p.position()))
                .map(net.minecraft.world.entity.Entity::getUUID).toList();
        Sieges.Night n = Sieges.nights().get(s.city);
        if (here.isEmpty() || !level.isLoaded(g.hall())) {
            if (n != null) Sieges.stand(server, s);
            return;
        }
        n = Sieges.night(s, c);
        n.attackers.clear();
        n.attackers.addAll(here);
        if (n.engines.isEmpty()) {
            int guards = c.guards(WorldClock.day(server));
            n.pool.addAll(CityTroops.defenders(server, c, guards));
            raise(level, s, c, g, n, dev.primordia.neoforge.civ.rival.RivalCityWorld.kit(level, c), GuardRules.split(guards, true).wall(), guards);
        }
        Harbours.chain(level, s, g, n);
        tick(level, s, g, n, WorldClock.now(server));
        Sieges.bar(server, level, s, c, g, n);
    }

    /** One second of the engines: each that is whole, crewed and loaded takes aim at what is in range. */
    static void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, long now) {
        Predicate<LivingEntity> foe = foe(s, g, n);
        boolean byDay = !s.fighting();
        for (Engine e : n.engines) {
            EngineRules.State state = s.engine(e.place.key());
            SiegeEngineEntity seen = level.getEntity(e.seen) instanceof SiegeEngineEntity x ? x : null;
            if (seen != null) {
                seen.setOut(state.out());
                if (!state.ready(now)) level.sendParticles(ParticleTypes.LARGE_SMOKE, seen.getX(), seen.getY() + 0.8, seen.getZ(), 3, 0.3, 0.2, 0.3, 0.01);
            }
            if (now < e.readyAt || !working(level, s, e, now)) continue;
            EngineRules.Kind kind = e.place.kind();
            Predicate<LivingEntity> aim = foe.and(x -> x instanceof VehicleEntity || !byDay && EngineRules.mayAim(busyWith(n, e, x.getUUID(), now)));
            Optional<LivingEntity> t;
            if (kind == EngineRules.Kind.FIRE_POTS) {
                if (s.open(e.place.gate())) continue; // nobody is held at an open gate
                t = EngineShots.target(level, g.face(e.place.gate(), 2), kind.range, aim);
            } else t = EngineShots.target(level, Vec3.atBottomCenterOf(e.at), kind.range, aim);
            if (t.isEmpty()) {
                if (kind != EngineRules.Kind.FIRE_POTS) atCamp(level, s, g, e, seen, foe, now);
                continue;
            }
            Vec3 from = muzzle(g, e.place, e.at);
            if (kind == EngineRules.Kind.BALLISTA && !EngineShots.clear(level, from, t.get())) continue;
            CreatureEntity crew = (CreatureEntity) level.getEntity(e.crew);
            e.readyAt = now + kind.reload;
            e.aimedAt = t.get().getUUID();
            CityGuards.busy(crew, e.readyAt);
            if (seen != null) seen.setYRot(yaw(t.get().getX() - seen.getX(), t.get().getZ() - seen.getZ()));
            EngineShots.aim(level, kind, crew, from, t.get(), foe, () -> working(level, s, e, WorldClock.now(level.getServer())), () -> {
                if (level.getEntity(e.seen) instanceof SiegeEngineEntity x) level.broadcastEntityEvent(x, SiegeEngineEntity.EVENT_SHOT);
            });
        }
    }

    /** With nobody and no vehicle to shoot at, an engine shoots at what the besiegers' camp is building in its range. */
    private static void atCamp(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Engine e, SiegeEngineEntity seen, Predicate<LivingEntity> foe, long now) {
        EngineRules.Kind kind = e.place.kind();
        Vec3 from = muzzle(g, e.place, e.at);
        Optional<SiegeCamp.Build> b = SiegeCamp.target(level, s, Vec3.atBottomCenterOf(e.at), kind.range);
        if (b.isEmpty() || !Storm.on(level.getServer(), s)) return;
        Vec3 at = Vec3.atBottomCenterOf(SiegeCamp.spot(level, s, b.get().plot())).add(0, 1, 0);
        if (kind == EngineRules.Kind.BALLISTA && !EngineShots.clear(level, from, at)) return;
        CreatureEntity crew = (CreatureEntity) level.getEntity(e.crew);
        e.readyAt = now + kind.reload;
        e.aimedAt = null;
        CityGuards.busy(crew, e.readyAt);
        if (seen != null) seen.setYRot(yaw(at.x - seen.getX(), at.z - seen.getZ()));
        EngineShots.aimAt(level, kind, crew, from, at, foe, () -> working(level, s, e, WorldClock.now(level.getServer())), () -> {
            if (level.getEntity(e.seen) instanceof SiegeEngineEntity x) level.broadcastEntityEvent(x, SiegeEngineEntity.EVENT_SHOT);
        }, () -> SiegeCamp.struck(level, s, b.get().plot()));
    }

    /** How many other engines are busy with someone: aiming at them, or loading after it. */
    private static int busyWith(Sieges.Night n, Engine but, UUID who, long now) {
        return (int) n.engines.stream().filter(x -> x != but && who.equals(x.aimedAt) && now < x.readyAt).count();
    }

    /** Whether an engine is whole, not silenced, and has its crew on their feet beside it. */
    static boolean working(ServerLevel level, Sieges.Siege s, Engine e, long now) {
        return now >= s.darkUntil && now >= s.calmUntil && !Storm.forming(s.city) && s.engine(e.place.key()).ready(now) && e.crew != null && level.getEntity(e.crew) instanceof CreatureEntity c
                && c.isAlive() && !c.isDowned() && !Machines.pinned(c) && Sieges.flat(c.position(), Vec3.atBottomCenterOf(e.at)) <= CREW_REACH;
    }

    /** How near its engine the crew must be to work it, how far out past the parapet a shot leaves, and how high. */
    static final double CREW_REACH = 5, MUZZLE_OUT = 3.5, MUZZLE_UP = 1.4;

    static Vec3 muzzle(Sieges.Geo g, EngineRules.Place p, BlockPos at) {
        Vec3 v = Vec3.atBottomCenterOf(at).add(0, MUZZLE_UP, 0);
        if (p.kind() == EngineRules.Kind.WALL_CATAPULT) return v;
        double ox = p.dx() != 0 && Math.abs(p.dx()) >= Math.abs(p.dz()) ? Integer.signum(p.dx()) : 0;
        double oz = p.dz() != 0 && Math.abs(p.dz()) >= Math.abs(p.dx()) ? Integer.signum(p.dz()) : 0;
        return v.add(ox * MUZZLE_OUT, 0, oz * MUZZLE_OUT);
    }

    // ---- hits and mending --------------------------------------------------------------------------------------

    /** The standing engine nearest an attacker's catapult at an offset from the city's centre, within {@code range}. */
    static Optional<EngineRules.Place> nearest(Sieges.Siege s, RivalCity c, Sieges.Geo g, double dx, double dz, double range) {
        return places(s, c, g).stream().filter(p -> !s.engine(p.key()).out() && Math.hypot(p.dx() - dx, p.dz() - dz) <= range)
                .min(java.util.Comparator.comparingDouble(p -> Math.hypot(p.dx() - dx, p.dz() - dz)));
    }

    /** How far from a stone an engine is struck (across). */
    static final double STRUCK = 3.5;

    /** Whether an engine still standing is where a stone came down. */
    static boolean standsAt(Sieges.Siege s, RivalCity c, Sieges.Geo g, BlockPos at) {
        return places(s, c, g).stream().anyMatch(p -> !s.engine(p.key()).out() && Math.hypot(g.x() + p.dx() - at.getX(), g.z() + p.dz() - at.getZ()) <= STRUCK);
    }

    /** A stone came down: every engine there takes it. Returns the ones it knocked out. */
    static List<EngineRules.Place> hit(Sieges.Siege s, RivalCity c, Sieges.Geo g, BlockPos at, long now) {
        List<EngineRules.Place> out = new ArrayList<>();
        for (EngineRules.Place p : places(s, c, g)) {
            if (Math.hypot(g.x() + p.dx() - at.getX(), g.z() + p.dz() - at.getZ()) > STRUCK) continue;
            EngineRules.State was = s.engine(p.key()), is = was.hit(now);
            s.setEngine(p.key(), is);
            if (is.out() && !was.out()) out.add(p);
        }
        return out;
    }

    /** By day the crews mend what was hit. */
    static void mend(MinecraftServer server, Sieges.Siege s, RivalCity c, boolean byDay) {
        long now = WorldClock.now(server);
        for (String key : List.copyOf(s.engines.keySet())) {
            EngineRules.State was = s.engines.get(key), is = was.mend(byDay, now, Sieges.SECOND, c.trait());
            if (!is.equals(was)) {
                s.setEngine(key, is);
                Sieges.Data.get(server).setDirty();
            }
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static List<EngineRules.Place> forTestsPlaces(MinecraftServer server, UUID city) {
        RivalCity c = RivalCityData.get(server).get(city).orElseThrow();
        return Sieges.on(server, city).map(s -> places(s, c, Sieges.Geo.of(server, c))).orElse(List.of());
    }

    public static EngineRules.State forTestsState(MinecraftServer server, UUID city, EngineRules.Place p) {
        return Sieges.on(server, city).orElseThrow().engine(p.key());
    }

    public static void forTestsLoad(UUID city) {
        for (Engine e : Sieges.nights().get(city).engines) e.readyAt = 0;
    }

    /** As if this many engines other than {@code but} had just aimed at someone. */
    public static void forTestsAimed(UUID city, EngineRules.Place but, UUID who, int engines) {
        for (Engine e : Sieges.nights().get(city).engines) {
            if (e.place.equals(but) || engines-- <= 0) continue;
            e.aimedAt = who;
            e.readyAt = Long.MAX_VALUE;
        }
    }

    /** Who works an engine tonight. */
    public static Optional<CreatureEntity> forTestsCrew(ServerLevel level, UUID city, EngineRules.Place p) {
        for (Engine e : Sieges.nights().get(city).engines)
            if (e.place.equals(p) && e.crew != null && level.getEntity(e.crew) instanceof CreatureEntity c) return Optional.of(c);
        return Optional.empty();
    }

    public static int forTestsShown(ServerLevel level, UUID city) {
        int n = 0;
        for (Engine e : Sieges.nights().get(city).engines) if (level.getEntity(e.seen) != null) n++;
        return n;
    }

    public static int forTestsShots() {
        return EngineShots.inTheAir();
    }

    public static void forTestsTickShots(int ticks) {
        for (int i = 0; i < ticks; i++) EngineShots.tick();
    }
}
