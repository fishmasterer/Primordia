package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.road.Footing;
import dev.primordia.core.civ.road.WayPlan;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.war.EngineWay;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SortieRules;
import dev.primordia.neoforge.civ.road.Grounds;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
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
 * player who takes the driver's seat has it. Once those on foot hold a gate, rams and bolt throwers roll in through it, a ram to the Hall's doors;
 * and one that is told to pull back goes to its plot in the camp. One second at a time.
 */
final class EngineCrews {
    /** Who works a ram or a tower, and who one that shoots. */
    private static final int PUSH = 4, SHOOT = 2;
    /** How many more walk beside one that is pushed, so that nobody climbs on it, while no more than this share of all who are free do. */
    private static final int ESCORT = 3;
    private static final double ESCORTS = 0.4;
    /** How many of them move a heavy one that has no engine, however small they are. */
    private static final int MOVE_HEAVY = 2;
    /** How near one gets on, how far from its gate an engine lines up first, and how far off the line there it may be. */
    private static final double ON = 5, OFF_LINE = 2.5;
    private static final int LINES_UP = 14;
    /** An engine that has not come this much nearer in so long is stuck: its crew leaves it. */
    private static final double CLOSER = 1;
    private static final int STUCK = 60 * SiegeRules.SECOND;
    /** On its way round something it isn't, as long as it gets along, but nobody takes one round for longer than this. */
    private static final int STUCK_MOST = 3 * STUCK;
    /** After so long at one spot they lift it a block higher than the one they always can, and again after as long, up to so many blocks. */
    private static final int LIFTS = 3 * SiegeRules.SECOND;
    private static final double LIFT_MOST = 3;
    /** After so long they take it round whatever is higher than that, and count as at a point of the way round this near it. */
    private static final int ROUND = 10 * SiegeRules.SECOND;
    private static final double THERE = 2.5, BACK = 5;
    private static final int[][] BESIDE = {{0, 0}, {5, 0}, {-5, 0}, {0, 5}, {0, -5}};

