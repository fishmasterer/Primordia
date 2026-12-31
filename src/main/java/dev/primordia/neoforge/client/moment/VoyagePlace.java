package dev.primordia.neoforge.client.moment;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;

/** What the space stage's scenes ask of the ground they are on, and who is there to be in them. */
final class VoyagePlace {
    private VoyagePlace() {}

    /** The height one stands at there. */
    static double ground(ClientLevel level, double x, double z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z)); }

    static Vec3 on(ClientLevel level, double x, double z) { return new Vec3(x, ground(level, x, z), z); }

    static boolean clear(ClientLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    /**
     * A place to look at something from, {@code away} blocks off and {@code up} over the ground under {@code to}, the first of eight ways round, from
     * {@code turn} on, that sees it. Nearer where nothing further off does; null where nothing sees it at all.
     */
    static Vec3 eye(ClientLevel level, Vec3 to, double floor, double away, double up, double turn) {
        for (double near : new double[]{1, 0.8, 0.62}) for (int i = 0; i < 8; i++) {
            double a = turn + (i % 2 == 0 ? i / 2 : -(i + 1) / 2) * Math.PI / 4, x = to.x + Math.cos(a) * away * near, z = to.z + Math.sin(a) * away * near;
            double y = Math.max(ground(level, x, z) + 1.5, floor + up * near);
            Vec3 e = new Vec3(x, y, z);
            if (y - floor < up * near + 6 && clear(level, e, to)) return e;
        }
        return null;
    }

    /** What those near a place look like, this player first; empty where this player has no body yet. */
    static List<Genome> who(ClientLevel level, double x, double z) {
        List<Genome> out = new ArrayList<>();
        Player me = Minecraft.getInstance().player;
        Forms.genome(me).ifPresent(out::add);
        if (out.isEmpty()) return out;
        for (Player p : level.players()) if (p != me && p.distanceToSqr(x, p.getY(), z) < 32 * 32 && out.size() < 4) Forms.genome(p).ifPresent(out::add);
        return out;
    }

    /** Minecraft's yaw from one place to another. */
    static double facing(Vec3 a, Vec3 b) { return Math.toDegrees(Math.atan2(-(b.x - a.x), b.z - a.z)); }
}
