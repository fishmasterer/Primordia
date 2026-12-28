package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SortieRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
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
 * The besiegers' troops who work their engines in an assault (docs/sieges.md, "Crews"): four to a ram or a siege tower, one of whom drives it at
 * its gate or its wall while the others walk behind, and two to a catapult or a bolt thrower. When the driver falls the next takes over. A
 * player who takes the driver's seat has it. One second at a time.
 */
final class EngineCrews {
    /** Who works a ram or a tower, and who one that shoots. */
    private static final int PUSH = 4, SHOOT = 2;
    /** How many of them move a heavy one that has no engine, however small they are. */
    private static final int MOVE_HEAVY = 2;
    /** How near one gets on, how far from its gate an engine lines up first, and how far off the line there it may be. */
    private static final double ON = 5, OFF_LINE = 2.5;
    private static final int LINES_UP = 14;
    /** An engine that has not come this much nearer in so long is stuck: its crew leaves it. */
    private static final double CLOSER = 1;
    private static final int STUCK = 25 * SiegeRules.SECOND;

    /** Whose turn it is on which engine, and where one who walks with it goes. */
    private final Map<UUID, UUID> crew = new HashMap<>();
    private final Map<UUID, Vec3> walks = new HashMap<>();
    /** Engines given up on, and how near each has come and for how long it has not come nearer. */
    private final Set<UUID> stuck = new HashSet<>();
    private boolean brings;
    private final Map<UUID, double[]> come = new HashMap<>();

    boolean has(UUID troop) {
        return crew.containsKey(troop);
    }

    /** Where one of a crew who is not aboard goes, or null. */
    Vec3 walks(UUID troop) {
        return walks.get(troop);
    }

    void leaves(CreatureEntity c) {
        crew.remove(c.getUUID());
        walks.remove(c.getUUID());
        if (c.getVehicle() instanceof VehicleEntity) c.stopRiding();
    }

    /** Whether troops bring a ram or a tower up, or are about to. */
    boolean brings() {
        return brings;
    }

    /** Whether an engine is one that its crew gave up on. */
    boolean stuck(UUID engine) {
        return stuck.contains(engine);
    }

