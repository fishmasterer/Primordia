package dev.primordia.neoforge.client.ui;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The Tidepool UI kit: palette and drawing helpers over the sprites in
 * {@code textures/gui/sprites/tidepool/} (made by tools/art/make_ui.py). Panels and buttons are nine-slice sprites;
 * bars are a sprite trough with a flat fill and a one-pixel sheen.
 */
public final class Tidepool {
    private Tidepool() {}

    public static final int TEXT = 0xFFEDE3C8;
    public static final int MUTED = 0xFF8FA6A3;
    public static final int FAINT = 0xFF5E7774;
    public static final int SAND = 0xFFE9C46A;
    public static final int DNA = 0xFF5CE1CF;
    public static final int HEALTH = 0xFFE76F51;
    public static final int GOOD = 0xFF7FD99A;
    public static final int SOCIAL = 0xFFE59BD8;
    public static final int RAPPORT = 0xFFF4A261;

    public static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tidepool/" + name);
    }

    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("panel"), x, y, w, h);
    }

    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("card"), x, y, w, h);
    }

    /** A 9×9 stat icon (health, speed, attack, armour, senses, jump, dna, complexity, parts, level). */
    public static void icon(GuiGraphics g, String name, int x, int y) {
        g.blitSprite(sprite("icon_" + name), x, y, 9, 9);
    }

    /** A 16×16 ability glyph (ability_lunge, stance_social, rapport, pack...). */
    public static void glyph(GuiGraphics g, String name, int x, int y) {
        g.blitSprite(sprite(name), x, y, 16, 16);
    }

    /** A bar {@code w} wide and 5 tall, filled to {@code frac} in {@code colour}. */
    public static void bar(GuiGraphics g, int x, int y, int w, double frac, int colour) {
        g.blitSprite(sprite("bar"), x, y, w, 5);
        int fw = (int) Math.round((w - 2) * Math.max(0, Math.min(1, frac)));
        if (fw <= 0) return;
        g.fill(x + 1, y + 1, x + 1 + fw, y + 4, colour);
        g.fill(x + 1, y + 1, x + 1 + fw, y + 2, lighten(colour));
        g.fill(x + fw, y + 1, x + 1 + fw, y + 4, darken(colour));
    }

    /** A rounded label chip; returns its width. */
    public static int chip(GuiGraphics g, Font font, int x, int y, String text, int colour) {
        int w = font.width(text) + 8;
        g.blitSprite(sprite("chip"), x, y, w, 12);
        g.drawString(font, text, x + 4, y + 2, colour, false);
        return w;
    }

    /**
     * An 18×18 ability slot with its glyph, its key in the corner and a cooldown that drains from the top.
     * {@code cooldown} is the part of the wait still left, 0 when ready.
     */
    public static void slot(GuiGraphics g, Font font, int x, int y, String glyph, String key, double cooldown, boolean usable) {
        boolean ready = usable && cooldown <= 0;
        g.blitSprite(sprite(ready ? "slot_ready" : "slot"), x, y, 18, 18);
        glyph(g, glyph, x + 1, y + 1);
        if (!usable) g.fill(x + 1, y + 1, x + 17, y + 17, 0xA0101A1C);
        else if (cooldown > 0) {
            int h = (int) Math.ceil(16 * Math.min(1, cooldown));
            g.fill(x + 1, y + 17 - h, x + 17, y + 17, 0xB0101A1C);
        }
        if (key != null && !key.isEmpty()) {
            String k = key.length() > 2 ? key.substring(0, 1) : key;
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, k, x + 18 - font.width(k), y + 11, ready ? TEXT : MUTED, true);
            g.pose().popPose();
        }
    }

    public static int lighten(int argb) {
        return mix(argb, 0xFFFFFFFF, 0.3);
    }

    public static int darken(int argb) {
        return mix(argb, 0xFF000000, 0.35);
    }

    static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gr = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (a & 0xFF000000) | r << 16 | gr << 8 | bl;
    }
}
