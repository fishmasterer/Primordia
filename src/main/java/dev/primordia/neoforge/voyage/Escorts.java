package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.errand.ErrandRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Escort jobs ({@link EmpireJob.Kind#ESCORT}): fly a ship from the empire's home star to the job's star with one of
 * their ships beside you. It joins when you fly at their home star, and keeps by you through every hop. Corsairs come for
 * it once on the way, at the first hop or at the end; when they are gone and it has reached the star, the job is done.
 * If it is shot down the job fails, costs a little standing, and can start again the next day. Nothing of a run is
 * saved: a restart, a logout or leaving the ship calls it off, and the job stays as it was.
 *
 * <p>A job about a freighter that is flying already ({@link Errands}) goes the same way from the star it is leaving: it keeps by the
 * pilot who comes up to it, and is seen in or lost with its real load.
 */
public final class Escorts {
    private Escorts() {}

    /** Corsairs that come for it. */
    static final int AMBUSH = 2;
    /** How far it may fall behind before it is brought back beside the pilot. */
    private static final double KEEP_UP = 96;

    /** One escort under way. */
    static final class Run {
        final UUID town;
        final String giver;
        final int from, to;
        /** The job's target, and the trip it is about if it is a freighter's. */
        final String target;
        final Optional<Long> trip;
        EmpireShips.AllyShip ship;
        boolean ambushed;
        final List<Voids.CorsairEntity> ambush = new ArrayList<>();

        Run(UUID town, String giver, int from, int to, String target, EmpireShips.AllyShip ship) {
            this.town = town;
            this.giver = giver;
            this.from = from;
            this.to = to;
            this.target = target;
            this.trip = ErrandRules.trip(target);
            this.ship = ship;
        }
    }

    private static final ServerScoped<Map<UUID, Run>> runs = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart calls it off and the job waits

    static void register() {
        WorldClock.everyPlayer(20, Escorts::second);
        Errands.register();
    }

    static void second(ServerPlayer p) {
        Run r = runs.get().get(p.getUUID());
        if (r == null) {
            begin(p);
            return;
        }
        Optional<EmpireJob> job = job(p.server, r);
        if (job.isEmpty() || job.get().done() >= job.get().need() || !(p.getVehicle() instanceof ShipEntity) || !p.isAlive()) {
            end(p, r, false);
            return;
        }
        // It keeps by the pilot: a ship that fell behind, or was left in another world, comes back beside them.
        if (r.ship.isRemoved() || r.ship.level() != p.level() || r.ship.distanceTo(p) > KEEP_UP) {
            float hp = r.ship.isRemoved() ? r.ship.getMaxHealth() : r.ship.getHealth();
            if (!r.ship.isRemoved()) r.ship.discard();
            Empire e = Empires.get(r.giver).orElse(null);
            EmpireShips.AllyShip again = e == null ? null : EmpireShips.convoy(p, r.giver, e).orElse(null);
            if (again == null) {
                end(p, r, false);
                return;
            }
            again.setHealth(Math.min(hp, again.getMaxHealth()));
            r.ship = again;
        }
        int at = Galaxies.at(p).address();
        r.ambush.removeIf(c -> c.isRemoved() || !c.isAlive());
        if (!r.ambushed && (at != r.from || at == r.to)) {
            r.ambushed = true;
            r.ambush.addAll(Voids.corsairs(p, r.trip.isPresent() ? Errands.raiders(p) : AMBUSH, false, r.ship));
            Notify.bar(p, Notify.Tone.DANGER, "voyage.escort.ambush", r.ship.getDisplayName());
            return;
        }
        if (at == r.to && r.ambushed && r.ambush.isEmpty() && r.ship.isAlive()) {
            Jobs.escorted(p.server, r.town, r.giver, r.target);
            Notify.news(p, Notify.Tone.NEWS, "voyage.escort.arrived", r.ship.getDisplayName(), star(p.server, r.to));
            end(p, r, true);
        }
    }

    /** A pilot at an empire's home star with an escort open for that empire: its ship joins them. */
    private static void begin(ServerPlayer p) {
        if (Jumps.piloting(p).isEmpty()) return;
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        int at = Galaxies.at(p).address();
        long today = WorldClock.day(p.server);
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        if (freighter(p, town, at, d)) return;
        for (Map.Entry<String, EmpireGen.Realm> e : EmpireRealms.realms(p.server).entrySet()) {
            if (e.getValue().home() != at) continue;
            EmpireRealms.Board b = d.boards.get(Empires.key(town.id(), e.getKey()));
            if (b == null) continue;
            for (EmpireJob j : b.open) {
                if (j.kind() != EmpireJob.Kind.ESCORT || j.done() >= j.need() || j.base() > today) continue;
                int to;
                try {
                    to = Integer.parseInt(j.target());
                } catch (NumberFormatException no) {
                    continue;
                }
                Empire empire = Empires.get(e.getKey()).orElse(null);
                EmpireShips.AllyShip ship = empire == null ? null : EmpireShips.convoy(p, e.getKey(), empire).orElse(null);
                if (ship == null) return;
                runs.get().put(p.getUUID(), new Run(town.id(), e.getKey(), at, to, j.target(), ship));
                Notify.news(p, Notify.Tone.NEWS, "voyage.escort.joined", ship.getDisplayName(), star(p.server, to));
                return;
            }
        }
    }

    /** A pilot beside a freighter their town has promised to see in: it flies with them from here. */
    private static boolean freighter(ServerPlayer p, Town town, int at, EmpireRealms.Data d) {
        for (var e : Errands.book(p.server).out()) {
            if (e.from() != at || trips(p.server).contains(e.id())) continue;
            EmpireRealms.Board b = d.boards.get(Empires.key(town.id(), e.empire()));
            String target = ErrandRules.target(e.to(), e.id());
            if (b == null || b.open.stream().noneMatch(j -> j.kind() == EmpireJob.Kind.ESCORT && j.target().equals(target) && j.done() < j.need())) continue;
            Vec3 beside = Errands.joins(p, e).orElse(null);
            Empire empire = Empires.get(e.empire()).orElse(null);
            EmpireShips.AllyShip ship = beside == null || empire == null ? null : EmpireShips.convoy(p, e.empire(), empire).orElse(null);
            if (ship == null) continue;
            Errands.handOver(p.server, e.id());
            ship.moveTo(beside.x, beside.y, beside.z, 0, 0);
            runs.get().put(p.getUUID(), new Run(town.id(), e.empire(), at, e.to(), target, ship));
            Notify.news(p, Notify.Tone.NEWS, "voyage.escort.joined", ship.getDisplayName(), star(p.server, e.to()));
            return true;
        }
        return false;
    }

    /** The freighters' trips that fly with a pilot now, so {@link Errands} leaves them be. */
    static Set<Long> trips(MinecraftServer server) {
        Set<Long> out = new HashSet<>();
        for (Run r : runs.get().values()) r.trip.ifPresent(out::add);
        return out;
    }

    private static Optional<EmpireJob> job(MinecraftServer server, Run r) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(r.town, r.giver));
        if (b == null) return Optional.empty();
        return b.open.stream().filter(j -> j.kind() == EmpireJob.Kind.ESCORT && j.target().equals(r.target)).findFirst();
    }

    private static void end(ServerPlayer p, Run r, boolean show) {
        runs.get().remove(p.getUUID());
        r.trip.ifPresent(id -> {
            if (show) Errands.seenIn(p.server, r.town, id);
            else Errands.goesOn(p.server, id, r.ambushed);
        });
        r.ambush.forEach(net.minecraft.world.entity.Entity::discard); // called off or done: nothing left to farm
        if (!r.ship.isRemoved()) {
            if (show && r.ship.level() instanceof ServerLevel sl) sl.sendParticles(ParticleTypes.END_ROD, r.ship.getX(), r.ship.getY() + 0.5, r.ship.getZ(), 30, 1, 0.6, 1, 0.1);
            r.ship.discard();
        }
    }

    /** The ship under escort was shot down: the job fails for today and they think a little less of the town. */
    static void lost(ServerPlayer p, EmpireShips.AllyShip ship) {
        Run r = runs.get().get(p.getUUID());
        if (r == null || r.ship != ship) return;
        runs.get().remove(p.getUUID());
        if (r.trip.isPresent()) {
            job(p.server, r).ifPresent(j -> Jobs.over(p.server, r.town, r.giver, j));
            Errands.sunk(p.server, r.trip.get());
        } else Jobs.escortLost(p.server, r.town, r.giver, r.target);
        int felt = Standing.feel(p.server, r.town, r.giver, dev.primordia.core.voyage.EmpireDeeds.JOB_FAILED, 1, p).delta();
        Notify.news(p, Notify.Tone.DANGER, r.trip.isPresent() ? "voyage.escort.lost_freighter" : "voyage.escort.lost", Empires.get(r.giver).map(Empire::name).orElse(""), Math.abs(felt));
    }

    private static String star(MinecraftServer server, int address) {
        return Galaxies.galaxy(server).star(address).map(Star::name).orElse("?");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    @Nullable
    public static EmpireShips.AllyShip forTestsShip(ServerPlayer p) {
        Run r = runs.get().get(p.getUUID());
        return r == null ? null : r.ship;
    }

    public static List<Voids.CorsairEntity> forTestsAmbush(ServerPlayer p) {
        Run r = runs.get().get(p.getUUID());
        return r == null ? List.of() : List.copyOf(r.ambush);
    }

    public static void forTestsForget(ServerPlayer p) {
        Run r = runs.get().remove(p.getUUID());
        if (r != null) {
            r.ship.discard();
            r.ambush.forEach(net.minecraft.world.entity.Entity::discard);
        }
    }
}
