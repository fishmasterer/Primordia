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
 * even GUI scale. At an odd one it is a little more, so that each dot of the art still covers whole pixels of the screen.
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
        return 2 * Math.max(1, Math.floor(scale / 2 + 0.5)) / scale;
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

    /** A bar {@code wide} fine pixels long and {@code dots} dots high (3, 4 or 9), filled up to {@code share}; empty from there. */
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
