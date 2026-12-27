package dev.primordia.neoforge.client;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TotemActionPayload;
import java.util.ArrayList;
import java.util.function.IntConsumer;
import java.util.List;

/**
 * The frame every Nest tab shares (Nest system design, mockups v4): the straw-rimmed night panel, the title plate, the
 * tabs and the home marker, plus the small pieces the tabs draw with: eggshell cards, dark wells, dashed straw
 * outlines, role medals and the level eggs. The tabs and the marker stay put when the tab changes.
 */
public final class NestFrame {
    private NestFrame() {}

    static final Theme T = Theme.NEST;
    static final int W = 400, H = 230;
    /** Where a tab's content starts, below the frame's top. */
    static final int TOP = 38;
    /** In a town the frame is the Town Hall's, so nothing jumps between tabs, and the content starts under its two rows. */
    private static final int TOWN_H = 226;
    /** How much shorter the content is in a town: each tab gives this up somewhere. */
    static final int TOWN_CUT = 19;
    static final int CARD_TITLE = 0xFF4A2616, RUST = 0xFFB83248, GOOD = 0xFF3E7A34, HEALTH = 0xFFD0553F, FAINT = 0xFF56707A,
            MOSS = 0xFF7BB661, BERRY = 0xFFE0566E, ALERT_TEXT = 0xFFF4B6C0, SOFT = 0xFFB9CBCD;
    static final int TAB_NEST = 0, TAB_WORK = 1, TAB_CREATURES = 2, TAB_STORES = 3, TAB_NESTS = 4;
    /** The Totem's own tabs, in the order {@link TotemScreen} numbers them. */
    static final int TAB_TRIBE = 5, TAB_MEMBERS = 6, TAB_JOBS = 7, TAB_HUTS = 8, TAB_RIVALS = 9;
    private static final String[] TAB_KEY = {"nest.tab.nest", "nest.tab.work", "nest.tab.creatures", "nest.tab.stores", "nest.tab.nests",
            "tribe.tab.tribe", "tribe.tab.members", "tribe.tab.roles", "tribe.tab.huts", "tribe.tab.rivals"};
    private static final int[] TAB_ACTION = {NestActionPayload.BACK, NestActionPayload.WORK, NestActionPayload.CREATURES,
            NestActionPayload.STORES, NestActionPayload.NESTS};
    /** At a camp the Totem and its Nest share one row, the same on all nine. Its work is the Totem's Jobs, and its stores are the Totem's. */
    private static final int[] TABS = {TAB_NEST, TAB_WORK, TAB_CREATURES, TAB_STORES, TAB_NESTS}, CAMP_TABS = {TAB_TRIBE, TAB_MEMBERS, TAB_JOBS, TAB_HUTS, TAB_RIVALS,
            TAB_NEST, TAB_CREATURES, TAB_STORES, TAB_NESTS};
    /**
     * The open screen is a camp's: the Nest has grown into a founded Totem's foot, so the frame wears the Totem's carved
     * wood and the Totem's row of tabs. Set by the screen as it opens.
     */
    static boolean camp;

    /** The skin for the frame, title plate and tabs: the town's from its Hall, the Totem's at a camp. */
    static Theme frameTheme() {
        return town() ? TownTabs.T : camp ? Theme.TRIBE : T;
    }

    /** The skin of what stands in the frame: the Nest's eggshell cards on dark, or the town's own on its pale stone. */
    static Theme skin() {
        return town() ? TownTabs.T : T;
    }

    /** A Nest button face, or the town's in a town. */
    static Theme face(Theme nest) {
        return town() ? TownTabs.T : nest;
    }

    // Colours of what is written on the panel itself, for the dark frames and for the town's pale one.

    static int soft() {
        return town() ? TownTabs.T.muted() : SOFT;
    }

    static int faint() {
        return town() ? 0xFF8C7D61 : FAINT;
    }

    static int alertText() {
        return town() ? RUST : ALERT_TEXT;
    }

    static int cardTitle() {
        return town() ? TownTabs.T.cardHead() : CARD_TITLE;
    }

    /** The empty part of a bar or pips on the panel. */
    static int trough() {
        return town() ? 0xFFB5A684 : 0xFF24404B;
    }

