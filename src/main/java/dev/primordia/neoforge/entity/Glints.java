package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import org.joml.Vector3f;

/**
 * Server side: the glint on a wild creature's head as its aim locks, a few ticks before it strikes. A white star and a
 * chime mean the hit can be braced or parried; a red cross and a low note mean it can't, so get out of its way. The shape
 * and the sound differ as well as the colour, so the two can be told apart without seeing red.
 */
final class Glints {
    private Glints() {}

    private static final DustParticleOptions WHITE = new DustParticleOptions(new Vector3f(1f, 1f, 1f), 1f);
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1f, 0.08f, 0.05f), 1.4f);
    /** Dots along each of the glint's four arms. */
    private static final int ARM_DOTS = 3;

    static void flash(CreatureEntity c, MoveRules.Kind k, float yawDeg) {
        flash(c, k, yawDeg, MoveRules.shape(k).blockable());
    }

    static void flash(CreatureEntity c, MoveRules.Kind k, float yawDeg, boolean white) {
        if (!(c.level() instanceof ServerLevel level)) return;
        double yaw = Math.toRadians(yawDeg), ahead = c.getBbWidth() / 2 + 0.2;
        double x = c.getX() - Math.sin(yaw) * ahead, y = c.getEyeY(), z = c.getZ() + Math.cos(yaw) * ahead;
        var head = c.longNeckHead(yawDeg, k.pose == MoveRules.Pose.HEAD_LOW);
        if (head != null) {
            x = head.x;
            y = head.y;
            z = head.z;
        }
        double arm = Math.max(0.35, c.getBbWidth() * 0.35);
        for (int a = 0; a < 4; a++) {
            // White: a star, arms up, down and out to the sides. Red: a cross on its corner.
            double turn = Math.PI / 2 * a + (white ? 0 : Math.PI / 4);
            for (int i = 1; i <= ARM_DOTS; i++) {
                double out = arm * i / ARM_DOTS, side = Math.cos(turn) * out;
                show(c, level, white ? WHITE : RED, x + Math.cos(yaw) * side, y + Math.sin(turn) * out, z + Math.sin(yaw) * side);
            }
        }
        if (white) show(c, level, ParticleTypes.END_ROD, x, y, z);
        c.playSound((white ? PrimordiaSounds.GLINT : PrimordiaSounds.GLINT_RED).get(), 1.0f, 1.0f);
    }

    /** One dot, for everyone near but those who can't see so far in the dark or the glare. They still hear it. */
    private static void show(CreatureEntity c, ServerLevel level, net.minecraft.core.particles.ParticleOptions dot, double x, double y, double z) {
        for (var p : level.players())
            if (!dev.primordia.neoforge.dwell.PlayerElements.sense(p).hides(p.distanceTo(c))) level.sendParticles(p, dot, false, x, y, z, 1, 0, 0, 0, 0);
    }
}
