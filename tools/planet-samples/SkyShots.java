import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetCharacter.Day;
import dev.primordia.core.galaxy.PlanetCharacter.Giant;
import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.Ring;
import dev.primordia.core.galaxy.PlanetCharacter.RingKind;
import dev.primordia.core.galaxy.PlanetCharacter.Sky;
import dev.primordia.core.galaxy.PlanetCharacter.Spin;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.StarPairs;
import dev.primordia.core.galaxy.Star;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;

/**
 * Draws planet skies as PlanetSkyEffects does (docs/planet-sky.md), from the same numbers ({@link PlanetHeavens},
 * {@link PlanetClock}), one ray a pixel: the sky's colour for the time of day, stars, the star's sun or suns, the giant,
 * the moons with their phases, the ring, and a line of hills. A stand-in for the game's picture, to judge the sky by.
 *
 * <pre>./gradlew compileJava && java -cp build/classes/java/main tools/planet-samples/SkyShots.java &lt;folder&gt;</pre>
 */
public final class SkyShots {
    private static final int WIDE = 1280, HIGH = 720;

    record Shot(String file, String title, Star.Kind star, Sky sky, Day day, long seed, long time, double z, double yaw, double pitch, double fov,
                int skyColour, int ground, Optional<StarPairs.Pair> pair) {
        Shot(String file, String title, Star.Kind star, Sky sky, Day day, long seed, long time, double z, double yaw, double pitch, double fov,
             int skyColour, int ground) {
            this(file, title, star, sky, day, seed, time, z, yaw, pitch, fov, skyColour, ground, Optional.empty());
        }
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "build/sky-shots");
        out.mkdirs();
        Moon a = new Moon(1.1, 0xD8D4CC, 9), b = new Moon(0.6, 0xC9A27A, 17), c = new Moon(1.4, 0x9FB4C8, 26);
        List<Shot> shots = List.of(
                new Shot("planet-sky-ring.png", "A broad ring, from 600 blocks north of the map's middle, at dusk",
                        Star.Kind.YELLOW, new Sky(List.of(a), new Ring(RingKind.BROAD, 0xD8CCB0, 8), false, Optional.empty()),
                        new Day(30_000, Spin.TURNING), 11, 5 * 24_000 + 12_900, -600, 0, 22, 100, 0x78A7FF, 0x6E8F4A),
                new Shot("planet-sky-ring-equator.png", "The same ring from the map's middle: edge-on, a thread overhead",
                        Star.Kind.YELLOW, new Sky(List.of(a), new Ring(RingKind.BROAD, 0xD8CCB0, 8), false, Optional.empty()),
                        new Day(30_000, Spin.TURNING), 11, 5 * 24_000 + 12_900, 0, 0, 72, 100, 0x78A7FF, 0x6E8F4A),
                new Shot("planet-sky-three-moons.png", "Three moons, each on its own path and in its own phase: the night sky straight overhead",
                        Star.Kind.YELLOW, new Sky(List.of(a, b, c), Ring.NONE, false, Optional.empty()),
                        new Day(24_000, Spin.TURNING), 5, 18_000, 0, 0, 89, 140, 0x8AB0E0, 0x58704A),
                new Shot("planet-sky-giant.png", "A giant's moon: the giant fills a sixth of the sky and never moves; lit by the morning sun",
                        Star.Kind.YELLOW, new Sky(List.of(), Ring.NONE, false, Optional.of(new Giant(0xD8A870, 0xA86838, 1))),
                        new Day(24_000, Spin.TURNING), 404, 900, 0, Double.NaN, 0, 100, 0x9AB8E8, 0x8A7A5A),
                new Shot("planet-sky-locked-dusk.png", "A locked world at a red dwarf: its big dull sun stands on the horizon for good",
                        Star.Kind.RED, new Sky(List.of(b), Ring.NONE, false, Optional.empty()),
                        new Day(32_000, Spin.DUSK), 9, 0, 0, 90, 10, 100, 0xC08A78, 0x5A4A3A),
                new Shot("planet-sky-double-sun.png", "A double star: a second, smaller sun trails the first",
                        Star.Kind.BINARY, new Sky(List.of(), Ring.NONE, true, Optional.empty()),
                        new Day(24_000, Spin.TURNING), 3, 24_000 * 9 + 2_600, 0, -90, 30, 100, 0x78A7FF, 0x6E8F4A),
                new Shot("planet-sky-blue-giant.png", "A blue giant's small hard sun at noon",
                        Star.Kind.BLUE, new Sky(List.of(), Ring.NONE, false, Optional.empty()),
                        new Day(24_000, Spin.NOON), 3, 0, 0, 0, 62, 100, 0x6CA0FF, 0x6E8F4A),
                new Shot("planet-sky-blue-red-pair.png", "A blue giant and a red dwarf at dusk: the small hard sun sets first, the big dull one trails",
                        Star.Kind.BINARY, new Sky(List.of(), Ring.NONE, true, Optional.empty()),
                        new Day(32_000, Spin.DUSK), 9, 0, 0, 90, 14, 100, 0x8A90C0, 0x5A5A4A,
                        Optional.of(new StarPairs.Pair(Star.Kind.BLUE, Star.Kind.RED))));
        for (Shot s : shots) {
            ImageIO.write(draw(s), "png", new File(out, s.file()));
            System.out.println("drew " + s.file());
        }
    }

    // ---- the picture --------------------------------------------------------------------------------------------

    static BufferedImage draw(Shot s) {
        BufferedImage img = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
        long gameTime = gameTime(s);
        long dayTime = PlanetClock.dayTime(s.day(), s.seed(), gameTime, 0);
        double turn = timeOfDay(dayTime), days = PlanetClock.days(s.day(), s.seed(), gameTime, 0);
        double bright = clamp(Math.cos(turn * 2 * Math.PI) * 2 + 0.5, 0, 1);
        double floor = PlanetClock.nightFloor(s.sky());
        double land = Math.max(bright, floor) * 0.8 + 0.2;
        double[] toSun = PlanetHeavens.onPath(turn, 0);
        PlanetHeavens.Sun sun = PlanetHeavens.sun(s.star(), s.sky().secondSun(), s.pair());
        double lat = PlanetHeavens.latitude(s.z(), 1000);
        double f = Math.tan(Math.toRadians(s.fov() / 2));
        double yaw = Math.toRadians(s.yaw()), pitch = Math.toRadians(s.pitch());
        if (Double.isNaN(s.yaw())) { // look at what hangs there
            double[] m = {0, 0, 0};
            if (s.sky().giant().isPresent()) m = PlanetHeavens.giantAt(s.seed());
            for (int i = 0; i < s.sky().moons().size(); i++) {
                Moon mo = s.sky().moons().get(i);
                double[] at = PlanetHeavens.onPath(PlanetHeavens.moonTurn(turn, PlanetHeavens.orbit(i, mo, days)), PlanetHeavens.tilt(i, mo));
                for (int k = 0; k < 3; k++) m[k] += at[k];
            }
            m = norm(m);
            yaw = Math.atan2(-m[0], m[2]);
            pitch = Math.min(Math.asin(m[1]), Math.toRadians(62)) - Math.toRadians(4);
        }
        // the camera: forward, right, up
        double[] fw = {-Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
        double[] rt = norm(cross(fw, new double[]{0, 1, 0}));
        double[] up = cross(rt, fw);
        for (int py = 0; py < HIGH; py++)
            for (int px = 0; px < WIDE; px++) {
                double sx = (2.0 * px / WIDE - 1) * f, sy = (1 - 2.0 * py / HIGH) * f * HIGH / WIDE;
                double[] d = norm(new double[]{fw[0] + rt[0] * sx + up[0] * sy, fw[1] + rt[1] * sx + up[1] * sy, fw[2] + rt[2] * sx + up[2] * sy});
                img.setRGB(px, py, pixel(s, d, turn, days, bright, land, toSun, sun, lat));
            }
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRect(0, HIGH - 40, WIDE, 40);
        g.setColor(Color.WHITE);
        g.drawString(s.title(), 16, HIGH - 13);
        g.dispose();
        return img;
    }

    /**
     * The game time at which the planet's clock shows the shot's time ({@code time}: the day, times 24,000, plus the
     * time of day). With moons, the first such day from then on with every moon up.
     */
    static long gameTime(Shot s) {
        for (long day = s.time() / 24_000; day < s.time() / 24_000 + 3000; day++) {
            long want = day * 24_000 + s.time() % 24_000;
            long t = Math.floorDiv(want * s.day().length(), 24_000) - PlanetClock.start(s.seed(), s.day());
            while (PlanetClock.dayTime(s.day(), s.seed(), t, 0) < want) t++;
            double turn = timeOfDay(PlanetClock.dayTime(s.day(), s.seed(), t, 0)), days = PlanetClock.days(s.day(), s.seed(), t, 0);
            boolean up = true;
            for (int i = 0; i < s.sky().moons().size(); i++) {
                Moon m = s.sky().moons().get(i);
                double[] at = PlanetHeavens.onPath(PlanetHeavens.moonTurn(turn, PlanetHeavens.orbit(i, m, days)), PlanetHeavens.tilt(i, m));
                up &= at[1] > 0.42 && PlanetHeavens.lit(PlanetHeavens.orbit(i, m, days)) > 0.15;
            }
            if (up || s.sky().moons().size() < 2) return t;
        }
        return s.time();
    }

    static int pixel(Shot s, double[] d, double turn, double days, double bright, double land, double[] toSun, PlanetHeavens.Sun sun, double lat) {
        // the sky's colour, as the game fades it by the time of day
        double[] c = rgb(s.skyColour());
        for (int i = 0; i < 3; i++) c[i] *= bright;
        double dusk = Math.max(0, 1 - Math.abs(Math.cos(turn * 2 * Math.PI)) / 0.4); // the sunrise glow near the horizon on the sun's side
        double side = Math.max(0, d[0] * Math.signum(toSun[0]) * (Math.abs(toSun[0]) > 0.05 ? 1 : 0));
        double glow = dusk * Math.pow(side, 3) * Math.exp(-Math.max(0, d[1]) * 5);
        double[] sc = rgb(sun.colour());
        c[0] += glow * 0.9 * (0.4 + 0.6 * sc[0]);
        c[1] += glow * 0.45 * (0.4 + 0.6 * sc[1]);
        c[2] += glow * 0.2 * (0.4 + 0.6 * sc[2]);
        // stars, turning with the sky
        double stars = clamp(1 - bright * 1.6, 0, 1);
        if (stars > 0 && d[1] > 0) {
            double[] r = rotX(rotYm90inv(d), -turn * 2 * Math.PI);
            long cell = (long) Math.floor(r[0] * 300) * 73856093L ^ (long) Math.floor(r[1] * 300) * 19349663L ^ (long) Math.floor(r[2] * 300) * 83492791L;
            if (Math.floorMod(mix(cell), 900) == 0) for (int i = 0; i < 3; i++) c[i] += stars * 0.8;
        }
        // the suns: the game's square picture, tinted, with a soft glow
        add(c, square(d, PlanetHeavens.onPath(turn, 0), 15 * sun.size()), sun.colour());
        if (sun.twin()) add(c, square(d, PlanetHeavens.onPath(turn - sun.trail() / 360.0, 0), 15 * sun.secondSize()), sun.second());
        // the giant, the moons, the ring: nearest last
        if (s.sky().giant().isPresent()) {
            Giant gi = s.sky().giant().get();
            over(c, ball(d, PlanetHeavens.giantAt(s.seed()), PlanetHeavens.giantRadius(gi), gi.colour(), gi.bands(), s.seed(), toSun, bright, 0.9, 0.3));
        }
        for (int i = 0; i < s.sky().moons().size(); i++) {
            Moon m = s.sky().moons().get(i);
            double[] at = PlanetHeavens.onPath(PlanetHeavens.moonTurn(turn, PlanetHeavens.orbit(i, m, days)), PlanetHeavens.tilt(i, m));
            over(c, ball(d, at, 3.2 * m.size(), m.colour(), m.colour(), 0, toSun, bright, 0.6, 0));
        }
        if (s.sky().ring().kind() != RingKind.NONE) over(c, ring(d, s.sky().ring(), lat, bright));
        // a line of hills, lit as the land is
        double el = Math.toDegrees(Math.asin(d[1])), az = Math.atan2(d[0], -d[2]);
        double hill = 1.5 + 2.2 * (0.5 + 0.5 * Math.sin(az * 5 + 1.3)) * (0.6 + 0.4 * Math.sin(az * 17));
        if (el < hill) {
            double[] gr = rgb(s.ground());
            double haze = clamp(1 - (hill - el) / 6, 0, 1) * 0.55;
            for (int i = 0; i < 3; i++) c[i] = gr[i] * land * (1 - haze) + c[i] * haze;
        }
        return pack(c);
    }

    /** The game's sun: a bright square with a faint glow round it, {@code half} across at a hundred off. */
    static double square(double[] d, double[] at, double half) {
        double[][] fr = frame(at);
        double k = dot(d, at);
        if (k <= 0) return 0;
        double u = Math.abs(dot(d, fr[0]) / k * 100), v = Math.abs(dot(d, fr[1]) / k * 100), m = Math.max(u, v);
        if (m < half) return 1;
        return 0.35 * Math.exp(-(m - half) / (half * 0.6));
    }

    /** Coverage and colour of a ball lit by the sun, or null where it isn't. */
    static double[] ball(double[] d, double[] at, double degrees, int colour, int bands, long seed, double[] toSun, double day, double dayAlpha, double darkByDay) {
        double k = dot(d, at);
        if (k <= 0) return null;
        double[][] fr = frame(at);
        double t = Math.tan(Math.toRadians(degrees));
        double cu = dot(d, fr[0]) / k / t, cv = dot(d, fr[1]) / k / t, rr = cu * cu + cv * cv;
        if (rr > 1) return null;
        double w = Math.sqrt(1 - rr);
        double[] n = {cu * fr[0][0] + cv * fr[1][0] - w * at[0], cu * fr[0][1] + cv * fr[1][1] - w * at[1], cu * fr[0][2] + cv * fr[1][2] - w * at[2]};
        double light = Math.max(0, dot(n, toSun));
        int base = colour;
        if (bands != colour) {
            double latb = cv + 0.08 * Math.sin(cu * 5 + seed % 7), band = 0.5 + 0.5 * Math.sin(latb * 13 + (seed & 15));
            base = mixRgb(colour, bands, band * band);
        }
        double shade = 0.05 + 0.95 * light, lit = Math.min(1, light * 3);
        double alpha = lerp(lit, lerp(day, 0.95, darkByDay), lerp(day, 1, dayAlpha));
        double[] c = rgb(base);
        return new double[]{c[0] * shade, c[1] * shade, c[2] * shade, alpha};
    }

    static double[] ring(double[] dIn, Ring ring, double lat, double day) {
        double[] d = PlanetHeavens.turned(dIn, -ring.tilt());
        if (d[1] < 0) return null; // behind the planet
        double fl = Math.toRadians(lat);
        double[] axis = {0, Math.sin(fl), -Math.cos(fl)};
        double[] edges = PlanetHeavens.ringEdges(ring.kind());
        double[] c = rgb(ring.colour());
        double bright = 0.7 + 0.3 * day;
        double den = dot(d, axis);
        if (Math.abs(lat) < 6 && Math.abs(d[2]) < 0.0045) // edge-on: a thread
            return new double[]{c[0] * bright, c[1] * bright, c[2] * bright, 0.8 * (1 - Math.abs(lat) / 6)};
        if (Math.abs(den) < 1e-9) return null;
        double t = -Math.sin(fl) / den;
        if (t <= 0) return null;
        double qx = d[0] * t, qy = d[1] * t + 1, qz = d[2] * t;
        double r = Math.sqrt(qx * qx + qy * qy + qz * qz);
        if (r < edges[0] || r > edges[1]) return null;
        int bandsOf = ring.kind() == RingKind.BROAD ? 4 : 1;
        double share = (r - edges[0]) / (edges[1] - edges[0]) * bandsOf;
        int band = (int) Math.min(bandsOf - 1, Math.floor(share));
        if (share - band > 0.85) return null; // the gap between bands
        double alpha = (bandsOf == 1 ? 0.75 : band % 2 == 0 ? 0.6 : 0.38) * (1 - 0.25 * day);
        return new double[]{c[0] * bright, c[1] * bright, c[2] * bright, alpha};
    }

    // ---- sums ---------------------------------------------------------------------------------------------------

    static double timeOfDay(long dayTime) {
        double d0 = frac(dayTime / 24000.0 - 0.25), d1 = 0.5 - Math.cos(d0 * Math.PI) / 2;
        return (d0 * 2 + d1) / 3;
    }

    static double[] rotYm90inv(double[] v) { return new double[]{v[2], v[1], -v[0]}; }

    static double[] rotX(double[] v, double a) {
        return new double[]{v[0], v[1] * Math.cos(a) - v[2] * Math.sin(a), v[1] * Math.sin(a) + v[2] * Math.cos(a)};
    }

    static double[][] frame(double[] d) {
        double[] up = Math.abs(d[1]) > 0.98 ? new double[]{0, 0, 1} : new double[]{0, 1, 0};
        double[] r = norm(cross(d, up));
        return new double[][]{r, cross(r, d)};
    }

    static void add(double[] c, double k, int rgb) {
        double[] s = rgb(rgb);
        for (int i = 0; i < 3; i++) c[i] += k * s[i];
    }

    static void over(double[] c, double[] top) {
        if (top == null) return;
        for (int i = 0; i < 3; i++) c[i] = c[i] * (1 - top[3]) + top[i] * top[3];
    }

    static double[] rgb(int c) { return new double[]{(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0}; }

    static int pack(double[] c) {
        int r = (int) Math.round(clamp(c[0], 0, 1) * 255), g = (int) Math.round(clamp(c[1], 0, 1) * 255), b = (int) Math.round(clamp(c[2], 0, 1) * 255);
        return r << 16 | g << 8 | b;
    }

    static int mixRgb(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    static double[] cross(double[] a, double[] b) { return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    static double[] norm(double[] v) {
        double l = Math.sqrt(dot(v, v));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double lerp(double k, double a, double b) { return a + (b - a) * k; }

    static double frac(double v) { return v - Math.floor(v); }

    static long mix(long a) {
        a *= 0x9E3779B97F4A7C15L;
        a ^= a >>> 31;
        a *= 0xBF58476D1CE4E5B9L;
        return a ^ a >>> 29;
    }
}
