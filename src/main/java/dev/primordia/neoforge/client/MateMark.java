package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Where the mate that a Spawnling called is, on a phone, where its glow is too small to find: a ring round it with a heart, as large however far off it is, and
 * while it is out of sight a heart with an arrow on the side to turn to, clear of the thumbs.
 */
final class MateMark {
    private MateMark() {}

    private static final int PINK = 0xFFFF8FB0, DARK = 0xB0140D0B;
    /** Fine pixels: the smallest ring, and the disc behind the heart. */
    private static final double LEAST = 15, DISC = 9;

    /** The mate that waits for this player, or null. */
    @Nullable
    static MicroSwimmer mine(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        var all = mc.level.getEntitiesOfClass(MicroSwimmer.class, mc.player.getBoundingBox().inflate(96), m -> m.isAlive() && m.waitsFor(mc.player));
        return all.isEmpty() ? null : all.getFirst();
    }

    static void render(Fine f, Minecraft mc, float partial) {
        MicroSwimmer m = Touch.on() ? mine(mc) : null;
        if (m == null) return;
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 off = m.getPosition(partial).add(0, m.getBbHeight() / 2, 0).subtract(camera.getPosition());
        double beat = 0.5 + 0.5 * Math.sin(Util.getMillis() / 220.0);
        Component words = Component.literal(Tidepool.tr("hud.mate", Math.max(1, Math.round(m.distanceTo(mc.player)))));
        double[] at = HelmClient.project(f.g, off);
        double x = at == null ? 0 : at[0] / f.unit, y = at == null ? 0 : at[1] / f.unit;
        if (at != null && x > LEAST && x < f.w - LEAST && y > LEAST && y < f.h - LEAST) {
            double[] top = HelmClient.project(f.g, off.add(new Vec3(camera.getUpVector()).scale(Math.max(m.getBbWidth(), m.getBbHeight()) * 0.7)));
            double r = Math.clamp(top == null ? LEAST : y - top[1] / f.unit, LEAST, f.h / 3) + beat * 3;
            f.ring(x, y, r - 1, 4, DARK);
            f.ring(x, y, r, 2, PINK);
            boolean over = y - r - 22 > 4; // under it where there is no room over it
            double line = over ? y - r - 12 : y + r + 4;
            heart(f, x, over ? line - 8 : line + 18);
            f.say(words, x, line, PINK, 0.5);
            return;
        }
        // Out of sight: which way to turn. Straight behind counts as to the right.
        double dx = -off.dot(new Vec3(camera.getLeftVector())), dy = -off.dot(new Vec3(camera.getUpVector()));
        double way = dx * dx + dy * dy < 1e-6 ? 0 : Math.atan2(dy, dx);
        x = f.w / 2 + Math.cos(way) * f.w * 0.27;
        y = f.h * 0.46 + Math.sin(way) * f.h * 0.27;
        f.disc(x, y, DISC + 2, DARK);
        f.ring(x, y, DISC + 2, 1.5, PINK);
        heart(f, x, y);
        double out = DISC + 9 + beat * 3;
        f.tip(x + Math.cos(way) * out, y + Math.sin(way) * out, way, 7.5, DARK);
        f.tip(x + Math.cos(way) * out, y + Math.sin(way) * out, way, 5.5, PINK);
        f.say(words, x, Math.sin(way) > 0.5 ? y - DISC - 14 : y + DISC + 5, PINK, 0.5);
    }

    private static void heart(Fine f, double x, double y) { f.icon("heart_social", x - 4, y - 4); }
}