    /** Opened from a Town Hall's tab: the town's frame, tabs and pages. */
    static boolean town() {
        return camp && TownTabs.on();
    }

    /** A Nest tab's page in the town's row. */
    private static String townKey(int tab) {
        return switch (tab) {
            case TAB_CREATURES -> dev.primordia.neoforge.civ.HallDoors.CREATURES;
            case TAB_STORES -> dev.primordia.neoforge.civ.HallDoors.ITEMS;
            case TAB_NESTS -> dev.primordia.neoforge.civ.HallDoors.NESTS;
            default -> dev.primordia.neoforge.civ.HallDoors.NEST;
        };
    }

    /** The camp's tabs as buttons, or the way back to the town's sheet for a page opened from it; none for a Nest of your own, whose tabs are drawn. */
    static List<TidepoolButton> buttons(Font font, Tidepool.Rect f, int selected, BlockPos nest) {
        return town() ? List.of(TownTabs.back(f.x() + 12, f.y()))
                : camp ? campButtons(font, f, selected, t -> go(t, nest)) : List.of();
    }

    /** The one row the Totem and its Nest share. Each tab is as wide as its name, sharing what is left of the row. */
    static List<TidepoolButton> campButtons(Font font, Tidepool.Rect f, int selected, IntConsumer go) {
        int names = 0, n = CAMP_TABS.length, x = f.x() + 12;
        for (int t : CAMP_TABS) names += font.width(tabName(t));
        int pad = Math.max(2, Math.min(14, (f.w() - 24 - names - (n - 1) * 2) / n));
        List<TidepoolButton> out = new ArrayList<>();
        for (int t : CAMP_TABS) {
            int w = font.width(tabName(t)) + pad;
            var b = TidepoolButton.of(Component.literal(tabName(t)), z -> go.accept(t), x, f.y() + 18, w, 15).theme(Theme.TRIBE);
            b.active = t != selected;
            out.add(b);
            x += w + 2;
        }
        return out;
    }

    /** Opens another of the tabs. */
    static void go(int tab, BlockPos nest) {
        if (tab >= TAB_TRIBE) {
            asked = tab;
            askedAt = net.minecraft.Util.getMillis();
            PacketDistributor.sendToServer(new NestActionPayload(nest, NestActionPayload.TRIBE));
        } else if (camp && tab == TAB_STORES) {
            totem = nest.above();
            PacketDistributor.sendToServer(new TotemActionPayload(totem, TotemActionPayload.STORES, ""));
        } else PacketDistributor.sendToServer(new NestActionPayload(nest, TAB_ACTION[tab]));
    }

    /** The Totem whose stores were asked for last: their container isn't told where it stands. */
    static BlockPos totem;
    /** The Totem's tab asked for from one of the Nest's, and when. An old one is forgotten, as the Totem may have said no. */
    private static int asked = -1;
    private static long askedAt;

    /** The Totem's tab to open on, once; -1 when none was asked for. */
    static int takeAsked() {
        int a = net.minecraft.Util.getMillis() - askedAt < 3000 ? asked : -1;
        asked = -1;
        return a;
    }

    /** Where a tab's content starts, below the frame's top. */
    static int top() {
        return town() ? TownTabs.TOP : TOP;
    }

    static int[] tabs() {
        return camp ? CAMP_TABS : TABS;
    }

    /** The Make Home button's place, top right. */
    static final int MAKE_HOME_W = 60, MAKE_HOME_H = 16;

    static Tidepool.Rect frame(int screenW, int screenH) {
        return Tidepool.frame(screenW, screenH, W, town() ? TOWN_H : H);
    }

    static String title(String owner) {
        String kind = camp ? "" : switch (look()) {
            case LAND -> "";
            case REEF -> ".reef";
            case DEN -> ".den";
        };
        return owner.isEmpty() ? Tidepool.tr("nest.title_none" + kind) : Tidepool.tr("nest.title" + kind, owner);
    }

    /** The Nest whose screens are open. */
    private static BlockPos open = BlockPos.ZERO;

    static void at(BlockPos nest) { open = nest; }

