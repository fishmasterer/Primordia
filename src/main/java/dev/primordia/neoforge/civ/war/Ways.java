package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.vehicle.SiegeHooks;
import dev.primordia.core.civ.war.AssaultLanes;
import dev.primordia.core.civ.war.AssaultLanes.Lane;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The ways into a besieged city in this second of its assault, for both sides ({@link AssaultLanes}): its gates, a breach, ladders and siege towers. */
final class Ways {
    /** How far outside the wall troops wait: out of range of the guards on it. */
    private static final int WAITS = 20;
    /** How far from a gate's middle a ram on its way to it may be. */
    private static final double NEAR_GATE = 24;

    /** How near a way in somebody has to point to mean it. */
    private static final double POINTS = 4;

    enum Kind { GATE, BREACH, LADDER, TOWER }

    /**
     * One way in: the side it is on, the ground just outside it, where troops wait for it, and where a defender holds it on the inside.
     * All the ladders on one side of the city are one way in.
     */
    record Way(Lane lane, Kind kind, SiegeRules.Gate side, Vec3 spot, Vec3 waits, Vec3 hold, List<SiegeLadders.Ladder> ladders) {}

    final List<Way> all = new ArrayList<>();
    /** Whether a ram or a tower has come up to the wall, whether one is still on its way, and whether a ladder stands or a gate is open. */
    boolean arrived, coming, opened;
    /** Every tower that has docked, one beside an open gate too: that is no way of its own any more, but whoever is at its foot still goes over it. */
    final List<Way> docked = new ArrayList<>();

    static Ways of(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, long now) {
        Ways w = new Ways();
        if (!g.walled()) return w;
        List<VehicleEntity> rams = new ArrayList<>(), towers = new ArrayList<>();
        for (VehicleEntity v : level.getEntities(Vehicles.VEHICLE.get(), g.area().inflate(SiegeRules.BANNER_RANGE), v -> s.town.equals(v.town()) && !v.knockedOut() && (v.stats().ram() || v.stats().siegeTower())
                && (s.party.contains(v.getUUID()) || v.getFirstPassenger() != null && Sieges.inParty(level, v)))) {
            if (v.stats().ram()) rams.add(v);
            if (v.stats().siegeTower()) towers.add(v);
        }
        for (SiegeRules.Gate gate : g.gates()) {
            int i = gate.ordinal();
            boolean at = now < n.ramUntil[i], open = s.open[i];
            // One that nobody drives is no reason to wait.
            boolean comes = !open && !at && rams.stream().anyMatch(v -> v.getFirstPassenger() != null && nearest(g, v.position()) == gate && Sieges.flat(v.position(), g.face(gate, 0)) <= NEAR_GATE * 3);
            w.arrived |= at;
            w.coming |= comes;
            w.opened |= open;
            w.all.add(new Way(new Lane("gate/" + gate.name(), open ? AssaultLanes.OPEN : at || comes ? AssaultLanes.RAM : 0, open, comes, false), Kind.GATE, gate, g.face(gate, 2), g.face(gate, WAITS), g.face(gate, -2), List.of()));
        }
        for (Breaches.Breach b : s.gaps())
            w.all.add(new Way(new Lane(b == s.breach ? "breach" : "breach/2", AssaultLanes.OPEN, true, false, true), Kind.BREACH, b.gate(), b.face(2), b.face(WAITS), b.face(-2), List.of()));
        for (SiegeRules.Gate side : SiegeRules.Gate.values()) {
            List<SiegeLadders.Ladder> up = s.ladders.stream().filter(l -> side(l.facing) == side).toList();
            if (up.isEmpty()) continue;
            Vec3 foot = Vec3.atBottomCenterOf(up.getFirst().foot), out = Vec3.atLowerCornerOf(up.getFirst().facing.getNormal());
            w.opened = true;
            w.all.add(new Way(new Lane("ladder/" + side.name(), AssaultLanes.LADDER * up.size(), true, false, false), Kind.LADDER, side, foot, foot.add(out.scale(WAITS)), up.getFirst().inside(), up));
        }
        for (VehicleEntity v : towers) {
            SiegeRules.Gate docks = g.line().towerDocks(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5).orElse(null), side = docks != null ? docks : nearest(g, v.position());
            boolean comes = docks == null && v.getFirstPassenger() != null;
            if (docks == null && !comes) continue;
            Way way = new Way(new Lane("tower/" + v.getUUID(), AssaultLanes.TOWER, docks != null, comes, false), Kind.TOWER, side, v.position(), v.position(), g.face(side, -2), List.of());
            if (docks != null) w.docked.add(way);
            if (s.open[side.ordinal()]) continue;
            w.arrived |= docks != null;
            w.coming |= comes;
            w.all.add(way);
        }
        return w;
    }

    /** How far behind a ladder's foot the ground inside the wall is. */
    static final int INSIDE = 5;

    private static SiegeRules.Gate side(Direction facing) {
        return java.util.Arrays.stream(SiegeRules.Gate.values()).filter(x -> x.dx == facing.getStepX() && x.dz == facing.getStepZ()).findFirst().orElse(SiegeRules.Gate.NORTH);
    }

    /** The gate whose outside is nearest to somewhere. */
    static SiegeRules.Gate nearest(Sieges.Geo g, Vec3 at) {
        return g.gates().stream().min(java.util.Comparator.comparingDouble(x -> Sieges.flat(at, g.face(x, 2)))).orElseThrow();
    }

    /** The way in that somebody points at: a ladder's foot, a gate, the breach or a tower; or null. */
    String pointed(Sieges.Siege s, Sieges.Geo g, double x, double z) {
        Vec3 at = new Vec3(x, 0, z);
        String best = null;
        double least = POINTS;
        for (Way w : all) {
            double d = switch (w.kind) {
                case GATE -> Sieges.flat(at, g.face(w.side, 0));
                case BREACH -> Sieges.flat(at, w.spot.lerp(w.hold, 0.5));
                case TOWER -> Sieges.flat(at, w.spot);
                case LADDER -> w.ladders.stream().mapToDouble(l -> Sieges.flat(at, Vec3.atBottomCenterOf(l.foot))).min().orElse(POINTS);
            };
            if (d < least) {
                least = d;
                best = w.lane.id();
            }
        }
        return best;
    }

    /** The way of this name, or null if it is gone. */
    Way of(String id) {
        for (Way w : all) if (w.lane.id().equals(id)) return w;
        return null;
    }

    List<Lane> lanes() {
        return all.stream().map(Way::lane).toList();
    }

    /** Whether somebody is inside the walls. */
    static boolean inside(Sieges.Geo g, Vec3 at) {
        return g.out(at.x - g.x() - 0.5, at.z - g.z() - 0.5) < -0.5;
    }
}
