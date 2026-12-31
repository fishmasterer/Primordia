package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.WakeBeats;
import dev.primordia.core.voyage.ship.ShipLayout;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** One of the Gloam's worlds as the Kindling wakes it, over the whole screen ({@link WakeBeats}): the ship's beam, the light that runs round the planet, and those woken before it, lit behind. */
public final class WorldWokenView implements AutoCloseable {
    private final MapCamera camera = new MapCamera(1, 10, 10);
    private final SpaceDraw space = new SpaceDraw(camera);
    private final MapSky sky = new MapSky(camera);
    private final MapBodies balls = new MapBodies(Util.backgroundExecutor());
    private final MapBodies.Looks was, now;
    private final List<MapBodies.Looks> row = new ArrayList<>();
    private final Optional<ShipLayout> ship;
    private final int shine;
    private final long seed;
    private final boolean whole, few;
    private double[][] axes;
    private double cx, cy;

    /** @param t what the server told of the worlds; {@code whole} for the last of the five */
    public WorldWokenView(CompoundTag t, boolean whole, boolean few) {
        this.whole = whole;
        this.few = few;
        seed = t.getLong("Seed");
        shine = MapBodies.shine(Star.Kind.values()[Math.clamp(t.getInt("Kind"), 0, Star.Kind.values().length - 1)]);
        CompoundTag ball = t.getCompound("Ball");
        was = looks(ball, seed, false);
        now = looks(ball, seed, true);
        for (Tag one : t.getList("Row", Tag.TAG_COMPOUND)) if (row.size() < WakeBeats.ROW.length) row.add(looks((CompoundTag) one, seed + 11 * (row.size() + 1), true));
        ship = StarWonView.ship(t.getString("Ours"));
    }

    private static MapBodies.Looks looks(CompoundTag t, long seed, boolean woken) {
        BallLook l = BallLook.unpack(t.getIntArray("Look")).orElse(MapBodies.UNREAD);
        return MapBodies.Looks.planet(woken ? l.woken() : l, t.contains("Seed") ? t.getLong("Seed") : seed);
    }