    private static dev.primordia.neoforge.entity.NestBlock.Look look() {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level != null && level.getBlockState(open) instanceof net.minecraft.world.level.block.state.BlockState s && s.hasProperty(dev.primordia.neoforge.entity.NestBlock.LOOK)
                ? s.getValue(dev.primordia.neoforge.entity.NestBlock.LOOK) : dev.primordia.neoforge.entity.NestBlock.Look.LAND;
    }

    static String tabName(int tab) {
        return Tidepool.tr(TAB_KEY[tab]);
    }

    private static Tidepool.Rect tab(Font font, Tidepool.Rect f, int tab) {
        int x = f.x() + 10;
        for (int t : tabs()) {
            if (t == tab) break;
            x += font.width(tabName(t)) + 14 + 2;
        }
        return new Tidepool.Rect(x, f.y() + 18, font.width(tabName(tab)) + 14, 15);
    }

    /** Opens the tab under the mouse, if there is one other than {@code selected}. True if a tab was clicked. */
    static boolean clickTab(Font font, Tidepool.Rect f, double mx, double my, int selected, BlockPos nest) {
        if (camp) return false; // a town's tabs and a camp's are buttons
        for (int t : tabs()) {
            if (t == selected || !tab(font, f, t).contains(mx, my)) continue;
            Tidepool.click();
            go(t, nest);
            return true;
        }
        return false;
    }

    static Tidepool.Rect makeHome(Tidepool.Rect f) {
        if (town()) return new Tidepool.Rect(f.right() - 12 - MAKE_HOME_W, f.y() + TownTabs.ROW_Y, MAKE_HOME_W, TownTabs.ROW_H); // beside the pages
        // The camp's row is full, so there it is beside the title.
        return new Tidepool.Rect(f.right() - 10 - MAKE_HOME_W, f.y() + (camp ? 1 : 17), MAKE_HOME_W, MAKE_HOME_H);
    }

    /** What Make Home does, under the mouse: the same words on every tab. */
    static void makeHomeTip(GuiGraphics g, Font font, int mouseX, int mouseY, int width, int height) {
        skin().tooltip(g, font, List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2")), mouseX, mouseY, width, height);
    }

    /** The panel, title plate, tabs and (on your home) the home marker. The Make Home button is a widget. */
    static void draw(GuiGraphics g, Font font, Tidepool.Rect f, String owner, int selected, boolean home, int mouseX, int mouseY) {
        Theme F = frameTheme();
        shadow(g, f.x() + 1, f.y() + 1, f.w(), f.h());
        F.panel(g, f);
        F.titlePlate(g, font, Tidepool.fitTitle(font, town() ? TownTabs.pageLabel(townKey(selected)) : title(owner), 150), f.cx(), f.y() + (town() ? 4 : 3));
        for (int t : camp ? new int[0] : tabs()) {
            Tidepool.Rect r = tab(font, f, t);
            boolean on = t == selected, lit = on || r.contains(mouseX, mouseY);
            F.tab(g, r.x(), r.y(), r.w(), r.h(), lit);
            Tidepool.centred(g, font, tabName(t), r.cx(), r.y() + 4, lit ? F.cardText() : SOFT, false);
        }
        if (home) {
            String s = Tidepool.tr("nest.is_home");
            int x = f.right() - 12 - font.width(s), y = f.y() + (town() ? TownTabs.ROW_Y : camp ? 1 : 17);
            Tidepool.glyph(g, "nest_home", x - 19, y);
            g.drawString(font, s, x, y + 5, F.head(), false);
        }
    }

    // ---- pieces --------------------------------------------------------------------------------------------------

    private static void sprite(GuiGraphics g, String part, int x, int y, int w, int h) {
        g.blitSprite(Tidepool.sprite("nest_" + part), x, y, w, h);
    }

    /** The soft shadow under a card or button, down and to the right. */
    static void shadow(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + w, y + 3, x + w + 1, y + h + 1, 0x5A000000);
        g.fill(x + 3, y + h, x + w, y + h + 2, 0x5A000000);
    }

    static void shadow(GuiGraphics g, net.minecraft.client.gui.components.AbstractWidget b) {
        if (b.visible) shadow(g, b.getX(), b.getY(), b.getWidth(), b.getHeight());
    }

