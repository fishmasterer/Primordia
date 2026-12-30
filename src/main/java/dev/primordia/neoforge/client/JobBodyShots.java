package dev.primordia.neoforge.client;

import dev.primordia.core.part.PartCategories.Category;
import dev.primordia.core.tribe.JobBodies.Plan;
import dev.primordia.neoforge.client.editor.EditorScreen;
import net.minecraft.client.Minecraft;

/** The editor on the bodies for a tribe's jobs ({@code -Pshots=bodies}): a worker, a fighter with a part pointed at, the chief's own, and a small window. */
final class JobBodyShots {
    private JobBodyShots() {}

    static boolean done;
    private static final int STEP = 40;

    static boolean run(Minecraft mc, int t) {
        if (t < 60) return false;
        int n = (t - 60) / STEP, at = (t - 60) % STEP;
        if (at == 0) {
            int scale = n == 3 || n == 4 ? 2 : 4;
            mc.getWindow().setWindowed(n == 3 || n == 4 ? 640 : 1708, n == 3 || n == 4 ? 480 : 960);
            mc.options.guiScale().set(scale);
            mc.resizeDisplay();
            var body = EditorShots.sample();
            if (n == 5) {
                mc.setScreen(null);
                done = true;
                return true;
            }
            mc.setScreen(n == 2 ? EditorScreen.forChief(mc.player, body, body) : EditorScreen.forJob(mc.player, n == 0 || n == 3 ? Plan.WORKER : Plan.FIGHTER, body, true));
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        }
        if (at == 2 && mc.screen instanceof EditorScreen s) s.forTestsList(Category.WEAPONS);
        if (at == STEP - 2) DevShots.shot(mc, "bodies-" + new String[]{"1-worker", "2-fighter", "3-you", "4-worker-320x240", "5-fighter-320x240"}[n]);
        return false;
    }
}
