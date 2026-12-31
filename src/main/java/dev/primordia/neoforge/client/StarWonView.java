package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.StarBeats;
import dev.primordia.core.voyage.ship.ShipLayout;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * A star that has just been won, seen from above it over the whole screen ({@link StarBeats}): its sun and its worlds as on the galaxy map, the
 * ring that crosses them, a light in the town's colour over each, and the ships.
 */
public final class StarWonView implements AutoCloseable {
    private final MapCamera camera = new MapCamera(1, 60, 100);
    private final SpaceDraw space = new SpaceDraw(camera);
    private final MapSky sky = new MapSky(camera);
    private final MapBodies balls = new MapBodies(Util.backgroundExecutor());
    private final List<StarBeats.Body> bodies;
    private final MapBodies.Looks[] looks;
    private final double[] passed;
    private final Light way;
    private final LightRing ring;
    private final Star.Kind kind;
    private final long seed;
    private final int colour;
    private final boolean few;
    private final Optional<ShipLayout> ours, theirs;
    private double cx, cy;

    /** @param t what the server told of the star; {@code colour} is the town's */
    public StarWonView(CompoundTag t, Light way, LightRing ring, int colour, boolean few) {
        this.way = way;
        this.ring = ring;
        this.colour = colour;
        this.few = few;
        kind = Star.Kind.values()[Math.clamp(t.getInt("Kind"), 0, Star.Kind.values().length - 1)];
        seed = t.getLong("Seed");
        ours = ship(t.getString("Ours"));
        theirs = ship(t.getString("Theirs"));
        int[] giants = t.getIntArray("Giants");
        bodies = StarBeats.bodies(t.getIntArray("Worlds"), giants, t.getIntArray("Gone"));
        looks = new MapBodies.Looks[bodies.size()];
        passed = new double[bodies.size()];
        CompoundTag known = t.getCompound("Balls");
        for (int i = 0; i < looks.length; i++) {
            StarBeats.Body b = bodies.get(i);
            CompoundTag one = known.getCompound("" + b.world());
            looks[i] = b.giant() >= 0 ? MapBodies.Looks.giant(StarSystem.packedLook(giants[b.giant()]), StarSystem.packedRing(giants[b.giant()]), SystemLayout.mix(seed + 100 + b.giant()))
                    : MapBodies.Looks.planet(BallLook.unpack(one.getIntArray("Look")).orElse(MapBodies.UNREAD), one.contains("Seed") ? one.getLong("Seed") : SystemLayout.mix(seed + 7 + b.world()));
            passed[i] = b.passed(ring);
        }
    }

    public static Optional<ShipLayout> ship(String s) { return s.isEmpty() ? Optional.empty() : ShipLayout.decode(s); }

