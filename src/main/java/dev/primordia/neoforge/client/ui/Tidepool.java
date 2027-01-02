package dev.primordia.neoforge.client.ui;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Tidepool UI kit: palette, layout constants and drawing helpers over the sprites in
 * {@code textures/gui/sprites/tidepool/} (made by tools/art/make_ui.py and make_ui_ornate.py). Screens and HUD
 * layers draw only through this class so they all look the same. See docs/ui-kit.md for the guide.
 *
 * <p>Everything sits on whole GUI pixels. Text uses Primordia's own fonts: {@link #font()} (the rounded body face)
 * for everything, and {@link #title} (the chunky title face) for titles and headings. Menus pick a {@link Theme}. Panels, cards, buttons and gauges are
 * nine-slice sprites; medallions, slots and badges are fixed-size sprites.
 */
public final class Tidepool {
    private Tidepool() {}

    // ---- palette (ARGB) --------------------------------------------------------------------------------------
    /** Body text: warm off-white. */
    public static final int TEXT = 0xFFF1EBDD;
    /** Labels and hints. */
    public static final int MUTED = 0xFF9FB3B0;
    /** Disabled text, empty states. */
    public static final int FAINT = 0xFF5E7774;
    /** Headings, the selected item, hover. */
    public static final int SAND = 0xFFE9C46A;
    /** Bright gilt: titles on banners, numbers inside badges. */
    public static final int GILT = 0xFFFFE7A3;
    public static final int GILT_SHADOW = 0xFF5A4014;
    /** DNA amounts and anything bought with DNA. */
    public static final int DNA = 0xFF5CE1CF;
    public static final int DNA_LIGHT = 0xFFB4F5EC;
    public static final int DNA_GLOW = 0xFF1B7F73;
    public static final int GOOD = 0xFF7BD389;
    public static final int BAD = 0xFFE5646B;
    public static final int BAD_LIGHT = 0xFFF08A80;
    public static final int INK = 0xFF070D10;
    public static final int TRACK = 0xFF0B1719;

    // Stats: one colour each, the same on every screen.
    public static final int HEALTH = 0xFFE76F51;
    public static final int SPEED = 0xFFA7D65A;
    public static final int ATTACK = 0xFFF4A261;
    public static final int ARMOUR = 0xFF9AA8BD;
    public static final int SENSES = 0xFFB79CEB;
    public static final int JUMP = 0xFF6EC5E9;

    // Stances and the social route.
    public static final int COMBAT = 0xFFE76F51;
    public static final int SOCIAL = 0xFF7BD389;
    public static final int RAPPORT = 0xFF7BD389;

    // ---- layout (GUI pixels) ---------------------------------------------------------------------------------
    public static final int PAD = 8, GAP = 4, SECTION = 8, BUTTON_H = 20, ROW = 12;
    /** Largest centred frame; bigger GUI spaces get more margin, not wider screens. */
    public static final int MAX_W = 400, MAX_H = 230;
    /** Fixed sprite sizes. */
    public static final int MEDALLION = 24, SLOT = 22, BADGE = 24, GAUGE_H = 7;

    public static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tidepool/" + name);
    }

    /** A rectangle in GUI pixels. */
    public record Rect(int x, int y, int w, int h) {
        public int right() { return x + w; }
        public int bottom() { return y + h; }
        public int cx() { return x + w / 2; }
        public boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    /** A centred frame of at most w x h (capped at {@link #MAX_W} x {@link #MAX_H} and the screen). */
    public static Rect frame(int screenW, int screenH, int w, int h) {
        w = Math.min(Math.min(w, MAX_W), screenW - 4);
        h = Math.min(Math.min(h, MAX_H), screenH - 4);
        return new Rect((screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    // ---- frames ------------------------------------------------------------------------------------------------

    /** Dims and vignettes everything behind a framed screen. Call first in render, instead of the blurred background. */
    public static void scrim(GuiGraphics g, int w, int h) {
        // blitSprite draws without blending, so the scrim's see-through middle came out opaque and every menu
        // blacked out the world (0.16.0 playtest). With blending it is a vignette, darker only at the edges.
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.blitSprite(sprite("scrim"), 0, 0, w, h);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** The main panel: sea-stone, gilded trim, rivets in the corners (min 16 x 16). */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("panel"), x, y, w, h);
    }

    public static void panel(GuiGraphics g, Rect r) { panel(g, r.x, r.y, r.w, r.h); }

    /** A raised card inside a panel (sections, list rows). */
    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("card"), x, y, w, h);
    }

    /** A card with the gilt selection edge. */
    public static void cardSelected(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("card_selected"), x, y, w, h);
    }

    /** A lighter stone plate for the HUD: no trim or rivets, so it stays quiet over the world. */
    public static void hudPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("hud_panel"), x, y, w, h);
    }

    /**
     * A HUD plate in a stage's skin (tools/art/make_ui_contexts.py): {@code ""} the sea-stone plate (creature stage),
     * {@code "pool"} wet rock and water, {@code "camp"} laced hide (tribe), {@code "town"} timber and iron.
     */
    public static void hudPanel(GuiGraphics g, String skin, int x, int y, int w, int h) {
        g.blitSprite(sprite(skin.isEmpty() ? "hud_panel" : skin + "_hud"), x, y, w, h);
    }

    /** The combat ember rim, laid over a HUD plate of the same size while there is fighting to show. */
    public static void hudAlert(GuiGraphics g, int x, int y, int w, int h) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.blitSprite(sprite("alert_hud"), x, y, w, h);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /** A title banner with scroll ends (min 34 x 18); the plate is the middle w - 20. */
    public static void banner(GuiGraphics g, int x, int y, int w, int h) {
        g.blitSprite(sprite("banner"), x, y, w, h);
    }

    /** A gilded rule across a panel. */
    public static void divider(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, 0xFF8C6A2A);
        g.fill(x, y + 1, x + w, y + 2, SAND);
        g.fill(x, y + 2, x + w, y + 3, INK);
        gem(g, "sand", x + w / 2 - 3, y - 2);
    }

    // ---- text --------------------------------------------------------------------------------------------------

    // ---- fonts -------------------------------------------------------------------------------------------------

    /** The chunky title face (assets/primordia/font/title.json). */
    public static final ResourceLocation TITLE_FONT = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "title");
    /** The rounded body face (assets/primordia/font/body.json); falls back to vanilla for missing characters. */
    public static final ResourceLocation BODY_FONT = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "body");
    private static Font bodyFont;

    /**
     * A Font whose default face is Primordia's body face, so plain {@code drawString} calls and widgets use it.
     * Screens set {@code this.font = Tidepool.font()} in init. Other styled fonts (the title face) pass through.
     */
    public static Font font() {
        if (bodyFont == null) {
            Font base = Minecraft.getInstance().font;
            bodyFont = new Font(rl -> base.getFontSet(Style.DEFAULT_FONT.equals(rl) ? BODY_FONT : rl), false);
        }
        return bodyFont;
    }

    /**
     * Translated UI text: {@code tr("nest.evolve")} reads {@code primordia.ui.nest.evolve} from the lang file, with
     * {@code %s} arguments filled in. All visible UI text goes through here so it can be translated. {@code [money]}
     * becomes the money's name, which stands in the lang file once.
     */
    public static String tr(String key, Object... args) {
        // A Component among the words would be written out as code.
        for (int i = 0; i < args.length; i++) if (args[i] instanceof Component c) (args = args.clone())[i] = c.getString();
        return named(net.minecraft.client.resources.language.I18n.get("primordia.ui." + key, args));
    }

    /** Text with the money's name in place of {@code [money]}. */
    public static String named(String s) {
        return s.contains("[money]") ? s.replace("[money]", net.minecraft.client.resources.language.I18n.get("primordia.ui.money.name")) : s;
    }

    /** An amount of money in words, as "64 credits". */
    public static String money(int n) {
        return tr("money.amount", number(n), tr("money.name"));
    }

    /** Text in the title face. Its caps sit 2px above the body caps and share their baseline. */
    public static Component title(String s) {
        return Component.literal(s).withStyle(st -> st.withFont(TITLE_FONT));
    }

    /** A title-face line with a soft glow, as on the stone banner. */
    public static void glowTitle(GuiGraphics g, Font font, String s, int x, int y, int colour, int glow) {
        Component c = title(s);
        int halo = (glow & 0x00FFFFFF) | 0x90000000;
        g.drawString(font, c, x - 1, y, halo, false);
        g.drawString(font, c, x + 1, y, halo, false);
        g.drawString(font, c, x, y - 1, halo, false);
        g.drawString(font, c, x, y + 1, halo, false);
        g.drawString(font, c, x + 1, y + 1, INK, false);
        g.drawString(font, c, x, y, colour, false);
    }

    /** A heading: sand, no shadow (on panels). */
    public static void heading(GuiGraphics g, Font font, String s, int x, int y) {
        g.drawString(font, title(s), x, y, SAND, false);
    }

    /** A title with a soft outline glow: gilt on banners, DNA light on DNA counts. */
    public static void glowText(GuiGraphics g, Font font, String s, int x, int y, int colour, int glow) {
        int halo = (glow & 0x00FFFFFF) | 0x90000000;
        g.drawString(font, s, x - 1, y, halo, false);
        g.drawString(font, s, x + 1, y, halo, false);
        g.drawString(font, s, x, y - 1, halo, false);
        g.drawString(font, s, x, y + 1, halo, false);
        g.drawString(font, s, x + 1, y + 1, INK, false);
        g.drawString(font, s, x, y, colour, false);
    }

    public static void right(GuiGraphics g, Font font, String s, int right, int y, int colour, boolean shadow) {
        g.drawString(font, s, right - font.width(s), y, colour, shadow);
    }

    public static void centred(GuiGraphics g, Font font, String s, int cx, int y, int colour, boolean shadow) {
        g.drawString(font, s, cx - font.width(s) / 2, y, colour, shadow);
    }

    /** Cuts a string to fit {@code width}, adding an ellipsis. */
    public static String fit(Font font, String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width - font.width("…"))) + "…";
    }

    /** {@link #fit} for a line drawn in the title face ({@link #title}), which is wider than the body face. */
    public static String fitTitle(Font font, String s, int width) {
        if (font.width(title(s)) <= width) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) { // the longest prefix that fits with the ellipsis
            int mid = (lo + hi + 1) / 2;
            if (font.width(title(s.substring(0, mid) + "...")) <= width) lo = mid;
            else hi = mid - 1;
        }
        return s.substring(0, lo).stripTrailing() + "..."; // three dots: the title face has no ellipsis glyph
    }

    /** 1240 → "1,240". */
    public static String number(int n) {
        return String.format(Locale.ROOT, "%,d", n);
    }

    /** An amount short enough for a small space: "12,400", then "124k" and "1.2M". */
    public static String brief(long n) {
        if (n < 100_000) return String.format(Locale.ROOT, "%,d", n);
        if (n < 1_000_000) return n / 1_000 + "k";
        return String.format(Locale.ROOT, "%.1fM", Math.floor(n / 100_000.0) / 10);
    }

    // ---- icons -------------------------------------------------------------------------------------------------

    /** The palette's button click (cohesion step 10), for buttons and links drawn by hand. */
    public static void click() {
        net.minecraft.client.Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                dev.primordia.neoforge.sound.PrimordiaSounds.UI_CLICK.get(), 1f));
    }

    /** A 9x9 icon: stats (health, speed, attack, armour, senses, jump), dna, complexity, parts, level, diet_*, order_*, lock, downed, miss, miss_empty. */
    public static void icon(GuiGraphics g, String name, int x, int y) {
        g.blitSprite(sprite("icon_" + name), x, y, 9, 9);
    }

    /** A 16x16 glyph: ability_*, display_*, stance_combat, stance_social, nest_*, team, pack, rapport. */
    public static void glyph(GuiGraphics g, String name, int x, int y) {
        g.blitSprite(sprite(name), x, y, 16, 16);
    }

    /** A 16x16 glyph drawn at 32x32 for the big action cards. */
    public static void glyphLarge(GuiGraphics g, String name, int x, int y) {
        g.blitSprite(sprite(name), x, y, 32, 32);
    }

    /** A 7x7 cut gem: "dna", "sand" or "coral". */
    public static void gem(GuiGraphics g, String colour, int x, int y) {
        g.blitSprite(sprite("gem_" + colour), x, y, 7, 7);
    }

    // ---- bars --------------------------------------------------------------------------------------------------

    /** A compact 5 px bar for 9 px rows (stat lists): trough sprite, flat fill with a sheen. */
    public static void bar(GuiGraphics g, int x, int y, int w, double frac, int colour) {
        bar(g, x, y, w, frac, colour, 0);
    }

    /**
     * The one relationship bar (docs/glossary.md, "Relationship meters"): a -100..100 meter drawn as its five bands,
     * Hostile to Allied, cold to warm, with a notch where the value sits. Species standing and rival tribe and city
     * relation all use it, so the player learns one bar.
     */
    public static void relationBar(GuiGraphics g, int x, int y, int w, int value) {
        g.blitSprite(sprite("bar"), x, y, w, 5);
        int inner = w - 2;
        var bands = dev.primordia.core.social.Reputation.Band.values();
        int span = dev.primordia.core.social.Reputation.MAX - dev.primordia.core.social.Reputation.MIN;
        var here = dev.primordia.core.social.Reputation.band(value);
        for (int i = 0; i < bands.length; i++) {
            int from = bands[i].floor() - dev.primordia.core.social.Reputation.MIN;
            int to = i + 1 < bands.length ? bands[i + 1].floor() - dev.primordia.core.social.Reputation.MIN : span;
            int a = x + 1 + inner * from / span, b = x + 1 + inner * to / span;
            // The band you are in is bright; the rest are dimmed so the notch reads at a glance.
            int c = bands[i] == here ? bands[i].colour : (bands[i].colour & 0x00FFFFFF) | 0x70000000;
            g.fill(a, y + 1, b, y + 4, c);
        }
        int at = x + 1 + (int) Math.round(inner * (Mth.clamp(value, -100, 100) + 100) / (double) span);
        g.fill(at - 1, y - 1, at + 1, y + 6, 0xFFF1EBDD);
    }

    /** The band name for a -100..100 meter, in the band's colour (see {@link #relationBar}). */
    public static String bandName(int value) {
        return tr("journal.band." + dev.primordia.core.social.Reputation.band(value).name().toLowerCase(Locale.ROOT));
    }

    /** A compact bar with a live change: a Good sliver past the fill, or a Bad sliver cut from it. */
    public static void bar(GuiGraphics g, int x, int y, int w, double frac, int colour, double delta) {
        g.blitSprite(sprite("bar"), x, y, w, 5);
        int inner = w - 2;
        double a = Mth.clamp(Math.min(frac, frac + delta), 0, 1), b = Mth.clamp(Math.max(frac, frac + delta), 0, 1);
        int fa = (int) Math.round(inner * a), fb = (int) Math.round(inner * b);
        if (fa > 0) {
            g.fill(x + 1, y + 1, x + 1 + fa, y + 4, colour);
            g.fill(x + 1, y + 1, x + 1 + fa, y + 2, lighten(colour));
            g.fill(x + fa, y + 1, x + 1 + fa, y + 4, darken(colour));
        }
        if (fb > fa) g.fill(x + 1 + fa, y + 1, x + 1 + fb, y + 4, delta > 0 ? GOOD : BAD);
    }

    /**
     * The ornate 7 px gauge: gilded end caps, a bevelled fill (light top, dark bottom, bright leading edge) and
     * {@code ticks} tick marks. The fill area is x + 4 .. x + w - 4.
     */
    public static void gauge(GuiGraphics g, int x, int y, int w, double frac, int colour, int ticks) {
        g.blitSprite(sprite("gauge"), x, y, w, GAUGE_H);
        int inner = w - 8, x0 = x + 4;
        gaugeFill(g, x0, y, (int) Math.round(inner * Mth.clamp(frac, 0, 1)), colour);
        gaugeTicks(g, x0, y, inner, ticks);
    }

    /**
     * The gauge drawn from an animated value (see {@link HudAnim}): it eases to new values, trails what was just
     * gained or lost, and glows on a milestone.
     */
    public static void gauge(GuiGraphics g, int x, int y, int w, dev.primordia.core.anim.Eased e, int colour, int ticks) {
        g.blitSprite(sprite("gauge"), x, y, w, GAUGE_H);
        int inner = w - 8, x0 = x + 4;
        int shown = HudAnim.px(inner, e.shown()), trail = HudAnim.px(inner, e.trail());
        if (trail > shown) g.fill(x0 + shown, y + 1, x0 + trail, y + 6, HudAnim.trailColour(e, colour));
        gaugeFill(g, x0, y, shown, colour);
        gaugeTicks(g, x0, y, inner, ticks);
        HudAnim.glowOver(g, x0, y + 1, Math.max(shown, 1), 5, e);
    }

    private static void gaugeFill(GuiGraphics g, int x0, int y, int fw, int colour) {
        if (fw <= 0) return;
        g.fill(x0, y + 1, x0 + fw, y + 2, mix(colour, 0xFFFFFFFF, 0.5));
        g.fill(x0, y + 2, x0 + fw, y + 4, colour);
        g.fill(x0, y + 4, x0 + fw, y + 5, mix(colour, 0xFF000000, 0.18));
        g.fill(x0, y + 5, x0 + fw, y + 6, mix(colour, 0xFF000000, 0.4));
        g.fill(x0 + fw - 1, y + 1, x0 + fw, y + 6, mix(colour, 0xFFFFFFFF, 0.7));
    }

    private static void gaugeTicks(GuiGraphics g, int x0, int y, int inner, int ticks) {
        for (int i = 1; i < ticks; i++) {
            int tx = x0 + inner * i / ticks;
            g.fill(tx, y + 1, tx + 1, y + 6, 0x50000000);
        }
    }

    /** A rounded label chip; returns its width. */
    public static int chip(GuiGraphics g, Font font, int x, int y, String text, int colour) {
        int w = font.width(text) + 8;
        g.blitSprite(sprite("chip"), x, y, w, 12);
        g.drawString(font, text, x + 4, y + 2, colour, false);
        return w;
    }

    // ---- medallions, badges and slots --------------------------------------------------------------------------

    /** The back of a 24x24 round medallion. Draw the contents at (x + 4, y + 4, 16x16), then {@link #medallionRim}. */
    public static void medallion(GuiGraphics g, int x, int y, boolean downed) {
        g.blitSprite(sprite(downed ? "medallion_downed" : "medallion"), x, y, MEDALLION, MEDALLION);
    }

    /** The gilded ring, drawn over a portrait so it shows through a round window. Sits above 3D content. */
    public static void medallionRim(GuiGraphics g, int x, int y, boolean downed) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 350);
        g.blitSprite(sprite(downed ? "medallion_rim_downed" : "medallion_rim"), x, y, MEDALLION, MEDALLION);
        g.pose().popPose();
    }

    /** The 24x24 level badge with a progress ring (clockwise from 12 o'clock) and the number in gilt. */
    public static void levelBadge(GuiGraphics g, Font font, int x, int y, int level, double frac) {
        g.blitSprite(sprite("badge"), x, y, BADGE, BADGE);
        if (frac >= 0) ring(g, x + 12, y + 12, 11, 8, frac, DNA, TRACK); // below 0: no ring (a bar beside it shows it)
        String s = String.valueOf(level);
        g.drawString(font, s, x + 12 - font.width(s) / 2 + 1, y + 8, GILT, true);
    }

    /**
     * A 22x22 carved ability slot with its glyph. {@code cooldown} is the part of the wait left (0 = ready) and
     * clears clockwise; a ready, usable slot glows in {@code tint}. Unusable slots are dimmed with a lock.
     */
    public static void slot(GuiGraphics g, Font font, int x, int y, String glyph, String key, double cooldown, boolean usable, int tint) {
        boolean ready = usable && cooldown <= 0;
        if (ready) tinted(g, sprite("slot_glow"), x - 3, y - 3, SLOT + 6, SLOT + 6, tint);
        g.blitSprite(sprite("slot"), x, y, SLOT, SLOT);
        if (glyph != null) {
            if (!usable) g.setColor(0.55f, 0.6f, 0.6f, 0.6f);
            glyph(g, glyph, x + 3, y + 3);
            g.setColor(1, 1, 1, 1);
        }
        if (usable && cooldown > 0) sweep(g, x + 3, y + 3, 16, Math.min(1, cooldown), 0xB0070D10);
        if (!usable) icon(g, "lock", x + 12, y + 1);
        if (key != null && !key.isEmpty()) {
            String k = key.length() > 2 ? key.substring(0, 1) : key;
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.drawString(font, k, x + 21 - font.width(k), y + 13, ready ? TEXT : MUTED, true);
            g.pose().popPose();
        }
    }

    /** A slot with the sand ready glow (screens; the HUD passes its stance tint). */
    public static void slot(GuiGraphics g, Font font, int x, int y, String glyph, String key, double cooldown, boolean usable) {
        slot(g, font, x, y, glyph, key, cooldown, usable, SAND);
    }

    /** Any sprite drawn with a colour multiplier (e.g. the white slot glow tinted by stance). */
    public static void tinted(GuiGraphics g, ResourceLocation sprite, int x, int y, int w, int h, int argb) {
        g.setColor(((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f, (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f);
        g.blitSprite(sprite, x, y, w, h);
        g.setColor(1, 1, 1, 1);
    }

    // ---- sweeps and rings --------------------------------------------------------------------------------------

    private static final Map<Integer, float[]> ANGLES = new HashMap<>();

    /** Clockwise turn from 12 o'clock, 0..1, of a vector in screen space (+y down). */
    static float angle(double dx, double dy) {
        double t = Math.atan2(dx, -dy) / (Math.PI * 2);
        return (float) (t < 0 ? t + 1 : t);
    }

    private static float[] angles(int size) {
        return ANGLES.computeIfAbsent(size, s -> {
            float[] a = new float[s * s];
            for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) a[y * s + x] = angle(x + 0.5 - s / 2.0, y + 0.5 - s / 2.0);
            return a;
        });
    }

    /**
     * A clockwise cooldown sweep: covers the last {@code frac} of the turn so the cover shrinks back toward 12
     * o'clock as the wait runs out. Drawn as row spans, at most two fills per row.
     */
    public static void sweep(GuiGraphics g, int x, int y, int size, double frac, int argb) {
        if (frac <= 0) return;
        if (frac >= 1) { g.fill(x, y, x + size, y + size, argb); return; }
        float[] a = angles(size);
        float from = (float) (1 - frac);
        for (int row = 0; row < size; row++) {
            int start = -1;
            for (int col = 0; col <= size; col++) {
                boolean on = col < size && a[row * size + col] >= from;
                if (on && start < 0) start = col;
                if (!on && start >= 0) {
                    g.fill(x + start, y + row, x + col, y + row + 1, argb);
                    start = -1;
                }
            }
        }
    }

    /** A progress ring on (cx, cy): pixels with radius in [rIn, rOut) fill clockwise from 12 o'clock. */
    public static void ring(GuiGraphics g, int cx, int cy, int rOut, int rIn, double frac, int on, int off) {
        for (int dy = -rOut; dy < rOut; dy++) {
            int start = -1;
            boolean startOn = false;
            for (int dx = -rOut; dx <= rOut; dx++) {
                double d = Math.hypot(dx + 0.5, dy + 0.5);
                boolean in = dx < rOut && d >= rIn && d < rOut;
                boolean lit = in && angle(dx + 0.5, dy + 0.5) < frac;
                if (start >= 0 && (!in || lit != startOn)) {
                    g.fill(cx + start, cy + dy, cx + dx, cy + dy + 1, startOn ? on : off);
                    start = -1;
                }
                if (in && start < 0) { start = dx; startOn = lit; }
            }
        }
    }

    // ---- tooltip -----------------------------------------------------------------------------------------------

    /**
     * A Tidepool tooltip at the mouse: the first line is the name in sand; lines starting with '+' or '-' are
     * shown in Good or Bad. Kept on screen.
     */
    public static void tooltip(GuiGraphics g, Font font, List<String> lines, int mx, int my, int screenW, int screenH) {
        if (lines.isEmpty() || dev.primordia.neoforge.client.Touch.quiet()) return;
        int w = 0;
        for (String l : lines) w = Math.max(w, font.width(l));
        w += 14;
        int h = lines.size() * 10 + 10;
        int x = mx + 10, y = my - 4;
        if (x + w > screenW - 2) x = mx - 10 - w;
        if (y + h > screenH - 2) y = screenH - 2 - h;
        x = Math.max(2, x);
        y = Math.max(2, y);
        if (dev.primordia.neoforge.client.Touch.on()) {
            int[] at = dev.primordia.neoforge.client.Touch.clear(mx, my, w, h, screenW, screenH);
            x = at[0];
            y = at[1];
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.blitSprite(sprite("tooltip"), x, y, w, h);
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            int c = i == 0 ? SAND : l.startsWith("+") ? GOOD : l.startsWith("-") ? BAD : TEXT;
            g.drawString(font, l, x + 7, y + 6 + i * 10, c, false);
        }
        g.pose().popPose();
    }

    // ---- colour ------------------------------------------------------------------------------------------------

    public static int lighten(int argb) {
        return mix(argb, 0xFFFFFFFF, 0.3);
    }

    public static int darken(int argb) {
        return mix(argb, 0xFF000000, 0.35);
    }

    public static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gr = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return (a & 0xFF000000) | r << 16 | gr << 8 | bl;
    }
}