    /** An eggshell card. */
    static void card(GuiGraphics g, int x, int y, int w, int h, boolean selected) {
        shadow(g, x, y, w, h);
        if (selected) skin().cardSelected(g, x, y, w, h);
        else skin().card(g, x, y, w, h);
    }

    /** A dark hollow: an empty place, or a reading on the night panel. */
    static void well(GuiGraphics g, int x, int y, int w, int h, boolean alert) {
        if (town()) {
            pressed(g, x, y, w, h, alert ? 0xFFB4705E : 0xFFA8986F, alert ? 0xFFE9C9B4 : 0xFFD2C5A4);
            return;
        }
        sprite(g, alert ? "well_alert" : "well", x, y, w, h);
    }

    /** A raised slate on the night panel: a list row or a small cell. */
    static void slate(GuiGraphics g, int x, int y, int w, int h, boolean selected, boolean dim) {
        if (town()) {
            if (dim) pressed(g, x, y, w, h, 0xFFA8986F, 0xFFDDD1B4);
            else if (selected) TownTabs.T.cardSelected(g, x, y, w, h);
            else TownTabs.T.card(g, x, y, w, h);
            return;
        }
        sprite(g, selected ? "slate_selected" : dim ? "slate_dim" : "slate", x, y, w, h);
    }

