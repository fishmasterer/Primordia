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

    private Fine(GuiGraphics g, double unit) {
        this.g = g;
        this.unit = unit;
        w = g.guiWidth() / unit;
        h = g.guiHeight() / unit;
    }

    /** GUI pixels to a fine one at a GUI scale. */
    static double unit(double scale) {
        // On a phone thin letters are as large as all others, even if a dot of the art then covers no whole pixels.
        if (scale > 2 && dev.primordia.neoforge.client.Touch.on()) return 1;
        return 2 * Math.max(1, Math.floor(scale / 2)) / scale;
    }

    public static Fine open(GuiGraphics g) { return open(g, unit(Minecraft.getInstance().getWindow().getGuiScale())); }

    /** The same with units of a page's own size. */
    public static Fine open(GuiGraphics g, double unit) {
        Fine f = new Fine(g, unit);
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
        int all = wide * 2 + 2, to = dots(share, wide);
        run("bar" + dots + "_" + colour, x, y, all, dots + 4, 0, to);
        run("bar" + dots + "_" + rest, x, y, all, dots + 4, to, all);
    }

    /** Dots: how long the DNA strand's sprites are, which lie end to end, and how high. */
    private static final int STRAND = 60, STRAND_H = 15;

    /**
     * The dots {@code from} to {@code to} of a DNA strand: {@code kind} "on", "off" or "glow". {@code turn} is how many dots
     * it has wound on.
     */
    public void strand(String kind, double x, double y, int from, int to, int turn) {
        x = snap(x);
        y = snap(y);
        for (int at = from; at < to; ) {
            int u = Math.floorMod(at + turn, STRAND), n = Math.min(STRAND - u, to - at);
            piece("strand_" + kind, x + at / 2.0, y, STRAND, STRAND_H, u, n);
            at += n;
        }
    }

    /** A bar with a gold bit after its share, up to {@code more}: what it would be. */
    public void grown(int dots, double x, double y, int wide, String colour, double share, double more) {
        int all = wide * 2 + 2, to = dots(share, wide), then = Math.max(to, dots(more, wide));
        run("bar" + dots + "_" + colour, x, y, all, dots + 4, 0, to);
        run("bar" + dots + "_" + GOLD, x, y, all, dots + 4, to, then);
        run("bar" + dots + "_" + OFF, x, y, all, dots + 4, then, all);
    }

    private static int dots(double share, int wide) {
        int all = wide * 2 + 2;
        return share <= 0 ? 0 : share >= 1 ? all : Math.clamp(Math.round(share * wide * 2) + 1, 2, all - 2);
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

    /** A plain disc. */
    public void disc(double cx, double cy, double r, int colour) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        var pose = g.pose().last().pose();
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLE_FAN, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        b.addVertex(pose, (float) cx, (float) cy, 0).setColor(colour);
        for (int i = 0; i <= 40; i++) {
            double a = -2 * Math.PI * i / 40;
            b.addVertex(pose, (float) (cx + Math.cos(a) * r), (float) (cy + Math.sin(a) * r), 0).setColor(colour);
        }
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** A plain ring: {@code r} to its outer side. */
    public void ring(double cx, double cy, double r, double thick, int colour) {
        shape(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLE_STRIP, (b, pose) -> {
            for (int i = 0; i <= 48; i++) {
                double a = -2 * Math.PI * i / 48, c = Math.cos(a), s = Math.sin(a);
                b.addVertex(pose, (float) (cx + c * (r - thick)), (float) (cy + s * (r - thick)), 0).setColor(colour);
                b.addVertex(pose, (float) (cx + c * r), (float) (cy + s * r), 0).setColor(colour);
            }
        });
    }

    /** An arrow's head that points along {@code way}, in radians from the right, clockwise. */
    public void tip(double cx, double cy, double way, double size, int colour) {
        shape(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES, (b, pose) -> {
            for (double[] p : new double[][] {{1, 0}, {-0.7, -0.95}, {-0.7, 0.95}}) {
                double x = p[0] * size, y = p[1] * size, c = Math.cos(way), s = Math.sin(way);
                b.addVertex(pose, (float) (cx + x * c - y * s), (float) (cy + x * s + y * c), 0).setColor(colour);
            }
        });
    }

    private void shape(com.mojang.blaze3d.vertex.VertexFormat.Mode mode, java.util.function.BiConsumer<com.mojang.blaze3d.vertex.BufferBuilder, org.joml.Matrix4f> corners) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(mode, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        corners.accept(b, g.pose().last().pose());
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.buildOrThrow());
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

    /** The same frame round a picture of any size, in fine pixels: its corners as they are, and its sides as long as it takes. */
    public void frame(String kind, double x, double y, double wide, double high) {
        x = snap(x) - 1;
        y = snap(y) - 1;
        int all = FRAME * 2 + 4, tall = FRAME * 2 + 6, w = (int) Math.round(wide * 2) + 4, h = (int) Math.round(high * 2) + 6, in = 8;
        for (int dy = 0; dy < h; ) {
            int v = dy < in ? dy : dy >= h - in ? tall - (h - dy) : in, down = dy < in ? in - dy : dy >= h - in ? h - dy : Math.min(tall - 2 * in, h - in - dy);
            for (int dx = 0; dx < w; ) {
                int u = dx < in ? dx : dx >= w - in ? all - (w - dx) : in, on = dx < in ? in - dx : dx >= w - in ? w - dx : Math.min(all - 2 * in, w - in - dx);
                // The middle of the frame is empty.
                if (dy < in || dy >= h - in || dx < in || dx >= w - in) part(kind.isEmpty() ? "square" : "square_" + kind, x + dx / 2.0, y + dy / 2.0, all, tall, u, v, on, down);
                dx += on;
            }
            dy += down;
        }
    }

    private void part(String name, double x, double y, int wide, int high, int u, int v, int across, int down) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.5f, 0.5f, 1);
        RenderSystem.enableBlend();
        g.blitSprite(ResourceLocation.fromNamespaceAndPath("primordia", "tidepool/fine/" + name), wide, high, u, v, 0, 0, across, down);
        g.pose().popPose();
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
        if (dev.primordia.neoforge.client.Touch.noKey(letter)) return 0;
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
        if (dev.primordia.neoforge.client.Touch.noKey(letter)) return 0;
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

    /** A soft shade with no edges behind words: from nothing at its left to full at its right, or ({@code both}) full in the middle only. */
    public void fade(double x, double y, double wide, double high, int argb, boolean both) {
        double side = both ? wide * 0.3 : wide * 0.5, solid = wide - (both ? 2 : 1) * side;
        int none = argb & 0xFFFFFF;
        // Its first and last rows are lighter, so that it doesn't end in a line.
        double[][] rows = {{0, 0.5, 0.35}, {0.5, 0.5, 0.7}, {1, high - 2, 1}, {high - 1, 0.5, 0.7}, {high - 0.5, 0.5, 0.35}};
        for (double[] r : rows) {
            int c = (int) ((argb >>> 24) * r[2]) << 24 | none;
            across(x, y + r[0], side, r[1], none, c);
            across(x + side, y + r[0], solid, r[1], c, c);
            if (both) across(x + side + solid, y + r[0], side, r[1], c, none);
        }
    }

    private void across(double x, double y, double wide, double high, int from, int to) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        var pose = g.pose().last().pose();
        var b = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        float x0 = (float) x, x1 = (float) (x + wide), y0 = (float) y, y1 = (float) (y + high);
        b.addVertex(pose, x0, y0, 0).setColor(from);
        b.addVertex(pose, x0, y1, 0).setColor(from);
        b.addVertex(pose, x1, y1, 0).setColor(to);
        b.addVertex(pose, x1, y0, 0).setColor(to);
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** Dark words on something light, with no line round them. {@code align} as in {@link #say}. */
    public void ink(Component text, double x, double y, double align) {
        Font font = Tidepool.font();
        g.setColor(1, 1, 1, 1);
        text(font, text, Math.round(x - font.width(text) * align), y, Math.round(alpha * 255) << 24 | 0x33200F);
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
