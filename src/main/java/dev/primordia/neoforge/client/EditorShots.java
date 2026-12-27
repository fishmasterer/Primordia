package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.HideIdeas;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartCategories.Category;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import org.lwjgl.glfw.GLFW;

import java.util.Random;

/**
 * The creature editor as a player sees it ({@code -Pshots=editor}): the shelf, a part pointed at, the tools, paint and the test
 * pen, each country by day, dusk and night, a small window, half a screen and a controller. Then it is clicked, dragged and
 * scrolled all over at random, and anything that throws is in the log.
 */
final class EditorShots {
    private EditorShots() {}

    static boolean done;
    private static final int STEP = 30, LAST = 40;
    private static int thrown;

    static boolean run(Minecraft mc, int t) {
        if (t == 20) {
            var server = mc.getSingleplayerServer();
            var me = mc.player.getUUID();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(me);
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(sample()));
                dev.primordia.neoforge.data.Evolution.set(p, dev.primordia.neoforge.data.Evolution.get(p).addDna(4000));
                // Most parts found, so that both a cost and a lock can be seen.
                int i = 0;
                for (String id : PartDataLoader.INSTANCE.all().keySet().stream().sorted().toList()) if (i++ % 7 != 3) dev.primordia.neoforge.progress.Progression.unlockPart(p, id);
            });
            size(mc, 1708, 960, 4);
        }
        if (t < 60) return false;
        int n = (t - 60) / STEP, at = (t - 60) % STEP;
        if (at == 0) {
            if (n == 0) mc.setScreen(new EditorScreen(mc.player, sample()));
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getToasts().clear();
        }
        if (n == LAST + 1) { // Save closes the editor by itself, once the DNA is in
            if (at == 0) LogUtils.getLogger().info("EDITOR: {} after Save", mc.screen == null ? "closed" : "STILL OPEN");
            size(mc, 1708, 960, 4);
            mc.setScreen(null);
            done = true;
            return true;
        }
        if (n == LAST && at == 0) mc.setScreen(new EditorScreen(mc.player, sample()));
        if (!(mc.screen instanceof EditorScreen s)) return false;
        String name = null;
        switch (n) {
            case 0 -> { if (at == 1) stage(mc, s, Setting.FOREST, Daylight.DAY); name = "1-shelf"; }
            case 1 -> { if (at == 0) s.forTestsList(Category.WEAPONS); if (at == 1) tile(mc, s, 1); name = "2-weapon-pointed-at"; }
            case 2 -> { if (at == 0) { s.mouseClicked(tileX(s, 1), s.height - 30, 0); s.mouseReleased(tileX(s, 1), s.height - 30, 0); away(mc, s); } name = "3-part-moving"; }
            case 3 -> { if (at == 0) s.devShow(0, true, -1); name = "4-leg-shape"; }
            case 4 -> { if (at == 0) s.devShow(-1, true, 1); name = "5-vertebra"; }
            case 5 -> { if (at == 0) { s.forTestsBodies(); tile(mc, s, 3); } name = "6-bodies"; }
            case 6 -> { if (at == 0) { away(mc, s); stage(mc, s, Setting.SAVANNA, Daylight.DUSK); s.forTestsLook(null, HideIdeas.IDEAS.get(1).paint()); } name = "7-paint"; }
            case 7 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); s.padMode(-1); } if (at == 2) s.keyPressed(GLFW.GLFW_KEY_W, 0, 0); if (at == 20) s.keyReleased(GLFW.GLFW_KEY_W, 0, 0); name = "8-test"; }
            case 8 -> { if (at == 0) { s.padLeaveTestPen(); stage(mc, s, Setting.PLAINS, Daylight.NIGHT); s.forTestsList(Category.ARMOUR); } name = "9-plains-night"; }
            case 9 -> { if (at == 0) stage(mc, s, Setting.SEABED, Daylight.DAY); name = "10-seabed"; }
            case 10 -> { if (at == 0) stage(mc, s, Setting.CAVES, Daylight.DAY); name = "11-caves"; }
            case 11 -> { if (at == 0) stage(mc, s, Setting.NETHER, Daylight.DAY); name = "12-nether"; }
            case 12 -> { if (at == 0) stage(mc, s, Setting.DESERT, Daylight.DAY); name = "13-desert"; }
            case 13 -> { if (at == 0) stage(mc, s, null, Daylight.DAY); name = "14-where-you-stand"; }
            case 14 -> { if (at == 0) s.forTestsSilhouette(true); name = "15-outline"; }
            case 15 -> { if (at == 0) { s.forTestsSilhouette(false); s.onClose(); } name = "16-leave"; }
            case 16 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); size(mc, 640, 480, 2); stage(mc, s, Setting.FOREST, Daylight.DAY); } if (at == 3) s.forTestsList(Category.WEAPONS); if (at == 4) tile(mc, s, 1); name = "17-320x240"; }
            case 17 -> { if (at == 0) { away(mc, s); s.devShow(3, true, -1); } name = "18-320x240-tools"; }
            case 18 -> { if (at == 0) s.forTestsLook(null, HideIdeas.IDEAS.get(2).paint()); name = "19-320x240-paint"; }
            case 19 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); size(mc, 960, 1080 * 960 / 1080, 3); } if (at == 3) s.forTestsList(Category.EYES); if (at == 5) s.forTestsPad(2); name = "20-half-screen-controller"; }
            case 20 -> { if (at == 0) { s.padInUse(false, java.util.List.of()); size(mc, 1440, 540, 2); } name = "21-top-half"; }
            case 21 -> { if (at == 0) { size(mc, 1708, 960, 3); s.mouseClicked(s.width / 2.0, 12, 0); s.mouseReleased(s.width / 2.0, 12, 0); } if (at == 2 && !s.padOnShelf()) s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); name = "22-bigger-window"; }
            // What moves is caught part way.
            case 22 -> { if (at == 0) { size(mc, 1708, 960, 4); s.padMode(-1); s.padMode(1); } if (at == 3) { stage(mc, s, Setting.FOREST, Daylight.DAY); s.forTestsList(Category.ARMOUR); } if (at == STEP - 6) click(s, tileX(s, 0), s.height - 30); name = "23-part-springs-out"; }
            case 23 -> { if (at == STEP - 9) s.keyPressed(GLFW.GLFW_KEY_DELETE, 0, 0); name = "24-part-drops-off"; }
            case 24 -> {
                if (at == 4) {
                    double[] p = s.forTestsAt("primordia:leg_fast", false);
                    if (p == null) LogUtils.getLogger().error("EDITOR: no leg in sight");
                    else { s.mouseClicked(p[0], p[1], 0); for (int d = 1; d < 6; d++) s.mouseDragged(p[0] + d * 3, p[1] - d, 0, 3, -1); }
                }
                name = "25-part-in-hand";
            }
            case 25 -> { if (at == 0) { s.mouseReleased(s.width / 2.0, s.height / 2.0, 0); s.forTestsLook(null, HideIdeas.IDEAS.get(0).paint()); } if (at == STEP - 8) s.forTestsLook(null, HideIdeas.IDEAS.get(2).paint()); name = "26-paint-runs"; }
            case 26 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); s.padMode(-1); s.keyPressed(GLFW.GLFW_KEY_W, 0, 0); } if (at == 12) { s.keyReleased(GLFW.GLFW_KEY_W, 0, 0); s.keyPressed(GLFW.GLFW_KEY_B, 0, 0); } name = "27-dummy"; }
            case 27 -> { if (at == 0) { s.padLeaveTestPen(); stage(mc, s, Setting.SAVANNA, Daylight.DUSK); s.keyPressed(GLFW.GLFW_KEY_P, 0, 0); } if (at == 10) click(s, s.width / 2.0, s.height - 40); name = "28-picture"; }
            case 28 -> { if (at == 0) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); stage(mc, s, Setting.SWAMP, Daylight.DAY); s.keyPressed(GLFW.GLFW_KEY_P, 0, 0); } if (at == 5) s.forTestsDark(true); name = "30-dark-shape"; }
            case LAST -> {
                if (at == 1) { s.forTestsSilhouette(false); stage(mc, s, Setting.FOREST, Daylight.DAY); s.forTestsList(Category.ARMOUR); click(s, tileX(s, 0), s.height - 30); }
                if (at == 5) click(s, s.width - 50, 34);
                name = "29-saving";
            }
            default -> {
                if (at == 0 && n == 29) { s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0); typing(s); }
                if (at == 0 && n == 29) LogUtils.getLogger().info("EDITOR: clicking about at random");
                poke(s, new Random(t));
                if (n == LAST - 1 && at == STEP - 1) LogUtils.getLogger().info("EDITOR: {} errors", thrown);
                return false;
            }
        }
        if (at == (n == LAST ? 17 : STEP - 2)) DevShots.shot(mc, "editor-" + name);
        return false;
    }

    /** A body worth looking at: sculpted, painted, with horns and something that glows. */
    private static Genome sample() {
        Genome g = HomeBodies.wear(DevShots.wearing("mouth_beak", "body_fur", "leg_fast"), "primordia:kit_home_runner", PartDataLoader.INSTANCE);
        g = g.withParts(g.parts().stream().filter(p -> !p.partId().equals("primordia:eyes_basic")).toList());
        for (String id : new String[]{"detail_horns", "eyes_lantern"}) {
            var def = PartDataLoader.INSTANCE.get("primordia:" + id).orElse(null);
            if (def != null) g = GenomeEdits.addPart(g, def);
        }
        return GenomeEdits.withName(GenomeEdits.withPaint(g, HideIdeas.IDEAS.get(0).paint()), "Rinlop");
    }

    private static void stage(Minecraft mc, EditorScreen s, Setting where, Daylight light) { s.forTestsStage(where, light); s.resize(mc, s.width, s.height); }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    /** The name and a colour's code take letters after one click, and no shortcut fires meanwhile. */
    private static void typing(EditorScreen s) {
        click(s, 20, 12);
        s.keyPressed(GLFW.GLFW_KEY_O, 0, 0);
        s.charTyped('o', 0);
        boolean name = s.getFocused() instanceof EditBox b && b.getValue().endsWith("o");
        s.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        s.padMode(1);
        click(s, 8 + 130, s.height - 84 + 4 + 19 + 50);
        boolean code = s.getFocused() instanceof EditBox;
        s.padMode(-1);
        LogUtils.getLogger().info("EDITOR: the name {} typed, the colour code {} picked", name ? "can be" : "CANNOT be", code ? "can be" : "CANNOT be");
    }

    private static void click(EditorScreen s, double x, double y) {
        s.mouseClicked(x, y, 0);
        s.mouseReleased(x, y, 0);
    }

    /** Points at a tile of the shelf. */
    private static void tile(Minecraft mc, EditorScreen s, int i) { DevShots.mouse(mc, tileX(s, i), s.height - 30); }

    private static int tileX(EditorScreen s, int i) { return 8 + i * (s.height >= 280 ? 61 : 49) + 24; }

    private static void away(Minecraft mc, EditorScreen s) { DevShots.mouse(mc, s.width / 2.0, s.height * 0.3); }

    /** One random thing done with the mouse or the keys, anywhere but on Leave and Save. */
    private static void poke(EditorScreen s, Random r) {
        for (int k = 0; k < 6; k++) {
            double x = r.nextInt(s.width), y = r.nextBoolean() ? r.nextInt(s.height) : s.height - r.nextInt(84);
            if (y < 40 && (x < 160 || x > s.width - 110)) continue;
            int what = r.nextInt(10);
            try {
                if (what < 7) {
                    s.mouseClicked(x, y, 0);
                    if (r.nextBoolean()) for (int d = 1; d < 5; d++) s.mouseDragged(x + d * 9, y - d * 11, 0, 9, -11);
                    s.mouseReleased(x, y, 0);
                } else if (what < 9) s.mouseScrolled(x, y, 0, r.nextBoolean() ? 1 : -1);
                else s.keyPressed(new int[]{GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_M, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_P}[r.nextInt(7)], 0, 0);
            } catch (RuntimeException e) {
                thrown++;
                LogUtils.getLogger().error("EDITOR: at {} {} doing {}", x, y, what, e);
            }
        }
    }
}
