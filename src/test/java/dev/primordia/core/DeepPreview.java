package dev.primordia.core;

import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPairs;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.Backdrop;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallLooks;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.galaxy.deep.BallMesh;
import dev.primordia.core.galaxy.deep.DeepScene;
import dev.primordia.core.galaxy.deep.Descent;
import dev.primordia.core.galaxy.deep.Pen;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Pictures of the Deep with no game running: the scene the client draws ({@link DeepScene}), put on a picture by a small
 * rasteriser. {@code ./gradlew deepPreview} writes them to build/deep-preview; words after {@code --args} pick some.
 */
public final class DeepPreview {
    private static final int W = 1280, H = 720;
    private static final double TALL = Math.tan(Math.toRadians(35));

    /** Draws on a picture as the game does on the screen. */
    static final class Paper implements Pen {
        final float[] rgb = new float[W * H * 3];
        final float[] depth = new float[W * H];
        final double[] right, up, on;
        private Ink ink;
        private boolean deep;
        int patches;

        Paper(double yaw, double pitch) {
            double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
            on = new double[]{-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
            right = new double[]{-Math.cos(y), 0, -Math.sin(y)};
            up = new double[]{right[1] * on[2] - right[2] * on[1], right[2] * on[0] - right[0] * on[2], right[0] * on[1] - right[1] * on[0]};
        }

        private static double dot(double[] a, double x, double y, double z) { return a[0] * x + a[1] * y + a[2] * z; }

        void backdrop(long seed) {
            int[][] faces = new int[6][];
            java.util.stream.IntStream.range(0, 6).parallel().forEach(f -> faces[f] = Backdrop.face(seed, f));
            for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) {
                double a = ((i + 0.5) / W * 2 - 1) * TALL * W / H, b = (1 - (j + 0.5) / H * 2) * TALL;
                double[] d = new double[3];
                for (int k = 0; k < 3; k++) d[k] = on[k] + right[k] * a + up[k] * b;
                int c = faces[0] == null ? 0 : Backdrop.look(faces, d);
                for (int k = 0; k < 3; k++) rgb[(j * W + i) * 3 + k] = c >> 16 - 8 * k & 255;
            }
        }

        @Override public void ink(Ink i, boolean d) { ink = i; deep = d; }

        @Override public void fresh() { Arrays.fill(depth, 0); }

        @Override public void ball(BallMesh m, double x, double y, double z, double r) {
            ink(Ink.SOLID, true);
            double[][] v = new double[4][3];
            for (int i = 0; i < m.size(); i++) {
                for (int c = 0; c < 4; c++) {
                    v[c][0] = x + m.at[i * 12 + c * 3] * r;
                    v[c][1] = y + m.at[i * 12 + c * 3 + 1] * r;
                    v[c][2] = z + m.at[i * 12 + c * 3 + 2] * r;
                }
                patch(v[0], v[1], v[2], v[3], m.rgb[i]);
            }
        }

        @Override public void glow(double x, double y, double z, double r, int c, double k) {
            double ez = dot(on, x, y, z);
            if (ez < 0.05) return;
            double sx = (dot(right, x, y, z) / ez / (TALL * W / H) + 1) * W / 2, sy = (1 - dot(up, x, y, z) / ez / TALL) * H / 2, sr = r / ez / TALL * H / 2;
            for (int j = (int) Math.max(0, sy - sr); j < Math.min(H, sy + sr + 1); j++) for (int i = (int) Math.max(0, sx - sr); i < Math.min(W, sx + sr + 1); i++) {
                double d = Math.hypot(i + 0.5 - sx, j + 0.5 - sy) / sr;
                if (d >= 1) continue;
                double g = (1 - d) * (1 - d) * Math.min(1, 1.25 - 0.25 * d) * Math.min(1, k); // near the glow picture's own fall
                for (int q = 0; q < 3; q++) add((j * W + i) * 3 + q, (c >> 16 - 8 * q & 255) * g);
            }
        }

        private void add(int at, double v) { rgb[at] = (float) Math.min(255, rgb[at] + v); }

        @Override public void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd) {
            patches++;
            triangle(a, b, c, ca, cb, cc);
            if (c != d) triangle(a, c, d, ca, cc, cd);
        }

