package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The thin style (docs/ui-kit.md, "The thin style"): small art at two dots to a GUI pixel, thin bars with rounded ends, round face rings and
 * outlined text with no panel behind it. Its sprites are in {@code tidepool/fine/}, made by tools/art/make_ui_fine.py.
 *
 * <pre>try (Fine f = Fine.open(g)) { f.bar(9, x, y, 108, Fine.YOU, share); }</pre>
 *
 * <p>Between {@link #open} and {@link #close} everything is in fine pixels, {@link #w} by {@link #h} of them on the screen. One is a GUI pixel at an
 * even GUI scale. At an odd one it is a little less, so that each dot of the art still covers whole pixels of the screen.
 */
public final class Fine implements AutoCloseable {
    /** The colours a bar comes in. */
    public static final String US = "us", THEM = "them", YOU = "you", GOLD = "gold", OFF = "off";
    /** How wide a {@link #medal} is, its horns not counted. */
    public static final int MEDAL = 17;
    public static final int NEWS = 0xFFFFE29A, US_TEXT = 0xFFCFE8FF, THEM_TEXT = 0xFFFFD2BD;
    private static final int LINE = 0x140D0B;
    /** Dots: how long a bar's sprite is with its edges, and how much of each end isn't flat. */
    private static final int BAR = 66, CAP = 4;
    private static final double[][] ROUND = {{-0.5, 0}, {0.5, 0}, {0, -0.5}, {0, 0.5}, {0.5, 0.5}, {-0.5, 0.5}, {0, 1}, {0.5, 1}};

    public final GuiGraphics g;
    /** The size of the screen, in fine pixels. */
    public final double w, h;
    /** GUI pixels to a fine one. */
    public final double unit;
    private float alpha = 1;

    private Fine(GuiGraphics g) {
        this.g = g;
        unit = unit(Minecraft.getInstance().getWindow().getGuiScale());
        w = g.guiWidth() / unit;
        h = g.guiHeight() / unit;
    }

    /** GUI pixels to a fine one at a GUI scale. */
    static double unit(double scale) {
        return 2 * Math.max(1, Math.floor(scale / 2)) / scale;
    }

    public static Fine open(GuiGraphics g) {
        Fine f = new Fine(g);
        g.pose().pushPose();
        g.pose().scale((float) f.unit, (float) f.unit, 1);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        return f;
    }

    @Override
    public void close() {
        alpha(1);
        RenderSystem.disableBlend();
        g.pose().popPose();
    }

    /** How solid what is drawn next is, 0 to 1. */
    public void alpha(double a) {
        alpha = (float) Math.clamp(a, 0, 1);
        g.setColor(1, 1, 1, alpha);
    }

    private static double snap(double v) {
        return Math.round(v * 2) / 2.0;
    }

    /** A sprite of {@code tidepool/fine/}, so many dots large. */
    public void sprite(String name, double x, double y, int dotsWide, int dotsHigh) {
        piece(name, snap(x), snap(y), dotsWide, dotsHigh, 0, dotsWide);
    }

    private void piece(String name, double x, double y, int wide, int high, int from, int dots) {
        if (dots <= 0) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.5f, 0.5f, 1);
        RenderSystem.enableBlend(); // text drawn before turns it off
        g.blitSprite(ResourceLocation.fromNamespaceAndPath("primordia", "tidepool/fine/" + name), wide, high, from, 0, 0, 0, dots, high);
        g.pose().popPose();
    }

    /** A bar {@code wide} fine pixels long and {@code dots} dots high (3, 4, 6 or 9), filled up to {@code share}; empty from there. */
    public void bar(int dots, double x, double y, int wide, String colour, double share) {
        bar(dots, x, y, wide, colour, share, OFF);
    }

    /** The same with the rest in another colour. */
    public void bar(int dots, double x, double y, int wide, String colour, double share, String rest) {
        int all = wide * 2 + 2, to = share <= 0 ? 0 : share >= 1 ? all : Math.clamp(Math.round(share * wide * 2) + 1, 2, all - 2);
        run("bar" + dots + "_" + colour, x, y, all, dots + 4, 0, to);
        run("bar" + dots + "_" + rest, x, y, all, dots + 4, to, all);
    }

    /** The dots {@code from} to {@code to} of a bar {@code all} long: its ends, and its flat middle as often as it takes. */
    private void run(String name, double x, double y, int all, int high, int from, int to) {
        x = snap(x);
        y = snap(y);
        for (int at = from; at < to; ) {
            int u, n;
            if (at < CAP) {
                u = at;
                n = CAP - at;
            } else if (at >= all - CAP) {
                u = BAR - (all - at);
                n = all - at;
            } else {
                u = CAP;
                n = Math.min(BAR - 2 * CAP, all - CAP - at);
            }
            n = Math.min(n, to - at);
            piece(name, x + at / 2.0, y, BAR, high, u, n);
            at += n;
        }
    }

    /** A face in its round ring, {@link #MEDAL} wide; theirs has horns, which stand up over {@code y}. */
    public void medal(FaceStills.Who who, double x, double y, boolean theirs) {
        x = snap(x);
        y = snap(y);
        face(who, x + 1.5, y + 1.5, MEDAL - 1, theirs);
        if (theirs) sprite("ring_them", x, y - 2.5, 38, 45);
        else sprite("ring_us", x, y, 38, 40);
    }

    /** A round picture of somebody, looking right or left. */
    public void face(FaceStills.Who who, double x, double y, double size, boolean left) {
        FaceStills.disc(g, who, x, y, size, (int) Math.round(size * unit * Minecraft.getInstance().getWindow().getGuiScale()), left);
        g.setColor(1, 1, 1, alpha);
        RenderSystem.enableBlend();
    }

    /** How wide a square {@link #frame} is, and the heights of a {@link #plaque} and a {@link #key}. */
    public static final int FRAME = 21, PLAQUE_H = 14, KEY_H = 11;

    /** The mouse, or anything else in GUI pixels, in fine ones on the screen that is open. */
    public static double from(double gui) {
        return gui / unit(Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** A thin square frame, {@link #FRAME} wide: {@code kind} "" or "hot", "on" for the chosen one, "room" for an empty place. */
    public void frame(String kind, double x, double y) {
        sprite(kind.isEmpty() ? "square" : "square_" + kind, x - 1, y - 1, FRAME * 2 + 4, FRAME * 2 + 6);
    }

    /** A face filling a square {@link #frame}. */
    public void framed(FaceStills.Who who, String kind, double x, double y) {
        x = snap(x);
        y = snap(y);
        FaceStills.square(g, who, x + 1, y + 1, FRAME - 2, (int) Math.round((FRAME - 2) * unit * Minecraft.getInstance().getWindow().getGuiScale()));
        g.setColor(1, 1, 1, alpha);
        frame(kind, x, y);
    }

    /** The bone button's face: {@code kind} "", "hot" or "off". */
    public void plaque(String kind, double x, double y, int wide) {
        int all = wide * 2;
        run(kind.isEmpty() ? "plaque" : "plaque_" + kind, x, y, all, PLAQUE_H * 2 + 4, 0, all);
    }

    /** A key of the keyboard with its letter, gold while {@code on}, {@link #KEY_H} high. Returns its width. */
    public int key(String letter, double x, double y, boolean on) {
        int wide = keyWide(letter);
        run(on ? "key_on" : "key", x, y, wide * 2 + 2, KEY_H * 2 + 4, 0, wide * 2 + 2);
        g.setColor(1, 1, 1, 1);
        Font font = Tidepool.font();
        text(font, Component.literal(letter), Math.round(x + 0.5 + (wide - font.width(letter)) / 2.0), y + 1.5, Math.round(alpha * 255) << 24 | 0x33200F);
        g.setColor(1, 1, 1, alpha);
        return wide;
    }

    /** How wide the key of a letter is. */
    public static int keyWide(String letter) {
        return Math.max(10, Tidepool.font().width(letter) + 5);
    }

    /** The bone line round a picture, which it lies just outside of. */
    public void rim(double x, double y, double wide, double high) {
        double[][] rings = {{2, 0xFF000000 | LINE}, {1.5, 0xFFFFFAEA}, {1, 0xFFC8B18A}, {0.5, 0xFF000000 | LINE}};
        for (double[] r : rings) {
            double o = r[0], w = wide + 2 * o, h = high + 2 * o;
            int c = (int) (long) r[1], foot = o == 1.5 ? 0xFF8D765A : c;
            box(x - o, y - o, w, 0.5, c);
            box(x - o, y - o, 0.5, h, c);
            box(x - o, y + high + o - 0.5, w, 0.5, foot);
            box(x + wide + o - 0.5, y - o, 0.5, h, foot);
        }
    }

    /** A shade over the part of the screen words stand on, darkest at the left ({@code down} false) or at the bottom. */
    public void shade(double x, double y, double wide, double high, int argb, boolean down) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        if (down) g.fillGradient(0, 0, (int) Math.ceil(wide), (int) Math.ceil(high), argb & 0xFFFFFF, argb);
        else { // the same, turned a quarter
            g.pose().translate(0, high, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-90));
            g.fillGradient(0, 0, (int) Math.ceil(high), (int) Math.ceil(wide), argb, argb & 0xFFFFFF);
        }
        g.pose().popPose();
    }

    /** A soft dark patch, deepest in its middle, for words over the world to stand on. */
    public void patch(double x, double y, double wide, double high, int argb) {
        var to = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        var pose = g.pose().last().pose();
        int sides = 48, rings = 6, a = argb >>> 24;
        for (int r = 0; r < rings; r++) {
            double in = r / (double) rings, out = (r + 1) / (double) rings;
            int c = fade(a, in) << 24 | argb & 0xFFFFFF, d = fade(a, out) << 24 | argb & 0xFFFFFF;
            for (int i = 0; i < sides; i++) {
                double p = -2 * Math.PI * i / sides, q = -2 * Math.PI * (i + 1) / sides;
                double[][] at = {{in, p}, {out, p}, {out, q}, {in, q}};
                for (int k = 0; k < 4; k++)
                    to.addVertex(pose, (float) (x + Math.cos(at[k][1]) * at[k][0] * wide), (float) (y + Math.sin(at[k][1]) * at[k][0] * high), 0).setColor(k == 0 || k == 3 ? c : d);
            }
        }
        g.flush();
    }

    /** Nearly even in the middle, and nothing at the edge. */
    private static int fade(int alpha, double out) {
        double k = 1 - out * out;
        return (int) Math.round(alpha * k * k);
    }

    /** Dark words on the bone button's face, their middle at {@code x}. */
    public void chosen(Component text, double x, double y) {
        Font font = Tidepool.font();
        int wide = font.width(text) + 14;
        double left = Math.round(x - wide / 2.0);
        plaque("hot", left, y, wide);
        g.setColor(1, 1, 1, 1);
        text(font, text, left + 7.5, y + 3, 0xFF33200F);
        g.setColor(1, 1, 1, alpha);
    }

    /** A row of small round pips, {@code lit} of {@code of} in a colour. Returns its width. */
    public double pips(int lit, int of, String colour, double x, double y) {
        for (int i = 0; i < of; i++) sprite("pip_" + (i < lit ? colour : OFF), x + i * 5, y, 8, 10);
        return of * 5;
    }

    /** A bone line under a chosen word. */
    public void rule(double x, double y, double wide) {
        box(x - 0.5, y - 0.5, wide + 1, 2, 0xFF000000 | LINE);
        box(x, y, wide, 0.5, 0xFFFFFAEA);
        box(x, y + 0.5, wide, 0.5, 0xFFC8B18A);
    }

    /** A plain box, to half a fine pixel. */
    public void box(double x, double y, double wide, double high, int argb) {
        g.pose().pushPose();
        g.pose().scale(0.5f, 0.5f, 1);
        int x0 = (int) Math.round(x * 2), y0 = (int) Math.round(y * 2);
        g.fill(x0, y0, x0 + (int) Math.round(wide * 2), y0 + (int) Math.round(high * 2), argb);
        g.pose().popPose();
    }

    /** One of the kit's 9x9 icons, a little smaller where that keeps its dots whole. */
    public void icon(String name, double x, double y) {
        double dot = unit * Minecraft.getInstance().getWindow().getGuiScale() * 0.75;
        float k = Math.abs(dot - Math.round(dot)) < 0.01 ? 0.75f : 1;
        g.pose().pushPose();
        g.pose().translate(snap(x) + (k == 1 ? -1 : 0), snap(y) + (k == 1 ? -1 : 0), 0);
        g.pose().scale(k, k, 1);
        RenderSystem.enableBlend();
        Tidepool.icon(g, name, 0, 0);
        g.pose().popPose();
    }

    /** Text with a thin dark line round it. {@code align}: 0 starts at x, 0.5 has its middle there, 1 ends there. */
    public void say(Component text, double x, double y, int colour, double align) {
        int a = Math.round(alpha * 255);
        if (a < 8) return;
        Font font = Tidepool.font();
        double left = Math.round(x - font.width(text) * align);
        g.setColor(1, 1, 1, 1); // the text carries its own
        for (double[] o : ROUND) text(font, text, left + o[0], y + o[1], a << 24 | LINE);
        text(font, text, left, y, a << 24 | colour & 0xFFFFFF);
        g.setColor(1, 1, 1, alpha);
    }

    private void text(Font font, Component text, double x, double y, int argb) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.drawString(font, text, 0, 0, argb, false);
        g.pose().popPose();
    }
}