    /** A hollow in the town's pale stone, with cut corners like its cards. */
    private static void pressed(GuiGraphics g, int x, int y, int w, int h, int edge, int fill) {
        g.fill(x + 1, y, x + w - 1, y + h, edge);
        g.fill(x, y + 1, x + w, y + h - 1, edge);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    /** A role's mark on a round badge of its colour, 15x15. */
    static void medal(GuiGraphics g, String role, int x, int y, boolean dim) {
        sprite(g, "medal_" + role + (dim ? "_dim" : ""), x, y, 15, 15);
    }

    /** The small sunken frame a portrait sits in on a card. */
    static void portraitWell(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, 0xFFBFA982);
        g.fill(x, y + 1, x + w, y + h - 1, 0xFFBFA982);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFE3D5B6);
    }

    /** A dotted hairline. */
    static void rule(GuiGraphics g, int x, int y, int w, boolean onCard) {
        for (int i = x; i < x + w; i += 3) g.fill(i, y, Math.min(i + 2, x + w), y + 1, onCard || town() ? skin().rule() : 0xFF2E4C58);
    }

    /** A heading in the title face, a dotted hairline, and a note at the right end. */
    static void heading(GuiGraphics g, Font font, String s, String note, int x, int y, int w) {
        Component c = Tidepool.title(s);
        g.drawString(font, c, x, y, skin().head(), false);
        int nx = x + w - font.width(note);
        if (!note.isEmpty()) g.drawString(font, note, nx, y, skin().muted(), false);
        int from = x + font.width(c) + 5, to = note.isEmpty() ? x + w : nx - 5;
        if (to > from) rule(g, from, y + 4, to - from, false);
    }

    /** A dashed straw outline: a place the picked creature can go. */
    static void dashed(GuiGraphics g, int x, int y, int w, int h, int col) {
        for (int i = x + 1; i < x + w - 1; i += 4) {
            g.fill(i, y, Math.min(i + 2, x + w - 1), y + 1, col);
            g.fill(i, y + h - 1, Math.min(i + 2, x + w - 1), y + h, col);
        }
        for (int j = y + 1; j < y + h - 1; j += 4) {
            g.fill(x, j, x + 1, Math.min(j + 2, y + h - 1), col);
            g.fill(x + w - 1, j, x + w, Math.min(j + 2, y + h - 1), col);
        }
    }

    /** A filled ellipse in the box x0..x1, y0..y1 (inclusive), drawn a row at a time. */
    static void ellipse(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        double cx = (x0 + x1 + 1) / 2.0, cy = (y0 + y1 + 1) / 2.0, rx = (x1 - x0 + 1) / 2.0, ry = (y1 - y0 + 1) / 2.0;
        for (int y = y0; y <= y1; y++) {
            double t = (y + 0.5 - cy) / ry;
            int half = (int) Math.round(rx * Math.sqrt(Math.max(0, 1 - t * t)));
            g.fill((int) Math.round(cx - half), y, (int) Math.round(cx + half), y + 1, col);
        }
    }

    /** The five level eggs on a card, 7x9 each and 9 apart: gold when the level is reached, pale when not. 43 wide. */
    static void eggs(GuiGraphics g, int level, int x, int y) {
        for (int k = 0; k < NestLevels.MAX; k++) {
            int ex = x + k * 9;
            boolean on = k < level;
            ellipse(g, ex, y, ex + 6, y + 8, on ? 0xFF7A5527 : 0xFFBFA982);
            ellipse(g, ex + 1, y + 1, ex + 5, y + 7, on ? 0xFFF2C14E : 0xFFE3D5B6);
            if (on) g.fill(ex + 2, y + 2, ex + 3, y + 3, 0xFFFFF2C0);
        }
    }

    static final int EGGS_W = 43;

    /** A two-pixel bar: health on a card, a need in a well. */
    static void thinBar(GuiGraphics g, int x, int y, int w, double frac, int colour, int trough) {
        g.fill(x, y, x + w, y + 2, trough);
        int fw = (int) Math.round(w * Math.max(0, Math.min(1, frac)));
        if (fw > 0) g.fill(x, y, x + fw, y + 2, colour);
    }

    /** An item's icon drawn small, {@code size} pixels square. */
    static void smallItem(GuiGraphics g, net.minecraft.world.item.ItemStack stack, int x, int y, int size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderFakeItem(stack, 0, 0);
        g.pose().popPose();
    }

    /** Text broken over lines 10 apart; returns the y after the last. */
    static int wrapped(GuiGraphics g, Font font, String s, int x, int y, int w, int colour) {
        for (var line : font.split(Component.literal(s), w)) {
            g.drawString(font, line, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    // ---- the country a Nest stands in ------------------------------------------------------------------------------

    /** Which {@code nest_land_*} picture suits a biome id in a dimension; plains when nothing fits better. */
    public static String land(String dimension, String biome) {
        if (dimension.equals("minecraft:the_nether")) return "nether";
        if (dimension.equals("minecraft:the_end")) return "end";
        var level = net.minecraft.client.Minecraft.getInstance().level;
        var id = net.minecraft.resources.ResourceLocation.tryParse(biome);
        if (level == null || id == null || biome.isEmpty()) return "plains";
        var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getHolder(id).orElse(null);
        if (holder == null) return "plains";
        for (var e : LANDS) if (holder.is(e.tag())) return e.land();
        return "plains";
    }

    private record Land(net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> tag, String land) {}

    /** Checked in order: the most telling thing about a country first. */
    private static final List<Land> LANDS = List.of(
            new Land(net.neoforged.neoforge.common.Tags.Biomes.IS_CAVE, "caves"),
            new Land(net.minecraft.tags.BiomeTags.IS_BADLANDS, "badlands"),
            new Land(net.neoforged.neoforge.common.Tags.Biomes.IS_DESERT, "desert"),
            new Land(net.neoforged.neoforge.common.Tags.Biomes.IS_SWAMP, "swamp"),
            new Land(net.minecraft.tags.BiomeTags.IS_JUNGLE, "jungle"),
            new Land(net.minecraft.tags.BiomeTags.IS_SAVANNA, "savanna"),
            new Land(net.minecraft.tags.BiomeTags.IS_OCEAN, "sea"),
            new Land(net.minecraft.tags.BiomeTags.IS_BEACH, "sea"),
            new Land(net.neoforged.neoforge.common.Tags.Biomes.IS_SNOWY, "snow"),
            new Land(net.minecraft.tags.BiomeTags.IS_MOUNTAIN, "peaks"),
            new Land(net.minecraft.tags.BiomeTags.IS_TAIGA, "forest"),
            new Land(net.minecraft.tags.BiomeTags.IS_FOREST, "forest"));

    /** A biome's name in the player's language, "" for no biome. */
    static String biomeName(String biome) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(biome);
        return biome.isEmpty() || id == null ? "" : Component.translatable(id.toLanguageKey("biome")).getString();
    }
}
