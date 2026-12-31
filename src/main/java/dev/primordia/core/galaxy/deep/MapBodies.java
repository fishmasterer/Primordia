package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.SkyPixels;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarSystem;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The bodies of a system on the galaxy map: the same suns, planets, giants and rings as {@link DeepScene} shows a ship,
 * but close together, cut finer, and lit so that the side toward the viewer can be made out. Each planet is made once
 * and kept until the light on it changes. Pure, like the scene: it draws with a {@link Pen}, the eye at 0.
 */
public final class MapBodies {
    /** The sun is drawn this far off, whatever its true distance: scale everything else to match. */
    public static final double SUN_AT = DeepScene.SHELL;
    /** A planet nobody has read yet: plain grey ground. */
    public static final BallLook UNREAD = new BallLook(List.of(0x6E8198, 0x5E7088, 0x7E90A6), 0, 0, false, 0, 0, 0, false, -1);
    /** Cells along a face of a planet, of a small one such as a moon, and of what is shown until those are made. */
    private static final int FINE = 64, SMALL = 40, ROUGH = 8;

    /**
     * What a planet or a giant looks like.
     *
     * @param look  a planet's, or null for a giant
     * @param giant a giant's colours ({@link StarSystem#colours}), and {@code ring} its ring ({@link StarSystem#ring})
     */
    public record Looks(BallLook look, long seed, int giant, int ring) {
        public static Looks planet(BallLook look, long seed) {
            // Less cloud than in flight, so a planet can be told by its land.
            return new Looks(new BallLook(look.grounds(), look.sea(), look.seaShare(), look.molten(), look.cloud() * 0.4, look.clouds(), look.ice(), look.craters(), look.air()).on(look.map()), seed, 0, 0);
        }

        public static Looks giant(int look, int ring, long seed) {
            return new Looks(null, seed, look, ring);
        }

        /** The colour a planet leaves along its orbit: its air's, or its ground's. */
        public int tint() {
            return look == null ? Grain.mix(StarSystem.colours(giant)[0], 0xFFFFFF, 0.2) : look.air() >= 0 ? look.air() : look.grounds().get(0);
        }
    }

    private static final class Made {
        Looks looks;
        int light;
        BallMesh mesh;
        CompletableFuture<BallMesh> next;
        long used;
    }

    private final Executor elsewhere;
    private final DeepScene scene;
    private final Map<String, Made> made = new HashMap<>();
    private Pen pen;
    private long frame;

    /** @param elsewhere where planets are made, so that no frame waits for one */
    public MapBodies(Executor elsewhere) {
        this.elsewhere = elsewhere;
        scene = new DeepScene(elsewhere, 700);
    }

