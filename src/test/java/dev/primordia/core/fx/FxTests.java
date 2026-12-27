package dev.primordia.core.fx;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

/** The apexes' drawn effects: every sheet is there, and every age of every effect can be drawn. Run by CoreTests. */
public final class FxTests {
    private FxTests() {}

    private static final class Look extends FxPen {
        final Set<FxSheet> used = EnumSet.noneOf(FxSheet.class);
        boolean sound = true, faceUp = true;
        int most, now;

        @Override
        protected void quad(FxSheet sheet, float[] p, float u0, float v0, float u1, float v1, int argb, boolean ground) {
            used.add(sheet);
            most = Math.max(most, ++now);
            for (float f : p) sound &= Float.isFinite(f) && Math.abs(f) < 40;
            for (float f : new float[]{u0, v0, u1, v1}) sound &= f >= -1e-4 && f <= 1.0001;
            // What lies on the ground is drawn from above only, so it has to be wound that way.
            float up = 0;
            for (int i = 0; i < 4; i++) up += p[i * 3 + 2] * p[(i + 1) % 4 * 3] - p[i * 3] * p[(i + 1) % 4 * 3 + 2];
            if (ground) faceUp &= up >= -1e-4;
        }
    }

    public static void run(java.util.function.BiConsumer<String, Boolean> check) throws IOException {
        for (FxSheet s : FxSheet.values()) {
            var im = ImageIO.read(Path.of("src/main/resources/assets/primordia/textures/fx/" + s.file + ".png").toFile());
            check.accept("the " + s.file + " sheet holds " + s.frames + " frames", im != null && im.getWidth() % s.frames == 0);
        }
        Look look = new Look();
        for (double t = 0; t < 80; t += 0.25) {
            look.now = 0;
            MireFx.tongueLine(look, 0, 0, 0, 0, 1, 1.6, 8.1, t, 24);
            MireFx.tongue(look, 0, 1, 1, 0, 1, 1 + t / 10, t, Math.max(0, 1 - t / 20));
            MireFx.froth(look, 0, 0, 0, 0.9, t);
            MireFx.bubble(look, 0, 1, 0, t, 3);
            MireFx.shadow(look, 0, 0, 0, 2.7, 1, Math.min(1, t / 24), t);
            MireFx.croakEdge(look, 0, 0, 0, 7.6, t);
            if (t < MireFx.POP_TICKS) MireFx.pop(look, 0, 1, 0, t, true, 5);
            if (t < MireFx.LAND_TICKS) MireFx.splash(look, 0, 0, 0, 2.7, 5.2, t, 5);
            if (t < MireFx.WAVE_TICKS) MireFx.croak(look, 0, 0, 0, 1.1, 11.1, t, 5);
        }
        check.accept("the Miremother's effects can be drawn at any age", look.sound);
        check.accept("what lies on the ground faces up", look.faceUp);
        check.accept("every sheet is used", look.used.size() == FxSheet.values().length);
        check.accept("all of them at once are no great load", look.most < 4000);
    }
}
