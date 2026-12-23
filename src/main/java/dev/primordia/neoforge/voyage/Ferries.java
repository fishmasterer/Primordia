package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Passenger jobs ({@link EmpireJob.Kind#FERRY}): carry one of an empire's envoys from its home star to the job's star.
 * The envoy boards when the pilot flies at that home star with a seat free, and keeps that seat (nobody else can take it)
 * until the star is reached, when the job is done. A full ship can't take it. Nothing of a run is saved: a restart, a
 * logout or leaving the ship sends the envoy home and the job stays as it was. Spore has no passengers; this is the
 * passenger hab of parts-and-flight.md, so seats are worth having on a trading ship.
 */
public final class Ferries {
    private Ferries() {}

    /** One envoy aboard. */
    record Run(UUID town, String giver, int to, ShipEntity ship) {}

    private static final ServerScoped<Map<UUID, Run>> runs = ServerScoped.perPlayer(HashMap::new); // memory-only: a restart sends the envoy home and the job waits
    /** Pilots told this session that their ship had no seat for an envoy, by star: told once. */
    private static final ServerScoped<Map<UUID, Set<Integer>>> toldFull = ServerScoped.perPlayer(HashMap::new); // memory-only

    static void register() {
        WorldClock.everyPlayer(20, Ferries::second);
    }

    static void second(ServerPlayer p) {
        Run r = runs.get().get(p.getUUID());
        if (r == null) {
            begin(p);
            return;
        }
        Optional<EmpireJob> job = job(p.server, r);
        if (job.isEmpty() || job.get().done() >= job.get().need() || p.getVehicle() != r.ship() || !r.ship().isAlive() || !p.isAlive()) {
            end(p, r);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ferry.left");
            return;
        }
        if (Galaxies.at(p).address() == r.to()) {
            Jobs.ferried(p.server, r.town(), r.giver(), String.valueOf(r.to()));
            Notify.news(p, Notify.Tone.NEWS, "voyage.ferry.arrived", Empires.get(r.giver()).map(Empire::name).orElse(""), star(p.server, r.to()));
            end(p, r);
        }
    }

    /** A pilot at an empire's home star with a passenger job open for that empire: its envoy takes a free seat. */
    private static void begin(ServerPlayer p) {
        Optional<ShipEntity> flying = Jumps.piloting(p);
        if (flying.isEmpty()) return;
        ShipEntity ship = flying.get();
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return;
        int at = Galaxies.at(p).address();
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        for (Map.Entry<String, EmpireGen.Realm> e : EmpireRealms.realms(p.server).entrySet()) {
            if (e.getValue().home() != at) continue;
            EmpireRealms.Board b = d.boards.get(Empires.key(town.id(), e.getKey()));
            if (b == null) continue;
            for (EmpireJob j : b.open) {
                if (j.kind() != EmpireJob.Kind.FERRY || j.done() >= j.need()) continue;
                int to;
                try {
                    to = Integer.parseInt(j.target());
                } catch (NumberFormatException no) {
                    continue;
                }
                if (to == at) continue;
                if (ship.getPassengers().size() + ship.guests >= ship.stats().seats()) {
                    if (toldFull.get().computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(at)) Notify.bar(p, Notify.Tone.NOTE, "voyage.ferry.no_seat");
                    return;
                }
                ship.guests++;
                runs.get().put(p.getUUID(), new Run(town.id(), e.getKey(), to, ship));
                Notify.news(p, Notify.Tone.NEWS, "voyage.ferry.boarded", Empires.get(e.getKey()).map(Empire::name).orElse(""), star(p.server, to));
                return;
            }
        }
    }

    private static Optional<EmpireJob> job(MinecraftServer server, Run r) {
        EmpireRealms.Board b = EmpireRealms.Data.get(server).boards.get(Empires.key(r.town(), r.giver()));
        if (b == null) return Optional.empty();
        return b.open.stream().filter(j -> j.kind() == EmpireJob.Kind.FERRY && j.target().equals(String.valueOf(r.to()))).findFirst();
    }

    private static void end(ServerPlayer p, Run r) {
        runs.get().remove(p.getUUID());
        r.ship().guests = Math.max(0, r.ship().guests - 1);
    }

    private static String star(MinecraftServer server, int address) {
        return Galaxies.galaxy(server).star(address).map(Star::name).orElse("?");
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static boolean forTestsCarrying(ServerPlayer p) {
        return runs.get().containsKey(p.getUUID());
    }

    public static void forTestsForget(ServerPlayer p) {
        Run r = runs.get().get(p.getUUID());
        if (r != null) end(p, r);
        toldFull.get().remove(p.getUUID());
    }
}
