package dev.primordia.neoforge.client.ui;

import dev.primordia.core.stage.Stage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * A menu skin: which sprite family to draw ({@code <prefix>_panel}, {@code _card}, {@code _button} and so on) and the
 * colours that read well on it. Like Spore, each stage has one kit (tools/art/make_ui_kits.py), and every kit shares
 * one frame grammar: outline, cut corners, a top-left bevel, the same gold primary button and a ring for selection.
 *
 * <p>{@link #STONE} is the ornate sea-stone and gold used by the HUD and anything without a theme of its own. The Nest
 * and the title screen keep their own bespoke skins.
 *
 * @param prefix     sprite family; empty for the stone kit
 * @param text       body text on the panel
 * @param muted      secondary text on the panel
 * @param head       headings and the selected accent
 * @param dna        DNA counts
 * @param trough     bar outline
 * @param troughFill bar background
 * @param title      text on a primary button
 * @param cardText   text on a card or a normal button
 * @param cardMuted  secondary text on a card
 * @param rule       hairlines under headings
 * @param plate      text on the title plate
 * @param cardHead   headings on a card, and a tooltip's first line
 */
public record Theme(String prefix, int text, int muted, int head, int dna, int trough, int troughFill,
                    int title, int cardText, int cardMuted, int rule, int plate, int cardHead) {

    public static final Theme STONE = new Theme("", Tidepool.TEXT, Tidepool.MUTED, Tidepool.SAND, Tidepool.DNA,
            Tidepool.INK, Tidepool.TRACK, 0xFF2A2214, Tidepool.TEXT, Tidepool.MUTED, 0xFF8C6A2A, 0xFF2A2214, Tidepool.SAND);

    /** Tide Pool and Creature stages: sea-slate with a gold hairline, raised slate cards. */
    public static final Theme CREATURE = new Theme("creature", 0xFFF1EBDD, 0xFF9FB3B0, 0xFFE9C46A, 0xFF5CE1CF,
            0xFF0B1316, 0xFF13201F, 0xFF2A2214, 0xFFF1EBDD, 0xFF9FB3B0, 0xFF3E5C61, 0xFFF1EBDD, 0xFFE9C46A);
    /** Tribe stage: smoked wood, carved lighter-wood cards, a painted teal and red band, a red ochre plate. */
    public static final Theme TRIBE = new Theme("tribe", 0xFFF3E2C2, 0xFFB89A74, 0xFFE9C46A, 0xFF5CE1CF,
            0xFF1A0E08, 0xFF24150A, 0xFF2A2214, 0xFFF3E2C2, 0xFFC2A27E, 0xFF8E6440, 0xFFF6E2B8, 0xFFE9C46A);
    /** Civilization stage: dressed sandstone, cream cards, a brass rule, a navy civic plate. */
    public static final Theme CIV = new Theme("civ", 0xFF2E261A, 0xFF6E604A, 0xFF2D4A7A, 0xFF1F8A7C,
            0xFF2A2216, 0xFFCFC2A2, 0xFF2A2214, 0xFF2E261A, 0xFF6E604A, 0xFF9C8A66, 0xFFF3E2C2, 0xFF2D4A7A);
    /** Voyage stage: blueprint glass with a cyan dashed rule. */
    public static final Theme VOYAGE = new Theme("voyage", 0xFFEAF3FC, 0xFF9CC0E4, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF06101E, 0xFF0A223E, 0xFF2A2214, 0xFFEAF3FC, 0xFF9CC0E4, 0xFF3F6E9E, 0xFFEAF3FC, 0xFFF2C14E);

    /** The Vehicle Workshop in the Civilization stage: nailed oak boards and parchment cards (tools/art/make_ui_workshop.py). */
    public static final Theme WORKSHOP = new Theme("workshop", 0xFFF3E2C2, 0xFFCBAB86, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF150C06, 0xFF2A190D, 0xFF2A2214, 0xFF2E1D11, 0xFF6B5033, 0xFF8A6038, 0xFFF3E2C2, 0xFF8A3218);

    /** The smaller buttons under the Workshop's tabs: dark wood, and parchment for the one that is open. No panel or card of their own. */
    public static final Theme WORKSHOP_CHIP = new Theme("workshop_chip", 0xFFF3E2C2, 0xFFCBAB86, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF150C06, 0xFF2A190D, 0xFF2E1D11, 0xFFF3E2C2, 0xFF97805F, 0xFF8A6038, 0xFFF3E2C2, 0xFFF2C14E);

    /** Nest: a woven straw rim round a night hollow, eggshell cards, straw gold for what is picked (tools/art/make_ui_nest.py). */
    public static final Theme NEST = new Theme("nest", 0xFFF4EBD6, 0xFF8FA6AB, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF091216, 0xFF24404B, 0xFF3A2606, 0xFF2B2118, 0xFF7B6A55, 0xFFD3C4A0, 0xFF3A2606, 0xFF4A2616);
    /** Button faces on the Nest's night panel: the one ember button (Evolve) and the quiet dark ones. No panel or card of their own. */
    public static final Theme NEST_EMBER = new Theme("nest_ember", 0xFFF4EBD6, 0xFF8FA6AB, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF091216, 0xFF24404B, 0xFF2B1206, 0xFF2B1206, 0xFF9A7F70, 0xFFD3C4A0, 0xFF2B1206, 0xFFF2C14E);
    public static final Theme NEST_NIGHT = new Theme("nest_night", 0xFFF4EBD6, 0xFF8FA6AB, 0xFFF2C14E, 0xFF7FE3D4,
            0xFF091216, 0xFF24404B, 0xFFF4EBD6, 0xFFF4EBD6, 0xFF6F878C, 0xFF2E4C58, 0xFFF4EBD6, 0xFFF2C14E);
    /** Title screen: cream cards with a dark brown rim and maroon lettering, a gold face for Singleplayer. */
    public static final Theme TITLE = new Theme("title", 0xFFF4EAD0, 0xFFC9B892, 0xFFE0B030, 0xFF7FE3D4,
            0xFF2A1A0E, 0xFF3A2A1A, 0xFF6E1F24, 0xFF6E1F24, 0xFF8A7A62, 0xFFC9A36A, 0xFF6E1F24, 0xFFE0B030);

    /** The menu kit for a stage (core Stage ids); the creature kit for anything earlier or unknown. */
    public static Theme forStage(String stage) {
        return switch (stage) {
            case Stage.TRIBE -> TRIBE;
            case Stage.CIVILIZATION -> CIV;
            case Stage.VOYAGE -> VOYAGE;
            default -> CREATURE;
        };
    }

    /** The sprite name for a part of this skin, e.g. {@code part("card")} → {@code "pool_card"}. */
    public String part(String part) {
        return prefix.isEmpty() ? part : prefix + "_" + part;
    }

    private void blit(GuiGraphics g, String part, int x, int y, int w, int h) {
        g.blitSprite(Tidepool.sprite(part(part)), x, y, w, h);
    }

    public void panel(GuiGraphics g, int x, int y, int w, int h) { blit(g, "panel", x, y, w, h); }

    public void panel(GuiGraphics g, Tidepool.Rect r) { panel(g, r.x(), r.y(), r.w(), r.h()); }

    public void card(GuiGraphics g, int x, int y, int w, int h) { blit(g, "card", x, y, w, h); }

    public void cardSelected(GuiGraphics g, int x, int y, int w, int h) { blit(g, "card_selected", x, y, w, h); }

    public void tab(GuiGraphics g, int x, int y, int w, int h, boolean selected) {
        blit(g, selected ? "tab_selected" : "tab", x, y, w, h);
    }

    /**
     * A button face. {@code state}: 0 normal, 1 hover, 2 pressed, 3 disabled. The stone kit has its own pressed
     * sprite; the skins reuse hover.
     */
    public void button(GuiGraphics g, int x, int y, int w, int h, int state, boolean primary) {
        String s = switch (state) {
            case 3 -> "button_disabled";
            case 1, 2 -> primary ? "button_primary_hover" : (state == 2 && prefix.isEmpty() ? "button_pressed" : "button_hover");
            default -> primary ? "button_primary" : "button";
        };
        blit(g, s, x, y, w, h);
    }

    /** Headings on a card: this skin's heading colour, or a dark one where that is too pale for its cards. */
    public int cardHead() {
        return cardHead;
    }

    /** What is good, on a card: darker on parchment than on a dark one. */
    public int cardGood() {
        return this == WORKSHOP ? 0xFF2F6B2A : Tidepool.GOOD;
    }

    /** Text colour for a button label. */
    public int buttonText(boolean primary, boolean active) {
        return !active ? cardMuted : primary ? title : cardText;
    }

    /**
     * A title plate centred on {@code cx}, with the name in the title font. {@code y} is the panel's top edge: the
     * plate straddles it. The stone kit uses its gilded banner.
     */
    public void titlePlate(GuiGraphics g, Font font, String name, int cx, int y) {
        Component c = Tidepool.title(name);
        int tw = font.width(c);
        if (prefix.isEmpty()) {
            int w = Math.max(tw + 40, 90);
            Tidepool.banner(g, cx - w / 2, y - 9, w, 22);
            Tidepool.glowTitle(g, font, name, cx - tw / 2, y + 1, Tidepool.GILT, Tidepool.GILT_SHADOW);
            return;
        }
        int w = tw + 24;
        blit(g, "plate", cx - w / 2, y - 7, w, 19);
        g.drawString(font, c, cx - tw / 2, y - 1, plate, false);
    }

    /** A heading in the title font with a hairline running to {@code x + w}. */
    public void heading(GuiGraphics g, Font font, String s, int x, int y, int w) {
        Component c = Tidepool.title(s);
        int tw = font.width(c);
        g.drawString(font, c, x, y, head, false);
        if (w > tw + 8) g.fill(x + tw + 5, y + 4, x + w, y + 5, rule);
    }

    /** A thin bar on this theme's trough, with an optional green/red preview delta. */
    public void bar(GuiGraphics g, int x, int y, int w, double frac, int colour, double delta) {
        g.fill(x, y, x + w, y + 5, trough);
        g.fill(x + 1, y + 1, x + w - 1, y + 4, troughFill);
        int inner = w - 2;
        double a = Math.max(0, Math.min(1, Math.min(frac, frac + delta)));
        double b = Math.max(0, Math.min(1, Math.max(frac, frac + delta)));
        int fa = (int) Math.round(inner * a), fb = (int) Math.round(inner * b);
        if (fa > 0) {
            g.fill(x + 1, y + 1, x + 1 + fa, y + 4, colour);
            g.fill(x + 1, y + 1, x + 1 + fa, y + 2, Tidepool.lighten(colour));
        }
        if (fb > fa) g.fill(x + 1 + fa, y + 1, x + 1 + fb, y + 4, delta > 0 ? 0xFF4FA25E : 0xFFC24F35);
    }

    public void bar(GuiGraphics g, int x, int y, int w, double frac, int colour) { bar(g, x, y, w, frac, colour, 0); }

    /** A small label chip on a card face; returns its width. */
    public int chip(GuiGraphics g, Font font, int x, int y, String s, int colour) {
        int w = font.width(s) + 8;
        blit(g, "card", x, y, w, 12);
        g.drawString(font, s, x + 4, y + 2, colour, false);
        return w;
    }

    /** A tooltip on this theme's card: first line in the heading colour, '+'/'-' lines in good/bad. */
    public void tooltip(GuiGraphics g, Font font, java.util.List<String> lines, int mx, int my, int sw, int sh) {
        if (prefix.isEmpty()) { Tidepool.tooltip(g, font, lines, mx, my, sw, sh); return; }
        if (lines.isEmpty()) return;
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        w += 12;
        int h = lines.size() * 10 + 8;
        int x = mx + 10, y = my - 4;
        if (x + w > sw - 2) x = mx - 10 - w;
        if (y + h > sh - 2) y = sh - 2 - h;
        x = Math.max(2, x);
        y = Math.max(2, y);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        blit(g, "card", x, y, w, h);
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            int c = i == 0 ? cardHead() : l.startsWith("+") ? 0xFF4FA25E : l.startsWith("-") ? 0xFFC24F35 : cardText;
            g.drawString(font, l, x + 6, y + 5 + i * 10, c, false);
        }
        g.pose().popPose();
    }
}