    /** Fills the screen with it at a second of its moment. */
    public void draw(GuiGraphics g, double t) {
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, 0xFF05060C);
        cx = w / 2.0;
        cy = h * 0.47;
        camera.lens(h * 1.2 * Math.min(1, w / (1.5 * h)));
        camera.fly(0, 0, 0, WakeBeats.OFF - 0.02 * t);
        camera.face(1, 0);
        camera.settle();
        axes = camera.axes();
        g.flush();
        sky.enter(cx, cy);
        sky.backdrop(seed, 1);
        sky.leave();
        space.begin(g, cx, cy);
        space.night(h);
        space.flush();
        double front = whole ? WakeBeats.front(t) : Math.PI, own = WakeBeats.own(whole, t);
        double[] middle = {WakeBeats.RIGHT, WakeBeats.UP, 0};
        // The light on the far side of the planet goes behind it.
        edge(middle, front, WakeBeats.edge(t) * (whole ? 1 : 0), false);
        for (int i = 0; i < row.size(); i++) light(WakeBeats.ROW[i], WakeBeats.ROW[i][3], 1);
        space.flush();
        bodies(middle, front);
        space.resume();
        edge(middle, front, WakeBeats.edge(t) * (whole ? 1 : 0), true);
        light(middle, 1, own);
        if (whole) beam(middle, t);
        space.flush();
        if (whole) ship.ifPresent(d -> fly(g, d, t));
        space.end();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the ship has depth: the card and the bars go over it
    }

    /** A place that is so far right, up and away, as x, height and y of the map's own measure. */
    private double[] place(double right, double up, double away) {
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) out[i] = axes[0][i] * right + axes[1][i] * up + axes[2][i] * away;
        return out;
    }

    private double[] place(double[] p) { return place(p[0], p[1], p[2]); }

    private MapCamera.Spot spot(double right, double up, double away) {
        double[] p = place(right, up, away);
        return camera.spot(p[0], p[2], p[1]);
    }

    private void bodies(double[] middle, double front) {
        double[] eye = camera.eye(), light = place(WakeBeats.SUN);
        double unit = 60 / camera.distance();
        sky.enter(cx, cy);
        balls.begin(sky.pen(), axes[2], Util.getMillis() / 1000.0 % 100000);
        for (int i = 0; i < row.size(); i++) {
            double[] at = place(WakeBeats.ROW[i]);
            balls.planet("woken/" + i, row.get(i), (at[0] - eye[0]) * unit, (at[1] - eye[1]) * unit, (at[2] - eye[2]) * unit, WakeBeats.ROW[i][3] * unit, light, shine, true);
        }
        double[] at = place(middle);
        balls.changing("woken", was, now, place(WakeBeats.STRIKES), front, (at[0] - eye[0]) * unit, (at[1] - eye[1]) * unit, (at[2] - eye[2]) * unit, unit, light, shine);
        sky.done();
        sky.leave();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** The white light that runs round the planet, on the side that faces the viewer or on the other. */
    private void edge(double[] middle, double angle, double k, boolean near) {
        if (k < 0.02) return;
        double[] n = WakeBeats.STRIKES, a = {n[2], 0, -n[0]};
        double len = Math.hypot(a[0], a[2]);
        a[0] /= len;
        a[2] /= len;
        double[] b = {n[1] * a[2], n[2] * a[0] - n[0] * a[2], -n[1] * a[0]};
        double cos = Math.cos(angle) * 1.015, sin = Math.sin(angle) * 1.015, big = camera.scale(WakeBeats.OFF);
        int parts = few ? 48 : 96;
        MapCamera.Spot was = null;
        for (int i = 0; i <= parts; i++) {
            double u = 2 * Math.PI * i / parts, ca = Math.cos(u) * sin, sa = Math.sin(u) * sin;
            double x = n[0] * cos + a[0] * ca + b[0] * sa, y = n[1] * cos + a[1] * ca + b[1] * sa, z = n[2] * cos + a[2] * ca + b[2] * sa;
            // What faces the viewer: its way out leans toward the eye.
            double toward = -(x * (middle[0] + x) + y * (middle[1] + y) + z * (WakeBeats.OFF + z));
            MapCamera.Spot s = toward > 0 == near ? spot(middle[0] + x, middle[1] + y, middle[2] + z) : null;
            if (was != null && s != null) {
                line(was, s, 0.11 * big, Light.LIFE.mid, 0.25 * k);
                line(was, s, 0.045 * big, Light.LIFE.mid, 0.65 * k);
                line(was, s, 0.016 * big, 0xFFFFFF, k);
            }
            if (s != null && i % 3 == 0) space.glow(space.x(s), space.y(s), 0.1 * big, Light.LIFE.mid, 0.25 * k);
            was = s;
        }
        space.flush();
    }

    /** The light over a world that lives. */
    private void light(double[] at, double r, double k) {
        if (k < 0.01) return;
        double up = r < 0.5 ? 1.5 * r : 0.35;
        MapCamera.Spot low = spot(at[0], at[1] + r, at[2]), top = spot(at[0], at[1] + r + up * k, at[2]);
        double big = camera.scale(low.depth());
        if (r < 0.5) space.glow(space.x(low), space.y(low) + r * big, 1.9 * r * big, Light.LIFE.mid, 0.3 * k);
        line(low, top, 0.05 * big, Light.LIFE.mid, 0.35 * k);
        line(low, top, 0.018 * big, 0xFFFFFF, 0.95 * k);
        space.glow(space.x(top), space.y(top), 0.13 * big, 0xFFFFFF, 0.9 * k);
    }

    private void beam(double[] middle, double t) {
        double k = WakeBeats.beam(t), u = WakeBeats.along(t);
        if (k < 0.01) return;
        double[] a = WakeBeats.SHIP, n = WakeBeats.STRIKES;
        double[] b = {middle[0] + n[0], middle[1] + n[1], middle[2] + n[2]};
        MapCamera.Spot from = spot(a[0], a[1], a[2]), to = spot(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u);
        double big = camera.scale(WakeBeats.OFF);
        line(from, to, 0.12 * big, Light.LIFE.mid, 0.3 * k);
        line(from, to, 0.035 * big, 0xFFFFFF, 0.95 * k);
        double lands = Ease.soft(WakeBeats.STRUCK - 0.1, WakeBeats.STRUCK + 0.15, t);
        space.glow(space.x(to), space.y(to), (0.1 + 0.3 * lands) * big, Light.LIFE.mid, 0.85 * k);
    }

    private void fly(GuiGraphics g, ShipLayout d, double t) {
        double[] a = WakeBeats.SHIP;
        MapCamera.Spot s = spot(a[0], a[1] + 0.008 * Math.sin(t * 1.3), a[2]);
        double long_ = WakeBeats.SHIP_LONG * camera.scale(s.depth());
        ShipPreview.fly(g, d, space.x(s), space.y(s), (float) long_, 48, 16, (float) (2 * Math.sin(t * 0.9)), StarWonView.ownPaint());
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        space.resume();
    }

    private void line(MapCamera.Spot a, MapCamera.Spot b, double wide, int rgb, double k) {
        if (!a.shown() || !b.shown()) return;
        int c = (int) (255 * Math.min(1, k)) << 24 | rgb & 0xFFFFFF;
        space.soft(space.x(a), space.y(a), space.x(b), space.y(b), wide, c, c);
    }

    @Override
    public void close() { sky.close(); }
}
