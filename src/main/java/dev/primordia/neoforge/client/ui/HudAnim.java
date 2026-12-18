package dev.primordia.neoforge.client.ui;

import dev.primordia.core.anim.Eased;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The HUD's animation layer: one {@link Eased} value per bar, looked up by a stable id ("dna", "rapport:42",
 * "hp:1234"), so every bar on every stage's HUD moves and trails the same way. Draw a bar by asking for its value
 * with {@link #of}, then fill with {@link #fill} (or hand the {@link Eased} to a {@code Tidepool} gauge).
 *
 * <p>Ids not drawn for a while are dropped, and everything is cleared on logout.
 */
public final class HudAnim {
    private HudAnim() {}

    /** An id not drawn for this long is dropped (its next draw snaps, which is right after that long away). */
    static final long FORGET_MS = 10_000;

    private record Slot(Eased value, long[] seen) {}

    private static final Map<String, Slot> slots = new HashMap<>();
    private static long lastSweep;

    /** The bar {@code id}, heading for {@code target} (usually 0..1), moved to now. */
    public static Eased of(String id, double target) {
        long now = Util.getMillis();
        sweep(now);
        Slot s = slots.computeIfAbsent(id, k -> new Slot(new Eased(), new long[1]));
        s.seen()[0] = now;
        return s.value().update(target, now);
    }

    /** Starts the milestone glow on {@code id} (a level reached, a goal finished). */
    public static void flash(String id) {
        Slot s = slots.get(id);
        if (s != null) s.value().flash(Util.getMillis());
    }

    /** Forgets {@code id}, so its next value snaps instead of animating (a new level's bar starts from empty). */
    public static void reset(String id) {
        slots.remove(id);
    }

    /** The glow of {@code e} now, 0..1. */
    public static double glow(Eased e) {
        return e.glow(Util.getMillis());
    }

    public static void clear() {
        slots.clear();
    }

    private static void sweep(long now) {
        if (now - lastSweep < 2_000) return;
        lastSweep = now;
        for (Iterator<Slot> it = slots.values().iterator(); it.hasNext(); ) {
            if (now - it.next().seen()[0] > FORGET_MS) it.remove();
        }
    }

    // ---- drawing -----------------------------------------------------------------------------------------

    /** How a trail looks: the bar's colour washed toward white (gains) or the warning red (losses). */
    public static int trailColour(Eased e, int colour) {
        boolean gaining = e.trail() > e.shown() && e.target() >= e.trail();
        return gaining ? Tidepool.mix(colour, 0xFFFFFFFF, 0.55) : Tidepool.mix(colour, Tidepool.BAD_LIGHT, 0.6);
    }

    /**
     * A plain horizontal fill from {@code x} to {@code x + w}, {@code h} high: the trail first, then the bar over it,
     * then the milestone glow over both. Values are fractions of {@code w}.
     */
    public static void fill(GuiGraphics g, int x, int y, int w, int h, Eased e, int colour) {
        int shown = px(w, e.shown()), trail = px(w, e.trail());
        if (trail > shown) g.fill(x + shown, y, x + trail, y + h, trailColour(e, colour));
        if (shown > 0) g.fill(x, y, x + shown, y + h, colour);
        glowOver(g, x, y, Math.max(shown, 1), h, e);
    }

    /** The milestone glow as a white wash over {@code [x, x + w)}. */
    public static void glowOver(GuiGraphics g, int x, int y, int w, int h, Eased e) {
        double glow = glow(e);
        if (glow <= 0) return;
        int a = (int) Math.round(glow * 150) & 255;
        g.fill(x, y, x + w, y + h, a << 24 | 0xFFFFFF);
    }

    /** {@code frac} of {@code w}, rounded, inside 0..w. */
    /**
     * Pulses the part of a bar an action would add ({@code gain}, a fraction of the bar) past where the bar is now:
     * "this is what you'd get". Drawn over a {@link Tidepool#gauge}'s fill rows. Skipped while the bar is still
     * moving, so the preview never sits on top of a value that is changing anyway. (Pattern from AppleSkin.)
     */
    public static void preview(GuiGraphics g, int x0, int y, int inner, Eased e, double gain, int colour) {
        if (e.moving() || gain <= 0) return;
        double a = Eased.pulse(net.minecraft.Util.getMillis());
        if (a <= 0.02) return;
        int from = px(inner, e.shown()), to = px(inner, Math.min(1, e.shown() + gain));
        if (to <= from) return;
        int argb = ((int) (a * 200) << 24) | (colour & 0xFFFFFF);
        g.fill(x0 + from, y + 2, x0 + to, y + 5, argb);
    }

    public static int px(int w, double frac) {
        return (int) Math.round(w * Math.max(0, Math.min(1, frac)));
    }
}
