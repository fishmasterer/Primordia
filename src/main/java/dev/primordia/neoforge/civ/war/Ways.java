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

    enum Kind { GATE, BREACH, LADDER, TOWER }

    /**
     * One way in: the side it is on, the ground just outside it, where troops wait for it, and where a defender holds it on the inside.
     * {@code ladder} and {@code tower} are the thing itself, for those two kinds.
     */
    record Way(Lane lane, Kind kind, SiegeRules.Gate side, Vec3 spot, Vec3 waits, Vec3 hold, SiegeLadders.Ladder ladder, VehicleEntity tower) {}

    final List<Way> all = new ArrayList<>();
    /** Whether a ram or a tower has come up to the wall, whether one is still on its way, and whether a ladder stands or a gate is open. */
    boolean arrived, coming, opened;

    static Ways of(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, long now) {
        Ways w = new Ways();
        if (!g.walled()) return w;
        List<VehicleEntity> rams = new ArrayList<>(), towers = new ArrayList<>();
        for (VehicleEntity v : level.getEntities(Vehicles.VEHICLE.get(), g.area().inflate(SiegeRules.BANNER_RANGE), v -> s.town.equals(v.town()) && !v.knockedOut() && (v.stats().ram() || v.stats().siegeTower())
                && (s.party.contains(v.getUUID()) || v.getFirstPassenger() != null && Sieges.inParty(level, v)))) {
            if (v.stats().ram()) rams.add(v);
            if (v.stats().siegeTower()) towers.add(v);
        }
        for (SiegeRules.Gate gate : SiegeRules.Gate.values()) {
            int i = gate.ordinal();
            boolean at = now < n.ramUntil[i], open = s.open[i];
            // One that nobody drives is no reason to wait.
            boolean comes = !open && !at && rams.stream().anyMatch(v -> v.getFirstPassenger() != null && nearest(g, v.position()) == gate && Sieges.flat(v.position(), g.face(gate, 0)) <= NEAR_GATE * 3);
            w.arrived |= at;
            w.coming |= comes;
            w.opened |= open;
            w.all.add(new Way(new Lane("gate/" + gate.name(), open ? AssaultLanes.OPEN : at || comes ? AssaultLanes.RAM : 0, open, comes), Kind.GATE, gate, g.face(gate, 2), g.face(gate, WAITS), g.face(gate, -2), null, null));
        }
        if (s.breach != null) w.all.add(new Way(new Lane("breach", AssaultLanes.OPEN, true, false), Kind.BREACH, s.breach.gate(), s.breach.face(2), s.breach.face(WAITS), s.breach.face(-2), null, null));
        for (SiegeLadders.Ladder l : s.ladders) {
            Vec3 foot = Vec3.atBottomCenterOf(l.foot), out = Vec3.atLowerCornerOf(l.facing.getNormal());
            w.opened = true;
            w.all.add(new Way(new Lane("ladder/" + l.foot.toShortString(), AssaultLanes.LADDER, true, false), Kind.LADDER, side(l.facing), foot, foot.add(out.scale(WAITS)), foot.add(out.scale(-INSIDE)), l, null));
        }
        for (VehicleEntity v : towers) {
            SiegeRules.Gate docks = SiegeHooks.towerDocks(g.size(), v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5).orElse(null), side = docks != null ? docks : nearest(g, v.position());
            boolean comes = docks == null && v.getFirstPassenger() != null;
            if (docks == null && !comes || s.open[side.ordinal()]) continue;
            w.arrived |= docks != null;
            w.coming |= comes;
            w.all.add(new Way(new Lane("tower/" + v.getUUID(), AssaultLanes.TOWER, docks != null, comes), Kind.TOWER, side, v.position(), v.position(), g.face(side, -2), null, v));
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
        return java.util.Arrays.stream(SiegeRules.Gate.values()).min(java.util.Comparator.comparingDouble(x -> Sieges.flat(at, g.face(x, 2)))).orElseThrow();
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
        return Math.max(Math.abs(at.x - g.x() - 0.5), Math.abs(at.z - g.z() - 0.5)) < g.ring() - 0.5;
    }
}
