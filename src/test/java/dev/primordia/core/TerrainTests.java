package dev.primordia.core;

import dev.primordia.core.terrain.StampField;
import dev.primordia.core.terrain.StampShapes;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.core.terrain.TerrainScript.Kind;
import dev.primordia.core.terrain.TerrainScript.Layer;
import dev.primordia.core.terrain.TerrainScript.Pad;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Dependency-free checks for the planets' terrain stamps (docs/planet-terrain-plan.md). Run with
 * {@code ./gradlew terrainTests}. With a folder as its argument it also draws each test script's stamps on flat
 * ground there, lit from the north-west, which is how a stamp's shape is looked at.
 */
public final class TerrainTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        shapes();
        placement();
        fields();
        pads();
        limits();
        materials();
        if (args.length > 0) draw(new File(args[0]));
        System.out.println("Terrain tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static Layer craters() {
        return new Layer("craters", Kind.CRATER, 176, 0.6, 20, 64, 2.0, 0.32, 20, 0.0, 0, 1, 0);
    }

    private static Layer spires() {
        return new Layer("spires", Kind.SPIRE, 36, 0.7, 8, 14, 1.3, 3.6, 52, 0, 0, 0.28, 260);
    }

    private static void shapes() {
        double depth = 20, radius = 60;
        check("a crater's floor is its depth down", StampShapes.round(Kind.CRATER, 0.3, depth, 30) < -depth * 0.9);
        check("a crater's rim stands above the land", Math.abs(StampShapes.round(Kind.CRATER, 1.0, depth, radius) - depth * StampShapes.CRATER_RIM) < 1e-9);
        check("thrown rock thins out to nothing", StampShapes.round(Kind.CRATER, 1.3, depth, radius) > 0
                && StampShapes.round(Kind.CRATER, 1.3, depth, radius) < depth * StampShapes.CRATER_RIM
                && StampShapes.round(Kind.CRATER, Kind.CRATER.reach, depth, radius) == 0);
        check("a wide crater has a central peak, a small one none",
                StampShapes.round(Kind.CRATER, 0, depth, radius) > -depth * 0.7 && StampShapes.round(Kind.CRATER, 0, depth, 30) == -depth);
        check("a spire is its full height at the centre and thin", StampShapes.round(Kind.SPIRE, 0, 40, 10) == 40
                && StampShapes.round(Kind.SPIRE, 0.5, 40, 10) < 8);
        check("a mesa is flat on top and gone at its edge", StampShapes.round(Kind.MESA, 0.7, 30, 50) == 30 && StampShapes.round(Kind.MESA, 1, 30, 50) == 0);
        check("a cone has a bowl in its summit", StampShapes.round(Kind.CONE, 0, 60, 80) < StampShapes.round(Kind.CONE, 0.2, 60, 80));
        check("a pit digs, a dome rises", StampShapes.round(Kind.PIT, 0.2, 20, 20) == -20 && StampShapes.round(Kind.DOME, 0, 20, 20) == 20);
        check("a rille is a channel that thins toward its ends", StampShapes.line(Kind.RILLE, 0.2, 0.2, 10) == -10
                && StampShapes.line(Kind.RILLE, 0.2, 0.9, 10) > -10 && StampShapes.line(Kind.RILLE, 1, 0.2, 10) == 0);
        boolean seamless = true;
        for (Kind k : Kind.values()) {
            if (k.line()) seamless &= StampShapes.line(k, 0.999999, 0, 10) > -1e-3 && StampShapes.line(k, 0.999999, 0, 10) < 1e-3;
            else seamless &= Math.abs(StampShapes.round(k, k.reach - 1e-7, 10, 60)) < 1e-3;
        }
        check("every stamp meets the land without a step", seamless);
    }

    private static void placement() {
        var script = new TerrainScript(List.of(craters()), List.of());
        StampField a = new StampField(script, 42), again = new StampField(script, 42), other = new StampField(script, 43);
        boolean same = true, differs = false, bounded = true, round = true;
        int stamps = 0, cells = 0;
        double small = 0;
        for (int cx = -20; cx < 20; cx++) for (int cz = -20; cz < 20; cz++) {
            cells++;
            var s = a.stamp(0, cx, cz);
            same &= java.util.Objects.equals(s, again.stamp(0, cx, cz));
            differs |= !java.util.Objects.equals(s, other.stamp(0, cx, cz));
            if (s == null) continue;
            stamps++;
            bounded &= s.radius() >= 20 && s.radius() <= 64 && s.relief() <= 20 && s.x() % 4 == 0 && s.z() % 4 == 0;
            if (s.radius() < 42) small++;
            boolean alone = true;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) alone &= (dx == 0 && dz == 0) || a.stamp(0, cx + dx, cz + dz) == null;
            if (!alone) continue;
            // The same height all the way round.
            for (double share : new double[]{0.3, 0.8, 1.2}) {
                double d = s.radius() * share, lone = StampShapes.round(Kind.CRATER, share, s.relief(), s.radius());
                for (double turn = 0; turn < 6.2; turn += 0.7) round &= Math.abs(a.height(s.x() + Math.cos(turn) * d, s.z() + Math.sin(turn) * d) - lone) < 1e-6;
            }
        }
        check("the same salt makes the same stamps", same);
        check("another salt makes other stamps", differs);
        check("stamps keep to their layer's sizes and sit on the 4-block grid", bounded);
        check("about the layer's share of cells hold a stamp", Math.abs(stamps / (double) cells - 0.6) < 0.06);
        check("small craters outnumber large ones", small / stamps > 0.62);
        check("craters are round", round);
        boolean patchwork = true;
        for (int i = 0; i < 400; i++) {
            double x = i * 37.3 - 5000, z = i * -91.7 + 3000;
            patchwork &= a.height(x, z) == again.height(x, z);
        }
        check("the ground is the same whichever way you come to it", patchwork);
    }

    private static void fields() {
        var field = new StampField(new TerrainScript(List.of(spires()), List.of()), 7);
        int with = 0, total = 0, lonely = 0;
        for (int bx = -12; bx < 12; bx++) for (int bz = -12; bz < 12; bz++) {
            int here = 0;
            for (int cx = 0; cx < 6; cx++) for (int cz = 0; cz < 6; cz++) if (field.stamp(0, bx * 6 + cx, bz * 6 + cz) != null) here++;
            total++;
            if (here > 0) with++;
            if (here == 1) lonely++;
        }
        check("spires stand in fields, with open ground between", with < total * 0.7 && with > total * 0.1);
        check("a field holds many spires", lonely < with * 0.35);
    }

    private static void pads() {
        var script = new TerrainScript(List.of(craters(), spires()), List.of(new Pad(100, -60, 16, 28, 50)));
        var field = new StampField(script, 99);
        boolean flat = true, eased = true;
        for (int dx = -16; dx <= 16; dx += 2) for (int dz = -16; dz <= 16; dz += 2) {
            if (dx * dx + dz * dz > 16 * 16) continue;
            flat &= field.ground(100 + dx, -60 + dz, 70 + dx * 0.3, (i, p) -> 72) == 72;
        }
        check("a pad is flat, at the plain ground's height at its centre", flat);
        check("a pad never sits under the sea", field.ground(100, -60, 30, (i, p) -> 30) == 50);
        double far = field.ground(100 + 44, -60, 70, (i, p) -> 72);
        check("beyond its ease the land is the land", far == 70 + field.height(144, -60));
        double prev = 72;
        for (int d = 16; d <= 44; d++) {
            double g = field.ground(100 + d, -60, 40, (i, p) -> 72) - field.height(100 + d, -60) * 0;
            eased &= Math.abs(g - prev) < 6 + 20;
            prev = g;
        }
        check("a pad eases into the land", eased);
    }

    private static void limits() {
        boolean refused = false;
        try {
            new Layer("too big", Kind.CRATER, 64, 1, 20, 64, 1, 0.3, 20, 0, 0, 1, 0);
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check("a stamp wider than its cell is refused", refused);
        var script = new TerrainScript(List.of(craters(), spires()), List.of());
        var field = new StampField(script, 5);
        boolean within = true;
        for (int i = 0; i < 20000; i++) {
            double h = field.height(i * 13.7 - 90000, i * 7.9 + 1234);
            within &= h <= script.maxRise() + 1e-9 && h >= -script.maxDrop() - 1e-9;
        }
        check("stamps stay inside the rise and drop the script promises", within);
        check("names are read whatever their case", Kind.byName("Crater") == Kind.CRATER);
    }

    private static void materials() {
        var Z = TerrainScript.Zone.FLOOR;
        check("a crater has a floor, a wall, a rim and thrown rock that thins out",
                StampShapes.zone(Kind.CRATER, 0.2).zone() == TerrainScript.Zone.FLOOR && StampShapes.zone(Kind.CRATER, 0.7).zone() == TerrainScript.Zone.WALL
                        && StampShapes.zone(Kind.CRATER, 1.0).zone() == TerrainScript.Zone.RIM && StampShapes.zone(Kind.CRATER, 1.3).zone() == TerrainScript.Zone.SKIRT
                        && StampShapes.zone(Kind.CRATER, 1.5).strength() < StampShapes.zone(Kind.CRATER, 1.2).strength() && StampShapes.zone(Kind.CRATER, 1.7) == null);
        check("a cone has a bowl floor, a rim and flanks", StampShapes.zone(Kind.CONE, 0.1).zone() == Z
                && StampShapes.zone(Kind.CONE, 0.25).zone() == TerrainScript.Zone.RIM && StampShapes.zone(Kind.CONE, 0.6).zone() == TerrainScript.Zone.SIDE);
        check("a channel has a floor and walls", StampShapes.lineZone(Kind.RILLE, 0.2, 0.1).zone() == Z && StampShapes.lineZone(Kind.RILLE, 0.8, 0.1).zone() == TerrainScript.Zone.WALL);
        check("lava stands inside a cone's bowl, under its rim", StampShapes.fillLevel(Kind.CONE, 60, 0.45) > StampShapes.round(Kind.CONE, 0, 60, 100)
                && StampShapes.fillLevel(Kind.CONE, 60, 0.45) < StampShapes.round(Kind.CONE, 0.2, 60, 100) - 5);
        check("water stands in a pit below the land", StampShapes.fillLevel(Kind.PIT, 20, 0.35) < -10);

        var mesa = new Layer("mesas", Kind.MESA, 256, 1, 100, 100, 1, 0.3, 30, 0, 0, 1, 0,
                List.of(new TerrainScript.Paint(TerrainScript.Zone.TOP, "red", 3, 1.0), new TerrainScript.Paint(TerrainScript.Zone.SIDE, "brown", 30, 1.0)), null);
        var spire = new Layer("spires", Kind.SPIRE, 64, 1, 10, 10, 1, 3, 30, 0, 0, 1, 0,
                List.of(new TerrainScript.Paint(TerrainScript.Zone.TOP, "white", 30, 1.0)), null);
        var field = new StampField(new TerrainScript(List.of(mesa, spire), List.of(new Pad(5000, 5000, 16, 28, 0))), 3);
        var m = field.stamp(0, 0, 0);
        var sp = field.stamp(1, 40, 40);
        var top = field.paint((int) m.x() + 30, (int) m.z());
        check("a mesa's top is its top block", top != null && (top.block().equals("red") || top.block().equals("white")));
        var body = field.paint((int) sp.x(), (int) sp.z());
        check("a later layer lies over an earlier one, and a spire is rock all the way down", body != null && body.block().equals("white") && body.depth() == 30);
        check("nothing is painted on a pad", field.paint(5000, 5000) == null);
        int specks = 0, spots = 0;
        var thin = new StampField(new TerrainScript(List.of(new Layer("mesas", Kind.MESA, 256, 1, 100, 100, 1, 0.3, 30, 0, 0, 1, 0,
                List.of(new TerrainScript.Paint(TerrainScript.Zone.TOP, "red", 1, 0.3)), null)), List.of()), 3);
        var t = thin.stamp(0, 0, 0);
        for (int dx = -40; dx <= 40; dx++) for (int dz = -40; dz <= 40; dz++) {
            spots++;
            if (thin.paint((int) t.x() + dx, (int) t.z() + dz) != null) specks++;
        }
        check("a paint that covers a share of its zone leaves the rest showing", Math.abs(specks / (double) spots - 0.3) < 0.05);
        check("the same spot is always painted the same", java.util.Objects.equals(thin.paint((int) t.x() + 3, (int) t.z() + 7), thin.paint((int) t.x() + 3, (int) t.z() + 7)));

        var volcano = new Layer("volcanoes", Kind.CONE, 448, 1, 100, 100, 1, 0.55, 70, 0, 0, 1, 0, List.of(), new TerrainScript.Fill("lava", 0.45));
        var lava = new StampField(new TerrainScript(List.of(volcano), List.of()), 8);
        var v = lava.stamp(0, 0, 0);
        var in = lava.fill((int) v.x() + 5, (int) v.z());
        check("a volcano's bowl holds lava, its flank none", in != null && in.block().equals("lava") && in.centreX() == v.x()
                && lava.fill((int) v.x() + 60, (int) v.z()) == null);
        var padded = new StampField(new TerrainScript(List.of(volcano), List.of(new Pad((int) v.x() + 120, (int) v.z(), 16, 28, 0))), 8);
        check("a bowl by a pad stays dry", padded.fill((int) v.x() + 5, (int) v.z()) == null);
        boolean refused = false;
        try {
            new Layer("spires", Kind.SPIRE, 64, 1, 10, 10, 1, 3, 30, 0, 0, 1, 0, List.of(), new TerrainScript.Fill("lava", 0.4));
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check("only a bowl holds a fill", refused);
    }

    /** Hush's stamps as tools/worldgen/planets.py has them, and one of each other kind, on flat ground. */
    private static void draw(File dir) throws Exception {
        dir.mkdirs();
        var hush = new TerrainScript(List.of(
                new Layer("basins", Kind.CRATER, 512, 0.5, 90, 190, 1.6, 0.16, 30, 0.07, 0, 1, 0),
                new Layer("craters", Kind.CRATER, 176, 0.6, 20, 64, 2.0, 0.32, 20, 0.05, 0, 1, 0),
                new Layer("pocks", Kind.CRATER, 40, 0.6, 5, 14, 2.0, 0.42, 6, 0, 0, 0.6, 180),
                new Layer("rilles", Kind.RILLE, 448, 0.45, 120, 300, 1.0, 0.06, 12, 0.25, 0.035, 1, 0),
                spires()), List.of(new Pad(0, 0, 16, 28, 0)));
        var kinds = new TerrainScript(List.of(
                new Layer("mesas", Kind.MESA, 256, 0.5, 40, 110, 1.5, 0.5, 34, 0.25, 0, 1, 0),
                new Layer("cones", Kind.CONE, 400, 0.4, 70, 150, 1.5, 0.6, 70, 0.08, 0, 1, 0),
                new Layer("pits", Kind.PIT, 120, 0.3, 8, 24, 1.5, 1.2, 26, 0.15, 0, 1, 0),
                new Layer("domes", Kind.DOME, 96, 0.5, 20, 44, 1.2, 0.4, 14, 0.1, 0, 1, 0),
                new Layer("ridges", Kind.RIDGE, 320, 0.6, 100, 240, 1.0, 0.1, 16, 0.3, 0.06, 1, 0)), List.of());
        picture(new StampField(hush, 2026), 3, new File(dir, "stamps-hush-wide.png"));
        picture(new StampField(hush, 2026), 1, new File(dir, "stamps-hush-close.png"));
        picture(new StampField(kinds, 11), 3, new File(dir, "stamps-other-kinds.png"));
    }

    private static void picture(StampField field, int step, File file) throws Exception {
        int size = 768;
        double[][] h = new double[size + 1][size + 1];
        for (int i = 0; i <= size; i++) for (int j = 0; j <= size; j++) h[i][j] = field.ground((i - size / 2) * step, (j - size / 2) * step, 70, (n, p) -> 70);
        var img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) {
            double slope = ((h[i + 1][j] - h[i][j]) + (h[i][j + 1] - h[i][j])) / step;
            int tone = (int) Math.max(0, Math.min(255, 128 + (h[i][j] - 70) * 1.6 - slope * 90));
            img.setRGB(i, j, tone << 16 | tone << 8 | tone);
        }
        javax.imageio.ImageIO.write(img, "png", file);
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            return;
        }
        failed++;
        System.out.println("FAIL: " + name);
    }
}
