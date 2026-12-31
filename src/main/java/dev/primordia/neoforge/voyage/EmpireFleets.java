package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Bands;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.PlaceStrength;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.fight.SpacingRules;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The empires' own ships in the world, after Spore's ({@link FleetRules}). In the space of a star an empire holds,
 * interceptors rise to meet a town it is hostile to or at war with, and follow until the town's ships leave, are beaten,
 * or make peace. Each of an empire's planets has ships of its own, which circle it, defend it and are built again when
 * lost; firing on them brings interceptors. Merchants fly between a star's planets by the clock. While one empire raids
 * another's star, a paid ally among them, its ships are over the world its people live on, and whoever shoots them all
 * down has saved it.
 *
 * <p>For many players: a town meets one flight at a star however many of its ships are there; there are never more than
 * {@link FleetRules#MOST_SHIPS} such ships about one place; a ship is as tough as the rank of the town it fights, never
 * of another town that is there too; and all of it is near players only, and never saved.
 */
public final class EmpireFleets {
    private EmpireFleets() {}

    /** How far from a player such ships are made and kept. */
    static final double NEAR = 160, FAR = 256;

    /** One town's visit to a place an empire holds. */
    private static final class Visit {
        /** The server second one of the town was last there in a ship. */
        long seen;
        /** Whether interceptors have come for it at this star. */
        boolean met;
        /** The second help comes after the town fired on the planet's ships, or 0. */
        long helpAt;
        /** Whether that help came. */
        boolean helped;
        /** The town fired first, so the planet's ships fight it while it stays. */
        boolean struck;
        final List<CorsairEntity> flight = new ArrayList<>();
        /** The Gloam's star it is at, if the ones that rose there are still to be beaten; else -1. */
        int stop = -1;
    }

    /** A planet's own ships: one set that a town at peace shares with everyone, and one for each town the planet fights. */
    private static final class Guard {
        final String planet;
        /** The town these fight, or null for the set that fights nobody. */
        @Nullable final UUID against;
        String empire = "";
        Vec3 middle = Vec3.ZERO;
        final List<CorsairEntity> ships = new ArrayList<>();
        /** Lost ships still to be built again, and the second the first of them was lost. */
        int lost;
        long lostAt;

        Guard(String planet, @Nullable UUID against) {
            this.planet = planet;
            this.against = against;
        }

        /** The same ships, now for this town, or for nobody. */
        Guard turned(@Nullable UUID town) {
            Guard g = new Guard(planet, town);
            g.empire = empire;
            g.middle = middle;
            g.lost = lost;
            g.lostAt = lostAt;
            g.ships.addAll(ships);
            for (CorsairEntity c : g.ships) c.against = town;
            return g;
        }
    }

    /** The ships of a raid on a planet, seen by whoever is there. */
    private static final class Raiders {
        final dev.primordia.core.voyage.mind.EmpireTurns.Raid raid;
        Vec3 middle = Vec3.ZERO;
        final List<CorsairEntity> ships = new ArrayList<>();
        int lost;
        /** The towns that fired on them. */
        final Set<UUID> foes = new HashSet<>();

        Raiders(dev.primordia.core.voyage.mind.EmpireTurns.Raid raid) {
            this.raid = raid;
        }
    }

    private static final ServerScoped<Map<String, Raiders>> raiders = ServerScoped.of(HashMap::new); // memory-only: the raid itself is saved, its ships come again

    private static String key(String planet, @Nullable UUID against) {
        return planet + "|" + (against == null ? "" : against);
    }

    /** The town the planet's ships fight when this player's comes, or null while they have no quarrel. */
    @Nullable
    private static UUID foe(MinecraftServer server, @Nullable UUID town, String planet, String empireId) {
        if (town == null) return null;
        Visit v = visits.get().get(planet + "|" + town);
        return v != null && v.struck || hostile(server, town, empireId) ? town : null;
    }

    private static final ServerScoped<Map<String, Visit>> visits = ServerScoped.of(HashMap::new); // memory-only: the ships are never saved, so a restart ends every visit
    private static final ServerScoped<Map<String, Guard>> guards = ServerScoped.of(HashMap::new); // memory-only: a planet's ships are made again when someone comes
    private static final ServerScoped<Map<String, CorsairEntity>> merchants = ServerScoped.of(HashMap::new); // memory-only: worked out from the seed and the clock

    /** Seconds with none of a town there after which its visit is over. */
    private static final int GONE = 5;

    // ---- who holds a place, and who they fight ----------------------------------------------------------------

    /** The empire whose space or planet this is to a town, if any. */
    static Optional<String> holder(MinecraftServer server, net.minecraft.world.level.Level level, Vec3 at, @Nullable UUID town) {
        if (Deep.is(level)) return Deep.systemOf(level, at).flatMap(s -> EmpireRealms.empireAt(server, s.address(), town));
        var here = Planets.entryAt(level);
        if (here.isEmpty()) return Optional.empty();
        Optional<Star> made = Landings.star(server, here.get().getKey());
        return made.isPresent() ? EmpireRealms.empireAt(server, made.get().address(), town) : Empires.postEmpire(server, here.get().getKey());
    }

    /** What a place is called here: a star's space, or a planet. */
    static String place(net.minecraft.world.level.Level level, Vec3 at) {
        return Deep.is(level) ? "#" + Deep.systemOf(level, at).map(Star::address).orElse(-1) : Planets.dim(level);
    }

    /** Whether an empire's ships go for a town's on sight. Nobody they haven't met. */
    static boolean hostile(MinecraftServer server, UUID town, String empireId) {
        if (!Relations.ledger(server).known(Side.town(town), Empire.side(empireId))) return false;
        Relation r = Empires.relation(server, town, empireId);
        if (Empires.get(empireId).filter(Empire::core).isPresent()) return r.stance() == Stance.WAR; // a peace with the Gloam holds whatever they think
        return FleetRules.hostile(r.stance(), Bands.current().band(r.meter()));
    }

    /** Whether this ship of an empire's fights this player's ships now. */
    static boolean fights(CorsairEntity c, ServerPlayer p) {
        if (c.duty == CorsairEntity.Duty.TRADE || !awake(p.server)) return false;
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (town == null || c.against != null && !c.against.equals(town)) return false;
        if (c.duty == CorsairEntity.Duty.WING) return Errands.fights(c, town);
        if (c.duty == CorsairEntity.Duty.RAID) {
            Raiders r = raiders.get().get(place(c.level(), c.position()));
            return r != null && r.foes.contains(town) || hostile(p.server, town, c.empire);
        }
        if (c.duty == CorsairEntity.Duty.GUARD && c.against == null) return false; // a town the planet fights has ships of its own to meet
        Visit v = visits.get().get(place(c.level(), c.position()) + "|" + town);
        return v != null && v.struck || hostile(p.server, town, c.empire);
    }

    private static boolean awake(MinecraftServer server) {
        return server.getWorldData().getDifficulty() != Difficulty.PEACEFUL;
    }

    // ---- once a second ----------------------------------------------------------------------------------------

    /** Once a second for each player: what flies where they are. */
    static void second(ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive()) return;
        GloamStops.second(p);
        ServerLevel level = p.serverLevel();
        Town town = Voyage.town(p).orElse(null);
        String empireId = holder(p.server, level, p.position(), town == null ? null : town.id()).orElse(null);
        Empire e = empireId == null ? null : Empires.get(empireId).orElse(null);
        if (e == null) return;
        boolean deep = Deep.is(level);
        if (!deep) raid(p, level);
        if (!deep) guard(p, level, empireId, e);
        if (deep) merchant(p, level, empireId, e);
        if (town == null || p.gameMode.isCreative() || !(p.getVehicle() instanceof ShipEntity ship) || ship.getControllingPassenger() != p || ship.crippled()) return;
        Visit v = visits.get().computeIfAbsent(place(level, p.position()) + "|" + town.id(), k -> new Visit());
        long now = now(p.server);
        v.seen = now;
        if (!awake(p.server)) return;
        if (deep && !v.met && hostile(p.server, town.id(), empireId)) {
            v.met = true;
            int stop = GloamStops.at(p).map(Star::address).orElse(-1);
            if (stop < 0 || !GloamStops.clear(p.server, stop, town.id())) rise(p, level, town.id(), empireId, e, v);
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.stop.still_clear");
            v.stop = v.flight.isEmpty() ? -1 : stop;
        }
        if (v.helpAt > 0 && !v.helped && now >= v.helpAt) {
            v.helped = true;
            rise(p, level, town.id(), empireId, e, v);
        }
    }

    /** Once a second for the server: visits that are over, and ships nobody is near. */
    static void second(MinecraftServer server) {
        long now = now(server);
        visits.get().values().removeIf(v -> {
            if (v.stop >= 0 && now - v.seen <= 1 && v.flight.stream().noneMatch(CorsairEntity::intercepting)) stopBeaten(server, v);
            v.flight.removeIf(c -> c.isRemoved() || !c.isAlive());
            // Peace made, the town gone or its ships beaten: they leave (Spore's three reasons).
            boolean over = now - v.seen > GONE;
            if (!v.flight.isEmpty()) {
                CorsairEntity one = v.flight.get(0);
                if (over || !awake(server) || !v.struck && !hostile(server, java.util.Objects.requireNonNull(one.against), one.empire)) {
                    v.flight.forEach(EmpireFleets::leave);
                    v.flight.clear();
                }
            }
            return over;
        });
        for (var x : List.copyOf(guards.get().entrySet())) {
            Guard g = x.getValue();
            if (g.against == null || foe(server, g.against, g.planet, g.empire) != null) continue;
            // The quarrel is over: they are the planet's again, or leave if it has others.
            guards.get().remove(x.getKey());
            if (guards.get().putIfAbsent(key(g.planet, null), g.turned(null)) != null) g.ships.forEach(EmpireFleets::leave);
        }
        guards.get().values().removeIf(g -> {
            for (var it = g.ships.iterator(); it.hasNext(); ) {
                CorsairEntity c = it.next();
                if (!c.isRemoved() && c.isAlive()) continue;
                it.remove();
                // Shot down or driven off, it has to be built again; one that left with its chunk hasn't been lost.
                if (c.getRemovalReason() == null || c.getRemovalReason().shouldDestroy()) {
                    if (g.lost++ == 0) g.lostAt = now;
                }
            }
            int built = FleetRules.rebuilt(now - g.lostAt, g.lost);
            if (built > 0) {
                g.lost -= built;
                g.lostAt += (long) built * FleetRules.REBUILD_SECONDS;
            }
            g.ships.removeIf(c -> {
                boolean far = c.level().getNearestPlayer(c, FAR) == null;
                if (far) c.discard();
                return far;
            });
            for (int i = 0; i < g.ships.size(); i++) g.ships.get(i).goal = round(g.middle, i, g.ships.size(), server.getTickCount());
            return g.ships.isEmpty() && g.lost == 0;
        });
        for (var x : List.copyOf(raiders.get().entrySet())) if (raided(server, x.getKey(), x.getValue())) raiders.get().remove(x.getKey());
        merchants.get().values().removeIf(c -> {
            if (c.isRemoved() || !c.isAlive()) return true;
            Vec3 at = lane(server, c.level(), c.position(), 20).orElse(null);
            if (at == null || c.level().getNearestPlayer(c, FAR) == null) {
                c.discard(); // it has come to its planet, or nobody is there to see it
                return true;
            }
            c.goal = at;
            return false;
        });
    }

    private static long now(MinecraftServer server) {
        return server.getTickCount() / 20;
    }

    /** Where on their round ship {@code slot} of {@code of} should be now: they share one clock, so they stay evenly spread. */
    private static Vec3 round(Vec3 middle, int slot, int of, int ticks) {
        double a = SpacingRules.angle(ticks % (FleetRules.ROUND_SECONDS * 20) * Math.PI * 2 / (FleetRules.ROUND_SECONDS * 20), slot, of);
        return middle.add(Math.cos(a) * FleetRules.CIRCLE, FleetRules.HEIGHT, Math.sin(a) * FleetRules.CIRCLE);
    }

    /** The empires' ships within reach of a place. */
    private static int about(ServerLevel level, Vec3 at) {
        return level.getEntitiesOfClass(CorsairEntity.class, new AABB(at, at).inflate(FAR), net.minecraft.world.entity.Entity::isAlive).size();
    }

    @Nullable
    private static CorsairEntity make(ServerPlayer met, ServerLevel level, String empireId, Empire e, ShipKind kind, CorsairEntity.Duty duty, Vec3 at) {
        CorsairEntity c = Voids.EMPIRE_SHIP.get().create(level);
        if (c == null) return null;
        c.step = Voids.strength(level, at, empireId);
        c.flyFor(empireId, e, kind, duty, Voids.random(level));
        double top = Deep.is(level) ? at.y : Math.min(at.y, VoyageRules.ceiling(level.getMaxBuildHeight()) - 2);
        c.moveTo(at.x, top, at.z, 0, 0);
        return level.addFreshEntity(c) ? c : null;
    }

    static void leave(CorsairEntity c) {
        if (c.isRemoved() || c.adrift() || c.boarded() || !(c.level() instanceof ServerLevel sl)) return;
        sl.sendParticles(ParticleTypes.REVERSE_PORTAL, c.getX(), c.getY() + 1, c.getZ(), 40, 1, 0.6, 1, 0.2);
        c.discard();
    }

    // ---- interceptors -----------------------------------------------------------------------------------------

    /** Interceptors come for a town, round the pilot who was met first. */
    private static void rise(ServerPlayer p, ServerLevel level, UUID town, String empireId, Empire e, Visit v) {
        // Ships that fight come before those that only pass: merchants make room for them.
        if (about(level, p.position()) + FleetRules.INTERCEPTORS > FleetRules.MOST_SHIPS)
            for (CorsairEntity c : level.getEntitiesOfClass(CorsairEntity.class, p.getBoundingBox().inflate(FAR), c -> c.duty == CorsairEntity.Duty.TRADE && !c.corsair())) leave(c);
        boolean stop = GloamStops.at(p).isPresent();
        int pilots = (int) level.players().stream().filter(o -> o.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == o && !s.crippled() && o.distanceTo(p) <= FAR
                && Voyage.town(o).filter(t -> t.id().equals(town)).isPresent()).count();
        int n = FleetRules.room(stop ? GloamRaids.rising(p.server, town, StopRules.rise(pilots)) : FleetRules.INTERCEPTORS, about(level, p.position()));
        boolean flagship = !stop && StarWars.atWar(p.server, town, empireId) && Deep.systemOf(p).filter(s -> HqFights.home(p.server, s.address(), empireId)).isPresent(); // their war leader keeps their headquarters
        double first = level.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = SpacingRules.angle(first, i, n);
            CorsairEntity c = make(p, level, empireId, e, i == 0 && flagship ? ShipKind.FLAGSHIP : ShipKind.INTERCEPTOR, CorsairEntity.Duty.INTERCEPT, p.position().add(Math.cos(a) * 44, 12, Math.sin(a) * 44));
            if (c == null) continue;
            c.against = town;
            c.prey = p.getUUID();
            v.flight.add(c);
        }
        if (v.flight.isEmpty()) return;
        for (ServerPlayer o : level.players())
            if (o.distanceTo(p) <= FAR && Voyage.town(o).filter(t -> t.id().equals(town)).isPresent())
                Notify.title(o, Notify.text("voyage.fleet.title"), Notify.text("voyage.fleet.sub", e.name(), v.flight.size()));
        int allies = Math.min(v.flight.size(), EmpireShips.beside(level, town).size());
        if (allies > 0) Notify.chat(p, Notify.Tone.NEWS, allies == 1 ? "voyage.stop.ally_takes" : "voyage.stop.allies_take", allies, StopRules.faced(v.flight.size(), allies));
    }

    /** Every interceptor of a stop is beaten, stopped or gone while the town was there: it stays clear for a while. */
    private static void stopBeaten(MinecraftServer server, Visit v) {
        CorsairEntity one = v.flight.isEmpty() ? null : v.flight.get(0);
        int stop = v.stop;
        v.stop = -1;
        if (one == null || one.against == null) return;
        UUID town = one.against;
        GloamStops.beaten(server, stop, town, StopRules.CLEAR_DAWNS);
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (Voyage.town(p).filter(t -> t.id().equals(town)).isPresent() && GloamStops.at(p).filter(s -> s.address() == stop).isPresent()) Notify.chat(p, Notify.Tone.NEWS, "voyage.stop.clear");
    }

    // ---- a raid on another empire -----------------------------------------------------------------------------

    /** A raid under way at this planet's star is over the world its people live on. */
    private static void raid(ServerPlayer p, ServerLevel level) {
        String planet = Planets.dim(level);
        int star = StarWars.star(p.server, planet);
        if (star < 0 || raiders.get().containsKey(planet) || StarWars.builder(p.server, planet).isEmpty()) return;
        var raid = EmpireRealms.Data.get(p.server).raids.stream().filter(r -> r.star() == star).findFirst().orElse(null);
        Empire e = raid == null ? null : Empires.get(raid.raider()).orElse(null);
        if (e == null) return;
        Raiders r = new Raiders(raid);
        r.middle = middle(p, level);
        int n = FleetRules.room(FleetRules.RAIDERS, about(level, r.middle));
        for (int i = 0; i < n; i++) {
            CorsairEntity c = make(p, level, raid.raider(), e, ShipKind.INTERCEPTOR, CorsairEntity.Duty.RAID, round(r.middle, i, n, -p.server.getTickCount()));
            if (c != null) r.ships.add(c);
        }
        if (r.ships.isEmpty()) return;
        raiders.get().put(planet, r);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.fleet.raid_seen", e.name(), Empires.get(raid.victim()).map(Empire::name).orElse("?"));
    }

    /** A raid's ships fly their round and drop their bombs, until it is settled or they are all shot down. Whether that is over. */
    private static boolean raided(MinecraftServer server, String planet, Raiders r) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (var it = r.ships.iterator(); it.hasNext(); ) {
            CorsairEntity c = it.next();
            if (!c.isRemoved() && c.isAlive()) continue;
            it.remove();
            if (c.getRemovalReason() == null || c.getRemovalReason().shouldDestroy()) r.lost++;
        }
        if (!d.raids.contains(r.raid)) { // settled at a dawn
            r.ships.forEach(EmpireFleets::leave);
            return true;
        }
        if (r.ships.isEmpty()) {
            if (r.lost == 0) return true; // their chunk went, not they
            EmpireMinds.raidFails(server, r.raid);
            return true;
        }
        if (r.ships.stream().allMatch(c -> c.level().getNearestPlayer(c, FAR) == null)) {
            r.ships.forEach(net.minecraft.world.entity.Entity::discard);
            return r.lost == 0; // with some shot down they are not whole again for whoever comes back
        }
        for (int i = 0; i < r.ships.size(); i++) {
            CorsairEntity c = r.ships.get(i);
            c.goal = round(r.middle, i, r.ships.size(), -server.getTickCount());
            if (!(c.level() instanceof ServerLevel level) || level.getRandom().nextInt(4) != 0) continue;
            BlockPos under = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.blockPosition());
            level.sendParticles(ParticleTypes.EXPLOSION, under.getX(), under.getY() + 1, under.getZ(), 3, 1.5, 0.5, 1.5, 0);
            level.playSound(null, under, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), net.minecraft.sounds.SoundSource.HOSTILE, 1.5f, 0.9f);
        }
        return false;
    }

    // ---- a planet's own ships ---------------------------------------------------------------------------------

    /** A planet an empire holds has its ships in the air over its post, or over whoever is there first. */
    private static void guard(ServerPlayer p, ServerLevel level, String empireId, Empire e) {
        String planet = Planets.dim(level);
        UUID foe = foe(p.server, Voyage.town(p).map(Town::id).orElse(null), planet, empireId);
        Guard g = guards.get().computeIfAbsent(key(planet, foe), k -> new Guard(planet, foe));
        if (!g.empire.equals(empireId)) { // the planet changed hands
            g.ships.forEach(EmpireFleets::leave);
            g.ships.clear();
            g.lost = 0;
            g.empire = empireId;
        }
        if (g.ships.isEmpty()) g.middle = middle(p, level);
        if (p.position().distanceTo(g.middle.add(0, p.getY() - g.middle.y, 0)) > NEAR) return;
        int want = Math.max(forTestsGuardsLeast, PlaceStrength.guards(Voids.strength(level, g.middle, empireId))) - g.lost - g.ships.size();
        want = FleetRules.room(want, about(level, g.middle));
        int all = g.ships.size() + want;
        for (int i = 0; i < want; i++) {
            CorsairEntity c = make(p, level, empireId, e, ShipKind.INTERCEPTOR, CorsairEntity.Duty.GUARD, round(g.middle, g.ships.size(), all, p.server.getTickCount()));
            if (c == null) continue;
            c.against = foe;
            g.ships.add(c);
        }
    }

    private static Vec3 middle(ServerPlayer p, ServerLevel level) {
        String planet = Planets.entryAt(level).map(Map.Entry::getKey).orElse("");
        Voyage.Site post = Empires.Data.get(p.server).site(planet).orElse(null);
        if (post != null && post.pos().distSqr(p.blockPosition()) <= NEAR * NEAR) return post.pos().getCenter();
        BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition());
        return ground.getY() <= level.getMinBuildHeight() + 1 ? p.position() : ground.getCenter();
    }

    /** Peace between a town and an empire: nobody's shots are held against them, and the interceptors go. */
    static void peace(UUID town, String empireId) {
        visits.get().forEach((key, v) -> {
            if (!key.endsWith("|" + town) || v.flight.stream().anyMatch(c -> !c.empire.equals(empireId))) return;
            v.struck = false;
            v.helpAt = 0;
            v.helped = false;
        });
    }

    /** A player hit one of an empire's ships: a planet's ships fight back, and interceptors come to help them. */
    static void struck(CorsairEntity c, ServerPlayer by) {
        UUID town = Voyage.town(by).map(Town::id).orElse(null);
        if (town != null) GloamPeace.struck(by, town, c.empire);
        if (town == null || c.duty == CorsairEntity.Duty.INTERCEPT) return;
        if ((c.duty == CorsairEntity.Duty.TRADE || c.duty == CorsairEntity.Duty.WING) && holder(by.server, c.level(), c.position(), town).filter(c.empire::equals).isEmpty()) return; // a freighter far from home has nobody to call
        if (c.duty == CorsairEntity.Duty.RAID) {
            Raiders r = raiders.get().get(place(c.level(), c.position()));
            if (r != null) r.foes.add(town);
            return;
        }
        Visit v = visits.get().computeIfAbsent(place(c.level(), c.position()) + "|" + town, k -> new Visit());
        v.seen = Math.max(v.seen, now(by.server));
        v.struck = true;
        if (c.duty == CorsairEntity.Duty.GUARD && c.against == null) turn(Planets.dim(c.level()), town, c.step());
        if (v.helpAt != 0) return;
        v.helpAt = now(by.server) + FleetRules.HELP_SECONDS;
        Empires.get(c.empire).ifPresent(e -> Notify.chat(by, Notify.Tone.DANGER, "voyage.fleet.called", e.name(), FleetRules.HELP_SECONDS));
    }

    /** A planet's ships turn on the town that fired on them, and are as tough as that town's rank makes them from then on. */
    private static void turn(String planet, UUID town, int step) {
        if (guards.get().containsKey(key(planet, town))) return; // it has some of its own to fight already
        Guard calm = guards.get().remove(key(planet, null));
        if (calm == null) return;
        guards.get().put(key(planet, town), calm.turned(town));
        for (CorsairEntity c : calm.ships) if (c.isAlive()) c.toughen(step);
    }

    /**
     * A player brought an empire's ship down: it remembers the town for it, and so does each empire allied with it.
     * The town of whoever brought it down answers for it, never a bystander's.
     */
    static void downed(CorsairEntity c, ServerPlayer by) {
        UUID town = Voyage.town(by).map(Town::id).orElse(null);
        if (town == null) return;
        MinecraftServer server = by.server;
        Standing.feel(server, town, c.empire, EmpireDeeds.SHIP_DOWNED, 1, by);
        for (String other : EmpireRealms.realms(server).keySet())
            if (!other.equals(c.empire) && Relations.ledger(server).known(Side.town(town), Empire.side(other))
                    && Empires.between(server, other, c.empire) == dev.primordia.core.faction.Stance.ALLIED)
                Standing.feel(server, town, other, EmpireDeeds.ALLY_SHIP_DOWNED, 1, by);
    }

    // ---- merchants --------------------------------------------------------------------------------------------

    /** Where the merchant of a star's space is, this many ticks from now, or empty if it is on a planet. */
    static Optional<Vec3> lane(MinecraftServer server, net.minecraft.world.level.Level level, Vec3 near, int ahead) {
        Star star = Deep.systemOf(level, near).orElse(null);
        if (star == null) return Optional.empty();
        List<SystemLayout.Body> all = Deep.bodies(server, star), planets = all.stream().filter(SystemLayout.Body::planet).toList();
        return FleetRules.merchant(SystemLayout.seed(star), planets.size(), WorldClock.now(server) + ahead).map(l -> {
            SystemLayout.Body a = planets.get(l.from()), b = planets.get(l.to());
            // It climbs over the middle of the system, clear of the sun.
            double over = Math.sin(Math.PI * l.along()) * all.get(0).radius() * 1.8 + Math.max(a.radius(), b.radius());
            return new Vec3(a.x() + (b.x() - a.x()) * l.along(), a.y() + (b.y() - a.y()) * l.along() + over, a.z() + (b.z() - a.z()) * l.along());
        });
    }

    /** The star's merchant is seen by whoever is near its lane. */
    private static void merchant(ServerPlayer p, ServerLevel level, String empireId, Empire e) {
        if (e.core()) return; // nobody trades with the Gloam
        Vec3 at = lane(p.server, level, p.position(), 0).orElse(null);
        if (at == null || at.distanceTo(p.position()) > NEAR) return;
        String key = place(level, p.position());
        CorsairEntity had = merchants.get().get(key);
        if (had != null && had.isAlive() && !had.isRemoved() || FleetRules.room(1, about(level, at)) == 0 || lost.get().getOrDefault(key, -1L) == leg(p.server)) return;
        CorsairEntity c = make(p, level, empireId, e, ShipKind.MERCHANT, CorsairEntity.Duty.TRADE, at);
        if (c != null) merchants.get().put(key, c);
    }

    /** The stars whose merchant was shot down, by place, and the leg of the clock it was lost on: no other flies until the next. */
    private static final ServerScoped<Map<String, Long>> lost = ServerScoped.of(HashMap::new); // memory-only: one leg long

    private static long leg(MinecraftServer server) {
        return WorldClock.now(server) / (FleetRules.LEG_TICKS + FleetRules.WAIT_TICKS);
    }

    /** A merchant was brought down, by anyone: its lane is empty for the rest of the leg. */
    static void merchantLost(CorsairEntity c) {
        lost.get().put(place(c.level(), c.position()), leg(java.util.Objects.requireNonNull(c.level().getServer())));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** At least this many ships circle a planet, for a test of how a crowd of them flies. */
    public static int forTestsGuardsLeast = 0;

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
        second(p.server);
    }

    /** A planet's own ships, over this player's planet: those that fight their town, or else those that fight nobody. */
    public static List<CorsairEntity> forTestsGuards(ServerPlayer p) {
        String planet = Planets.dim(p.level());
        Guard g = guards.get().getOrDefault(key(planet, Voyage.town(p).map(Town::id).orElse(null)), guards.get().get(key(planet, null)));
        return g == null ? List.of() : List.copyOf(g.ships);
    }

    /** The ships raiding this player's planet. */
    public static List<CorsairEntity> forTestsRaiders(ServerPlayer p) {
        Raiders r = raiders.get().get(Planets.dim(p.level()));
        return r == null ? List.of() : List.copyOf(r.ships);
    }

    /** The interceptors that came for this player's town where they are. */
    public static List<CorsairEntity> forTestsFlight(ServerPlayer p) {
        Visit v = visits.get().get(place(p.level(), p.position()) + "|" + Voyage.town(p).orElseThrow().id());
        return v == null ? List.of() : List.copyOf(v.flight);
    }

    /** As if the help a town's shots called for were due now. */
    public static void forTestsHelpNow(ServerPlayer p) {
        Visit v = visits.get().get(place(p.level(), p.position()) + "|" + Voyage.town(p).orElseThrow().id());
        if (v != null && v.helpAt > 0) v.helpAt = 1;
    }

    /** Every empire's ship gone, and nothing remembered of any visit. */
    public static void forTestsClear() {
        Set<CorsairEntity> all = new HashSet<>(merchants.get().values());
        visits.get().values().forEach(v -> all.addAll(v.flight));
        guards.get().values().forEach(g -> all.addAll(g.ships));
        raiders.get().values().forEach(r -> all.addAll(r.ships));
        all.forEach(net.minecraft.world.entity.Entity::discard);
        raiders.get().clear();
        visits.get().clear();
        guards.get().clear();
        merchants.get().clear();
        lost.get().clear();
    }
}
