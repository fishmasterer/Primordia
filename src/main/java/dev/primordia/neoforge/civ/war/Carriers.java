package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.war.MachineTuning;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Troops who ride to the wall (docs/sieges.md, "Machines and people"): a war vehicle with seats and no engine on it takes a squad in at the camp,
 * drives up beside the way in, stops there and lets them out one a second, and has done its part. With a player at the wheel they get on wherever
 * it stands still before the walls, and out by the same rule. What they wear down on the way is the vehicle and not they. One second at a time.
 */
final class Carriers {
    /** How near somebody gets on, how long it waits for more, and how little it may move while they do. */
    private static final double ON = 3.5, STILL = 0.08;
    private static final int WAITS = 15 * SiegeRules.SECOND;
    /** How far beside the middle of a gate it stops, where it leaves room for a ram, and from how far out it takes nobody in any more. */
    private static final int BESIDE = 7;
    private static final double TAKES_FROM = 24;
    /** Without coming nearer for so long, whoever rides gets out where they are. */
    private static final int STUCK = 12 * SiegeRules.SECOND;
    private static final double CLOSER = 0.5;

    private final Map<UUID, UUID> rides = new HashMap<>();
    private final Map<UUID, Vec3> walks = new HashMap<>();
    private final Set<UUID> done = new HashSet<>();
    private final Map<UUID, Integer> since = new HashMap<>();
    private final Map<UUID, double[]> come = new HashMap<>();

    boolean has(UUID troop) {
        return rides.containsKey(troop);
    }

    Vec3 walks(UUID troop) {
        return walks.get(troop);
    }

    void leaves(CreatureEntity c) {
        if (rides.remove(c.getUUID()) != null && c.getVehicle() instanceof VehicleEntity) c.stopRiding();
        walks.remove(c.getUUID());
    }

    /** Whether a vehicle takes a squad: one with room beside the driver on which nobody works an engine. */
    static boolean carries(VehicleEntity v) {
        var s = v.stats();
        return s.seats() > 1 && !s.siegeTower() && !s.catapult() && !s.boltThrower() && (!s.ram() || v.getFirstPassenger() instanceof Player);
    }

