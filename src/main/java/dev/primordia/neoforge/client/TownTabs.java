package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The pages a town's sheet leads to (docs/town-sheet.md). Each is a key of {@link HallDoors}, a page by itself with one way back: the Hall shows
 * its look and stores, and the rest are the town tribe's Totem pages, the camp Nest's pages and other screens, opened through
 * the Hall. A Totem or Nest screen opened this way wears the town's frame. That lasts until no screen is open.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TownTabs {
    private TownTabs() {}

    public static final Theme T = Theme.CIV;
    /** Where the way back sits below a frame's top, its height, and where a screen's content starts under it. */
    static final int ROW_Y = 20, ROW_H = 15, TOP = 40;

    /** The pages along the bottom of each other: the town's people, their work, its goods and its Totem. */
    static final java.util.List<String> LIFE = java.util.List.of(HallDoors.CITIZENS, HallDoors.JOBS, HallDoors.GOODS, HallDoors.TRIBE);

    /** The Hall the open screens were reached from, or null when they weren't. */
    private static BlockPos hall;
    /** The page last asked for: the screen that opens next starts on it. */
    private static String asked = "";

    /** Whether the screen opening now belongs to a town run from its Hall. */
    public static boolean on() {
        return hall != null;
    }

    /** The Hall the open screens were reached from, or null when they weren't. */
    @javax.annotation.Nullable
    static BlockPos hall() {
        return hall;
    }

    /** The page last asked for, once. */
    static String takeAsked() {
        String a = asked;
        asked = "";
        return a;
    }

    /** Called by the sheet and the Hall's screen as they open: what is opened from them belongs to this Hall. */
    static void at(BlockPos pos) {
        hall = pos.immutable();
        idle = 0;
    }

    /** From the server, before a town screen opens away from the Hall (a Job Board): it belongs to that Hall's town. */
    public static void view(BlockPos pos, String page) {
        at(pos);
        asked = page;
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

    /** The same from a screen that isn't one of the Hall's. */
    static void open(BlockPos at, String page) {
        at(at);
        go(page);
    }

    /** The way back to the town's sheet, for a page that was opened from it. */
    static TidepoolButton back(int x, int y) {
        String label = "\u2039 " + Tidepool.tr("town.back");
        return TidepoolButton.of(Component.literal(label), b -> go(HallDoors.OVERVIEW), x, y + ROW_Y, Tidepool.font().width(label) + 14, ROW_H).theme(T);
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
