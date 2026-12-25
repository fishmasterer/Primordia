package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.fight.SpacingRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Keeps the ships that fly themselves (Corsairs, empires' ships and allies') out of each other ({@link SpacingRules}). */
final class Spacing {
    private Spacing() {}

    /** The longest half of a ship looked for round another. */
    private static final double FAR = 16;

    /** Half the longer side of a ship as it is drawn; the box it moves as is far smaller. */
    static double half(ShipEntity s) {
        return Math.max(s.model().frame().hl(), s.model().frame().hw());
    }

    private static boolean fliesItself(ShipEntity s) {
        return s instanceof Voids.CorsairEntity || s instanceof EmpireShips.AllyShip;
    }

    /** Which of two ships gives way: the newer one, or whichever still can when the other is adrift. */
    private static boolean yields(ShipEntity s, ShipEntity to) {
        return to.adrift() || s.getId() > to.getId();
    }

    /** The ship's way, turned aside for the ships it gives way to. The one it is after or follows is never one of them. */
    static Vec3 steer(ShipEntity s, Vec3 want, double fast, @Nullable Entity after) {
        if (fast <= 0) return want;
        double[] v = {want.x, want.y, want.z};
        for (ShipEntity o : near(s, after)) v = SpacingRules.giveWay(v, s.getX() - o.getX(), s.getZ() - o.getZ(), SpacingRules.clear(half(s), half(o)), fast, s.getId());
        return new Vec3(v[0], v[1], v[2]);
    }

    /** How much further from its goal a ship may be and still count as there, because it waits beside another. */
    static double crowded(ShipEntity s) {
        double most = 0;
        for (ShipEntity o : near(s, null)) most = Math.max(most, SpacingRules.clear(half(s), half(o)));
        return most;
    }

    private static java.util.List<ShipEntity> near(ShipEntity s, @Nullable Entity after) {
        return s.level().getEntitiesOfClass(ShipEntity.class, s.getBoundingBox().inflate(half(s) + FAR, 8, half(s) + FAR), o -> {
            if (o == s || o == after || !o.isAlive() || !fliesItself(o) || !yields(s, o)) return false;
            if (Math.abs(o.getY() - s.getY()) > Math.max(o.model().frame().high(), s.model().frame().high()) + 1) return false; // one passes over the other
            double clear = SpacingRules.clear(half(s), half(o)), dx = o.getX() - s.getX(), dz = o.getZ() - s.getZ();
            return dx * dx + dz * dz < clear * clear;
        });
    }
}
