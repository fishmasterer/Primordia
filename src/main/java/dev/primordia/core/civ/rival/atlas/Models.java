package dev.primordia.core.civ.rival.atlas;

import dev.primordia.core.civ.rival.AtlasLand;

import java.util.ArrayList;
import java.util.List;

/**
 * The things that stand on the Atlas, built of blocks at the size of the land's columns: a town with its wall and Hall, a
 * keep, a village and its fields, a tribe's tents. Each stands on ground of its own, lit and shaded as one with it, its
 * middle at the origin and its ground at height 0. Pure.
 */
public final class Models {
    private Models() {}

    private static final double[] WHITE = {1, 1, 1}, GLOW = {1, 0.84, 0.45}, WALLS = {1, 0.97, 0.88};
    /** Roofs, by what the place is: warm for villages and cities, slate for a player's own town. */
    private static final double[] TILES = {0.95, 0.60, 0.44}, SLATE = {0.50, 0.58, 0.82};

    /** Boxes laid twice: once to learn what throws shade where, once to be drawn in it. */
    private static final class Laid {
        private static final int FINE = 4;
        private final int half;
        private final double[] tops;

        Laid(double room) {
            half = (int) Math.ceil(room + 3) * FINE;
            tops = new double[4 * half * half];
        }

        void shade(Mesh m) {
            for (int f = 0; f < m.faces(); f++) {
                float y = m.at(f, 1);
                if (m.at(f, 6) != y || m.at(f, 11) != y || y <= 0) continue; // only what looks up
                double x0 = 1e9, x1 = -1e9, z0 = 1e9, z1 = -1e9;
                for (int i = 0; i < 4; i++) {
                    x0 = Math.min(x0, m.at(f, i * 5));
                    x1 = Math.max(x1, m.at(f, i * 5));
                    z0 = Math.min(z0, m.at(f, i * 5 + 2));
                    z1 = Math.max(z1, m.at(f, i * 5 + 2));
                }
                for (int j = (int) Math.floor(z0 * FINE); j <= z1 * FINE; j++) for (int i = (int) Math.floor(x0 * FINE); i <= x1 * FINE; i++) {
                    if (i < -half || j < -half || i >= half || j >= half) continue;
                    double px = (i + 0.5) / FINE, pz = (j + 0.5) / FINE;
                    boolean in = true;
                    for (int k = 0; k < 4 && in; k++) {
                        double ax = m.at(f, k * 5), az = m.at(f, k * 5 + 2), bx = m.at(f, (k + 1) % 4 * 5), bz = m.at(f, (k + 1) % 4 * 5 + 2);
                        in = (bx - ax) * (pz - az) - (bz - az) * (px - ax) >= -0.02;
                    }
                    int a = (j + half) * 2 * half + i + half;
                    if (in) tops[a] = Math.max(tops[a], y);
                }
            }
        }

        double sun(double x, double y, double z) {
            double least = 1;
            for (double k = 0.3; k < 9; k += 0.24) {
                int i = (int) Math.floor((x + Mesh.SUN_X * k) * FINE), j = (int) Math.floor((z + Mesh.SUN_Z * k) * FINE);
                if (i < -half || j < -half || i >= half || j >= half) break;
                least = Math.min(least, 1 - (tops[(j + half) * 2 * half + i + half] - (y + Mesh.SUN_Y * k)) * 2.2);
                if (least <= 0) return 0;
            }
            return Math.min(1, least);
        }
    }

    private interface Build { void with(Site s, Block b); }

    /** A place's model, on ground of a kind. */
    public static Mesh of(Site s, AtlasLand.Kind soil) {
        Build build = switch (s.kind()) {
            case HALL, TOWN, CITY -> Models::walled;
            case CASTLE -> Models::castle;
            case VILLAGE -> Models::village;
            case CAMP -> Models::camp;
            case RUMOUR -> Models::rumour;
            case SPRING -> Models::spring;
            case POST -> Models::post;
            case NODE -> Models::node;
            case WRECK -> Models::wreck;
        };
        Laid laid = new Laid(s.kind().room);
        Mesh first = new Mesh(), out = new Mesh();
        build.with(s, new Block(first, null));
        laid.shade(first);
        ground(s, Soil.of(soil), out, laid);
        build.with(s, new Block(out, laid::sun));
        return out;
    }

