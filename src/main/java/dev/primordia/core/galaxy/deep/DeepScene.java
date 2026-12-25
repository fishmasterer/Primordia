package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.Asteroids;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.SkyPixels;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarDrift;
import dev.primordia.core.galaxy.StarPairs;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.ship.SpeedFeel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Everything seen in the Deep in front of its {@link Backdrop}: stars, this system's sun, planets, moons, rings and
 * belt, and the dust a ship flies through (docs/the-deep.md, "How it looks"). Bodies are far past where the game draws
 * blocks, so each is drawn at one distance, as much smaller as it is brought nearer, from the furthest forward. Pure:
 * it draws with a {@link Pen}, the same for the game and for a preview.
 */
public final class DeepScene {
    /** How far off bodies and stars are drawn: inside the shortest view distance. */
    public static final double SHELL = 60;

    /**
     * What the scene is seen from and in.
     *
     * @param look   the way the eye looks: nothing well outside the view is drawn
     * @param speed  how the eye moves, blocks a second
     * @param blocks how far off the game draws blocks: a belt's rocks nearer than that are real
     * @param bend   how hard starlight bends round a fast ship ({@link SpeedFeel}), and {@code way} the way it goes
     * @param lines  whether stars are drawn out into lines
     */
    public record Eye(double x, double y, double z, double seconds, double[] look, double[] speed, double blocks, double bend, double[] way, boolean lines) {}

    /**
     * What is round this star.
     *
     * @param stars   the galaxy's other stars, two numbers each, as the server sends them
     * @param colours each {@link Star.Kind}'s colour on the galaxy map
     */
    public record Place(SystemLayout layout, Star.Kind kind, StarPairs.Pair pair, int[] stars, int[] colours,
                        Function<SystemLayout.Body, BallLook> looks, Function<SystemLayout.Body, PlanetCharacter.Sky> heavens) {}

    /** How finely balls are cut, by how much of the view they fill. */
    private static final int[] CUTS = {6, 12, 24, 40, 64, 96, 128};

    private final Executor elsewhere;
    /** How many cells there are to a radian of view: more where the view is a small part of a large screen. */
    private final double fine;
    private Pen pen;
    private Eye eye;
    private Descent.Aim aim;

    /** @param elsewhere where planets are made, so that no frame waits for one */
    public DeepScene(Executor elsewhere) {
        this(elsewhere, 170);
    }

    DeepScene(Executor elsewhere, double fine) {
        this.elsewhere = elsewhere;
        this.fine = fine;
    }

    /** Draws bodies one at a time from here on, for {@link MapBodies}; {@link #draw} draws them all by itself. */
    void with(Pen pen, Eye eye) {
        this.pen = pen;
        this.eye = eye;
        if (++frame % 200 == 0) kept.values().removeIf(k -> frame - k.used > STALE);
    }

    // ---- what is kept -----------------------------------------------------------------------------------------

    private record Key(Object what, long seed, int cut, int light) {}

    private static final class Kept {
        final AtomicReference<Object> made = new AtomicReference<>();
        long used;
    }

    private final Map<Key, Kept> kept = new HashMap<>();
    private long frame;
    /** Things not drawn for this many frames are let go. */
    private static final int STALE = 1200;

    /** A thing made once, or null while it is being made. Small ones are made at once. */
    @SuppressWarnings("unchecked")
    private <T> T keep(Key key, boolean now, java.util.function.Supplier<T> make) {
        Kept k = kept.get(key);
        if (k == null) {
            Kept fresh = k = new Kept();
            kept.put(key, k);
            if (now) k.made.set(make.get());
            else elsewhere.execute(() -> fresh.made.set(make.get()));
        }
        k.used = frame;
        return (T) k.made.get();
    }

    /** The finest cut worth drawing at this size (the angle from a ball's middle to its edge) that is ready, or the coarsest. */
    private <T> T cut(Object what, long seed, int light, double angle, int most, java.util.function.IntFunction<T> make) {
        int want = 0;
        while (want < CUTS.length - 1 && CUTS[want] < angle * fine && CUTS[want] < most) want++;
        for (int i = want; i > 0; i--) {
            int n = CUTS[i];
            if (i < want && !kept.containsKey(new Key(what, seed, n, light))) continue;
            T made = keep(new Key(what, seed, n, light), false, () -> make.apply(n));
            if (made != null) return made;
        }
        return keep(new Key(what, seed, CUTS[0], light), true, () -> make.apply(CUTS[0]));
    }

    // ---- the whole --------------------------------------------------------------------------------------------

    public void draw(Pen pen, Eye eye, Place place) {
        draw(pen, eye, place, null);
    }

    /** @param aim where the ship will come down, to be marked on its planet, or null */
    public void draw(Pen pen, Eye eye, Place place, Descent.Aim aim) {
        this.aim = aim;
        this.pen = pen;
        this.eye = eye;
        if (++frame % 200 == 0) kept.values().removeIf(k -> frame - k.used > STALE);
        stars(place);
        SystemLayout s = place.layout;
        if (s == null) return;
        List<SystemLayout.Body> far = new ArrayList<>(s.bodies());
        // By how far off their edges are, not their middles: a sun's may be nearer than a planet's that is in front of it.
        far.sort(Comparator.comparingDouble((SystemLayout.Body b) -> edge(b)).reversed());
        comet(s.sun());
        Rocks rocks = s.belt().isEmpty() ? null : keep(new Key("belt", s.star(), 0, s.belt().hashCode()), false, () -> new Rocks(s));
        if (rocks != null) measure(rocks, s.sun());
        int sun = sunlight(place);
        double before = Double.MAX_VALUE;
        for (SystemLayout.Body b : far) {
            double d = edge(b);
            if (rocks != null) belt(rocks, s.sun(), sun, before, d);
            before = d;
            if (inView(b)) body(place, s, b, sun);
        }
        if (rocks != null) belt(rocks, s.sun(), sun, before, 0);
        motes();
    }

    /** How far off the edge of a body is seen. Of two balls apart, the one whose edge is nearer is never behind the other. */
    private double edge(SystemLayout.Body b) {
        double d = b.distance(eye.x, eye.y, eye.z);
        return Math.sqrt(Math.max(0, d * d - b.radius() * b.radius()));
    }

