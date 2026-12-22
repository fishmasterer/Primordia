package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Escort jobs ({@link EmpireJob.Kind#ESCORT}): fly a ship from the empire's home star to the job's star with one of
 * their ships beside you. It joins when you fly at their home star, and keeps by you through every hop. Corsairs come for
 * it once on the way, at the first hop or at the end; when they are gone and it has reached the star, the job is done.
 * If it is shot down the job fails, costs a little standing, and can start again the next day. Nothing of a run is
 * saved: a restart, a logout or leaving the ship calls it off, and the job stays as it was.
 */
public final class Escorts {
    private Escorts() {}

    /** What losing the ship costs in standing. */
    static final int LOSS = 3;
    /** Corsairs that come for it. */
    static final int AMBUSH = 2;
    /** How far it may fall behind before it is brought back beside the pilot. */
    private static final double KEEP_UP = 96;

    /** One escort under way. */
    static final class Run {
        final UUID town;
        final String giver;
        final int from, to;
        EmpireShips.AllyShip ship;
        boolean ambushed;
        final List<Voids.CorsairEntity> ambush = new ArrayList<>();

        Run(UUID town, String giver, int from, int to, EmpireShips.AllyShip ship) {
            this.town = town;
            this.giver = giver;
            this.from = from;
            this.to = to;
            this.ship = ship;
        }
    }

    private static final ServerScoped<Map<UUID, Run>> runs = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart calls it off and the job waits

    static void register() {
        WorldClock.everyPlayer(20, Escorts::second);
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
            r.ambush.addAll(Voids.corsairs(p, AMBUSH, false, r.ship));
            Notify.bar(p, Notify.Tone.DANGER, "voyage.escort.ambush", r.ship.getDisplayName());
            return;
        }
        if (at == r.to && r.ambushed && r.ambush.isEmpty() && r.ship.isAlive()) {
            Jobs.escorted(p.server, r.town, r.giver, String.valueOf(r.to));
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
                runs.get().put(p.getUUID(), new Run(town.id(), e.getKey(), at, to, ship));
                Notify.news(p, Notify.Tone.NEWS, "voyage.escort.joined", ship.getDisplayName(), star(p.server, to));
                return;
            }
        }
    }

    private static Optional<EmpireJob> job(MinecraftServer server, Run r) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(r.town, r.giver));
        if (b == null) return Optional.empty();
        return b.open.stream().filter(j -> j.kind() == EmpireJob.Kind.ESCORT && j.target().equals(String.valueOf(r.to))).findFirst();
    }

    private static void end(ServerPlayer p, Run r, boolean show) {
        runs.get().remove(p.getUUID());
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
        // Brief G (standing as memories): one of two direct Relations.change calls in the Space jobs, with Sicknesses.cured.
        Jobs.escortLost(p.server, r.town, r.giver, String.valueOf(r.to));
        Relations.change(p.server, Side.town(r.town), Empire.side(r.giver), -LOSS);
        Notify.news(p, Notify.Tone.DANGER, "voyage.escort.lost", Empires.get(r.giver).map(Empire::name).orElse(""), LOSS);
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
