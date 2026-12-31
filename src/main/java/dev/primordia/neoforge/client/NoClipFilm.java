package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.HideIdeas;
import dev.primordia.core.part.HomeBodies;
import dev.primordia.core.part.PartCategories.Category;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * {@code -Pshots=noclip}: the editor's No clipping switch in use, one picture a frame ({@code screenshots/noclip-0001.png} on), and
 * where the mouse was in the log. The same drag with it off and on, a part grown until it is stopped, a new part put on, and the
 * parts that overlap made room for.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class NoClipFilm {
    private NoClipFilm() {}

    static final boolean ON = "noclip".equals(System.getProperty("primordia.shots"));
    static boolean ready, done;
    private static int frame, shots;
    private static double x, y, fromX, fromY;
    private static boolean down;

    @SubscribeEvent
    public static void drawn(RenderFrameEvent.Post e) {
        if (!ON || !ready || done) return;
        Minecraft mc = Minecraft.getInstance();
        int f = frame++;
        if (f == 0) {
            var me = mc.player.getUUID();
            var server = mc.getSingleplayerServer();
            server.execute(() -> PartDataLoader.INSTANCE.all().keySet().forEach(id -> dev.primordia.neoforge.progress.Progression.unlockPart(server.getPlayerList().getPlayer(me), id)));
            mc.getWindow().setWindowed(1280, 720);
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.setScreen(new EditorScreen(mc.player, creature(false)));
        }
        if (!(mc.screen instanceof EditorScreen s)) return;
        mc.getToasts().clear();
        if (f < 40) {
            if (f == 20 && on()) press(s, "No clipping");
            if (f == 30) at(s, s.width / 2.0, s.height * 0.3);
            return;
        }
        f -= 40;
        DevShots.shot(mc, String.format(java.util.Locale.ROOT, "noclip-%04d", ++shots));
        LogUtils.getLogger().info("NOCLIP {} {} {} {}", shots, Math.round(x / s.width * 1000), Math.round(y / s.height * 1000), down ? 1 : 0);
        // The horns along the back to the tail and home again: off, then on.
        if (f < 110) along(s, f);
        else if (f == 112) press(s, "Undo");
        else if (f < 130) toward(s, "No clipping", f - 113, 14);
        else if (f == 130) press(s, "No clipping");
        else if (f < 145) at(s, x, y);
        else if (f < 255) along(s, f - 145);
        // The spikes grown until something is in the way.
        else if (f == 262) { double[] p = s.forTestsAt("primordia:spikes_back", false); if (p != null) { at(s, p[0], p[1]); click(s); } }
        else if (f > 270 && f < 300) { if (f % 2 == 0) s.mouseScrolled(x, y, 0, 1); }
        // A new part off the shelf, put down on the horns.
        else if (f == 305) s.forTestsList(Category.ARMOUR);
        else if (f == 315) { at(s, 8 + (s.height >= 280 ? 61 : 49) + 24, s.height - 30); fromX = x; fromY = y; s.mouseClicked(x, y, 0); down = true; }
        else if (f > 315 && f < 375) { double[] p = s.forTestsAt("primordia:detail_horns", false); if (p != null && f < 330 || goal == null && p != null) goal = p; if (goal != null) glide(s, goal[0], goal[1], (f - 315) / 45.0); }
        else if (f == 380) up(s);
        // One built with parts in each other: it says so, and makes room.
        else if (f == 395) { mc.setScreen(new EditorScreen(mc.player, creature(true))); }
        else if (f > 420 && f < 436) toward(s, "overlap", f - 420, 15);
        else if (f == 440) press(s, "overlap");
        else if (f > 465 && f < 480) toward(s, "Make room", f - 465, 14);
        else if (f == 482) press(s, "Make room");
        // The smallest window: is there room for it all?
        else if (f == 540) { mc.getWindow().setWindowed(640, 480); mc.options.guiScale().set(2); mc.resizeDisplay(); mc.setScreen(new EditorScreen(mc.player, creature(true))); }
        else if (f == 580) { LogUtils.getLogger().info("NOCLIP done"); done = true; mc.stop(); }
    }

    private static double[] goal;

    private static boolean on() { return dev.primordia.neoforge.PrimordiaClientConfig.NO_CLIPPING.get(); }

    private static Genome creature(boolean tangled) {
        Genome g = HomeBodies.wear(DevShots.wearing("mouth_beak", "eyes_basic", "leg_fast"), "primordia:kit_home_runner", PartDataLoader.INSTANCE);
        for (String id : new String[]{"detail_horns", "spikes_back", "wing_feather"}) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow());
        if (tangled) {
            var horns = g.parts().stream().filter(p -> p.partId().endsWith("detail_horns")).findFirst().orElseThrow();
            g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:horn_single").orElseThrow());
            int last = g.parts().size() - 1;
            g = GenomeEdits.setPart(g, last, GenomeEdits.withAngle(GenomeEdits.withSeg(g.parts().get(last), horns.seg()), horns.angleDeg()));
        }
        return GenomeEdits.withName(GenomeEdits.withPaint(g, HideIdeas.IDEAS.get(0).paint()), "Rinlop");
    }

    private static void along(EditorScreen s, int f) {
        if (f == 0) {
            double[] p = s.forTestsAt("primordia:detail_horns", false);
            if (p == null) LogUtils.getLogger().error("NOCLIP: no horns in sight");
            else { fromX = p[0]; fromY = p[1]; }
            at(s, fromX, fromY);
        } else if (f == 8) { s.mouseClicked(x, y, 0); down = true; }
        else if (f > 8 && f < 100) {
            double t = (f - 8) / 92.0, there = t < 0.55 ? t / 0.55 : 1 - (t - 0.55) / 0.45 * 0.55;
            double[] spikes = {s.width * 0.5, s.height * 0.42};
            double to = 2 * spikes[0] - fromX;
            double nx = fromX + (to - fromX) * there, ny = fromY + (spikes[1] - fromY) * Math.sin(there * Math.PI / 2);
            drag(s, nx, ny);
        } else if (f == 102) up(s);
    }

    private static void glide(EditorScreen s, double tx, double ty, double t) {
        double k = Math.min(1, t);
        k = k * k * (3 - 2 * k);
        drag(s, fromX + (tx - fromX) * k, fromY + (ty - fromY) * k);
    }

    private static void drag(EditorScreen s, double nx, double ny) {
        double dx = nx - x, dy = ny - y;
        at(s, nx, ny);
        s.mouseDragged(nx, ny, 0, dx, dy);
    }

    private static void up(EditorScreen s) { s.mouseReleased(x, y, 0); down = false; }

    private static void click(EditorScreen s) { s.mouseClicked(x, y, 0); s.mouseReleased(x, y, 0); }

    private static AbstractWidget find(EditorScreen s, String words) {
        for (var c : s.children()) if (c instanceof AbstractWidget w && w.getMessage().getString().contains(words)) return w;
        return null;
    }

    private static void toward(EditorScreen s, String words, int step, int steps) {
        AbstractWidget w = find(s, words);
        if (w == null) { if (step == 1) LogUtils.getLogger().error("NOCLIP: no button {}", words); return; }
        double k = 1.0 / Math.max(1, steps - step);
        at(s, x + (w.getX() + w.getWidth() / 2.0 - x) * k, y + (w.getY() + w.getHeight() / 2.0 - y) * k);
    }

    private static void press(EditorScreen s, String words) {
        AbstractWidget w = find(s, words);
        if (w == null) { LogUtils.getLogger().error("NOCLIP: no button {}", words); return; }
        at(s, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
        click(s);
    }

    private static void at(EditorScreen s, double nx, double ny) {
        x = nx;
        y = ny;
        DevShots.mouse(Minecraft.getInstance(), x, y);
    }
}
