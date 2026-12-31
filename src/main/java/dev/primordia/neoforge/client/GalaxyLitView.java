package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.KilnBeats;
import dev.primordia.core.moment.LightRing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import org.lwjgl.opengl.GL11;

/**
 * The galaxy from above over the whole screen, as the Kiln's light runs out over it ({@link KilnBeats}): the map's own spiral, the stars this
 * player knows, and the way the pilot came, lit star by star from the Kiln back to home.
 */
public final class GalaxyLitView implements AutoCloseable {
    private static final int GOLD = 0xFFC84A, HOT = 0xFFF0C8;
    private final double radius, extent;
    private final MapCamera camera;
    private final SpaceDraw space;
    private final MapSky sky;
    private final LightRing ring;
    private final double[][] stars, trip;
    private final double[] passed, reached;
    private final int colour;
    private final boolean few;
    private double cx, cy;

    /** @param t what the server told of the galaxy; {@code colour} is the town's */
    public GalaxyLitView(CompoundTag t, int colour, boolean few) {
        this.colour = colour;
        this.few = few;
        radius = Math.max(1, t.getDouble("Radius"));
        extent = Math.max(radius, t.getDouble("Extent"));
        camera = new MapCamera(1, radius * 6, radius);
        space = new SpaceDraw(camera);
        sky = new MapSky(camera);
        ring = KilnBeats.galaxy(radius);
        stars = places(t.getIntArray("Stars"));
        trip = places(t.getIntArray("Trip"));
        passed = passed(stars);
        reached = passed(trip);
    }

    private static double[][] places(int[] packed) {
        double[][] out = new double[packed.length / 2][];
        for (int i = 0; i < out.length; i++) out[i] = new double[]{packed[2 * i] / 16.0, packed[2 * i + 1] / 16.0};
        return out;
    }

    private double[] passed(double[][] at) {
        double[] out = new double[at.length];
        for (int i = 0; i < out.length; i++) out[i] = KilnBeats.reaches(ring, Math.hypot(at[i][0], at[i][1]));
        return out;
    }

    /** Has the spiral painted, away from the game's own thread, before it is looked at. */
    public void prepare() { sky.galaxy(radius, extent, 0); }

    public void draw(GuiGraphics g, double t) {
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, 0xFF05060C);
        cx = w / 2.0;
        cy = h * 0.45; // the card is under it
        camera.lens(h * 1.2);
        camera.fly(0, 0, 0, radius * (2.75 - 0.05 * (t - KilnBeats.ABOVE)) * Math.max(1, 1.35 * h / w));
        double turn = 0.5 + 0.02 * t;
        camera.face(Math.cos(turn), Math.sin(turn));
        camera.settle();
        g.flush();
        double front = ring.radius(t), k = ring.strength(t);
        space.begin(g, cx, cy);
        space.night(h);
        space.grains(radius, extent, few ? 0.5 : 1, w, h);
        space.flush();
        sky.enter(cx, cy);
        sky.galaxy(radius, extent, 0.7 + 0.5 * Ease.soft(ring.starts(), ring.starts() + ring.lasts(), t));
        sky.leave();
        space.begin(g, cx, cy);
        // What the light has gone over glows warm, brightest near the Kiln.
        MapCamera.Spot kiln = camera.spot(0, 0, 0);
        double big = camera.scale(kiln.depth()), lit = Ease.soft(ring.starts() - 0.3, ring.starts() + 0.4, t);
        space.glow(space.x(kiln), space.y(kiln), 0.75 * Math.min(radius, front + 0.2 * radius) * big, GOLD, 0.3 * lit);
        for (int i = 0; i < stars.length; i++) star(stars[i], passed[i], 0xB0C0E8, HOT, 1, t);
        front(front, k);
        for (int i = trip.length - 1; i > 0; i--) { // from the Kiln back to home, as the light comes to each
            double u = Ease.line(reached[i], Math.max(reached[i] + 0.15, reached[i - 1]), t);
            if (u <= 0) continue;
            double[] a = trip[i], b = trip[i - 1];
            line(camera.spot(a[0], a[1], 0), camera.spot(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, 0), 1.6, colour, 0.9);
        }
        for (int i = 0; i < trip.length - 1; i++) star(trip[i], reached[i], colour, colour, 2.2, t);
        MapCamera.Spot up = camera.spot(0, 0, radius * 1.2 * lit);
        if (up.shown()) {
            line(kiln, up, 7, GOLD, 0.3 * lit);
            line(kiln, up, 2.2, HOT, 0.95 * lit);
        }
        space.glow(space.x(kiln), space.y(kiln), h * 0.09 * (0.4 + 0.6 * lit), HOT, 0.3 + 0.7 * lit);
        space.end();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** A star: dim until the light has come to it, with one soft flare as it does. */
    private void star(double[] at, double passes, int before, int after, double size, double t) {
        MapCamera.Spot s = camera.spot(at[0], at[1], 0);
        if (!s.shown()) return;
        double on = Ease.soft(passes, passes + 0.3, t), flare = on * (1 - Ease.soft(passes + 0.3, passes + 1.3, t));
        space.glow(space.x(s), space.y(s), size * (1.3 + 0.9 * on + 2.4 * flare), on > 0.5 ? after : before, 0.4 + 0.6 * on);
    }

    private void front(double r, double k) {
        if (r < 0.01 * radius || k < 0.02) return;
        int parts = few ? 60 : 120;
        MapCamera.Spot was = null;
        for (int i = 0; i <= parts; i++) {
            double a = 2 * Math.PI * i / parts;
            MapCamera.Spot s = camera.spot(Math.cos(a) * r, Math.sin(a) * r, 0);
            if (was != null && was.shown() && s.shown()) {
                line(was, s, 9, GOLD, 0.22 * k);
                line(was, s, 3.6, GOLD, 0.6 * k);
                line(was, s, 1.3, HOT, k);
            }
            was = s;
        }
        space.flush();
    }

    private void line(MapCamera.Spot a, MapCamera.Spot b, double wide, int rgb, double k) {
        if (!a.shown() || !b.shown()) return;
        int c = (int) (255 * Math.min(1, k)) << 24 | rgb & 0xFFFFFF;
        space.soft(space.x(a), space.y(a), space.x(b), space.y(b), wide, c, c);
    }

    @Override
    public void close() { sky.close(); }
}