    /** Whose turn it is on which engine, and where one who walks with it goes. */
    private final Map<UUID, UUID> crew = new HashMap<>();
    private final Map<UUID, Vec3> walks = new HashMap<>();
    /** The gates that those on foot hold or have held, by which crews go in. */
    private final Set<SiegeRules.Gate> held = java.util.EnumSet.noneOf(SiegeRules.Gate.class);
    /** How far inside its gate one that rolls in is on its way to the square, how near the Hall's doors a bolt thrower stops, and how near a plot one that pulls back is home. */
    private static final int THROUGH = 6, COVERS = 14;
    private static final double HOME = 5;
    /** How far before the Hall's doors the front of a ram stops, which is in reach of them ({@link HallDoors#RAM}) with a little to spare, and what no wheel minds. */
    private static final double STRIKES = HallDoors.RAM - 0.5, SLACK = 0.4, LOW = 0.5;
    /** Engines given up on, and how near each has come and for how long it has not come nearer. */
    private final Set<UUID> stuck = new HashSet<>();
    private boolean brings;
    private final Map<UUID, double[]> come = new HashMap<>();
    /** The way each takes round what it could not be lifted over. */
    private final Map<UUID, Round> round = new HashMap<>();
    /** The way each takes from its gate through the city, and for whom one has been looked for. */
    private final Map<UUID, EngineWay> through = new HashMap<>();
    private final Set<UUID> planned = new HashSet<>();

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
     * @param told what their leader told the machines
     */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<CreatureEntity> free, List<? extends net.minecraft.world.entity.LivingEntity> foot, boolean go, StormOrders.Machine told) {
        walks.clear();
        brings = false;
        Set<UUID> all = new HashSet<>();
        List<SiegeRules.Gate> towers = new ArrayList<>();
        hold(level, s, g, n, foot);
        for (UUID id : List.copyOf(s.party)) {
            if (!(level.getEntity(id) instanceof VehicleEntity v) || v.knockedOut() || stuck.contains(id) || !g.walled()) continue;
            boolean pushed = v.stats().ram() || v.stats().siegeTower(), shoots = !pushed && (v.stats().catapult() || v.stats().boltThrower());
            if (!pushed && !shoots) continue;
            boolean docked = v.stats().siegeTower() && g.line().towerDocks(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5).isPresent();
            SiegeRules.Gate gate = v.stats().siegeTower() ? side(g, v, towers) : gate(s, g, v), in = docked || v.stats().siegeTower() || v.stats().catapult() ? null : way(s, g, v);
            boolean home = told == StormOrders.Machine.BACK && !docked, rolls = !home && go && in != null;
            if (!home && !rolls && (docked || pushed && (gate == null || s.breach2 != null))) { // its work is done, or two gaps in the wall are enough
                v.driveAt(null);
                continue;
            }
            if (v.stats().siegeTower() && gate != null) towers.add(gate);
            all.add(id);
            List<CreatureEntity> own = new ArrayList<>(level.getEntitiesOfClass(CreatureEntity.class, g.area().inflate(SiegeRules.BANNER_RANGE), c -> id.equals(crew.get(c.getUUID())) && c.isAlive() && !c.isDowned()));
            int want = pushed ? PUSH + Math.min(ESCORT, (int) (free.size() * ESCORTS)) : Math.min(SHOOT, v.stats().seats());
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
            if (driver == null || driver instanceof Player || shoots && !home && !rolls) {
                if (shoots && driver instanceof CreatureEntity) v.driveAt(null);
                continue;
            }
            if (home) {
                Vec3 plot = SiegeCamp.plotFor(level, s, v);
                double left = Sieges.flat(v.position(), plot);
                go(v, left <= HOME ? null : round(level, v, plot, plot, held(v)), left, own.size(), true);
                if (left <= HOME) come.remove(v.getUUID());
                continue;
            }
            if (rolls) {
                roll(level, g, n, v, in, own.size());
                continue;
            }
            drive(level, s, g, v, gate, go, own.size());
        }
        // An engine that is gone, done or driven by nobody any more lets its crew go.
        for (var e : Map.copyOf(crew).entrySet()) if (!all.contains(e.getValue()) || !(level.getEntity(e.getKey()) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned()) {
            crew.remove(e.getKey());
            if (level.getEntity(e.getKey()) instanceof CreatureEntity c && c.getVehicle() instanceof VehicleEntity) c.stopRiding();
        }
    }

    /** The gates whose way in is held by those on foot, by which crews drive in from then on. */
    private void hold(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<? extends net.minecraft.world.entity.LivingEntity> foot) {
        if (!g.walled() || n.fight == null || !n.spawned) return;
        List<CreatureEntity> guards = CityGuards.standing(level, n);
        int standing = guards.size() + n.reserves.left(), inside = (int) foot.stream().filter(a -> !a.isPassenger() && Ways.inside(g, a.position())).count();
        for (SiegeRules.Gate gate : g.gates()) {
            if (!s.open(gate) || held.contains(gate)) continue;
            Vec3 at = g.face(gate, 0);
            int here = (int) foot.stream().filter(a -> !a.isPassenger() && Sieges.flat(a.position(), at) <= GATEWAY).count(), about = (int) guards.stream().filter(c -> Sieges.flat(c.position(), at) <= GATEWAY + THROUGH).count();
            if (dev.primordia.core.civ.war.MachineRules.held(inside, here, about, standing)) held.add(gate);
        }
    }

    boolean holds() {
        return !held.isEmpty();
    }

    /** How near the middle of a gate somebody is in the gateway. */
    private static final double GATEWAY = 9;

    /** The held gate one goes in by, or null: the nearest. Where a second wall is still shut nobody drives in. */
    private SiegeRules.Gate way(Sieges.Siege s, Sieges.Geo g, VehicleEntity v) {
        Sieges.Night n = Sieges.nights().get(s.city);
        if (held.isEmpty() || g.oneGate() && n != null && !Sieges.anyOpen(n.innerOpen)) return null;
        return held.stream().min(Comparator.comparingDouble(x -> Sieges.flat(v.position(), g.face(x, 2)))).orElse(null);
    }

    /** For how long one has not come nearer to where it goes. */
    private double held(VehicleEntity v) {
        double[] been = come.get(v.getUUID());
        return been == null ? 0 : been[1];
    }

    /** One second of the way through a held gate and on to the Hall: a ram to its doors, and one that shoots to where it covers them. */
    private void roll(ServerLevel level, Sieges.Geo g, Sieges.Night n, VehicleEntity v, SiegeRules.Gate gate, int crew) {
        Vec3 door = n.fight != null && n.fight.doors != null ? n.fight.doors.step : Vec3.atBottomCenterOf(g.stand()), line = g.face(gate, LINES_UP), in = g.face(gate, -THROUGH);
        boolean inside = g.out(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5) < -THROUGH + 1;
        double left = Sieges.flat(v.position(), door), off = gate.dx == 0 ? Math.abs(v.getX() - line.x) : Math.abs(v.getZ() - line.z);
        double near = v.stats().ram() ? v.getBbWidth() / 2 + STRIKES : COVERS;
        if (left <= (v.stats().ram() ? near + SLACK : near)) {
            come.remove(v.getUUID());
            through.remove(v.getUUID());
            go(v, null, left, crew, false);
            return;
        }
        if (inside) {
            EngineWay way = through(level, v, door, near);
            if (way != null) {
                EngineWay.Spot next = way.next(v.getX(), v.getZ());
                double on = way.left(v.getX(), v.getZ());
                // It stops up to a block short of where it is sent, so from the last of the way it heads for the doors themselves.
                go(v, on < 1.5 ? door : new Vec3(next.x() + 0.5, next.y(), next.z() + 0.5), on, crew, false);
                v.crewed(crew >= MOVE_HEAVY, 1); // the way is free, so nobody has to lift it over anything
                return;
            }
        }
        Vec3 to = inside ? round(level, v, door, door, ROUND + held(v)) : off <= OFF_LINE || Sieges.flat(v.position(), in) < LINES_UP * 0.6 ? in : round(level, v, line, line, held(v));
        go(v, to, left + (inside ? 0 : 1000), crew, false);
    }

    /** The way through the streets to where one that rolls in does its work, planned anew where it gets no further; or null if there is none. */
    @Nullable
    private EngineWay through(ServerLevel level, VehicleEntity v, Vec3 door, double near) {
        double held = held(v);
        EngineWay way = through.get(v.getUUID());
        if (way != null && (held == 0 || held % ROUND != 0) || planned.contains(v.getUUID()) && held % ROUND != 0 || !Grounds.mayPlan(level)) return way;
        planned.add(v.getUUID());
        way = EngineWay.plan(streets(level, Mth.ceil(v.getBbHeight())), v.getBbWidth(), v.getX(), Mth.floor(v.getY() + 0.5), v.getZ(), door.x, door.z, near);
        if (way == null) through.remove(v.getUUID());
        else if (through.put(v.getUUID(), way) == null) come.remove(v.getUUID()); // it is counted along the way from here on
        return way;
    }

    /** The city as something so tall finds it at the height it stands at: under a roof too. */
    private static EngineWay.Ground streets(ServerLevel level, int tall) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return (x, z, from) -> {
            if (!Grounds.there(level, x, z)) return EngineWay.NONE;
            for (int y : new int[]{from, from + 1, from - 1}) {
                if (top(level, at.set(x, y - 1, z)) <= LOW) continue;
                boolean free = top(level, at.set(x, y, z)) <= LOW;
                for (int up = 1; up < tall && free; up++) free = top(level, at.set(x, y + up, z)) == 0;
                if (free) return y;
            }
            return EngineWay.NONE;
        };
    }

    private static double top(ServerLevel level, BlockPos at) {
        var shape = level.getBlockState(at).getCollisionShape(level, at);
        return shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    /** Has it drive on, and gives it up when it has not come nearer for too long. */
    private void go(VehicleEntity v, Vec3 to, double left, int crew, boolean back) {
        double[] been = come.computeIfAbsent(v.getUUID(), k -> new double[]{Double.MAX_VALUE, 0});
        if (back != backs.contains(v.getUUID())) { // it goes somewhere else now
            if (back) backs.add(v.getUUID()); else backs.remove(v.getUUID());
            been[0] = Double.MAX_VALUE;
            been[1] = 0;
            round.remove(v.getUUID());
        }
        if (been[0] < 1000 && left > 1000) been[0] = Double.MAX_VALUE;
        v.crewed(crew >= MOVE_HEAVY, crew >= MOVE_HEAVY ? Math.min(LIFT_MOST, 1 + (int) been[1] / LIFTS) : 1);
        v.driveAt(to);
        if (to == null) return;
        if (left < been[0] - CLOSER) {
            been[0] = left;
            been[1] = 0;
        } else if ((been[1] += SiegeRules.SECOND) >= STUCK_MOST) {
            stuck.add(v.getUUID());
            v.driveAt(null);
        }
    }

    private final Set<UUID> backs = new HashSet<>();

    /** One second of the way to a gate or a wall: round the city if it must, onto the line before it, and then straight at it. */
    private void drive(ServerLevel level, Sieges.Siege s, Sieges.Geo g, VehicleEntity v, SiegeRules.Gate gate, boolean go, int crew) {
        if (backs.remove(v.getUUID())) come.remove(v.getUUID());
        double[] been = come.computeIfAbsent(v.getUUID(), k -> new double[]{Double.MAX_VALUE, 0});
        v.crewed(crew >= MOVE_HEAVY, crew >= MOVE_HEAVY ? Math.min(LIFT_MOST, 1 + (int) been[1] / LIFTS) : 1);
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
        boolean works = v.stats().ram() && left <= v.getBbWidth() / 2 + 3; // at its gate it has nowhere nearer to come
        if (left > LINES_UP + 1) to = round(level, v, to, to == end ? line : to, been[1]); // no way leads to the foot of the wall, only to the line
        v.driveAt(to);
        if (works || left < been[0] - CLOSER) {
            been[0] = left;
            been[1] = 0;
        } else if ((been[1] += SiegeRules.SECOND) >= STUCK_MOST || been[1] - (round.containsKey(v.getUUID()) ? round.get(v.getUUID()).came : 0) >= STUCK) {
            stuck.add(v.getUUID());
            v.driveAt(null);
        }
    }

    /** Where an engine heads that wants to go to a place: straight there, or along a way to the open ground on this side of it, round what has held it up for so long. */
    private Vec3 round(ServerLevel level, VehicleEntity v, Vec3 straight, Vec3 to, double held) {
        Round r = round.get(v.getUUID());
        if (r != null) {
            r.since = Math.min(r.since, held); // it came nearer and is counted from the start
            r.came = Math.min(r.came, held);
            while (r.next < r.way.points().size() && Sieges.flat(v.position(), r.next()) < THERE) {
                r.next++;
                r.since = r.came = held;
            }
            if (r.next == r.way.points().size() || r.way.ends(v.getX(), v.getZ(), to.x, to.z)) round.remove(v.getUUID(), r);
            // Planned anew where it gets no further: it may have slid off a ledge, and the old way is up there.
            else if (held - r.since < ROUND) return r.next();
        }
        if (held < ROUND || !Grounds.mayPlan(level)) return straight;
        // From a little way back: it stands against what holds it up, and the square it is in may be on top of that.
        Vec3 back = v.position().subtract(to.subtract(v.position()).multiply(1, 0, 1).normalize().scale(BACK));
        Footing.Ground ground = Grounds.wide(level, Mth.ceil(v.getBbWidth() / 2));
        // The very spot may count as part of a cliff right beside it, so a little to any side of it will do.
        for (int[] by : BESIDE) {
            Vec3 end = to.add(by[0], 0, by[1]);
            WayPlan way = Grounds.plan(level, ground, back.x, back.z, end.x, end.z);
            // Where nothing leads there it would only lead off somewhere.
            if (way == null || way.stopsShort() || Math.hypot(way.points().getLast().x() - end.x, way.points().getLast().z() - end.z) >= Sieges.flat(v.position(), end)) continue;
            r = new Round(way, held, r == null ? 0 : r.came);
            round.put(v.getUUID(), r);
            return r.next();
        }
        round.remove(v.getUUID());
        return straight;
    }

    /** A way round something. An engine goes to each point of it in turn: it is too wide to cut the corners, as one who walks does. */
    private static final class Round {
        final WayPlan way;
        int next;
        /** How long it had been held up when it was planned or came to the last of them, and when it came to one on this way or the one before. */
        double since, came;

        Round(WayPlan way, double since, double came) {
            this.way = way;
            this.since = since;
            this.came = came;
        }

        Vec3 next() {
            Footing.Spot s = way.points().get(next);
            return new Vec3(s.x() + 0.5, 0, s.z() + 0.5);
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
        round.clear();
        through.clear();
        planned.clear();
        backs.clear();
        held.clear();
    }
}
