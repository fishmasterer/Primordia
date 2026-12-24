package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The tabs of a town run from its Town Hall (Town Hall design, Dec 2026): seven tabs along the top (Town, People, Jobs,
 * Plan, Stores, Creatures, Realm) and, under a tab with more than one, a row of its pages. Each page is a key of
 * {@link HallDoors}; the Hall shows some itself, and the rest are the town tribe's Totem pages, the camp Nest's pages
 * and the Hall's other screens, opened through the Hall. A Totem or Nest screen opened this way wears the town's row,
 * the way a camp's Nest screens wear the Totem's frame and a Tribe tab. The row lasts until no screen is open.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TownTabs {
    private TownTabs() {}

    /** A tab and its pages; the first page opens when the tab is clicked. */
    record Tab(String key, List<String> pages) {}

    static final List<Tab> TABS = List.of(
            new Tab("town", List.of(HallDoors.OVERVIEW, HallDoors.MOOD, HallDoors.LOOK)),
            new Tab("people", List.of(HallDoors.CITIZENS, HallDoors.TRIBE, HallDoors.PLAYERS)),
            new Tab("jobs", List.of(HallDoors.JOBS)),
            new Tab("plan", List.of(HallDoors.PLANNER)),
            new Tab("stores", List.of(HallDoors.GOODS, HallDoors.ITEMS)),
            new Tab("creatures", List.of(HallDoors.NEST, HallDoors.CREATURES, HallDoors.NESTS)),
            new Tab("realm", List.of(HallDoors.CITIES, HallDoors.TOWNS, HallDoors.OFFERS)));

    public static final Theme T = Theme.CIV;
    /** Where the rows sit below a frame's top, their heights, and where a screen's content starts under them. */
    static final int ROW_Y = 20, ROW_H = 15, PAGE_Y = 37, PAGE_H = 12, TOP_FLAT = 40, TOP_PAGED = 53;

    /** The Hall the open screens were reached from, or null when they weren't. */
    private static BlockPos hall;
    /** The page last asked for: the screen that opens next starts on it. */
    private static String asked = "";

    /** Whether the screen opening now belongs to a town run from its Hall. */
    public static boolean on() {
        return hall != null;
    }

    /** The page last asked for, once. */
    static String takeAsked() {
        String a = asked;
        asked = "";
        return a;
    }

    /** Called by the Hall screen as it opens: its tabs belong to this Hall. */
    static void at(BlockPos pos) {
        hall = pos.immutable();
        idle = 0;
    }

    /** From the server, before a town screen opens away from the Hall (a Job Board): it belongs to that Hall's town. */
    public static void view(BlockPos pos, String page) {
        at(pos);
        asked = page;
    }

    static Tab tabOf(String page) {
        for (Tab t : TABS) if (t.pages().contains(page)) return t;
        return TABS.get(0);
    }

    /** Whether the page's tab has a row of pages, so the screen's content starts lower. */
    static boolean paged(String page) {
        return tabOf(page).pages().size() > 1;
    }

    /** Where a screen showing {@code page} starts its content, below the frame's top. */
    static int top(String page) {
        return paged(page) ? TOP_PAGED : TOP_FLAT;
    }

    static String tabLabel(String tab) {
        return Tidepool.tr("town.tab." + tab);
    }

    static String pageLabel(String page) {
        return Tidepool.tr("town.page." + page);
    }

    /** The pages opened since the game started: the Hall's welcome lines go once theirs has been seen. */
    private static final java.util.Set<String> SEEN = new java.util.HashSet<>();

    static void saw(String page) {
        SEEN.add(page);
    }

    static boolean seen(String page) {
        return SEEN.contains(page);
    }

    /** Opens a page through the Hall (the server opens the screen behind it). */
    static void go(String page) {
        if (hall == null) return;
        saw(page);
        Tidepool.click();
        asked = page;
        PacketDistributor.sendToServer(new TownHallActionPayload(hall, TownHallActionPayload.DOOR, page));
    }

    /**
     * The tab row from {@code x} on, sharing {@code w} by the width of the names, and under it the row of the
     * selected tab's pages if it has more than one. A page that {@code local} takes (the screen shows it itself) doesn't
     * go to the server.
     */
    static List<TidepoolButton> buttons(Font font, int x, int y, int w, String selected, Predicate<String> local) {
        List<TidepoolButton> out = new ArrayList<>();
        Tab on = tabOf(selected);
        int names = 0;
        for (Tab t : TABS) names += font.width(tabLabel(t.key()));
        int pad = Math.max(2, Math.min(14, (w - names - (TABS.size() - 1) * 2) / TABS.size()));
        int tx = x;
        for (Tab t : TABS) {
            int bw = font.width(tabLabel(t.key())) + pad;
            String first = t.pages().get(0);
            var b = TidepoolButton.of(Component.literal(tabLabel(t.key())), z -> {
                if (!local.test(first)) go(first);
            }, tx, y + ROW_Y, bw, ROW_H).theme(T);
            b.active = t != on;
            out.add(b);
            tx += bw + 2;
        }
        if (on.pages().size() > 1) {
            int px = x;
            for (String p : on.pages()) {
                int bw = font.width(pageLabel(p)) + 10;
                var b = TidepoolButton.of(Component.literal(pageLabel(p)), z -> {
                    if (!local.test(p)) go(p);
                }, px, y + PAGE_Y, bw, PAGE_H).theme(T);
                b.active = !p.equals(selected);
                out.add(b);
                px += bw + 2;
            }
        }
        return out;
    }

    /**
     * One row for a frame with no room for two (the Nest's): the tabs, with the selected tab's pages in its place.
     * Each entry is a label and the page it opens.
     */
    static List<String[]> inline(String selected) {
        List<String[]> out = new ArrayList<>();
        Tab on = tabOf(selected);
        for (Tab t : TABS) {
            if (t == on && t.pages().size() > 1) for (String p : t.pages()) out.add(new String[]{pageLabel(p), p});
            else out.add(new String[]{tabLabel(t.key()), t.pages().get(0)});
        }
        return out;
    }

    /** No screen open: the town's row is put away until the Hall is used again. */
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (hall == null) return;
        // A few ticks' grace: the server's word that a town screen is coming can land a tick before the screen.
        idle = Minecraft.getInstance().screen == null ? idle + 1 : 0;
        if (idle > GRACE) {
            hall = null;
            asked = "";
        }
    }

    /** Ticks with no screen open before the town's row is put away. */
    private static final int GRACE = 5;
    private static int idle;
}
