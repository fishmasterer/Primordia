package dev.primordia.neoforge.client;

import dev.primordia.core.debug.TestGuides;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@code -Pshots=try}: the Test menu at some tests and every tool, a search, then every system in its list set up in turn on natural
 * land, and the largest one again from scratch in two other places. What each setup answered is in the log.
 */
final class TryShots {
    private TryShots() {}

    private record Act(String command, String shot) {}

    private static final int PAGE = 14;
    private static final List<Act> ACTS = new ArrayList<>();
    /** The server has run the last command. */
    private static final AtomicBoolean DONE = new AtomicBoolean(true);
    private static int at, wait;

    static {
        for (TestGuides.Guide g : TestGuides.ALL) ACTS.add(new Act("primordia test try " + g.id() + (ACTS.isEmpty() || Set.of("tide_pool", "found_tribe", "founding").contains(g.id()) ? " fresh" : ""), "try-" + g.id()));
        ACTS.add(new Act("primordia test", "try-menu-after"));
        for (int i = 1; i <= 2; i++) {
            ACTS.add(new Act("primordia test reset", ""));
            ACTS.add(new Act("tp @s " + 5000 * i + " 200 " + 3000 * i, ""));
            ACTS.add(new Act("primordia test try great_city fresh", "try-elsewhere-" + i));
        }
    }

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        var c = mc.player.connection;
        if (tick == 20) mc.getWindow().setWindowed(1920, 1080);
        if (tick == 40) {
            c.sendCommand("difficulty normal");
            c.sendCommand("primordia test");
        }
        if (tick < 80) return;
        int page = (tick - 80) / PAGE;
        if (page <= PAGES + 2) {
            if (mc.screen instanceof TestMenuScreen s) menu(mc, s, page, (tick - 80) % PAGE);
            return;
        }
        if (at == 0 && wait == 0 && mc.screen != null) mc.setScreen(null);
        if (!DONE.get() || wait-- > 0) return;
        if (at > 0) {
            if (!ACTS.get(at - 1).shot().isEmpty()) DevShots.shot(mc, ACTS.get(at - 1).shot());
            if (mc.screen != null) mc.setScreen(null);
        }
        if (at == ACTS.size()) {
            mc.stop();
            return;
        }
        Act a = ACTS.get(at++);
        DONE.set(false);
        c.sendCommand(a.command());
        server.execute(() -> server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 5, () -> DONE.set(true))));
        wait = a.shot().isEmpty() ? 20 : 140;
    }

    /** What the menu is shown at: tests with and without marks, each tool, and a search. */
    private static final List<String> SEEN = List.of("siege", "fighting", "corsairs", "Jump to a stage", "Bosses and raids", "Go somewhere", "Change your town", "Give me things", "Time and weather", "Numbers on screen");
    private static final int PAGES = SEEN.size();

    private static void menu(Minecraft mc, TestMenuScreen s, int page, int step) {
        if (page > PAGES) { // half the window, as in split screen; it takes a while to change
            if (page == PAGES + 1 && step == 1) mc.getWindow().setWindowed(960, 1080);
            if (page == PAGES + 1 && step == 12) DevShots.shot(mc, "try-menu-narrow");
            if (page == PAGES + 2 && step == 1) s.choose("Bosses and raids");
            if (page == PAGES + 2 && step == 8) DevShots.shot(mc, "try-menu-narrow-tool");
            if (page == PAGES + 2 && step == 9) mc.getWindow().setWindowed(1920, 1080);
            return;
        }
        if (page == PAGES) { // a search from its box
            if (step == 1) s.keyPressed(GLFW.GLFW_KEY_F, 0, GLFW.GLFW_MOD_CONTROL);
            if (step == 2) s.search("raid");
            if (step == 8) DevShots.shot(mc, "try-menu-search");
            if (step == 9) s.choose(SEEN.getFirst());
            return;
        }
        if (step == 1) {
            s.choose(SEEN.get(page));
            if (page == 0) dev.primordia.core.debug.TestGuides.byId("siege").ifPresent(g -> { // as a tester leaves it halfway
                TestMarks.again(g);
                TestMarks.mark(g, 0, true);
                TestMarks.mark(g, 1, false);
            });
        }
        if (step == 6) DevShots.shot(mc, "try-menu-" + (page + 1));
        if (step == 7) for (int i = 0; i < 40; i++) s.mouseScrolled(mc.getWindow().getGuiScaledWidth() - 80, 100, 0, -1);
        if (step == 11) DevShots.shot(mc, "try-menu-" + (page + 1) + "-end");
    }
}
