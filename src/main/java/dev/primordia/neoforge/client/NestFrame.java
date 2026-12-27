package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import dev.primordia.neoforge.network.TotemActionPayload;
import java.util.ArrayList;
import java.util.List;

/**
 * What the Nest's pages have in common (docs/nest.md, "The Nest screen"): the row of pages at the top, which stays put when the page
 * changes, the way from one to another, a Nest's name, and the kind of country it stands in.
 */
public final class NestFrame {
    private NestFrame() {}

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
    /** The open screen is a camp's, whose Nest and Totem share one row of pages. Set by the screen as it opens. */
    static boolean camp;

    /** Opened from a Town Hall's tab: the town's frame, tabs and pages. */
    static boolean town() {
        return camp && TownTabs.on();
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

    static int[] tabs() {
        return camp ? CAMP_TABS : TABS;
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

    /** The row of pages in the thin style, or a town's one way back. */
    static List<FinePress> words(int selected, BlockPos nest) {
        if (town()) return List.of(FinePress.word("\u2039 " + Tidepool.tr("town.back"), () -> TownTabs.go(dev.primordia.neoforge.civ.HallDoors.OVERVIEW)));
        List<FinePress> out = new ArrayList<>();
        for (int t : tabs()) out.add(FinePress.word(tabName(t), () -> { if (t != selected) go(t, nest); }).on(() -> t == selected));
        return out;
    }

    /** Puts that row along the top of a window {@code w} fine pixels wide, closer together in a narrow one. */
    static void lay(List<FinePress> pages, double w) {
        double x = 9, gap = Math.min(12, (w - 18 - pages.stream().mapToInt(FinePress::wide).sum()) / Math.max(1, pages.size() - 1));
        for (FinePress b : pages) x += b.at(x, 6).wide() + gap;
    }

    static String tabName(int tab) {
        return Tidepool.tr(TAB_KEY[tab]);
    }

    // ---- pieces --------------------------------------------------------------------------------------------------

    private static void sprite(GuiGraphics g, String part, int x, int y, int w, int h) {
        g.blitSprite(Tidepool.sprite("nest_" + part), x, y, w, h);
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