    /**
     * @param free troops nobody else has a use for, outside the walls
     * @param go   whether the assault has begun, and {@code in} whether the troops go in at the wall by now
     */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> free, boolean go, boolean in, StormOrders told) {
        walks.clear();
        Set<UUID> all = new HashSet<>();
        if (g.walled()) for (UUID id : List.copyOf(s.party)) {
            if (!(level.getEntity(id) instanceof VehicleEntity v) || v.knockedOut() || !carries(v)) continue;
            all.add(id);
            one(level, s, g, v, free, go, in, told);
        }
        for (var e : Map.copyOf(rides).entrySet())
            if (!(level.getEntity(e.getKey()) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned() || !all.contains(e.getValue())) {
                rides.remove(e.getKey());
                if (level.getEntity(e.getKey()) instanceof CreatureEntity c && c.getVehicle() instanceof VehicleEntity) c.stopRiding();
            }
    }

    private void one(ServerLevel level, Sieges.Siege s, Sieges.Geo g, VehicleEntity v, List<CreatureEntity> free, boolean go, boolean in, StormOrders told) {
        Entity driver = v.getFirstPassenger();
        boolean player = driver instanceof Player, moves = Math.hypot(v.getX() - v.xo, v.getZ() - v.zo) > STILL;
        List<CreatureEntity> own = new ArrayList<>();
        for (var e : rides.entrySet()) if (e.getValue().equals(v.getUUID()) && level.getEntity(e.getKey()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned()) own.add(c);
        double out = g.out(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5);
        Vec3 stop = stop(s, g, v);
        double left = Sieges.flat(v.position(), stop);
        List<CreatureEntity> aboard = own.stream().filter(c -> c.getVehicle() == v).toList();
        boolean there = left <= v.getBbWidth() / 2 + 1.5 || out <= MachineTuning.now().unloadAt() + v.getBbWidth() / 2, back = told.machines() == StormOrders.Machine.BACK;
        // Out they get: at the wall, when told to, or with enemies on it.
        if (!aboard.isEmpty() && !back && go && (there && !moves || told.unload() || Machines.boarded(v) || !player && held(v) >= STUCK)) {
            v.driveAt(null);
            unload(level, g, v, aboard);
            return;
        }
        if (done.contains(v.getUUID()) && (!player || out < TAKES_FROM)) { // its part is done, unless somebody drives it back for more
            own.forEach(this::leaves);
            if (!player) v.driveAt(null);
            return;
        }
        done.remove(v.getUUID());
        int room = Math.min(v.stats().seats() - (player ? 1 : 0), MachineTuning.now().squad() + (player ? 0 : 1));
        if (!moves && !told.unload() && !back && out >= TAKES_FROM && (!in || player || own.size() > aboard.size() || aboard.isEmpty() && own.isEmpty())) {
            List<CreatureEntity> near = free.stream().filter(c -> !rides.containsKey(c.getUUID())).sorted(Comparator.comparingDouble(c -> c.distanceToSqr(v))).toList();
            // At most a third of those who are free ride, so that there is somebody to walk beside a ram.
            for (int i = 0; i < near.size() && own.size() < room && (own.size() > 0 || near.size() >= 3 * 2) && own.size() * 3 < free.size() + own.size(); i++) {
                rides.put(near.get(i).getUUID(), v.getUUID());
                own.add(near.get(i));
            }
        }
        for (CreatureEntity c : own) if (c.getVehicle() != v) {
            if (!moves && c.distanceTo(v) <= ON + v.getBbWidth() / 2 && c.startRiding(v)) {
                c.setTarget(null);
                continue;
            }
            walks.put(c.getUUID(), v.position());
        }
        if (player || v.getFirstPassenger() == null || aboard.isEmpty()) return;
        int waited = since.merge(v.getUUID(), SiegeRules.SECOND, Integer::sum);
        v.crewed(true, 1);
        if (back) {
            Vec3 plot = SiegeCamp.plotFor(level, s, v);
            v.driveAt(Sieges.flat(v.position(), plot) <= 4 ? null : plot);
            return;
        }
        boolean sets = go && (in || told.machines() == StormOrders.Machine.GO) && (aboard.size() >= own.size() || waited >= WAITS);
        if (!sets) {
            v.driveAt(null);
            return;
        }
        own.stream().filter(c -> c.getVehicle() != v).toList().forEach(this::leaves);
        double[] been = come.computeIfAbsent(v.getUUID(), k -> new double[]{Double.MAX_VALUE, 0});
        if (left < been[0] - CLOSER) {
            been[0] = left;
            been[1] = 0;
        } else been[1] += SiegeRules.SECOND;
        // Onto the line before the wall first, as an engine does, and then straight up to it.
        SiegeRules.Gate gate = Ways.nearest(g, v.position());
        double off = gate.dx == 0 ? Math.abs(v.getX() - stop.x) : Math.abs(v.getZ() - stop.z);
        v.driveAt(off > 2.5 && left > 10 ? stop.add(gate.dx * 12, 0, gate.dz * 12) : stop);
    }

    private double held(VehicleEntity v) {
        double[] been = come.get(v.getUUID());
        return been == null ? 0 : been[1];
    }

    /** Where it stops: before a breach if there is one, else beside the nearest gate. */
    private static Vec3 stop(Sieges.Siege s, Sieges.Geo g, VehicleEntity v) {
        int at = (int) Math.ceil(MachineTuning.now().unloadAt() + v.getBbWidth() / 2);
        if (s.breach != null) return s.breach.face(at + 2);
        SiegeRules.Gate gate = Ways.nearest(g, v.position());
        Vec3 f = g.face(gate, at);
        double side = gate.dx == 0 ? v.getX() - f.x : v.getZ() - f.z, by = side < 0 ? -BESIDE : BESIDE;
        return f.add(gate.dx == 0 ? by : 0, 0, gate.dz == 0 ? by : 0);
    }

    /** One gets out, on the side away from the wall, the driver last. */
    private void unload(ServerLevel level, Sieges.Geo g, VehicleEntity v, List<CreatureEntity> aboard) {
        CreatureEntity c = aboard.stream().filter(x -> v.getFirstPassenger() != x).findFirst().orElse(aboard.getFirst());
        rides.remove(c.getUUID());
        c.stopRiding();
        SiegeRules.Gate gate = Ways.nearest(g, v.position());
        double back = v.getBbWidth() / 2 + 0.8;
        BlockPos to = CityGuards.ground(level, v.position().add(gate.dx * back, 0, gate.dz * back));
        if (Math.abs(to.getY() - v.getY()) <= 3) c.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        if (aboard.size() > 1) return;
        done.add(v.getUUID());
        come.remove(v.getUUID());
        since.remove(v.getUUID());
        if (!(v.getFirstPassenger() instanceof Player)) v.setCrew(CrewOrders.Mode.NONE, null);
    }

    void clear(ServerLevel level) {
        for (UUID id : Set.copyOf(rides.values())) if (level.getEntity(id) instanceof VehicleEntity v) {
            v.driveAt(null);
            v.setCrew(CrewOrders.Mode.NONE, null);
        }
        for (UUID id : Set.copyOf(rides.keySet())) if (level.getEntity(id) instanceof CreatureEntity c) c.stopRiding();
        rides.clear();
        walks.clear();
        done.clear();
        since.clear();
        come.clear();
    }
}