    /** The round of level ground a place stands on, with the road that runs through it. */
    private static void ground(Site s, Soil soil, Mesh out, Laid laid) {
        double room = s.kind().room;
        int r = (int) Math.ceil(room) + 1;
        boolean big = s.kind().ordinal() <= Site.Kind.TOWN.ordinal(), street = big || s.kind() == Site.Kind.VILLAGE;
        for (int z = -r; z < r; z++) for (int x = -r; x < r; x++) {
            double far = Math.hypot(x + 0.5, z + 0.5);
            if (far > room + 0.4 + (Mesh.chance(x + s.x(), z + s.z(), 9) - 0.5)) continue;
            double v = 0.93 + Mesh.chance(x, z, 5) * 0.12;
            boolean road = street && (x == 0 || x == -1) && z >= (big ? 1 : 2) || big && far < 3.6;
            Skin skin = road ? Mesh.chance(x, z, 8) < 0.25 ? Skin.COBBLE : Skin.PATH : soil.top();
            double[] tint = road ? Mesh.times(WHITE, v) : Mesh.times(soil.tint(), v);
            for (int q = 0; q < 4; q++) {
                double a = x + (q & 1) * 0.5, b = z + (q >> 1) * 0.5;
                double[][] p = {{a, 0.03, b}, {a + 0.5, 0.03, b}, {a + 0.5, 0.03, b + 0.5}, {a, 0.03, b + 0.5}};
                int[] rgb = new int[4];
                for (int i = 0; i < 4; i++) rgb[i] = Mesh.light(tint, laid.sun(p[i][0], 0.03, p[i][2]), 1);
                out.face(p, 0.5, 0.5, skin, rgb);
            }
        }
    }

    // ---- parts ----------------------------------------------------------------------------------------------------

    private static void house(Block b, double x, double z, double w, double d, double h, double[] roof, double turn, Skin wall, Skin log, boolean chimney) {
        double y = 0;
        b.turn(turn, x, z).grain(1.6);
        x -= w / 2;
        z -= d / 2;
        b.box(x - 0.05, y, z - 0.05, w + 0.1, 0.3, d + 0.1, Skin.COBBLE, Skin.COBBLE, WHITE);
        b.box(x, y + 0.3, z, w, h - 0.3, d, wall, wall, WALLS);
        for (int k = 0; k < 4; k++) b.box(x + (k & 1) * (w - 0.16) - 0.03, y, z + (k >> 1) * (d - 0.16) - 0.03, 0.22, h, 0.22, log, log, WHITE);
        b.box(x + w / 2 - 0.18, y + 0.05, z + d - 0.02, 0.36, 0.75, 0.08, Skin.DARK_PLANKS, Skin.DARK_PLANKS, WHITE);
        b.glows(true);
        b.box(x + w * 0.16, y + h * 0.45, z + d - 0.02, 0.26, 0.3, 0.06, Skin.SNOW, Skin.SNOW, GLOW);
        b.box(x + w * 0.72, y + h * 0.45, z + d - 0.02, 0.26, 0.3, 0.06, Skin.SNOW, Skin.SNOW, GLOW);
        b.box(x + w - 0.02, y + h * 0.45, z + d * 0.4, 0.06, 0.3, 0.26, Skin.SNOW, Skin.SNOW, GLOW);
        b.glows(false);
        int n = (int) Math.ceil(d / 2 / 0.3);
        for (int i = 0; i < n; i++) {
            double e = 0.22 - i * 0.3;
            b.box(x - 0.18, y + h + i * 0.3, z - e, w + 0.36, 0.31, d + 2 * e, Skin.PLANKS, Skin.PLANKS, roof);
        }
        if (chimney) b.box(x + w * 0.72, y + h, z + d * 0.2, 0.3, n * 0.3 + 0.35, 0.3, Skin.BRICKS, Skin.BRICKS, WHITE);
        b.turn(0, 0, 0).grain(1);
    }

