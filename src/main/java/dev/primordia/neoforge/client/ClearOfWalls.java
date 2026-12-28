package dev.primordia.neoforge.client;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.KeepClear;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws a creature a little off its place where its body would be inside a wall or a ledge ({@link KeepClear}). Asked for when it is
 * drawn, so a creature nobody looks at costs nothing. One that stands still looks again only now and then, as blocks may change round it.
 */
public final class ClearOfWalls {
    private ClearOfWalls() {}

    /** Further off than this, in blocks for each block of its scale, nobody can tell. */
    private static final double SEEN = 40;
    /** Ticks between looks while it stands still and while it moves, and after how many unseen it is put right in its place. */
    private static final int LOOKS = 10, WALKING = 3, UNSEEN = 10;
    private static final double[] NONE = {0, 0};

    /** The outline of each design, for as long as anything has its rig. */
    private static final Map<CreatureRig, KeepClear.Outline> OUTLINES = new WeakHashMap<>();

    /** What is kept for one creature between frames. */
    public static final class Kept {
        private final KeepClear clear = new KeepClear();
        private double[] to = NONE;
        private double x, y, z, scale;
        private float yaw;
        private int tick = Integer.MIN_VALUE / 2, looked = Integer.MIN_VALUE / 2;
    }

    /** How far from its place to draw it. */
    public static Vec3 offset(CreatureEntity e, float pt) {
        Kept k = e.keptClear(Kept::new);
        if (k.tick != e.tickCount) {
            boolean seen = e.tickCount - k.tick >= 0 && e.tickCount - k.tick <= UNSEEN;
            int gone = seen ? e.tickCount - k.tick : 1;
            k.tick = e.tickCount;
            k.to = way(e, k);
            if (seen) for (int i = 0; i < gone; i++) k.clear.tick(k.to);
            else k.clear.put(k.to);
        }
        return new Vec3(k.clear.x(pt), 0, k.clear.z(pt));
    }

    private static double[] way(CreatureEntity e, Kept k) {
        if (e.isDowned() || e.deathTime > 0 || e.liesStill()) return k.to; // it lies where it fell
        // On its own feet in the world, with nobody on its back (who would be left hanging beside it). A page's picture of one is not in the world.
        if (e.noPhysics || e.isPassenger() || e.isVehicle() || e.isHanging() || e.isGliding() || e.level().getEntity(e.getId()) != e
                || dev.primordia.neoforge.civ.field.FieldLevel.is(e.level().dimension())) return NONE;
        TroopLooks.Look look = TroopLooks.of(e);
        if (look == null || look.rig() == null) return NONE;
        double scale = e.getScale() * e.getAgeScale() * look.body().size();
        double far = SEEN * Math.max(1, scale);
        if (net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(e.position()) > far * far) return NONE;
        boolean still = Math.abs(e.getX() - k.x) + Math.abs(e.getY() - k.y) + Math.abs(e.getZ() - k.z) < 0.02
                && Math.abs(Mth.wrapDegrees(e.yBodyRot - k.yaw)) < 2 && scale == k.scale;
        int since = e.tickCount - k.looked;
        if (since >= 0 && since < (still ? LOOKS : WALKING)) return k.to;
        k.x = e.getX();
        k.y = e.getY();
        k.z = e.getZ();
        k.yaw = e.yBodyRot;
        k.scale = scale;
        k.looked = e.tickCount;
        KeepClear.Outline body = OUTLINES.get(look.rig());
        if (body == null) {
            var entry = dev.primordia.neoforge.client.look.CreatureLooks.get(look.genome(), look.rig(), look.body());
            CreatureLook drawn = entry == null ? null : entry.look();
            body = KeepClear.Outline.of(look.genome(), PartDataLoader.INSTANCE, look.rig(), drawn);
            OUTLINES.put(look.rig(), body);
        }
        return k.clear.best(body, blocks(e, body.reach() * scale + KeepClear.most(body, scale, e.getBbWidth())), e.yBodyRot, scale, e.getBbWidth());
    }

    private static KeepClear.Blocks blocks(CreatureEntity e, double half) {
        KeepClear.Blocks out = new KeepClear.Blocks(half);
        Vec3 at = e.position();
        AABB round = new AABB(at.x - half, at.y - out.below(), at.z - half, at.x + half, at.y + out.above(), at.z + half);
        for (var shape : e.level().getBlockCollisions(e, round))
            shape.forAllBoxes((x0, y0, z0, x1, y1, z1) -> out.add(x0 - at.x, y0 - at.y, z0 - at.z, x1 - at.x, y1 - at.y, z1 - at.z));
        return out;
    }
}