        private void triangle(double[] a, double[] b, double[] c, int ca, int cb, int cc) {
            double[][] p = {eye(a), eye(b), eye(c)};
            int[] col = {ca, cb, cc};
            List<double[]> in = new ArrayList<>();
            for (int i = 0; i < 3; i++) { // cut off what is behind the eye
                double[] s = p[i], e = p[(i + 1) % 3];
                if (s[2] >= 0.05) in.add(new double[]{s[0], s[1], s[2], col[i]});
                if (s[2] >= 0.05 != e[2] >= 0.05) {
                    double t = (0.05 - s[2]) / (e[2] - s[2]);
                    in.add(new double[]{s[0] + (e[0] - s[0]) * t, s[1] + (e[1] - s[1]) * t, 0.05, col[i]});
                }
            }
            for (int i = 1; i + 1 < in.size(); i++) fill(in.get(0), in.get(i), in.get(i + 1));
        }

        private double[] eye(double[] v) { return new double[]{dot(right, v[0], v[1], v[2]), dot(up, v[0], v[1], v[2]), dot(on, v[0], v[1], v[2])}; }

        private void fill(double[] a, double[] b, double[] c) {
            double[] x = new double[3], y = new double[3], w = new double[3];
            double[][] v = {a, b, c};
            for (int i = 0; i < 3; i++) {
                w[i] = 1 / v[i][2];
                x[i] = (v[i][0] * w[i] / (TALL * W / H) + 1) * W / 2;
                y[i] = (1 - v[i][1] * w[i] / TALL) * H / 2;
            }
            double area = (x[1] - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (y[1] - y[0]);
            if (Math.abs(area) < 1e-9) return;
            int x0 = (int) Math.max(0, Math.floor(Math.min(x[0], Math.min(x[1], x[2])))), x1 = (int) Math.min(W - 1, Math.max(x[0], Math.max(x[1], x[2])));
            int y0 = (int) Math.max(0, Math.floor(Math.min(y[0], Math.min(y[1], y[2])))), y1 = (int) Math.min(H - 1, Math.max(y[0], Math.max(y[1], y[2])));
            for (int j = y0; j <= y1; j++) for (int i = x0; i <= x1; i++) {
                double px = i + 0.5, py = j + 0.5;
                double k1 = ((px - x[0]) * (y[2] - y[0]) - (x[2] - x[0]) * (py - y[0])) / area, k2 = ((x[1] - x[0]) * (py - y[0]) - (px - x[0]) * (y[1] - y[0])) / area, k0 = 1 - k1 - k2;
                if (k0 < 0 || k1 < 0 || k2 < 0) continue;
                float near = (float) (k0 * w[0] + k1 * w[1] + k2 * w[2]);
                int at = j * W + i;
                if (deep && near < depth[at]) continue;
                if (deep && ink == Ink.SOLID) depth[at] = near;
                int ca = (int) a[3], cb = (int) b[3], cc = (int) c[3];
                double alpha = ink == Ink.GLASS ? (ca >>> 24) / 255.0 : 1;
                for (int q = 0; q < 3; q++) {
                    int s = 16 - 8 * q;
                    double col = (ca >> s & 255) * k0 + (cb >> s & 255) * k1 + (cc >> s & 255) * k2;
                    if (ink == Ink.LIGHT) add(at * 3 + q, col);
                    else rgb[at * 3 + q] = (float) (rgb[at * 3 + q] * (1 - alpha) + col * alpha);
                }
            }
        }

        BufferedImage picture() {
            BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < W * H; i++) out.setRGB(i % W, i / W, (int) rgb[i * 3] << 16 | (int) rgb[i * 3 + 1] << 8 | (int) rgb[i * 3 + 2]);
            return out;
        }
    }

    /** About what the game's own blocks look like from afar; only this preview needs it, the server asks the blocks. */
    static int block(String id) {
        String[][] known = {{"red_sand", "BE6621"}, {"sand", "DBCFA3"}, {"snow", "F4F8FA"}, {"ice", "8FB4F0"}, {"moss", "596E2D"}, {"mycelium", "6F6265"}, {"podzol", "5B3F18"}, {"mud", "8E6A50"},
                {"warped", "2B7265"}, {"crimson", "821F1F"}, {"prismarine", "63A294"}, {"purpur", "A97DA9"}, {"calcite", "DFE0DC"}, {"quartz", "EBE5DE"}, {"bone", "E5E1CF"}, {"basalt", "49484E"},
                {"blackstone", "2A2328"}, {"tuff", "6C6D66"}, {"light_blue", "706C8A"}, {"purple", "764656"}, {"magenta", "95586C"}, {"pink", "E38AAE"}, {"yellow", "BA8523"}, {"lime", "677535"},
                {"green", "4C532A"}, {"blue", "4A3B5B"}, {"honeycomb", "E5941E"}, {"black", "15151A"}, {"white", "D1D5D6"}, {"terracotta", "985E43"}, {"dirt", "866043"}, {"grass", "7FA84A"}};
        for (String[] k : known) if (id.contains(k[0])) return Integer.parseInt(k[1], 16);
        return 0x808080;
    }

    private static final int[] COLOURS = {0xF08A6A, 0xFFE08A, 0x9CD0FF, 0xFFC46A, 0xB48AF0, 0xF4B8DC, 0xFF8A3A};
    private static final Galaxy GALAXY = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);

    private static final Map<PlanetRecipe, BallLook> LOOKS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A made planet as the server would send it, with the cities its people were dealt. */
    static BallLook look(PlanetRecipe r) {
        return BallLooks.of(r, DeepPreview::block).on(BallLooks.map(r, DeepPreview::block).orElse(null)).lit(dev.primordia.core.galaxy.people.CityRules.found(r)
                .map(c -> c.cities().stream().map(x -> CityLight.of(x, PlanetRecipe.EDGE, CityLight.Who.PEOPLE)).toList()).orElse(List.of()));
    }

    /** A planet with both land and sea, and air. */
    private static boolean shored(PlanetRecipe r) {
        return r.sea() && !r.airless() && look(r).seaShare() > 0.3 && look(r).seaShare() < 0.7;
    }

    /** One star, and what is round it, as the server would send it. */
    record Spot(Star star, SystemLayout layout, Map<String, PlanetRecipe> made) {
        static Spot of(Predicate<Star> which) {
            Star s = GALAXY.stars().stream().filter(which).findFirst().orElseThrow();
            List<SystemLayout.Place> story = s.role() != Star.Role.HOME ? List.of() : List.of(new SystemLayout.Place("primordia:hush", "Hush", 2, 40, 0.4),
                    new SystemLayout.Place("primordia:selke", "Selke", 3, 160, 1), new SystemLayout.Place("primordia:the_end", "The End", 4, 280, 1));
            Map<String, PlanetRecipe> made = new HashMap<>();
            for (PlanetRecipe r : StarPlanets.roll(s)) made.put(r.id().dimension(), r);
            return new Spot(s, SystemLayout.of(s, story), made);
        }

        DeepScene.Place place() {
            List<Integer> sky = new ArrayList<>();
            for (Star o : GALAXY.stars()) {
                if (o == star) continue;
                double far = o.distance(star), up = Math.atan2(((SystemLayout.seed(o) >>> 40 & 1023) / 1023.0 - 0.5) * 50, far);
                sky.add(((int) Math.round(Math.atan2(o.y() - star.y(), o.x() - star.x()) / (2 * Math.PI) * 65536) & 0xFFFF) << 16 | (int) Math.round(up / Math.PI * 65535) & 0xFFFF);
                sky.add((int) Math.round(255 * Math.max(0.25, Math.min(1, 24 / far))) << 8 | o.kind().ordinal());
            }
            return new DeepScene.Place(layout, star.kind(), StarPairs.of(star).orElse(null), sky.stream().mapToInt(i -> i).toArray(), COLOURS,
                    b -> b.kind() == SystemLayout.Kind.HOME ? BallLook.HOME : BallLook.story(b.id()).orElseGet(() -> LOOKS.computeIfAbsent(made.get(b.id()), DeepPreview::look)),
                    b -> made.containsKey(b.id()) ? made.get(b.id()).character().sky() : (PlanetCharacter.Sky) null);
        }

        SystemLayout.Body body(Predicate<SystemLayout.Body> p) { return layout.bodies().stream().filter(p).findFirst().orElseThrow(); }
    }

    private static File dir;
    private static List<String> only;

    /** One picture from a place, looking at another and {@code turn} degrees past it. */
    private static void shot(String name, Spot s, double[] at, double[] to, double turn, double[] speed) throws IOException {
        if (!only.isEmpty() && only.stream().noneMatch(name::contains)) return;
        double yaw = Math.toDegrees(Math.atan2(-(to[0] - at[0]), to[2] - at[2])) + turn, pitch = -Math.toDegrees(Math.atan2(to[1] - at[1], Math.hypot(to[0] - at[0], to[2] - at[2])));
        DeepScene scene = new DeepScene(Runnable::run);
        DeepScene.Eye eye = new DeepScene.Eye(at[0], at[1], at[2], 12, new Paper(yaw, pitch).on, speed, 128, 0, new double[]{0, 0, 1}, false);
        DeepScene.Place place = s.place();
        scene.draw(new Paper(yaw, pitch), eye, place);
        Paper p = new Paper(yaw, pitch);
        p.backdrop(s.layout.sun().seed());
        long from = System.nanoTime();
        scene.draw(p, eye, place);
        System.out.printf("%s: %d patches, %.0f ms here%n", name, p.patches, (System.nanoTime() - from) / 1e6);
        ImageIO.write(p.picture(), "png", new File(dir, name + ".png"));
    }

    /** The way down to a planet: its landing mark from afar and near, then the air closing in and clearing. */
    private static void descent(Spot s, SystemLayout.Body b) throws IOException {
        if (!only.isEmpty() && only.stream().noneMatch("descent"::contains)) return;
        double[] ks = {0, 0, 0.3, 0.5, Descent.MOST, 1};
        double[] fars = {5, 1.9, 1.5, 1.35, 1.2, 1.2};
        BufferedImage sheet = new BufferedImage(W * 3 / 2, H, BufferedImage.TYPE_INT_RGB);
        DeepScene scene = new DeepScene(Runnable::run);
        for (int i = 0; i < ks.length; i++) {
            double[] at = off(s, b, b.radius() * fars[i], 20 * fars[i], 1), to = {b.x() + 18, b.y() + 22, b.z() - 12}, v = {to[0] - at[0], to[1] - at[1], to[2] - at[2]};
            double yaw = Math.toDegrees(Math.atan2(-v[0], v[2])), pitch = -Math.toDegrees(Math.atan2(v[1], Math.hypot(v[0], v[2])));
            Descent.Aim aim = Descent.aim(s.layout, at[0], at[1], at[2], v, v).orElseThrow();
            Paper p = new Paper(yaw, pitch);
            DeepScene.Eye eye = new DeepScene.Eye(at[0], at[1], at[2], 12, p.on, new double[3], 128, 0, new double[]{0, 0, 1}, false);
            scene.draw(new Paper(yaw, pitch), eye, s.place(), aim);
            p.backdrop(s.layout.sun().seed());
            scene.draw(p, eye, s.place(), aim);
            BufferedImage pic = p.picture();
            int px = 3; // a pixel of the game's own screen
            Descent.paint((x0, y0, x1, y1, c) -> {
                double a = (c >>> 24) / 255.0;
                for (int y = y0 * px; y < Math.min(H, y1 * px); y++) for (int x = x0 * px; x < Math.min(W, x1 * px); x++) {
                    int was = pic.getRGB(x, y), out = 0;
                    for (int k = 0; k <= 16; k += 8) out |= (int) ((was >> k & 255) * (1 - a) + (c >> k & 255) * a) << k;
                    pic.setRGB(x, y, out);
                }
            }, (W + px - 1) / px, H / px, ks[i], 3 + i * 0.4, new Descent.Air(s.place().looks().apply(b).air(), true));
            var g = sheet.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(pic, i % 3 * W / 2, i / 3 * H / 2, W / 2, H / 2, null);
        }
        ImageIO.write(sheet, "png", new File(dir, "descent.png"));
    }

    /** Each kind of moon three times: from space, and under it as it hangs full in a planet's night sky. */
    private static void moons() throws IOException {
        if (!only.isEmpty() && !only.contains("moons")) return;
        int cell = 220, kinds = PlanetCharacter.MoonKind.values().length;
        BufferedImage sheet = new BufferedImage(kinds * 3 * cell / 2, cell * 2, BufferedImage.TYPE_INT_RGB);
        java.util.Random r = new java.util.Random(4);
        int[] have = new int[kinds], colours = {0xD8D4CC, 0xB8B0A4, 0xC9A27A, 0x9FB4C8, 0xE0C890, 0xA89CB8, 0x8C8C8C};
        for (int left = kinds * 3; left > 0; ) {
            PlanetCharacter.Moon m = new PlanetCharacter.Moon(Math.round((0.4 + r.nextDouble() * 1.2) * 100) / 100.0, colours[r.nextInt(colours.length)], 4 + r.nextInt(27));
            int k = m.kind().ordinal();
            if (have[k] == 3) continue;
            int x = (k * 3 + have[k]++) * cell / 2;
            left--;
            Paper p = new Paper(0, 0);
            double l = Math.sqrt(0.6 * 0.6 + 0.4 * 0.4 + 0.7 * 0.7);
            p.ball(BallMesh.planet(dev.primordia.core.galaxy.deep.MoonGround.of(m, 0), 40, new double[]{0.6 / l, 0.4 / l, -0.7 / l}, 0xFFFFFF, -1), 0, 0, 10, 5);
            BufferedImage big = p.picture();
            var g = sheet.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int s = (int) (cell / 2 * Math.min(1, 0.4 + 0.45 * m.size())), side = H * 5 / 6;
            g.drawImage(big, x + (cell / 2 - s) / 2, (cell - s) / 2, x + (cell / 2 + s) / 2, (cell + s) / 2, W / 2 - side / 2, H / 2 - side / 2, W / 2 + side / 2, H / 2 + side / 2, null);
            var ball = dev.primordia.core.galaxy.SkyBall.moon(0, m, 0.5, 0);
            double[] at = ball.at(), toSun = {0.35, 0.94, 0};
            for (int j = 0; j < cell / 2; j++) for (int i = 0; i < cell / 2; i++) { // four times as large as it hangs there
                double a = (i + 0.5 - cell / 4.0) / 480, b = (cell / 4.0 - j - 0.5) / 480;
                double[] d = new double[3];
                for (int q = 0; q < 3; q++) d[q] = at[q] + ball.axes()[0][q] * a + ball.axes()[1][q] * b;
                double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
                for (int q = 0; q < 3; q++) d[q] /= len;
                sheet.setRGB(x + i, cell + cell / 4 + j, ball.seen(d, toSun, 0, 0, List.of()) & 0xFFFFFF);
            }
        }
        ImageIO.write(sheet, "png", new File(dir, "moons.png"));
    }

    /** The first planet found bent into a land form, seen from over where the form is best seen. */
    private static void form(dev.primordia.core.terrain.LandForm.Kind kind, double[] still) throws IOException {
        String name = "form-" + kind.id();
        if (!only.isEmpty() && only.stream().noneMatch(name::contains)) return;
        for (Star s : GALAXY.stars()) {
            if (s.role() != Star.Role.NONE) continue;
            for (PlanetRecipe r : StarPlanets.roll(s)) {
                if (r.script().land().form().kind() != kind || look(r).cloud() > (kind == dev.primordia.core.terrain.LandForm.Kind.CONTINENTS ? 0.35 : 0.14)) continue;
                Spot x = Spot.of(o -> o == s);
                SystemLayout.Body b = x.body(o -> o.id().equals(r.id().dimension()));
                int[] best = r.script().land().form().showcase(r.script().land().seed());
                double[] up = SystemLayout.up(best[0], best[1], SystemLayout.half(PlanetRecipe.EDGE)), to = off(x, b, 1, 0, 0);
                double lit = up[0] * (to[0] - b.x()) + up[2] * (to[2] - b.z());
                if (lit < 0.45 || lit > 0.85) continue; // want it in slanting light
                double far = b.radius() * 2.3;
                shot(name, x, new double[]{b.x() + up[0] * far, b.y() + up[1] * far, b.z() + up[2] * far}, mid(b), 0, still);
                return;
            }
        }
    }

    /** A place this far off a body, {@code round} radians past the way to its sun. */
    private static double[] off(Spot s, SystemLayout.Body b, double far, double high, double round) {
        SystemLayout.Body sun = s.layout.sun();
        double a = Math.atan2(sun.z() - b.z(), sun.x() - b.x()) + round;
        return new double[]{b.x() + Math.cos(a) * far, b.y() + high, b.z() + Math.sin(a) * far};
    }

    private static double[] mid(SystemLayout.Body b) { return new double[]{b.x(), b.y(), b.z()}; }

    public static void main(String[] args) throws IOException {
        dir = new File(args.length > 0 ? args[0] : "deep-preview");
        only = Arrays.asList(args).subList(Math.min(1, args.length), args.length);
        dir.mkdirs();
        double[] still = {0, 0, 0};
        Spot home = Spot.of(s -> s.role() == Star.Role.HOME);
        SystemLayout.Body h = home.body(b -> b.kind() == SystemLayout.Kind.HOME), hush = home.body(b -> b.id().equals("primordia:hush")), selke = home.body(b -> b.id().equals("primordia:selke"));
        shot("home", home, off(home, h, 330, 40, 1.6), mid(h), 18, still);
        shot("home-close", home, off(home, h, h.radius() * 1.35, 30, 1.7), mid(h), 34, still);
        shot("hush", home, off(home, hush, 290, 30, 0.9), mid(hush), 8, still);
        shot("selke-night", home, off(home, selke, 380, 60, 2.6), mid(selke), 14, still);
        Spot many = Spot.of(s -> s.role() == Star.Role.NONE && s.planets().size() >= 3 && SystemLayout.of(s, List.of()).belt().isPresent());
        double[] in = many.layout.arrival(1, 0.6);
        shot("system", many, new double[]{in[0], 90, in[2]}, mid(many.layout.sun()), 0, still);
        double ring = many.layout.belt().orElseThrow().radius();
        SystemLayout.Body sun = many.layout.sun();
        shot("belt", many, new double[]{sun.x() + ring + 150, 70, sun.z()}, new double[]{sun.x() + ring * 0.5, 0, sun.z() + ring * 0.8}, 0, new double[]{-40, -10, 60});
        Spot hole = Spot.of(s -> s.kind() == Star.Kind.BLACK_HOLE);
        SystemLayout.Body bh = hole.layout.sun();
        shot("black-hole", hole, new double[]{bh.x() + 520, 110, bh.z() + 90}, mid(bh), 0, still);
        Spot moons = Spot.of(s -> dev.primordia.core.galaxy.StarSystem.of(s).worlds().stream().filter(dev.primordia.core.galaxy.StarSystem.World::moon).count() >= 2);
        SystemLayout.Body giant = moons.body(b -> b.kind() == SystemLayout.Kind.GIANT);
        shot("giant", moons, off(moons, giant, giant.radius() * 3.2, 120, 0.8), mid(giant), 6, still);
        SystemLayout.Body sol = home.layout.sun();
        shot("sun", home, new double[]{sol.x() + 900, 120, sol.z() + 300}, mid(sol), 10, still);
        Spot shores = Spot.of(s -> s.role() == Star.Role.NONE && StarPlanets.roll(s).stream().anyMatch(DeepPreview::shored));
        descent(shores, shores.body(b -> shores.made.containsKey(b.id()) && shored(shores.made.get(b.id()))));
        int n = 0;
        for (Star s : GALAXY.stars()) {
            if (s.role() != Star.Role.NONE || s.planets().isEmpty() || s.address() % 7 != 3 || n >= 6) continue;
            Spot x = Spot.of(o -> o == s);
            SystemLayout.Body b = x.body(o -> o.kind() == SystemLayout.Kind.GENERATED);
            shot("made-" + n++, x, off(x, b, 340, 50, 1.7), mid(b), 6, still);
        }
        // Each land form, half in daylight, and the night side of a planet with cities.
        for (var kind : dev.primordia.core.terrain.LandForm.Kind.values()) form(kind, still);
        moons();
        Spot busy = Spot.of(s -> StarPlanets.roll(s).stream().anyMatch(r -> look(r).cities().size() >= 3));
        SystemLayout.Body lit = busy.body(b -> busy.made.containsKey(b.id()) && look(busy.made.get(b.id())).cities().size() >= 3);
        shot("cities", busy, off(busy, lit, 330, 40, 2.5), mid(lit), 0, still);
        shot("cities-far", busy, off(busy, lit, 1500, 100, 2.5), mid(lit), 0, still);
        Spot two = Spot.of(s -> StarPairs.of(s).isPresent());
        SystemLayout.Body first = two.layout.sun();
        shot("double", two, new double[]{first.x() + 700, 160, first.z() + 2300}, mid(first), -6, still);
    }
}