    /** Everything drawn here keeps its true place, so nothing starts the depth over between one body and the next. */
    private record Level(Pen to, double widest) implements Pen {
        @Override public void ink(Ink ink, boolean depth) { to.ink(ink, depth); }
        @Override public void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd) { to.patch(a, b, c, d, ca, cb, cc, cd); }
        @Override public void glow(double x, double y, double z, double r, int rgb, double k) { if (r <= widest) to.glow(x, y, z, r, rgb, k); }
        @Override public void ball(BallMesh mesh, double x, double y, double z, double r) { to.ball(mesh, x, y, z, r); }
        @Override public void fresh() {}
    }

    /** Starts a frame. {@code on} is the way the eye looks. */
    public void begin(Pen pen, double[] on, double seconds) {
        begin(pen, on, seconds, Double.MAX_VALUE);
    }

    /** @param widest soft light wider than this is left out, as in a picture with a frame round it */
    public void begin(Pen pen, double[] on, double seconds, double widest) {
        this.pen = new Level(pen, widest);
        frame++;
        if (frame % 200 == 0) made.values().removeIf(m -> frame - m.used > 1200);
        scene.with(this.pen, new DeepScene.Eye(0, 0, 0, seconds, on, new double[3], 0, 0, new double[]{0, 0, 1}, false));
    }

    private static DeepScene.Ball ball(double x, double y, double z, double r) {
        double d = Math.max(r * 1.02, Math.sqrt(x * x + y * y + z * z));
        double[] to = DeepScene.unit(x, y, z), side = Math.abs(to[1]) > 0.98 ? DeepScene.unit(0, -to[2], to[1]) : DeepScene.unit(-to[2], 0, to[0]);
        double[] up = {side[1] * to[2] - side[2] * to[1], side[2] * to[0] - side[0] * to[2], side[0] * to[1] - side[1] * to[0]};
        return new DeepScene.Ball(x, y, z, r, d / r, to, side, up);
    }

    /** The sun, or a black hole, {@link #SUN_AT} off; {@code r} is its size there. */
    public void star(Star.Kind kind, double x, double y, double z, double r, long seed) {
        if (kind == Star.Kind.BLACK_HOLE) scene.hole(ball(x, y, z, r), SkyPixels.sunLook(kind));
        else scene.sun(ball(x, y, z, r), SkyPixels.sunLook(kind), seed);
    }

    /** The colour of a star's light on what goes round it. */
    public static int shine(Star.Kind kind) {
        return Grain.mix(SkyPixels.sunLook(kind).glow(), 0xFFFFFF, kind == Star.Kind.BLACK_HOLE ? 0.25 : 0.7);
    }

    /**
     * A planet or a giant.
     *
     * @param key   which one it is: it is drawn as it was until it is made anew
     * @param light the way its light comes from
     */
    public void planet(String key, Looks l, double x, double y, double z, double r, double[] light, int sun, boolean small) {
        light = DeepScene.unit(light[0], light[1], light[2]);
        DeepScene.Ball at = ball(x, y, z, r);
        BallMesh mesh = mesh(key, l, light, sun, small ? SMALL : FINE);
        int air = l.look == null ? l.tint() : l.look.air();
        if (air >= 0) scene.air(at, air, light, l.look == null ? 0.7 : 1);
        pen.ball(mesh, x, y, z, r);
        if (air >= 0) scene.haze(at, air, light);
        PlanetCharacter.Sky ring = l.look == null ? DeepScene.ringed(l.ring, StarSystem.colours(l.giant)) : null;
        if (ring != null) scene.around(at, ring, light, sun, l.seed);
    }

    /**
     * A planet that changes: as {@code now} where it is turned {@code way} to within {@code angle}, and still as {@code was} elsewhere. Its edge
     * moves in steps, so that few balls are made for it.
     */
    public void changing(String key, Looks was, Looks now, double[] way, double angle, double x, double y, double z, double r, double[] light, int sun) {
        light = DeepScene.unit(light[0], light[1], light[2]);
        BallMesh before = mesh(key + "/was", was, light, sun, FINE), after = mesh(key + "/now", now, light, sun, FINE);
        int step = (int) Math.round(angle / Math.PI * STEPS);
        BallMesh mesh = step <= 0 ? before : step >= STEPS ? after : null;
        if (mesh == null) {
            if (joined == null || joinedOf[0] != before || joinedOf[1] != after || joinedStep != step) {
                joined = BallMesh.joined(after, before, way, Math.cos(step * Math.PI / STEPS));
                joinedOf = new BallMesh[]{before, after};
                joinedStep = step;
            }
            mesh = joined;
        }
        int air = step * 2 >= STEPS ? now.look.air() : was.look.air();
        DeepScene.Ball at = ball(x, y, z, r);
        if (air >= 0) scene.air(at, air, light, 1);
        pen.ball(mesh, x, y, z, r);
        if (air >= 0) scene.haze(at, air, light);
    }

    /** How many places the edge of a change stops at on its way round. */
    public static final int STEPS = 40;
    private BallMesh joined;
    private BallMesh[] joinedOf = new BallMesh[2];
    private int joinedStep;

    /** The moons and the ring of a planet, as they go round it. */
    public void round(PlanetCharacter.Sky sky, double x, double y, double z, double r, double[] light, int sun, long seed) {
        scene.around(ball(x, y, z, r), sky, DeepScene.unit(light[0], light[1], light[2]), sun, seed);
    }

    /** Whether every planet asked for so far is as fine as it gets. */
    public boolean ready() {
        return made.values().stream().allMatch(m -> m.next == null);
    }

    private BallMesh mesh(String key, Looks l, double[] light, int sun, int n) {
        Made m = made.computeIfAbsent(key, k -> new Made());
        m.used = frame;
        int lit = (int) Math.round(light[0] * 50) * 40009 + (int) Math.round(light[1] * 50) * 211 + (int) Math.round(light[2] * 50) + sun * 31 + n;
        if (m.next != null && m.next.isDone()) {
            if (!m.next.isCompletedExceptionally()) m.mesh = m.next.join();
            m.next = null;
        }
        if (m.next == null && (!l.equals(m.looks) || m.light != lit)) {
            if (m.mesh == null || !l.equals(m.looks)) m.mesh = make(l, light, sun, ROUGH);
            m.looks = l;
            m.light = lit;
            m.next = CompletableFuture.supplyAsync(() -> make(l, light, sun, n), elsewhere);
        }
        return m.mesh;
    }

    static BallMesh make(Looks l, double[] light, int sun, int n) {
        BallMesh mesh;
        if (l.look == null) {
            int[] c = StarSystem.colours(l.giant);
            mesh = BallMesh.still(null, BallMesh.giant(l.seed, c[0], c[1], n), light, sun, 0, 1);
        } else {
            BallGround ground = new BallGround(l.look, l.seed);
            mesh = BallMesh.planet(calm(ground, 1.6 / n), n, light, sun, l.look.air());
            if (l.look.cloud() > 0) mesh = BallMesh.still(mesh, BallMesh.clouds(ground, l.look.clouds(), n), light, sun, 1.012, 1.02);
        }
        for (int i = 0; i < mesh.rgb.length; i++) mesh.rgb[i] = settled(mesh.rgb[i]);
        return mesh;
    }

    /** The same ground with each spot like those round it, and level: the map shows a planet's lands, not every cell of them. */
    private static Globe calm(Globe ground, double reach) {
        return way -> {
            Globe.Spot here = ground.at(way);
            double[] side = Math.abs(way[1]) > 0.9 ? DeepScene.unit(0, -way[2], way[1]) : DeepScene.unit(-way[2], 0, way[0]);
            double[] up = {side[1] * way[2] - side[2] * way[1], side[2] * way[0] - side[0] * way[2], side[0] * way[1] - side[1] * way[0]};
            int r = 0, g = 0, b = 0, all = 0;
            for (int i = 0; i < 9; i++) {
                double u = (i % 3 - 1) * reach, v = (i / 3 - 1) * reach;
                Globe.Spot s = i == 4 ? here : ground.at(DeepScene.unit(way[0] + side[0] * u + up[0] * v, way[1] + side[1] * u + up[1] * v, way[2] + side[2] * u + up[2] * v));
                if (s.height() == 0 != (here.height() == 0)) continue; // a coast stays a coast
                r += s.rgb() >> 16 & 255;
                g += s.rgb() >> 8 & 255;
                b += s.rgb() & 255;
                all++;
            }
            return new Globe.Spot(here.height() == 0 ? 0 : 1, here.rise() * 0.5, r / all << 16 | g / all << 8 | b / all, here.shines());
        };
    }

    /** The sky's own light, which lies over everything on the map, and how much of it. */
    private static final int DUSK = 0x3D4283;
    private static final double VEIL = 0.19, GREYED = 0.06;

    /** A colour as it sits in the map's sky: no darker or brighter than what is behind it bears. */
    private static int settled(int argb) {
        int grey = (int) (0.3 * (argb >> 16 & 255) + 0.55 * (argb >> 8 & 255) + 0.15 * (argb & 255));
        return 0xFF000000 | Grain.mix(Grain.mix(argb & 0xFFFFFF, grey * 0x10101, GREYED), DUSK, VEIL);
    }

    // ---- a belt -----------------------------------------------------------------------------------------------

    /** A belt is drawn in this many pieces, so that what is behind a planet is behind it. */
    public static final int PIECES = 16;
    private static final int ROCKS = 1900;
    private static final int[] STONE = {0x8E8A86, 0x8E8A86, 0xA08468, 0xA9CDE8};

    /**
     * A belt round a sun at 0, in pieces from east round by south.
     *
     * @param radius how far out it is, {@code half} how far it reaches to each side
     */
    public static BallMesh[] belt(double radius, double half, long seed, int sun) {
        BallMesh[] out = new BallMesh[PIECES];
        int each = ROCKS / PIECES;
        for (int p = 0; p < PIECES; p++) {
            float[] at = new float[each * 6 * 12];
            int[] rgb = new int[each * 6];
            int n = 0;
            for (int i = 0; i < each; i++) {
                long s = seed + p * 7919L + i * 13L;
                double a = 2 * Math.PI * (p + Grain.unit(s)) / PIECES, far = radius + half * (Grain.unit(s + 1) + Grain.unit(s + 2) - 1) * 1.25;
                double big = Grain.unit(s + 3), r = 0.006 + 0.02 * big * big * big, lean = Grain.unit(s + 4) * Math.PI / 2;
                double x = Math.cos(a) * far, y = (Grain.unit(s + 5) - 0.5) * half * 0.6, z = Math.sin(a) * far;
                int c = Grain.scale(STONE[(int) (Grain.unit(s + 6) * STONE.length)], 0.8 + 0.4 * Grain.unit(s + 7));
                double[] in = DeepScene.unit(-x, -y, -z);
                double[][] axes = {{Math.cos(lean), 0, Math.sin(lean)}, {0, 1, 0}, {-Math.sin(lean), 0, Math.cos(lean)}};
                for (int side = 0; side < 6; side++) {
                    double way = side % 2 == 0 ? 1 : -1;
                    double[] f = axes[side / 2], u = axes[(side / 2 + 1) % 3], v = axes[(side / 2 + 2) % 3], mid = {x, y, z};
                    for (int k = 0; k < 4; k++) for (int q = 0; q < 3; q++)
                        at[n * 12 + k * 3 + q] = (float) (mid[q] + r * (way * f[q] + (k == 0 || k == 1 ? -1 : 1) * 0.9 * u[q] + (k == 0 || k == 3 ? -1 : 1) * 0.9 * v[q]));
                    rgb[n++] = 0xFF000000 | Grain.lit(c, sun, Math.max(side == 2 ? 0.72 : 0.42, 0.42 + 0.58 * way * (f[0] * in[0] + f[1] * in[1] + f[2] * in[2])));
                }
            }
            out[p] = BallMesh.of(at, rgb);
        }
        return out;
    }

    /** One piece of a belt, its sun here and {@code unit} the size of one of its units. */
    public void rocks(BallMesh piece, double x, double y, double z, double unit) {
        pen.ball(piece, x, y, z, unit);
    }
}