    /**
     * @param free troops who may be called to an engine, the least trained first
     * @param go   whether they may set out: while they form up they only get to their places
     */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> free, boolean go) {
        walks.clear();
        brings = false;
        Set<UUID> all = new HashSet<>();
        List<SiegeRules.Gate> towers = new ArrayList<>();
        for (UUID id : List.copyOf(s.party)) {
            if (!(level.getEntity(id) instanceof VehicleEntity v) || v.knockedOut() || stuck.contains(id) || !g.walled()) continue;
            boolean pushed = v.stats().ram() || v.stats().siegeTower(), shoots = !pushed && (v.stats().catapult() || v.stats().boltThrower());
            if (!pushed && !shoots) continue;
            boolean docked = v.stats().siegeTower() && g.line().towerDocks(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5).isPresent();
            SiegeRules.Gate gate = v.stats().siegeTower() ? side(g, v, towers) : gate(s, g, v);
            if (docked || pushed && (gate == null || s.breach2 != null)) { // its work is done, or two gaps in the wall are enough
                v.driveAt(null);
                continue;
            }
            if (v.stats().siegeTower()) towers.add(gate);
            all.add(id);
            List<CreatureEntity> own = new ArrayList<>(level.getEntitiesOfClass(CreatureEntity.class, g.area().inflate(SiegeRules.BANNER_RANGE), c -> id.equals(crew.get(c.getUUID())) && c.isAlive() && !c.isDowned()));
            int want = pushed ? PUSH : Math.min(SHOOT, v.stats().seats());
            List<CreatureEntity> near = free.stream().filter(c -> !crew.containsKey(c.getUUID())).toList();
            if (pushed) near = near.stream().sorted(Comparator.comparingDouble(c -> c.distanceToSqr(v))).toList();
            for (int i = 0; i < near.size() && own.size() < want; i++) {
                crew.put(near.get(i).getUUID(), id);
                own.add(near.get(i));
            }
            if (own.isEmpty()) continue;
            brings |= pushed;
            Entity driver = v.getFirstPassenger();
            for (int i = 0; i < own.size(); i++) {
                CreatureEntity c = own.get(i);
                if (c.getVehicle() == v) {
                    c.setTarget(null);
                    continue;
                }
                if ((shoots || driver == null) && c.distanceTo(v) <= ON + v.getBbWidth() / 2 && c.startRiding(v)) {
                    if (driver == null) driver = c;
                    continue;
                }
                Vec3 back = Vec3.directionFromRotation(0, v.getYRot()).scale(-(v.getBbWidth() / 2 + 1.5 + i / 2 * 1.5));
                walks.put(c.getUUID(), v.position().add(back).add(-back.z * 0.3 * (i % 2 == 0 ? 1 : -1), 0, back.x * 0.3 * (i % 2 == 0 ? 1 : -1)));
            }
            if (shoots || driver == null || driver instanceof Player) continue;
            drive(s, g, v, gate, go, own.size());
        }
        // An engine that is gone, done or driven by nobody any more lets its crew go.
        for (var e : Map.copyOf(crew).entrySet()) if (!all.contains(e.getValue()) || !(level.getEntity(e.getKey()) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned()) {
            crew.remove(e.getKey());
            if (level.getEntity(e.getKey()) instanceof CreatureEntity c && c.getVehicle() instanceof VehicleEntity) c.stopRiding();
        }
    }

    /** One second of the way to a gate or a wall: round the city if it must, onto the line before it, and then straight at it. */
    private void drive(Sieges.Siege s, Sieges.Geo g, VehicleEntity v, SiegeRules.Gate gate, boolean go, int crew) {
        v.crewed(crew >= MOVE_HEAVY);
        if (!go) {
            v.driveAt(null);
            return;
        }
        // A tower comes up beside the gate, where the wall is plain, and a ram before it.
        Vec3 end = g.face(gate, 0), line = g.face(gate, LINES_UP);
        double along = v.stats().siegeTower() ? aside(s, g, gate) : 0;
        Vec3 aside = new Vec3(gate.dx == 0 ? along : 0, 0, gate.dz == 0 ? along : 0);
        end = end.add(aside);
        line = line.add(aside);
        double off = gate.dx == 0 ? Math.abs(v.getX() - line.x) : Math.abs(v.getZ() - line.z), left = Sieges.flat(v.position(), end);
        Vec3 to = off > OFF_LINE && left > LINES_UP * 0.6 ? line : end;
        if (!g.oneGate() && to == line) {
            double[] way = SortieRules.way(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5, line.x - g.x() - 0.5, line.z - g.z() - 0.5, g.ring());
            to = new Vec3(g.x() + 0.5 + way[0], v.getY(), g.z() + 0.5 + way[1]);
        }
        v.driveAt(to);
        double[] been = come.computeIfAbsent(v.getUUID(), k -> new double[]{Double.MAX_VALUE, 0});
        boolean works = v.stats().ram() && left <= v.getBbWidth() / 2 + 3; // at its gate it has nowhere nearer to come
        if (works || left < been[0] - CLOSER) {
            been[0] = left;
            been[1] = 0;
        } else if ((been[1] += SiegeRules.SECOND) >= STUCK) {
            stuck.add(v.getUUID());
            v.driveAt(null);
        }
    }

    /** How far beside a gate's middle a tower comes up: on the side where no breach is. */
    private static double aside(Sieges.Siege s, Sieges.Geo g, SiegeRules.Gate gate) {
        double by = g.oneGate() ? 16 : 9;
        if (s.breach == null || s.breach.gate() != gate) return by;
        Vec3 gap = s.breach.face(0), mid = g.face(gate, 0);
        return (gate.dx == 0 ? gap.x - mid.x : gap.z - mid.z) > 0 ? -by : by;
    }

    /** The nearest gate that is still shut, or null once a way in is open. */
    private static SiegeRules.Gate gate(Sieges.Siege s, Sieges.Geo g, VehicleEntity v) {
        if (Sieges.anyOpen(s.open)) return null;
        return Ways.nearest(g, v.position());
    }

    /** The nearest side without another tower, or the nearest where each has one. */
    private static SiegeRules.Gate side(Sieges.Geo g, VehicleEntity v, List<SiegeRules.Gate> taken) {
        return g.gates().stream().min(Comparator.comparingDouble(x -> Sieges.flat(v.position(), g.face(x, 2)) + (taken.contains(x) ? 1000 : 0))).orElseThrow();
    }

    /** The assault is over: everybody gets off. */
    void clear(ServerLevel level) {
        for (UUID id : Set.copyOf(crew.values())) if (level.getEntity(id) instanceof VehicleEntity v) {
            v.driveAt(null);
            v.setCrew(CrewOrders.Mode.NONE, null);
        }
        crew.clear();
        walks.clear();
    }
}