    /** The cosine of the widest angle from the middle of the view to its corner that is drawn for: the game's widest view, on a wide screen, with a boost. */
    private static final double WIDEST = 0.2;

    private boolean ahead(double x, double y, double z, double len) {
        return x * eye.look[0] + y * eye.look[1] + z * eye.look[2] > WIDEST * len;
    }

    /** Whether any of a body, its glow, its ring or its moons may be in view. */
    private boolean inView(SystemLayout.Body b) {
        double x = b.x() - eye.x, y = b.y() - eye.y, z = b.z() - eye.z, d = Math.sqrt(x * x + y * y + z * z), wide = b.radius() * 7;
        if (d <= wide) return true;
        double off = Math.acos(Math.max(-1, Math.min(1, (x * eye.look[0] + y * eye.look[1] + z * eye.look[2]) / d)));
        return off - Math.asin(wide / d) < Math.acos(WIDEST);
    }

    /** The colour of the light a system's planets get. */
    private static int sunlight(Place p) {
        Star.Kind kind = p.pair == null ? p.kind : p.pair.primary();
        return Grain.mix(SkyPixels.sunLook(kind).glow(), 0xFFFFFF, kind == Star.Kind.BLACK_HOLE ? 0.25 : 0.7);
    }

    // ---- stars ------------------------------------------------------------------------------------------------

    /** Stars too far off to visit, thicker along the galaxy's plane: way, size, colour and brightness. */
    private record Speck(double x, double y, double z, double r, int rgb, double k) {}

    private static final Speck[] SPECKS = new Speck[1500];
    private static final int[] STARLIGHT = {0xC8D6FF, 0xFFFFFF, 0xFFE2C0, 0xA9C4FF, 0xFFC79A};

    static {
        SplittableRandom r = new SplittableRandom(23);
        for (int i = 0; i < SPECKS.length; i++) {
            double a = r.nextDouble() * 2 * Math.PI, band = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5;
            double up = i % 3 == 0 ? Math.asin(r.nextDouble() * 2 - 1) : band * 0.45, big = r.nextDouble();
            SPECKS[i] = new Speck(Math.cos(a) * Math.cos(up) * SHELL, Math.sin(up) * SHELL, Math.sin(a) * Math.cos(up) * SHELL,
                    0.035 + 0.05 * big * big * big, STARLIGHT[r.nextInt(STARLIGHT.length)], 0.3 + 0.7 * r.nextDouble() * r.nextDouble());
        }
    }

    private void stars(Place place) {
        int[] sky = place.stars;
        for (int i = 0; i + 1 < sky.length; i += 2) star(place, sky, i, true);
        pen.ink(Pen.Ink.LIGHT, false);
        for (Speck s : SPECKS) bent(s.x, s.y, s.z, s.r, s.rgb, s.k, 0);
        double[] at = new double[4];
        for (int layer = 0; layer < StarDrift.WIDE.length; layer++) for (int i = 0; i < StarDrift.EACH; i++)
            if (StarDrift.seen(layer, i, eye.x, eye.y, eye.z, at))
                bent(at[0] * SHELL, at[1] * SHELL, at[2] * SHELL, 0.04 + 0.012 * (i % 5), STARLIGHT[i % STARLIGHT.length], at[3] * (0.35 + 0.08 * (i % 7)), 0);
        for (int i = 0; i + 1 < sky.length; i += 2) star(place, sky, i, false);
    }

    /** A star of the map, where it is from here: a bright square with four short rays, in a little soft light. */
    private void star(Place place, int[] sky, int i, boolean soft) {
        double a = (sky[i] >>> 16) / 65536.0 * 2 * Math.PI, up = (short) (sky[i] & 0xFFFF) / 65535.0 * Math.PI, k = (sky[i + 1] >> 8 & 255) / 255.0;
        Star.Kind kind = Star.Kind.values()[Math.min(Star.Kind.values().length - 1, sky[i + 1] & 255)];
        if (kind == Star.Kind.BLACK_HOLE) return; // nothing to see from afar
        double x = Math.cos(a) * Math.cos(up) * SHELL, y = Math.sin(up) * SHELL, z = Math.sin(a) * Math.cos(up) * SHELL;
        int c = place.colours[kind.ordinal()] & 0xFFFFFF;
        if (soft) bent(x, y, z, 0.45 + 0.9 * k, c, 0.5 * k + 0.08, -1);
        else {
            double r = 0.05 + 0.09 * k;
            if (k > 0.4) bent(x, y, z, r, c, 0.5 * k, k > 0.75 ? 5 : 3);
            bent(x, y, z, r, Grain.mix(c, 0xFFFFFF, 0.7), 0.55 + 0.45 * k, 0);
        }
    }

    /**
     * A star as seen from a fast ship: those ahead bunch toward the nose and turn blue, those behind spread out and redden.
     * On a boost each is drawn out into a short line of fading dots.
     */
    private void bent(double x, double y, double z, double r, int rgb, double k, int rays) {
        double len = Math.sqrt(x * x + y * y + z * z), fx = eye.way[0], fy = eye.way[1], fz = eye.way[2];
        double dx = x / len, dy = y / len, dz = z / len, cos = dx * fx + dy * fy + dz * fz;
        double px = dx - fx * cos, py = dy - fy * cos, pz = dz - fz * cos, plen = Math.sqrt(px * px + py * py + pz * pz);
        if (eye.bend <= 0.001 || plen < 1e-5) {
            if (ahead(dx, dy, dz, 1)) point(x, y, z, r, rgb, k, rays);
            return;
        }
        for (int i = 0; i < (eye.lines ? 4 : 1); i++) {
            double beta = eye.bend * (1 - 0.18 * i), c = SpeedFeel.seen(cos, beta), sn = Math.sqrt(Math.max(0, 1 - c * c)) / plen, shift = SpeedFeel.shift(cos, beta);
            if (!ahead(fx * c + px * sn, fy * c + py * sn, fz * c + pz * sn, 1)) continue;
            point((fx * c + px * sn) * len, (fy * c + py * sn) * len, (fz * c + pz * sn) * len, r, SpeedFeel.tint(rgb, shift), k * Math.min(1.6, shift) * (1 - 0.22 * i), rays);
        }
    }