    private static void banner(Block b, double x, double y, double z, double h, double[] cloth, double k) {
        b.box(x - 0.07 * k, y, z - 0.07 * k, 0.14 * k, h, 0.14 * k, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
        b.box(x - 0.55 * k, y + h - 0.1 * k, z - 0.09 * k, 1.1 * k, 0.12 * k, 0.18 * k, Skin.PLANKS, Skin.PLANKS, WHITE);
        b.box(x - 0.5 * k, y + h - 1.7 * k, z + 0.06 * k, k, 1.6 * k, 0.08 * k, Skin.WOOL, Skin.WOOL, cloth);
        b.box(x - 0.2 * k, y + h - 1.1 * k, z + 0.1 * k, 0.4 * k, 0.45 * k, 0.08 * k, Skin.WOOL, Skin.WOOL, new double[]{1, 0.95, 0.8});
    }

    private static void tower(Block b, double x, double y, double z, double w, double h, double[] roof) {
        b.grain(1.5);
        b.box(x - w / 2, y, z - w / 2, w, h, w, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
        b.box(x - w / 2 - 0.15, y + h, z - w / 2 - 0.15, w + 0.3, 0.4, w + 0.3, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
        b.glows(true);
        b.box(x - 0.12, y + h * 0.6, z + w / 2 - 0.02, 0.24, 0.5, 0.06, Skin.SNOW, Skin.SNOW, GLOW);
        b.glows(false).grain(1);
        if (roof != null) for (int i = 0; i < 5; i++) {
            double q = w + 0.5 - i * (w + 0.5) / 5;
            b.box(x - q / 2, y + h + 0.4 + i * 0.42, z - q / 2, q, 0.43, q, Skin.BRICKS, Skin.BRICKS, roof);
        }
        else for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (i != 0 || j != 0)
            b.box(x + i * w / 2 - 0.16, y + h + 0.4, z + j * w / 2 - 0.16, 0.32, 0.35, 0.32, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
    }

    private static void wall(Block b, double x0, double z0, double x1, double z1, double h) {
        double l = Math.hypot(x1 - x0, z1 - z0), cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
        b.turn(Math.atan2(z1 - z0, x1 - x0), cx, cz).grain(1.5);
        b.box(cx - l / 2, 0, cz - 0.35, l, h, 0.7, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
        for (double i = 0.3; i < l; i += 0.8) b.box(cx - l / 2 + i, h, cz - 0.35, 0.4, 0.35, 0.7, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
        b.turn(0, 0, 0).grain(1);
    }

    private static void field(Block b, double x, double z, int w, int d, double[] crop) {
        for (int i = 0; i < w; i++) for (int j = 0; j < d; j++) {
            Skin soil = i % 2 == 1 ? Skin.FARMLAND : Skin.DIRT;
            b.box(x + i, 0, z + j, 1, 0.12, 1, soil, Skin.DIRT, WHITE);
            if (i % 2 == 1) for (int k = 0; k < 3; k++) b.box(x + i + 0.15 + k * 0.28, 0.12, z + j + 0.2, 0.14, 0.4 + 0.15 * Mesh.chance(i, j, k), 0.6, Skin.WOOL, Skin.WOOL, crop);
        }
    }

    // ---- places ---------------------------------------------------------------------------------------------------

    /** A town within a wall: a keep in a city's middle, a big house in a town's, the Hall in a player's own. */
    private static void walled(Site s, Block b) {
        double[] cloth = Mesh.tint(s.colour()), roof = s.kind() == Site.Kind.HALL ? SLATE : TILES;
        boolean city = s.kind() == Site.Kind.CITY;
        double q = s.kind().room - 1.3;
        int n = 8;
        double[][] at = new double[n][];
        for (int i = 0; i < n; i++) {
            double a = (i + 0.5) / n * Math.PI * 2 + Math.PI / 2;
            at[i] = new double[]{Math.cos(a) * q, Math.sin(a) * q};
        }
        for (int i = 0; i < n; i++) {
            double[] a = at[i], c = at[(i + 1) % n];
            if (i < n - 1) wall(b, a[0], a[1], c[0], c[1], 1.7);
            else for (double gate : new double[]{0.36, 0.64}) { // the gate, to the south
                double gx = a[0] + (c[0] - a[0]) * gate, gz = a[1] + (c[1] - a[1]) * gate;
                double[] from = gate < 0.5 ? a : c;
                if (gate < 0.5) wall(b, from[0], from[1], gx, gz, 1.7);
                else wall(b, gx, gz, from[0], from[1], 1.7);
                tower(b, gx, 0, gz, 1, 2.6, roof);
            }
            tower(b, a[0], 0, a[1], 1.5, 2.7, roof);
        }
        for (double i = -q + 2.2; i < q - 1.6; i += 3) for (double j = -q + 2.2; j < q - 1.6; j += 3) {
            if (Math.hypot(i, j) > q - 1.9 || Math.hypot(i, j + 1) < (city ? 4.1 : 3.3) || Math.abs(i) < 1.2 && j > 0) continue;
            double u = Mesh.chance((int) (i * 7), (int) (j * 5), s.x());
            house(b, i, j, 1.7 + u * 0.6, 1.6, 1.1 + u * 0.9, Mesh.times(roof, 0.85 + u * 0.3), (u - 0.5) * 0.3, Skin.PLASTER, Skin.SPRUCE_LOG, u > 0.4);
        }
        switch (s.kind()) {
            case CITY -> {
                for (double[] c : new double[][]{{-2, -3}, {2, -3}, {-2, 0.3}, {2, 0.3}}) tower(b, c[0], 0, c[1], 1.5, 5.2, roof);
                b.grain(1.5).box(-2, 0, -3, 4, 4, 3.3, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
                b.grain(1);
                tower(b, 0, 4, -1.4, 1.8, 3, roof);
                banner(b, 0, 4, 1, 4.6, cloth, 1.5);
            }
            case HALL -> {
                b.box(-2.4, 0, -3, 4.8, 0.5, 4, Skin.STONE_BRICKS, Skin.STONE_BRICKS, WHITE);
                house(b, 0, -1.1, 4, 3, 2.9, roof, 0, Skin.SANDSTONE, Skin.BARE_LOG, false);
                banner(b, -2.9, 0, 1.2, 4, cloth, 1.2);
                banner(b, 2.9, 0, 1.2, 4, cloth, 1.2);
            }
            default -> {
                house(b, 0, -1.2, 3.6, 2.8, 2.4, roof, 0, Skin.PLASTER, Skin.SPRUCE_LOG, true);
                banner(b, 0.2, 0, 1.4, 4.2, cloth, 1.3);
            }
        }
    }

    private static void castle(Site s, Block b) {
        for (int i = 0; i < 4; i++) tower(b, (i & 1) * 6 - 3, 0, (i >> 1) * 6 - 3, 1.8, 4, TILES);
        wall(b, -3, -3, 3, -3, 2.5);
        wall(b, -3, -3, -3, 3, 2.5);
        wall(b, 3, -3, 3, 3, 2.5);
        wall(b, -3, 3, -0.9, 3, 2.5);
        wall(b, 0.9, 3, 3, 3, 2.5);
        tower(b, 0, 0, -0.8, 2.6, 5.4, null);
        banner(b, 0, 5.6, -0.8, 3.4, Mesh.tint(s.colour()), 1.5);
    }

    private static void village(Site s, Block b) {
        house(b, -3.4, -0.8, 2.4, 2, 1.4, TILES, 0.15, Skin.PLASTER, Skin.SPRUCE_LOG, true);
        house(b, 3.2, -1.6, 2.6, 2, 1.5, TILES, -0.2, Skin.PLASTER, Skin.SPRUCE_LOG, true);
        house(b, -0.2, -3.2, 3.6, 2.6, 2.1, TILES, 0, Skin.PLASTER, Skin.SPRUCE_LOG, true);
        house(b, 4.2, 2.4, 2, 1.8, 1.3, TILES, -0.4, Skin.PLASTER, Skin.SPRUCE_LOG, true);
        house(b, -4.2, 2.8, 2.1, 1.8, 1.3, TILES, 0.5, Skin.PLASTER, Skin.SPRUCE_LOG, true);
        banner(b, 0.2, 0, -0.2, 3.8, Mesh.tint(s.colour()), 1.15);
        b.box(-1.9, 0, 1.1, 1, 0.45, 1, Skin.COBBLE, Skin.COBBLE, WHITE);
        b.box(-1.75, 0.4, 1.25, 0.7, 0.08, 0.7, Skin.WATER, Skin.WATER, new double[]{0.3, 0.55, 0.95});
        field(b, 5.2, -5.4, 3, 3, new double[]{0.95, 0.8, 0.3});
        field(b, -8, -4.4, 3, 3, new double[]{0.5, 0.75, 0.3});
        b.box(1.9, 0, 0.9, 0.6, 0.55, 0.6, Skin.BARREL, Skin.BARREL, WHITE);
        b.box(2.5, 0, 1.1, 0.6, 0.6, 0.6, Skin.HAY, Skin.HAY, WHITE);
    }

    /** A tribe's tents about its Totem. */
    private static void camp(Site s, Block b) {
        double[] cloth = Mesh.tint(s.colour());
        for (double[] c : new double[][]{{-2, -0.6}, {1.8, -1}, {0.2, -2.6}}) for (int i = 0; i < 5; i++) {
            double q = 2 - i * 0.42;
            Skin skin = i == 1 ? Skin.WOOL : i % 2 == 1 ? Skin.BROWN_WOOL : Skin.HAY;
            b.box(c[0] - q / 2, i * 0.42, c[1] - q / 2, q, 0.43, q, skin, skin, i == 1 ? cloth : new double[]{1, 0.92, 0.75});
        }
        b.box(-0.25, 0, 0.2, 0.5, 2.6, 0.5, Skin.BARE_LOG, Skin.BARE_LOG, WHITE);
        b.box(-0.5, 1.8, 0.1, 1, 0.4, 0.7, Skin.WOOL, Skin.WOOL, cloth);
        b.box(-0.35, 2.6, 0.1, 0.7, 0.6, 0.7, Skin.BONE, Skin.BONE, WHITE);
        fire(b, 0, 1.9);
    }

    /** Somebody small, who looks north. */
    private static void figure(Block b, double x, double z, double k, double[] cloth) {
        b.box(x - 0.35 * k, 0, z - 0.2 * k, 0.3 * k, 0.9 * k, 0.4 * k, Skin.BROWN_WOOL, Skin.BROWN_WOOL, WHITE);
        b.box(x + 0.05 * k, 0, z - 0.2 * k, 0.3 * k, 0.9 * k, 0.4 * k, Skin.BROWN_WOOL, Skin.BROWN_WOOL, WHITE);
        b.box(x - 0.45 * k, 0.9 * k, z - 0.25 * k, 0.9 * k, k, 0.5 * k, Skin.WOOL, Skin.WOOL, cloth);
        b.box(x - 0.35 * k, 1.9 * k, z - 0.35 * k, 0.7 * k, 0.7 * k, 0.7 * k, Skin.PLASTER, Skin.PLASTER, WHITE);
    }

    private static void fire(Block b, double x, double z) {
        b.box(x - 0.4, 0, z - 0.4, 0.8, 0.14, 0.8, Skin.COBBLE, Skin.COBBLE, WHITE);
        b.glows(true).box(x - 0.2, 0.14, z - 0.2, 0.4, 0.4, 0.4, Skin.SNOW, Skin.SNOW, new double[]{1, 0.6, 0.2});
        b.glows(false);
    }

    /** Green land in the clouds with a ring of marks on it: a city is said to be here. */
    private static void rumour(Site s, Block b) {
        for (int i = 0; i < 24; i += 2) {
            double a = i / 24.0 * Math.PI * 2;
            b.box(Math.cos(a) * 5.4 - 0.3, 0, Math.sin(a) * 5.4 - 0.3, 0.6, 0.3, 0.6, Skin.WOOL, Skin.WOOL, Mesh.tint(s.colour()));
        }
    }

    /** A wellspring in its ring of stones, a flag by it in the colour of who has it. */
    private static void spring(Site s, Block b) {
        for (int i = 0; i < 8; i++) if (i != 4) {
            int x = i % 3 - 1, z = i / 3 - 1;
            b.box(x * 0.85 - 0.42, 0, z * 0.85 - 0.42, 0.85, 0.35 + 0.25 * Mesh.chance(x, z, s.x()), 0.85, Skin.MOSS, Skin.MOSS, WHITE);
        }
        b.box(0.43, 0, 0.43, 0.85, 0.4, 0.85, Skin.MOSS, Skin.MOSS, WHITE);
        b.glows(true).box(-0.43, 0, -0.43, 0.86, 0.3, 0.86, Skin.WATER, Skin.WATER, new double[]{0.55, 0.95, 1});
        b.glows(false);
        banner(b, 1.3, 0, -0.9, 2.4, Mesh.tint(s.colour()), 0.7);
        if (s.state().isEmpty()) return;
        // The mouth of its cave, with a stone across it while that is shut.
        b.box(-2.1, 0, -1.9, 0.5, 1.3, 0.6, Skin.STONE, Skin.STONE, WHITE);
        b.box(-0.9, 0, -1.9, 0.5, 1.3, 0.6, Skin.STONE, Skin.STONE, WHITE);
        b.box(-2.2, 1.3, -2, 1.9, 0.45, 0.8, Skin.STONE, Skin.STONE, WHITE);
        double[] dark = {0.12, 0.10, 0.12};
        b.box(-1.6, 0, -1.8, 0.7, 1.3, 0.3, s.state().equals("open") ? Skin.WOOL : Skin.COBBLE, s.state().equals("open") ? Skin.WOOL : Skin.COBBLE, s.state().equals("open") ? dark : WHITE);
    }

    private static void post(Site s, Block b) {
        banner(b, 0, 0, 0, 2.8, Mesh.tint(s.colour()), 1);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2 + Math.PI / 4;
            b.box(Math.cos(a) * 1.5 - 0.12, 0, Math.sin(a) * 1.5 - 0.12, 0.24, 0.8, 0.24, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
        }
        b.box(0.5, 0, 0.4, 0.6, 0.55, 0.6, Skin.BARREL, Skin.BARREL, WHITE);
    }

    private static void node(Site s, Block b) {
        b.box(-0.7, 0, -0.7, 1.1, 1, 1.1, Skin.ORE, Skin.ORE, WHITE);
        b.box(0.2, 0, -0.2, 0.8, 0.65, 0.8, Skin.STONE, Skin.STONE, WHITE);
        b.box(-0.5, 0, 0.3, 0.7, 0.45, 0.7, Skin.ORE, Skin.ORE, WHITE);
    }

    /** A cart on its side, a wheel off. */
    private static void wreck(Site s, Block b) {
        b.turn(0.5, 0, 0);
        b.box(-0.8, 0, -0.5, 1.6, 0.3, 1, Skin.OAK_PLANKS, Skin.OAK_PLANKS, new double[]{0.7, 0.65, 0.6});
        b.box(-0.8, 0.3, -0.5, 1.6, 0.7, 0.16, Skin.OAK_PLANKS, Skin.OAK_PLANKS, new double[]{0.7, 0.65, 0.6});
        b.box(0.9, 0, 0.3, 0.7, 0.16, 0.7, Skin.DARK_PLANKS, Skin.DARK_PLANKS, WHITE);
        b.turn(0, 0, 0);
    }

    // ---- what moves about ------------------------------------------------------------------------------------------

    /** Things put on the map that no ground was levelled for. */
    public enum Token { YOU, PLAN, DUE, STOP, MEMBER, TENT, LORD, ARMY, ROBBERS, CARAVAN, SIEGE, RING }

    public static Mesh of(Token t, int colour) {
        double[] c = Mesh.tint(colour);
        Mesh out = new Mesh();
        Block b = new Block(out, null);
        switch (t) {
            case YOU -> { // a dart that points north, for the map to turn about its tip, which is the spot
                for (int i = 0; i < 6; i++) b.box(-0.2 - i * 0.24, 0, i * 0.5, 0.4 + i * 0.48, 0.5, 0.52, Skin.WOOL, Skin.WOOL, c);
                b.box(-1.4, 0, 3, 0.8, 0.5, 0.5, Skin.WOOL, Skin.WOOL, c);
                b.box(0.6, 0, 3, 0.8, 0.5, 0.5, Skin.WOOL, Skin.WOOL, c);
            }
            case PLAN -> banner(b, 0, 0, 0, 4.2, c, 1.5);
            case DUE -> {
                for (int i = 0; i < 3; i++) banner(b, i * 1.5 - 1.5, 0, i == 1 ? 0.4 : 0, i == 1 ? 3.6 : 3, c, 1);
                fire(b, 0, 1.8);
            }
            case STOP -> {
                b.turn(0.4, 0, 0);
                b.box(-1.3, 0.5, -0.12, 2.6, 0.3, 0.24, Skin.WOOL, Skin.WOOL, c);
                b.box(-1, 0, -0.15, 0.3, 1, 0.3, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
                b.box(0.7, 0, -0.15, 0.3, 1, 0.3, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
            }
            case MEMBER -> figure(b, 0, 0, 1, c);
            case RING -> { // somebody who is only heard: nobody is drawn, only about where
                for (int i = 0; i < 16; i++) {
                    double a = i * Math.PI / 8;
                    b.box(1.9 * Math.cos(a) - 0.3, 0.1, 1.9 * Math.sin(a) - 0.3, 0.6, 0.35, 0.6, Skin.WOOL, Skin.WOOL, c);
                }
            }
            case LORD -> {
                figure(b, 0, 0, 1.15, c);
                banner(b, 1.1, 0, 0.2, 4.4, c, 1.3);
            }
            case ARMY -> {
                for (int i = 0; i < 6; i++) figure(b, i % 3 * 1.3 - 1.3, i / 3 * 1.4 - 0.3, i == 1 ? 1.15 : 0.9, c);
                banner(b, -2.2, 0, 0, 4.4, c, 1.3);
                banner(b, 2.2, 0, 0, 4.4, c, 1.3);
            }
            case ROBBERS -> {
                figure(b, -0.8, 0.3, 0.95, c);
                figure(b, 0.7, -0.2, 0.95, c);
                fire(b, 0, 1.5);
            }
            case CARAVAN -> {
                b.box(-0.9, 0.5, -1.2, 1.8, 0.25, 2.4, Skin.PLANKS, Skin.PLANKS, WHITE);
                for (int i = 0; i < 4; i++) b.box(i % 2 == 0 ? -1.1 : 0.9, 0, i / 2 * 1.6 - 1.15, 0.2, 0.75, 0.75, Skin.DARK_PLANKS, Skin.DARK_PLANKS, WHITE);
                b.box(-0.75, 0.75, -1.05, 1.5, 0.9, 2.1, Skin.WOOL, Skin.WOOL, WHITE);
                b.box(-0.5, 1.65, -1.05, 1, 0.4, 2.1, Skin.WOOL, Skin.WOOL, c);
                b.box(-0.6, 0, -2.6, 1.2, 1.2, 1.1, Skin.HAY, Skin.HAY, WHITE);
                figure(b, 1.6, -1.6, 0.9, c);
            }
            case SIEGE -> {
                for (int t0 = 0; t0 < 2; t0++) for (int i = 0; i < 4; i++) b.box(t0 * 3.6 - 2.9 + i * 0.22, i * 0.4, -0.4, 2 - i * 0.44, 0.41, 1.8, Skin.WOOL, Skin.WOOL, i % 2 == 0 ? c : WHITE);
                fire(b, -0.1, 1.6);
                b.box(-0.35, 0.9, -2.6, 0.7, 0.6, 2.6, Skin.OAK_LOG, Skin.OAK_LOG, WHITE); // the ram, under its roof
                b.box(-0.8, 1.9, -2, 1.6, 0.25, 1.8, Skin.DARK_PLANKS, Skin.DARK_PLANKS, WHITE);
                for (int i = 0; i < 4; i++) b.box(i % 2 == 0 ? -0.8 : 0.6, 0, i / 2 * 1.6 - 2, 0.2, 1.9, 0.2, Skin.SPRUCE_LOG, Skin.SPRUCE_LOG, WHITE);
                banner(b, 0, 0, 0.6, 4.6, c, 1.4);
            }
            case TENT -> {
                for (int i = 0; i < 5; i++) b.box(-1.2 + i * 0.22, i * 0.4, -1, 2.4 - i * 0.44, 0.41, 2, Skin.WOOL, Skin.WOOL, i % 2 == 0 ? c : WHITE);
                banner(b, 1.7, 0, 0.4, 3, c, 1);
            }
        }
        return out;
    }

    /** Every kind of place, for tests. */
    public static List<Mesh> all() {
        List<Mesh> out = new ArrayList<>();
        for (Site.Kind k : Site.Kind.values()) out.add(of(new Site(k, 3, 7, 0xC04040, ""), AtlasLand.Kind.MEADOW));
        for (Token t : Token.values()) out.add(of(t, 0x4060C0));
        return out;
    }
}
