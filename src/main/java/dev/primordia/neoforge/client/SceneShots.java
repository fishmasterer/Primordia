package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.editor.EditorStage.Scene;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** The wide scenes other screens stand a creature in ({@code -Pshots=scenes}), each seen in the editor with its controls hidden. */
final class SceneShots {
    private SceneShots() {}

    private static final int STEP = 40;

    private record Shot(Scene scene, Setting where, Daylight light, double yaw, double pitch) {}

    private static final Shot[] SHOTS = {
            new Shot(Scene.NEST, Setting.PLAINS, Daylight.DAY, 235, 9), new Shot(Scene.NEST, Setting.FOREST, Daylight.NIGHT, 60, 12), new Shot(Scene.NEST, Setting.SNOW, Daylight.DUSK, 235, 9),
            new Shot(Scene.SHORE, Setting.SEA, Daylight.DUSK, 235, 9), new Shot(Scene.SHORE, Setting.SEA, Daylight.DAY, 130, 9), new Shot(Scene.WIDE, Setting.SWAMP, Daylight.DAY, 235, 9),
            new Shot(Scene.WIDE, Setting.JUNGLE, Daylight.DAY, 235, 9), new Shot(Scene.WIDE, Setting.SAVANNA, Daylight.DUSK, 235, 9), new Shot(Scene.WIDE, Setting.DESERT, Daylight.DAY, 235, 9),
            new Shot(Scene.WIDE, Setting.BADLANDS, Daylight.DAY, 235, 9), new Shot(Scene.WIDE, Setting.PEAKS, Daylight.DAY, 235, 9), new Shot(Scene.WIDE, Setting.SEABED, Daylight.DAY, 235, 9),
            new Shot(Scene.WIDE, Setting.CAVES, Daylight.DAY, 235, 9), new Shot(Scene.WIDE, Setting.NETHER, Daylight.DAY, 235, 9), new Shot(Scene.WIDE, Setting.END, Daylight.DAY, 235, 9),
            new Shot(Scene.WIDE, Setting.PLAINS, Daylight.DAY, 235, 35), new Shot(Scene.SLICE, Setting.PLAINS, Daylight.DAY, 235, 18)};

    static boolean run(Minecraft mc, int t) {
        if (t == 20) {
            mc.getWindow().setWindowed(1708, 960);
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        }
        if (t < 60) return false;
        int n = (t - 60) / STEP, at = (t - 60) % STEP;
        if (n >= SHOTS.length) return true;
        Shot shot = SHOTS[n];
        if (at == 0) {
            if (n == 0) mc.setScreen(new EditorScreen(mc.player, EditorShots.sample()));
            mc.getToasts().clear();
            EditorScreen s = (EditorScreen) mc.screen;
            s.forTestsStage(shot.where, shot.light);
            s.forTestsScene(shot.scene, shot.yaw, shot.pitch);
            if (n == 0) s.keyPressed(GLFW.GLFW_KEY_P, 0, 0);
        }
        if (at == STEP - 2) {
            DevShots.shot(mc, "scene-" + (n + 1) + "-" + shot.scene.name().toLowerCase(java.util.Locale.ROOT) + "-" + shot.where.name().toLowerCase(java.util.Locale.ROOT));
            LogUtils.getLogger().info("SCENE {}: {} frames a second", n + 1, mc.getFps());
        }
        return false;
    }
}