    /** A square of light, its rays this many times as long as it is wide (0 for none), or a soft round one (-1). */
    private void point(double x, double y, double z, double r, int rgb, double k, int rays) {
        if (rays < 0) {
            pen.glow(x, y, z, r, rgb, k);
            return;
        }
        int c = 0xFF000000 | Grain.scale(rgb, Math.min(1, k));
        if (rays == 0) square(x, y, z, r, r, c);
        else {
            square(x, y, z, r * rays, r * 0.45, c);
            square(x, y, z, r * 0.45, r * rays, c);
        }
    }

    /** A flat patch facing the eye, upright. */
    private void square(double x, double y, double z, double wide, double tall, int argb) {
        double len = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z)), flat = Math.max(1e-9, Math.hypot(x, z));
        double rx = -z / flat * wide, rz = x / flat * wide, ux = -x * y / (flat * len) * tall, uy = flat / len * tall, uz = -z * y / (flat * len) * tall;
        pen.patch(new double[]{x - rx - ux, y - uy, z - rz - uz}, new double[]{x - rx + ux, y + uy, z - rz + uz},
                new double[]{x + rx + ux, y + uy, z + rz + uz}, new double[]{x + rx - ux, y - uy, z + rz - uz}, argb);
    }

    // ---- a body -----------------------------------------------------------------------------------------------

    /** A ball where it is drawn: its middle, its size there, how far off it truly is in its own radii, and the way to it with two ways across. */
    record Ball(double x, double y, double z, double r, double off, double[] to, double[] side, double[] up) {
        /** The angle from its middle to the edge of something round it this many times its size. */
        double angle(double times) { return Math.asin(Math.min(0.9999, times / off)); }

        /** Where the edge of that is seen, {@code turn} round. */
        double[] rim(double angle, double cos, double sin) {
            double c = Math.cos(angle) * SHELL, s = Math.sin(angle) * SHELL;
            return new double[]{to[0] * c + (side[0] * cos + up[0] * sin) * s, to[1] * c + (side[1] * cos + up[1] * sin) * s, to[2] * c + (side[2] * cos + up[2] * sin) * s};
        }
    }

    private Ball ball(double x, double y, double z, double radius) {
        double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z, d = Math.max(radius * 1.02, Math.sqrt(dx * dx + dy * dy + dz * dz)), k = SHELL / d;
        double[] to = unit(dx, dy, dz), side = Math.abs(to[1]) > 0.98 ? unit(0, -to[2], to[1]) : unit(-to[2], 0, to[0]);
        double[] up = {side[1] * to[2] - side[2] * to[1], side[2] * to[0] - side[0] * to[2], side[0] * to[1] - side[1] * to[0]};
        return new Ball(dx * k, dy * k, dz * k, radius * k, d / radius, to, side, up);
    }

    private void body(Place place, SystemLayout s, SystemLayout.Body b, int sun) {
        Ball at = ball(b.x(), b.y(), b.z(), b.radius());
        switch (b.kind()) {
            case SUN -> {
                sun(at, SkyPixels.sunLook(place.pair == null ? place.kind : place.pair.primary()), b.seed());
                if (place.pair != null) {
                    // A double star's second sun stands still beside the first, as large as on a planet's sky.
                    double r = b.radius() * PlanetHeavens.sun(place.pair).secondSize();
                    sun(ball(b.x() + b.radius() * 3.4, b.y() + b.radius() * 0.6, b.z() - b.radius() * 1.2, r), SkyPixels.sunLook(place.pair.companion()), b.seed() + 1);
                }
            }
            case BLACK_HOLE -> hole(at, SkyPixels.sunLook(Star.Kind.BLACK_HOLE));
            default -> {
                double[] light = unit(s.sun().x() - b.x(), s.sun().y() - b.y(), s.sun().z() - b.z());
                if (b.kind() == SystemLayout.Kind.GIANT) giant(at, b, light, sun);
                else planet(at, b, place.looks.apply(b), place.heavens.apply(b), light, sun);
            }
        }
    }

    private void planet(Ball at, SystemLayout.Body b, BallLook look, PlanetCharacter.Sky heavens, double[] light, int sun) {
        double angle = at.angle(1);
        if (look.air() >= 0) air(at, look.air(), light, 1);
        pen.fresh();
        int lit = java.util.Arrays.hashCode(light) * 31 + sun;
        pen.ball(this.<BallMesh>cut(look, b.seed(), lit, angle, 128, n -> BallMesh.planet(new BallGround(look, b.seed()), n, light, sun, look.air())), at.x, at.y, at.z, at.r);
        if (look.cloud() > 0 && angle > 0.012)
            cells(at, this.<BallMesh.Cells>cut(List.of("cloud", look), b.seed(), 0, angle * 0.8, 64, n -> BallMesh.clouds(new BallGround(look, b.seed()), look.clouds(), n)), light, sun, eye.seconds / 260, 1.038, 1.052);
        if (look.air() >= 0) haze(at, look.air(), light);
        lamps(at, look, light, angle);
        if (aim != null && aim.body().id().equals(b.id())) mark(at, aim.way(), look);
        if (heavens != null) around(at, heavens, light, sun, b.seed());
    }

    /** The mark's colour over land, and over a sea or the open sky. */
    public static final int LAND = 0xFFD24A, WET = 0x8FE6FF;

    /** Four corners round the spot a ship will come down on, laid on the ball, and a dot in it. */
    private void mark(Ball at, double[] way, BallLook look) {
        boolean wet = look.map() != null && look.map().wet(way);
        double[] east = Math.abs(way[1]) > 0.98 ? unit(1, 0, 0) : unit(-way[2], 0, way[0]);
        double[] south = {east[1] * way[2] - east[2] * way[1], east[2] * way[0] - east[0] * way[2], east[0] * way[1] - east[1] * way[0]};
        double[] v = new double[3];
        put(v, at, way[0], way[1], way[2], 1.06);
        // As large on the screen from near as from afar, within reason.
        double r = Math.max(0.035, Math.min(0.13, 0.03 * Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) / at.r)), beat = 1 + 0.08 * Math.sin(eye.seconds * 4);
        pen.ink(Pen.Ink.GLASS, false);
        for (int pass = 0; pass < 2; pass++) {
            double fat = pass == 0 ? 0.13 : 0;
            int c = pass == 0 ? 0xA0101824 : 0xFF000000 | (wet ? WET : LAND);
            for (int i = 0; i < 4; i++) {
                double sx = (i & 1) == 0 ? -1 : 1, sy = (i & 2) == 0 ? -1 : 1, out = beat, in = beat - 0.24, arm = beat - 0.68;
                laid(at, way, east, south, r, sx * (arm - fat), sy * (in - fat), sx * (out + fat), sy * (out + fat), c);
                laid(at, way, east, south, r, sx * (in - fat), sy * (arm - fat), sx * (out + fat), sy * (in + fat), c);
            }
            laid(at, way, east, south, r, -0.15 - fat, -0.15 - fat, 0.15 + fat, 0.15 + fat, c);
        }
    }

    /** A flat patch on a ball, from one corner to the other, in shares of {@code r} from the spot. */
    private void laid(Ball at, double[] way, double[] east, double[] south, double r, double x0, double y0, double x1, double y1, int argb) {
        double[][] v = new double[4][3], c = {{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (int i = 0; i < 4; i++) {
            double a = c[i][0] * r, b = c[i][1] * r;
            double[] w = unit(way[0] + east[0] * a + south[0] * b, way[1] + east[1] * a + south[1] * b, way[2] + east[2] * a + south[2] * b);
            put(v[i], at, w[0], w[1], w[2], 1.06);
        }
        pen.patch(v[0], v[1], v[2], v[3], argb);
    }

    /** The glow over the cities on a planet's night side, which carries further than their windows. */
    private void lamps(Ball at, BallLook look, double[] light, double angle) {
        double[] v = new double[3];
        for (CityLight c : look.cities()) {
            double[] w = c.way();
            double lit = w[0] * light[0] + w[1] * light[1] + w[2] * light[2];
            put(v, at, w[0], w[1], w[2], 1.01);
            // On the side towards the eye: from its spot on the ball, the eye is over the horizon.
            double over = -(v[0] * w[0] + v[1] * w[1] + v[2] * w[2]) / Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            double k = Grain.clamp(0.4 - lit * 4) * Grain.clamp(over * 3);
            if (k > 0.02) pen.glow(v[0], v[1], v[2], at.r * Math.max(c.size() * 1.5, 0.004 / Math.max(angle, 0.002)), c.who().rgb, k * 0.55);
        }
    }

    private void giant(Ball at, SystemLayout.Body b, double[] light, int sun) {
        int[] c = StarSystem.colours(StarSystem.look(b.seed()));
        air(at, Grain.mix(c[0], 0xFFFFFF, 0.2), light, 0.7);
        pen.fresh();
        cells(at, this.<BallMesh.Cells>cut("giant", b.seed(), 0, at.angle(1), 64, n -> BallMesh.giant(b.seed(), c[0], c[1], n)), light, sun, eye.seconds / 90, 0, 1);
        haze(at, Grain.mix(c[0], 0xFFFFFF, 0.3), light);
        PlanetCharacter.Sky ring = ringed(b, c);
        if (ring != null) around(at, ring, light, sun, b.seed());
    }

    /** One gas giant in three has a ring ({@link StarSystem#ring}). The moons round it are bodies of their own. */
    private static PlanetCharacter.Sky ringed(SystemLayout.Body b, int[] c) {
        return ringed(StarSystem.ring(b.seed()), c);
    }

    static PlanetCharacter.Sky ringed(int ring, int[] c) {
        if (ring == 0) return null;
        return new PlanetCharacter.Sky(List.of(), new PlanetCharacter.Ring((ring & 2) == 0 ? PlanetCharacter.RingKind.THIN : PlanetCharacter.RingKind.BROAD,
                Grain.mix(c[0], 0xE8E0D0, 0.6), ring >> 2), false, java.util.Optional.empty());
    }

    /** Cells that turn, lit as they are now. {@code low} is where their sides start, or 0 for cells with none. */
    private void cells(Ball at, BallMesh.Cells c, double[] light, int sun, double turn, double low, double high) {
        pen.ink(Pen.Ink.SOLID, true);
        double cos = Math.cos(turn), sin = Math.sin(turn);
        double[][] v = new double[4][3], u = new double[4][3];
        for (int i = 0; i < c.size(); i++) {
            double mx = c.mid()[i * 3] * cos - c.mid()[i * 3 + 2] * sin, my = c.mid()[i * 3 + 1], mz = c.mid()[i * 3] * sin + c.mid()[i * 3 + 2] * cos;
            if (!ahead(at.x + mx * at.r, at.y + my * at.r, at.z + mz * at.r, 0)) continue; // behind the eye
            boolean top = (at.x + mx * at.r * high) * mx + (at.y + my * at.r * high) * my + (at.z + mz * at.r * high) * mz < at.r * 0.1;
            if (!top && (low == 0 || at.to[0] * mx + at.to[1] * my + at.to[2] * mz > 0.5)) continue; // round the back
            int rgb = 0xFF000000 | BallMesh.lit(c.rgb()[i], sun, BallMesh.shade(mx * light[0] + my * light[1] + mz * light[2]));
            for (int k = 0; k < 4; k++) {
                int o = i * 12 + k * 3;
                double x = c.corners()[o] * cos - c.corners()[o + 2] * sin, y = c.corners()[o + 1], z = c.corners()[o] * sin + c.corners()[o + 2] * cos;
                put(v[k], at, x, y, z, high);
                if (low > 0) put(u[k], at, x, y, z, low);
            }
            if (top) pen.patch(v[0], v[1], v[2], v[3], rgb);
            if (low == 0 || c.open()[i] == 0) continue;
            int side = 0xFF000000 | Grain.scale(rgb & 0xFFFFFF, 0.8);
            for (int k = 0; k < 4; k++) if ((c.open()[i] >> k & 1) != 0) pen.patch(u[k], v[k], v[k + 1 & 3], u[k + 1 & 3], side);
        }
    }

    private static void put(double[] v, Ball at, double x, double y, double z, double out) {
        v[0] = at.x + x * at.r * out;
        v[1] = at.y + y * at.r * out;
        v[2] = at.z + z * at.r * out;
    }

    // ---- air --------------------------------------------------------------------------------------------------

    private static final int ROUND = 96;
    /** How far out each step of a planet's air reaches, in radii, and how bright it is: as the glow of a planet's sun, three flat steps. */
    private static final double[] AIR = {1, 1.03, 1.065, 1.11}, AIR_LIGHT = {0.75, 0.38, 0.15};

    /** Light in the air behind a ball: bright on the day side, none on the night's. */
    void air(Ball at, int rgb, double[] light, double much) {
        pen.ink(Pen.Ink.LIGHT, false);
        double in = at.angle(1), out = Math.cos(in);
        for (int step = 0; step < 3; step++) {
            double a0 = step == 0 ? in * 0.97 : at.angle(AIR[step]), a1 = at.angle(AIR[step + 1]);
            for (int i = 0; i < ROUND; i++) {
                double k = AIR_LIGHT[step] * much * day(at, light, out, i);
                if (k > 0.01) band(at, a0, a1, i, 0xFF000000 | Grain.scale(rgb, k));
            }
        }
    }

    /** The same air in front of a ball, thicker toward its edge. */
    void haze(Ball at, int rgb, double[] light) {
        pen.ink(Pen.Ink.GLASS, false);
        double in = at.angle(1), out = Math.cos(in);
        for (int step = 0; step < 3; step++) for (int i = 0; i < ROUND; i++) {
            int a = (int) (255 * (0.34 - 0.11 * step) * day(at, light, out, i));
            if (a > 3) band(at, in * (0.965 - 0.05 * step), in * (step == 0 ? 1 : 1.015 - 0.05 * step), i, a << 24 | Grain.mix(rgb, 0xFFFFFF, 0.25));
        }
    }

    /** How much daylight the edge of a ball gets, this far round, in steps. {@code flat} is how much of the ball's edge faces sideways. */
    private static double day(Ball at, double[] light, double flat, int i) {
        double a = 2 * Math.PI * (i + 0.5) / ROUND, c = Math.cos(a) * flat, s = Math.sin(a) * flat, back = Math.sqrt(1 - flat * flat), lit = 0;
        for (int k = 0; k < 3; k++) lit += (at.side[k] * c + at.up[k] * s - at.to[k] * back) * light[k];
        return Math.round(Grain.clamp((lit + 0.3) / 0.9) * 8) / 8.0;
    }

    private void band(Ball at, double a0, double a1, int i, int argb) {
        double t0 = 2 * Math.PI * i / ROUND, t1 = 2 * Math.PI * (i + 1) / ROUND, c0 = Math.cos(t0), s0 = Math.sin(t0), c1 = Math.cos(t1), s1 = Math.sin(t1);
        pen.patch(at.rim(a0, c0, s0), at.rim(a1, c0, s0), at.rim(a1, c1, s1), at.rim(a0, c1, s1), argb);
    }

    // ---- moons and rings --------------------------------------------------------------------------------------

    /** A planet's moons and ring round its ball, as its sky shows them from the ground (docs/planet-sky.md). */
    void around(Ball at, PlanetCharacter.Sky heavens, double[] light, int sun, long seed) {
        for (int i = 0; i < heavens.moons().size(); i++) {
            PlanetCharacter.Moon m = heavens.moons().get(i);
            double a = PlanetHeavens.orbit(i, m, eye.seconds / 40) * 2 * Math.PI, out = 2.6 + 1.3 * i, tilt = Math.toRadians(PlanetHeavens.tilt(i, m));
            double[] v = new double[3];
            put(v, at, Math.cos(a), Math.sin(a) * Math.sin(tilt), Math.sin(a) * Math.cos(tilt), out);
            // In the planet's shadow it is dark, but for what little light bends round.
            double along = Math.cos(a) * light[0] + Math.sin(a) * Math.sin(tilt) * light[1] + Math.sin(a) * Math.cos(tilt) * light[2];
            boolean dark = along < 0 && out * Math.sqrt(1 - along * along) < 0.95;
            int shine = dark ? 0x3A2420 : sun;
            double r = at.r * 0.16 * m.size(), angle = r / Math.max(1, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
            int own = i;
            pen.ball(this.<BallMesh>cut(m, own, java.util.Arrays.hashCode(light) * 31 + shine, angle, 40, n -> BallMesh.planet(MoonGround.of(m, own), n, light, shine, -1)), v[0], v[1], v[2], r);
        }
        PlanetCharacter.Ring ring = heavens.ring();
        if (ring.kind() == PlanetCharacter.RingKind.NONE) return;
        pen.ink(Pen.Ink.GLASS, true);
        double[] edges = PlanetHeavens.ringEdges(ring.kind());
        boolean broad = ring.kind() == PlanetCharacter.RingKind.BROAD;
        double lean = Math.toRadians(12 + ring.tilt()), up = Math.sin(lean), flat = Math.cos(lean);
        int lanes = broad ? 18 : 6, steps = 160;
        double[][] v = new double[4][3];
        for (int lane = 0; lane < lanes; lane++) {
            double thick = Grain.unit(seed + 600 + lane), r0 = edges[0] + (edges[1] - edges[0]) * lane / lanes, r1 = edges[0] + (edges[1] - edges[0]) * (lane + 1) / lanes, mid = (r0 + r1) / 2;
            if (thick < 0.14 && lane > 0 && lane < lanes - 1) continue; // a gap
            int rgb = Grain.lit(Grain.mix(Grain.scale(ring.colour(), 0.7), Grain.mix(ring.colour(), 0xFFFFFF, 0.3), Grain.unit(seed + 700 + lane)), sun, 1), a = (int) (255 * (0.35 + 0.55 * thick));
            for (int i = 0; i < steps; i++) {
                double t0 = 2 * Math.PI * i / steps, t1 = 2 * Math.PI * (i + 1) / steps, tm = (t0 + t1) / 2, x = Math.cos(tm) * mid, y = Math.sin(tm) * up * mid, z = Math.sin(tm) * flat * mid;
                double along = x * light[0] + y * light[1] + z * light[2];
                boolean dark = along < 0 && mid * mid - along * along < 1; // the planet's shadow lies across it
                put(v[0], at, Math.cos(t0), Math.sin(t0) * up, Math.sin(t0) * flat, r0);
                put(v[1], at, Math.cos(t0), Math.sin(t0) * up, Math.sin(t0) * flat, r1);
                put(v[2], at, Math.cos(t1), Math.sin(t1) * up, Math.sin(t1) * flat, r1);
                put(v[3], at, Math.cos(t1), Math.sin(t1) * up, Math.sin(t1) * flat, r0);
                pen.patch(v[0], v[1], v[2], v[3], a << 24 | Grain.scale(rgb, dark ? 0.1 : 0.94 + 0.12 * Grain.unit(seed + lane * 997L + i)));
            }
        }
    }

    // ---- suns and black holes ---------------------------------------------------------------------------------

    /** A sun: a boiling face of square cells, three flat steps of glow as on a planet's sky, and rays that come and go. */
    void sun(Ball at, SkyPixels.SunLook look, long seed) {
        double t = eye.seconds, in = at.angle(1), shine = look.shine();
        // Right by it the glow would fill the view, so there is less of it.
        double soft = shine / (1 + 2.2 * in);
        pen.glow(at.x, at.y, at.z, at.r * 5.2, look.glow(), 0.5 * soft);
        pen.glow(at.x, at.y, at.z, at.r * 2.7, look.glow(), 0.55 * soft);
        pen.ink(Pen.Ink.LIGHT, false);
        double[] far = {1, 1.09, 1.24, 1.5}, k = {0.5, 0.24, 0.1};
        for (int step = 0; step < 3; step++) {
            double a0 = step == 0 ? in * 0.97 : beyond(in, far[step]), a1 = beyond(in, far[step + 1]);
            for (int i = 0; i < ROUND; i++) band(at, a0, a1, i, 0xFF000000 | Grain.scale(look.glow(), k[step] * shine));
        }
        int rays = 34;
        for (int i = 0; i < rays; i++) {
            double own = Grain.unit(seed + 50 + i), a = 2 * Math.PI * (i + 0.8 * own) / rays + t * 0.004, beat = 0.5 + 0.5 * Math.sin(t * (0.25 + 0.3 * own) + own * 40);
            double tip = beyond(in, 1.14 + (0.12 + 0.42 * own * own) * (0.5 + 0.5 * beat)), wide = 0.035 + 0.05 * Grain.unit(seed + 90 + i);
            int root = 0xFF000000 | Grain.scale(look.rim(), 0.42 * shine * (0.4 + 0.6 * beat));
            double[] end = at.rim(tip, Math.cos(a), Math.sin(a));
            pen.patch(at.rim(in * 0.97, Math.cos(a - wide), Math.sin(a - wide)), end, end, at.rim(in * 0.97, Math.cos(a + wide), Math.sin(a + wide)), root, 0xFF000000, 0xFF000000, root);
        }
        pen.fresh();
        BallMesh.Cells c = this.<BallMesh.Cells>cut("sun", seed, 0, in, 64, n -> BallMesh.sun(seed, n));
        pen.ink(Pen.Ink.SOLID, true);
        double cos = Math.cos(t / 240), sin = Math.sin(t / 240);
        double[][] v = new double[4][3];
        int[] tones = {Grain.scale(look.rim(), 0.72), look.rim(), Grain.mix(look.rim(), look.body(), 0.5), look.body(), Grain.mix(look.body(), look.core(), 0.5), look.core()};
        for (int i = 0; i < c.size(); i++) {
            double mx = c.mid()[i * 3] * cos - c.mid()[i * 3 + 2] * sin, my = c.mid()[i * 3 + 1], mz = c.mid()[i * 3] * sin + c.mid()[i * 3 + 2] * cos;
            double toward = -((at.x + mx * at.r) * mx + (at.y + my * at.r) * my + (at.z + mz * at.r) * mz) / SHELL;
            if (toward < -0.12) continue;
            int heat = c.rgb()[i];
            double boil = 0.62 * (heat & 255) / 255.0 + 0.38 * (0.5 + 0.5 * Math.sin(t * 0.7 + (heat >> 8 & 255) / 255.0 * 12)), hot = 0.62 * Math.sqrt(Math.max(0, toward)) + 0.62 * boil - 0.17;
            int tone = (heat >> 16 & 1) != 0 ? hot > 0.62 ? 1 : 0 : 1 + (int) Math.max(0, Math.min(4, hot * 5.4 - 0.4));
            for (int q = 0; q < 4; q++) {
                int o = i * 12 + q * 3;
                put(v[q], at, c.corners()[o] * cos - c.corners()[o + 2] * sin, c.corners()[o + 1], c.corners()[o] * sin + c.corners()[o + 2] * cos, 1);
            }
            pen.patch(v[0], v[1], v[2], v[3], 0xFF000000 | tones[tone]);
        }
        pen.glow(at.x, at.y, at.z, at.r * 1.5, look.glow(), 0.1);
    }

    /** The angle to something this many radii out from a sun's middle; close by it is held in, or a halo would reach behind the eye. */
    private static double beyond(double in, double times) {
        return in + (times - 1) * Math.min(in, 0.45);
    }

    /** A black hole: nothing, with what is falling into it whirling round, and the light of its far side bent up over it. */
    void hole(Ball at, SkyPixels.SunLook look) {
        pen.glow(at.x, at.y, at.z, at.r * 5, look.glow(), 0.4);
        disc(at, look, false);
        pen.ink(Pen.Ink.LIGHT, false);
        double[] far = {1, 1.12, 1.3, 1.62}, k = {0.95, 0.5, 0.2};
        for (int step = 0; step < 3; step++) for (int i = 0; i < ROUND; i++) {
            double a = 2 * Math.PI * (i + 0.5) / ROUND, side = 0.62 + 0.38 * Math.abs(Math.sin(a));
            band(at, step == 0 ? at.angle(0.98) : at.angle(far[step]), at.angle(far[step + 1]), i, 0xFF000000 | Grain.scale(step == 0 ? look.core() : look.rim(), k[step] * side));
        }
        pen.ink(Pen.Ink.SOLID, false);
        for (int i = 0; i < ROUND; i++) band(at, 0, at.angle(1), i, 0xFF000000);
        disc(at, look, true);
    }

    private void disc(Ball at, SkyPixels.SunLook look, boolean near) {
        pen.ink(Pen.Ink.LIGHT, false);
        int lanes = 20, steps = 150;
        double[][] v = new double[4][3];
        for (int lane = 0; lane < lanes; lane++) {
            double r0 = 1.5 + 1.7 * lane / lanes, r1 = 1.5 + 1.7 * (lane + 1) / lanes, whirl = eye.seconds * 0.9 / Math.pow(r0, 1.5), out = lane / (double) (lanes - 1);
            int rgb = out < 0.3 ? Grain.mix(0xFFFFFF, 0xFFC67A, out / 0.3) : out < 0.6 ? Grain.mix(0xFFC67A, 0xE0609A, (out - 0.3) / 0.3) : Grain.mix(0xE0609A, look.glow(), (out - 0.6) / 0.3);
            for (int i = 0; i < steps; i++) {
                double t0 = 2 * Math.PI * i / steps + whirl, t1 = t0 + 2 * Math.PI / steps, tm = (t0 + t1) / 2, x = Math.cos(tm), z = Math.sin(tm);
                double off = x * at.to[0] + z * 0.2 * at.to[1] + z * at.to[2];
                if (off < 0 != near) continue;
                // Brighter where it comes toward the eye.
                double toward = Math.sin(tm) * at.to[0] - Math.cos(tm) * at.to[2];
                double clump = Grain.hills(77, Math.cos(tm - whirl) * 3 + 9, Math.sin(tm - whirl) * 3 + 9, lane * 0.8, 3);
                double k = (1.15 - 1.05 * out) * Grain.clamp(clump * 3.4 - 1.05) * (1 + 0.5 * toward) * (0.8 + 0.2 * Grain.unit(lane * 311L + i));
                put(v[0], at, Math.cos(t0), Math.sin(t0) * 0.2, Math.sin(t0), r0);
                put(v[1], at, Math.cos(t0), Math.sin(t0) * 0.2, Math.sin(t0), r1);
                put(v[2], at, Math.cos(t1), Math.sin(t1) * 0.2, Math.sin(t1), r1);
                put(v[3], at, Math.cos(t1), Math.sin(t1) * 0.2, Math.sin(t1), r0);
                pen.patch(v[0], v[1], v[2], v[3], 0xFF000000 | Grain.scale(rgb, Grain.clamp(k)));
            }
        }
    }

    /** One star in three has a comet: a light far out over its planets, its tail blown away from the sun. */
    private void comet(SystemLayout.Body sun) {
        long m = Grain.mix(sun.seed() + 53);
        if (sun.kind() != SystemLayout.Kind.SUN || Math.floorMod(m, 3) != 0) return;
        double a = (m >>> 8 & 1023) / 1023.0 * 2 * Math.PI, out = 1500 + 1900 * (m >>> 20 & 1023) / 1023.0, up = 700 + 600 * (m >>> 32 & 1023) / 1023.0;
        double hx = Math.cos(a) * out, hz = Math.sin(a) * out, len = Math.sqrt(hx * hx + up * up + hz * hz);
        for (int i = 0; i < 40; i++) {
            double far = i * i * 0.75, x = sun.x() + hx + hx / len * far - eye.x, y = sun.y() + up + up / len * far - eye.y, z = sun.z() + hz + hz / len * far - eye.z;
            double k = SHELL / Math.max(1, Math.sqrt(x * x + y * y + z * z));
            pen.glow(x * k, y * k, z * k, (i == 0 ? 30 : 16 + i * 2.2) * k, i == 0 ? 0xFFFFFF : 0xA8D8F8, i == 0 ? 1 : 0.5 * (1 - i / 40.0));
        }
    }

    // ---- the belt ---------------------------------------------------------------------------------------------

    /** A belt's rocks as seen from afar: the very lumps a ship finds there ({@link Asteroids}), and rubble too small to be blocks. */
    private static final class Rocks {
        /** Four numbers each: where it is and half its width. */
        final float[] at;
        final int[] rgb;
        final int lumps;
        /** How far each is from the eye this frame, or -1 where it isn't in view. */
        final float[] off;
        /** Bits of rubble to a lump. */
        static final int RUBBLE = 3;

        Rocks(SystemLayout s) {
            SystemLayout.Belt belt = s.belt().orElseThrow();
            int out = (int) Math.ceil((belt.radius() + belt.half()) / 16) + 1, cx = (int) Math.floor(s.sun().x() / 16), cz = (int) Math.floor(s.sun().z() / 16);
            List<Asteroids.Lump> found = new ArrayList<>();
            for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) Asteroids.in(s, cx + x, cz + z).ifPresent(found::add);
            lumps = found.size();
            int all = lumps * (1 + RUBBLE);
            at = new float[all * 4];
            rgb = new int[all];
            off = new float[all];
            // Kept from the sun's middle: a system may be four million blocks out, too far for these numbers to tell blocks apart.
            for (int i = 0; i < lumps; i++) {
                Asteroids.Lump l = found.get(i);
                int c = switch (l.kind()) {
                    case STONE -> 0x8E8A86;
                    case ORE -> 0xA08468;
                    case ICE -> 0xA9CDE8;
                };
                set(i, l.x() - s.sun().x(), l.y(), l.z() - s.sun().z(), l.radius(), c);
                for (int k = 0; k < RUBBLE; k++) {
                    long n = l.seed() + 10 + k * 5L;
                    double a = 2 * Math.PI * Grain.unit(n), r = belt.radius() + belt.half() * 1.25 * (Grain.unit(n + 1) + Grain.unit(n + 2) - 1);
                    set(lumps + i * RUBBLE + k, Math.cos(a) * r, (Grain.unit(n + 3) * 2 - 1) * belt.tall() * 0.9, Math.sin(a) * r, 0.5 + 0.6 * Grain.unit(n + 4), Grain.scale(c, 0.8));
                }
            }
        }

        private void set(int i, double x, double y, double z, double r, int c) {
            at[i * 4] = (float) x;
            at[i * 4 + 1] = (float) y;
            at[i * 4 + 2] = (float) z;
            at[i * 4 + 3] = (float) r;
            rgb[i] = c;
        }
    }

    /** The furthest rock drawn, in blocks. */
    private static final double FURTHEST = 4200;

    private void measure(Rocks rocks, SystemLayout.Body sun) {
        double ox = sun.x() - eye.x, oy = sun.y() - eye.y, oz = sun.z() - eye.z;
        for (int i = 0; i < rocks.off.length; i++) {
            double x = ox + rocks.at[i * 4], y = oy + rocks.at[i * 4 + 1], z = oz + rocks.at[i * 4 + 2], d = Math.sqrt(x * x + y * y + z * z);
            rocks.off[i] = d < FURTHEST && ahead(x, y, z, d) ? (float) d : -1;
        }
    }

    /** The rocks between two distances from the eye, so that what is behind a planet is behind it. */
    private void belt(Rocks rocks, SystemLayout.Body sun, int light, double far, double near) {
        pen.ink(Pen.Ink.GLASS, false);
        for (int i = 0; i < rocks.rgb.length; i++) {
            double d = rocks.off[i];
            if (d < near || d >= far || d <= 0) continue;
            double x = sun.x() + rocks.at[i * 4] - eye.x, y = sun.y() + rocks.at[i * 4 + 1] - eye.y, z = sun.z() + rocks.at[i * 4 + 2] - eye.z;
            double from = i < rocks.lumps ? eye.blocks : 24, show = Grain.clamp((d - from) / (i < rocks.lumps ? 16 : 40)) * Grain.clamp((FURTHEST - d) / 1200);
            if (show <= 0) continue;
            double k = SHELL / d, r = rocks.at[i * 4 + 3], seen = Math.max(r * k, 0.028);
            // Smaller than a point of light can be, it is dimmer instead.
            show *= Math.min(1, 0.35 + 0.65 * r * k / seen);
            // The side lit is the one toward the sun: full from the sun's side, thin against it.
            double sx = -rocks.at[i * 4], sy = -rocks.at[i * 4 + 1], sz = -rocks.at[i * 4 + 2], sl = Math.sqrt(sx * sx + sy * sy + sz * sz), face = -(x * sx + y * sy + z * sz) / (d * sl);
            int rgb = rocks.rgb[i], a = (int) (255 * show);
            x *= k;
            y *= k;
            z *= k;
            if (seen < 0.09) square(x, y, z, seen, seen, a << 24 | Grain.lit(rgb, light, 0.35 + 0.65 * (0.5 + 0.5 * face)));
            else block(x, y, z, seen, rgb, light, sx / sl, sy / sl, sz / sl, a);
        }
    }

    private static final int[][] SIDES = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}};

    /** A block with its three sides toward the eye, each lit by how it faces the sun. */
    private void block(double x, double y, double z, double r, int rgb, int light, double sx, double sy, double sz, int a) {
        double[] mid = {x, y, z}, sun = {sx, sy, sz};
        for (int[] s : SIDES) {
            double way = mid[s[0]] > 0 ? -1 : 1, face = mid[s[0]] + way * r;
            if (face * way > 0) continue;
            double[][] v = new double[4][3];
            for (int c = 0; c < 4; c++) {
                v[c][s[0]] = face;
                v[c][s[1]] = mid[s[1]] + (c == 0 || c == 1 ? -r : r) * 0.9;
                v[c][s[2]] = mid[s[2]] + (c == 0 || c == 3 ? -r : r) * 0.9;
            }
            pen.patch(v[0], v[1], v[2], v[3], a << 24 | Grain.lit(rgb, light, 0.16 + 0.84 * Math.max(0, way * sun[s[0]])));
        }
    }

    // ---- dust -------------------------------------------------------------------------------------------------

    private static final int MOTES = 170;
    /** The motes' cube, which repeats without end, in blocks; how much of a second each is drawn out over. */
    private static final double WIDE = 130, TRAIL = 0.045;

    /** Dust right by the ship, still until it moves: what tells you how fast you go with nothing else near. */
    private void motes() {
        double fast = Math.sqrt(eye.speed[0] * eye.speed[0] + eye.speed[1] * eye.speed[1] + eye.speed[2] * eye.speed[2]), show = Grain.clamp((fast - 4) / 40);
        if (show <= 0) return;
        pen.ink(Pen.Ink.LIGHT, false);
        for (int i = 0; i < MOTES; i++) {
            double x = near(Grain.unit(i * 3L + 1) * WIDE - eye.x), y = near(Grain.unit(i * 3L + 2) * WIDE - eye.y), z = near(Grain.unit(i * 3L + 3) * WIDE - eye.z), d = Math.sqrt(x * x + y * y + z * z);
            double k = show * 0.5 * Grain.clamp((WIDE / 2 - d) / 20) * Grain.clamp((d - 7) / 8);
            if (k <= 0.02 || !ahead(x, y, z, 0)) continue;
            double tx = eye.speed[0] * TRAIL, ty = eye.speed[1] * TRAIL, tz = eye.speed[2] * TRAIL;
            double[] w = {y * tz - z * ty, z * tx - x * tz, x * ty - y * tx};
            double len = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
            if (len < 1e-6) continue;
            for (int q = 0; q < 3; q++) w[q] *= 0.035 / len;
            int c = 0xFF000000 | Grain.scale(STARLIGHT[i % STARLIGHT.length], k), end = 0xFF000000 | Grain.scale(STARLIGHT[i % STARLIGHT.length], k * 0.2);
            pen.patch(new double[]{x - w[0], y - w[1], z - w[2]}, new double[]{x + tx - w[0], y + ty - w[1], z + tz - w[2]},
                    new double[]{x + tx + w[0], y + ty + w[1], z + tz + w[2]}, new double[]{x + w[0], y + w[1], z + w[2]}, c, end, end, c);
        }
    }

    private static double near(double d) {
        return d - WIDE * Math.floor(d / WIDE + 0.5);
    }

    static double[] unit(double x, double y, double z) {
        double len = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[]{x / len, y / len, z / len};
    }
}