    /** Fills the screen with it at a second of its moment. */
    public void draw(GuiGraphics g, double t) {
        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, 0xFF05060C);
        aim(w, h, t);
        g.flush();
        sky.enter(cx, cy);
        sky.backdrop(seed, 1);
        sky.leave();
        space.begin(g, cx, cy);
        space.night(h);
        space.flush();
        sky.enter(cx, cy);
        sky.sunlight(0, 0, 0, MapBodies.shine(kind), 1);
        sky.leave();
        space.begin(g, cx, cy);
        for (int i = 0; i < bodies.size(); i++) {
            StarBeats.Body b = bodies.get(i);
            space.orbit(new double[]{b.round()[0], b.round()[1], 0}, b.orbit(), Math.atan2(b.y() - b.round()[1], b.x() - b.round()[0]), 0x5C86C4, looks[i].tint(), 0.8, false);
        }
        double sunAt = camera.spot(0, 0, 0).depth();
        front(t, sunAt, true);
        lights(t, sunAt, true);
        List<Flying> ships = flying(t);
        ships.stream().filter(s -> s.at.depth() >= sunAt).forEach(s -> fly(g, s));
        worlds();
        space.resume();
        front(t, sunAt, false);
        lights(t, sunAt, false);
        ships.stream().filter(s -> s.at.depth() < sunAt).forEach(s -> fly(g, s));
        space.end();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the ships have depth: the card and the bars go over them
    }

    private void aim(int w, int h, double t) {
        cx = w / 2.0;
        cy = h * 0.42; // the card is under it
        camera.lens(h * 1.2);
        double[] on = StarBeats.looks(bodies, t);
        camera.fly(0, 0, 0, StarBeats.off(w / (double) h, t));
        camera.face(on[0], on[1]);
        camera.settle();
    }

    // ---- light --------------------------------------------------------------------------------------------------------

    /** The ring's far half goes behind the worlds, its near half before them. */
    private void front(double t, double sunAt, boolean behind) {
        double r = ring.radius(t), k = ring.strength(t);
        if (r < 0.05 || k < 0.02) return;
        int parts = few ? 60 : 110;
        MapCamera.Spot was = null;
        for (int i = 0; i <= parts; i++) {
            double a = 2 * Math.PI * i / parts;
            MapCamera.Spot s = camera.spot(Math.cos(a) * r, Math.sin(a) * r, 0);
            if (was != null && was.shown() && s.shown() && (s.depth() + was.depth()) / 2 >= sunAt == behind) {
                double big = camera.scale(s.depth());
                line(was, s, 0.17 * big, way.mid, 0.22 * k);
                line(was, s, 0.075 * big, way.mid, 0.6 * k);
                line(was, s, 0.026 * big, way.hot, k);
            }
            was = s;
        }
        for (int i = 0; i < parts; i += 2) {
            double a = 2 * Math.PI * i / parts;
            MapCamera.Spot s = camera.spot(Math.cos(a) * r, Math.sin(a) * r, 0);
            if (s.shown() && s.depth() >= sunAt == behind) space.glow(space.x(s), space.y(s), 0.34 * camera.scale(s.depth()), way.mid, 0.2 * k);
        }
        space.flush();
    }

    /** The light over each world the ring has gone over, and the lamps on its dark side. */
    private void lights(double t, double sunAt, boolean behind) {
        for (int i = 0; i < bodies.size(); i++) {
            StarBeats.Body b = bodies.get(i);
            MapCamera.Spot s = camera.spot(b.x(), b.y(), 0);
            double up = Ease.out(passed[i], passed[i] + 0.5, t), big = camera.scale(s.depth());
            if (up < 0.02 || !s.shown() || s.depth() >= sunAt != behind) continue;
            double from = b.size(), high = from + (b.giant() >= 0 ? 0.5 : 0.75) * up * (b.size() < 0.17 ? 0.6 : 1);
            MapCamera.Spot low = camera.spot(b.x(), b.y(), from * 0.9), top = camera.spot(b.x(), b.y(), high);
            line(low, top, 0.05 * big, colour, 0.3);
            line(low, top, 0.018 * big, mix(colour, 0xFFFFFF, 0.55), 0.95);
            space.glow(space.x(top), space.y(top), 0.16 * big, colour, 0.9);
            double flash = Ease.soft(passed[i], passed[i] + 0.12, t) * (1 - Ease.soft(passed[i] + 0.2, passed[i] + 1, t));
            space.glow(space.x(s), space.y(s), b.size() * 2.1 * big, way.mid, 0.4 * flash);
            if (behind || b.giant() >= 0) continue;
            double[] sun = camera.facing(-b.x(), -b.y(), 0);
            for (int l = 0; l < (few ? 5 : 11); l++) {
                double x = 1.7 * hash(i * 31 + l, 1) - 0.85, y = 1.7 * hash(i * 31 + l, 2) - 0.85, z = 1 - x * x - y * y;
                if (z < 0.1 || (x * sun[0] + y * sun[1] + Math.sqrt(z) * sun[2]) / Math.hypot(b.x(), b.y()) > -0.05) continue;
                space.glow(space.x(s) + x * b.size() * big, space.y(s) - y * b.size() * big, 0.045 * big, 0xFFC860, up);
            }
        }
        space.flush();
    }

    private void line(MapCamera.Spot a, MapCamera.Spot b, double wide, int rgb, double k) {
        int c = (int) (255 * Math.min(1, k)) << 24 | rgb & 0xFFFFFF;
        space.soft(space.x(a), space.y(a), space.x(b), space.y(b), wide, c, c);
    }

    private static int mix(int a, int b, double k) {
        int c = 0;
        for (int s = 0; s < 24; s += 8) c |= (int) Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return c;
    }

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    // ---- what is solid --------------------------------------------------------------------------------------------------

    /** The sun and its worlds, each at its true place, in a measure where the sun is as far off as a sun is drawn. */
    private void worlds() {
        double[] eye = camera.eye();
        double unit = MapBodies.SUN_AT / camera.distance();
        record Thing(double depth, Runnable draw) {}
        List<Thing> things = new ArrayList<>();
        double big = StarBeats.sun(kind);
        things.add(new Thing(away(eye, 0, 0) - big, () -> balls.star(kind, -eye[0] * unit, -eye[1] * unit, -eye[2] * unit, big * unit, seed)));
        double turned = camera.turned();
        int shine = MapBodies.shine(kind);
        for (int i = 0; i < bodies.size(); i++) {
            StarBeats.Body b = bodies.get(i);
            MapBodies.Looks l = looks[i];
            String key = "won/" + i;
            double len = Math.max(1e-6, Math.hypot(b.x(), b.y()));
            // As on the map: from the sun, and a little from over the viewer's shoulder. Kept still, so that no world is made again as the view turns.
            double[] on = StarBeats.looks(bodies, StarBeats.OVER);
            double[] light = {-b.x() / len - on[0] * 0.45, 0.45, -b.y() / len - on[1] * 0.45};
            things.add(new Thing(away(eye, b.x(), b.y()) - b.size(), () -> balls.planet(key, l, (b.x() - eye[0]) * unit, -eye[1] * unit, (b.y() - eye[2]) * unit, b.size() * unit, light, shine, false)));
        }
        things.sort(Comparator.comparingDouble(Thing::depth).reversed());
        sky.enter(cx, cy);
        balls.begin(sky.pen(), camera.axes()[2], Util.getMillis() / 1000.0 % 100000);
        for (Thing t : things) t.draw.run();
        sky.done();
        sky.leave();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private static double away(double[] eye, double x, double y) { return Math.sqrt((x - eye[0]) * (x - eye[0]) + eye[1] * eye[1] + (y - eye[2]) * (y - eye[2])); }

    // ---- ships ----------------------------------------------------------------------------------------------------------

    private record Flying(StarBeats.Ship ship, ShipLayout design, MapCamera.Spot at, double dx, double dy) {}

    private List<Flying> flying(double t) {
        List<Flying> out = new ArrayList<>();
        double[] on = StarBeats.looks(bodies, t);
        for (StarBeats.Ship s : StarBeats.ships(way, t - ring.starts(), few, theirs.isPresent())) {
            ShipLayout d = (s.ours() ? ours.or(() -> theirs) : theirs).orElse(null);
            if (d == null) continue;
            double x = -on[1] * s.right() + on[0] * s.away(), y = on[0] * s.right() + on[1] * s.away();
            MapCamera.Spot at = camera.spot(x, y, s.h());
            if (at.shown()) out.add(new Flying(s, d, at, -on[1] * s.toRight() + on[0] * s.toAway(), on[0] * s.toRight() + on[1] * s.toAway()));
        }
        out.sort(Comparator.comparingDouble((Flying f) -> f.at.depth()).reversed());
        return out;
    }

    private void fly(GuiGraphics g, Flying f) {
        StarBeats.Ship s = f.ship;
        double x = space.x(f.at), y = space.y(f.at), long_ = s.size() * camera.scale(f.at.depth()) * s.k();
        if (long_ < 2) return;
        if (s.wreck()) for (int i = 0; i < (few ? 4 : 12); i++) { // what has come off it
            double a = hash(i, 5) * 6.283, r = long_ * (0.4 + 0.5 * hash(i, 6));
            space.glow(x + Math.cos(a) * r, y + Math.sin(a) * r * 0.7, 1.6 + 1.6 * hash(i, 7), 0xFF8040, 0.4 + 0.3 * hash(i, 8));
        }
        else space.glow(x, y, long_ * 0.8, 0x7FE3D4, 0.16);
        space.flush();
        int paint = s.ours() && ours.isPresent() ? ShipClient.speciesPaint(Minecraft.getInstance().player) : -1;
        if (s.wreck()) RenderSystem.setShaderColor(0.5f, 0.45f, 0.45f, 1);
        ShipPreview.fly(g, f.design, x, y, (float) long_, (float) camera.bearing(f.dx, f.dy), (float) camera.tipDegrees(), (float) s.bank(), paint);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        space.resume();
    }

    /** The paint of the player's own ship. */
    public static int ownPaint() { return ShipClient.speciesPaint(Minecraft.getInstance().player); }

    /** A ship in the world that is only drawn, {@code yaw} degrees round and its nose {@code dip} degrees down, at a place from the view. */
    public static void hover(ShipLayout d, double x, double y, double z, double yaw, double dip, int paint, MultiBufferSource.BufferSource buffers, int light) {
        PoseStack ps = new PoseStack();
        ps.translate(x, y, z);
        ps.mulPose(Axis.YP.rotationDegrees((float) -yaw));
        ps.mulPose(Axis.XP.rotationDegrees((float) dip));
        ShipClient.ShipRenderer.draw(d, ps, buffers, light, OverlayTexture.NO_OVERLAY, paint);
        buffers.endBatch();
    }

    @Override
    public void close() { sky.close(); }
}
