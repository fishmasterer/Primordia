import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * Draws the ground PlanetSampler saved (docs/generated-planets.md): each planet from its first landing pad and from the
 * air and out of the middle of each of its regions, and all of them on one sheet of each. It follows a ray for every pixel through the blocks, with the game's own
 * textures, a sun, shadows and fog. It is a stand-in for the game's picture, good enough to judge land and colours by.
 *
 * <pre>java tools/planet-samples/Render.java &lt;samples&gt; &lt;textures&gt; &lt;pictures&gt; [planet ...]</pre>
 *
 * A picture newer than its planet is kept as it is.
 */
public final class Render {
    private static final int TALL = 384, WIDE = 1280, HIGH = 720;
    private static final byte AIR = 0, SOLID = 1, FLUID = 2, PLANT = 3, LEAVES = 4;
    private static final int WATER = 0x3F76E4;
    /** The grass and leaves of home, for a planet with none of its own. */
    private static final int[] GREEN = {0x79C05A, 0x59AE30};
    private static final Set<String> UNDRAWN = Set.of("cave_air", "void_air", "snow", "glow_lichen");
    private static final double[] SUN = unit(-.55, .62, -.4);
    private static final double VIEW = Math.tan(Math.toRadians(35));

    /** One face a ray met: how far, the texture's colour, which way it looks, and the first water on the way (-1 for none). */
    private static final class Hit {
        double far, water;
        int colour, axis, x, y, z;
        double sign, glow;
    }

    private final short[] blocks;
    private final String[] names;
    private final byte[] kind;
    /** Region, block, then top, side or bottom, then 16 by 16 colours. */
    private final int[][][][] faces;
    /** Which region each four blocks by four are in, and each region's sky and fog. */
    private final byte[] regions;
    private final double[][] skies, fogs;
    /** The air where the picture is taken from. */
    private double[] sky, fog;
    private boolean space;
    /** How many blocks across the ground is. */
    private final int side;
    private static File textures;

    private Render(Path samples, String id, List<int[]> airs) throws IOException {
        ShortBuffer in = ByteBuffer.wrap(Files.readAllBytes(samples.resolve(id + ".bin"))).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        blocks = new short[in.remaining()];
        in.get(blocks);
        side = (int) Math.round(Math.sqrt(blocks.length / (double) TALL));
        Path map = samples.resolve(id + ".regions");
        regions = Files.exists(map) ? Files.readAllBytes(map) : new byte[side / 4 * (side / 4)];
        names = Files.readAllLines(samples.resolve(id + ".names")).stream().map(n -> n.substring(n.indexOf(':') + 1)).toArray(String[]::new);
        kind = new byte[names.length];
        Path plants = samples.resolve(id + ".plants");
        List<String> own = Files.exists(plants) ? Files.readAllLines(plants) : List.of();
        faces = new int[Math.max(3, airs.size())][names.length][][];
        for (int r = 0; r < faces.length; r++) {
            int[] colours = r < own.size() ? Arrays.stream(own.get(r).split("\t")).mapToInt(Integer::decode).toArray() : GREEN;
            for (int i = 1; i < names.length; i++) look(faces[r], i, names[i], colours[0], colours[1]);
        }
        skies = airs.stream().map(a -> rgb(a[0])).toArray(double[][]::new);
        fogs = airs.stream().map(a -> rgb(a[1])).toArray(double[][]::new);
    }

    private int region(int x, int z) {
        return regions[Math.max(0, Math.min(side - 1, z)) / 4 * (side / 4) + Math.max(0, Math.min(side - 1, x)) / 4];
    }

    /** The air at a spot, mixed from the regions round it as the game mixes it. */
    private void breathe(int x, int z) {
        sky = new double[3];
        fog = new double[3];
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) for (int k = 0; k < 3; k++) {
            int r = region(x + i * 4, z + j * 4);
            sky[k] += skies[r][k] / 25;
            fog[k] += fogs[r][k] / 25;
        }
        space = sky[0] + sky[1] + sky[2] < 40;
    }

    public static void main(String[] args) throws Exception {
        Path samples = Path.of(args[0]), out = Path.of(args[2]);
        textures = new File(args[1]);
        Files.createDirectories(out);
        List<String> only = Arrays.asList(args).subList(3, args.length);
        List<String[]> planets = new ArrayList<>();
        for (String line : Files.readAllLines(samples.resolve("planets.tsv"))) {
            String[] p = line.split("\t");
            if (Files.exists(samples.resolve(p[0] + ".bin")) && (only.isEmpty() || only.contains(p[0]))) planets.add(p);
        }
        for (String[] p : planets) {
            File land = out.resolve(p[0] + "-land.jpg").toFile(), air = out.resolve(p[0] + "-air.jpg").toFile();
            if (air.lastModified() > samples.resolve(p[0] + ".bin").toFile().lastModified()) continue;
            List<int[]> airs = new ArrayList<>(List.of(new int[]{Integer.decode(p[5]), Integer.decode(p[6])}));
            if (p.length > 9 && !p[9].isEmpty()) for (String region : p[9].split(";")) airs.add(new int[]{Integer.decode(region.split("=")[1]), Integer.decode(region.split("=")[2])});
            Render r = new Render(samples, p[0], airs);
            if (p.length > 10) { // a site or a battlefield: only that
                String[] site = p[10].split("=");
                if (site[0].equals("field")) {
                    r.field(p, site, out);
                    continue;
                }
                if (site.length > 4) ImageIO.write(r.ofRise(Integer.parseInt(site[1]), Integer.parseInt(site[2]), Integer.parseInt(site[3]), Integer.parseInt(site[4]), Double.parseDouble(site[5])), "jpg", out.resolve(p[0] + "-" + site[0] + ".jpg").toFile());
                else ImageIO.write(r.ofSite(site[0], Integer.parseInt(site[1]), Integer.parseInt(site[2]), Integer.parseInt(site[3])), "jpg", out.resolve(p[0] + "-" + site[0] + ".jpg").toFile());
                continue;
            }
            for (int region = 0; region < airs.size(); region++) {
                BufferedImage from = r.fromRegion(region);
                if (from != null) ImageIO.write(from, "jpg", out.resolve(p[0] + "-region" + region + ".jpg").toFile());
            }
            ImageIO.write(r.fromThePad(), "jpg", land);
            ImageIO.write(r.fromTheAir(), "jpg", air);
        }
        if (planets.stream().allMatch(p -> p.length > 10)) return;
        sheet(planets, out, "land");
        sheet(planets, out, "air");
        regions(planets, out);
    }

    /** Every planet's regions side by side, a planet to a row. */
    private static void regions(List<String[]> planets, Path out) throws IOException {
        int w = 800, h = 450;
        BufferedImage all = new BufferedImage(3 * w, planets.size() * h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
        for (int i = 0; i < planets.size(); i++) for (int r = 0; r < 3; r++) {
            String[] p = planets.get(i);
            File from = out.resolve(p[0] + "-region" + r + ".jpg").toFile();
            if (!from.exists()) continue;
            g.drawImage(ImageIO.read(from), r * w, i * h, w, h, null);
            String label = r == 0 ? p[2] : p[9].split(";")[r - 1].split("=")[0];
            g.setColor(new Color(12, 12, 16));
            g.fillRect(r * w, i * h, g.getFontMetrics().stringWidth(label) + 20, 36);
            g.setColor(Color.WHITE);
            g.drawString(label, r * w + 10, i * h + 27);
        }
        g.dispose();
        ImageIO.write(all, "jpg", out.resolve("sheet-regions.jpg").toFile());
    }

    /** Every planet's picture, five to a row, in the order they were rolled. */
    private static void sheet(List<String[]> planets, Path out, String view) throws IOException {
        int across = 5, w = 640, h = 360, rows = (planets.size() + across - 1) / across;
        BufferedImage all = new BufferedImage(across * w, rows * h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
        for (int i = 0; i < planets.size(); i++) {
            int x = i % across * w, y = i / across * h;
            g.drawImage(ImageIO.read(out.resolve(planets.get(i)[0] + "-" + view + ".jpg").toFile()), x, y, w, h, null);
            String label = (i + 1) + "  " + planets.get(i)[2];
            g.setColor(new Color(12, 12, 16));
            g.fillRect(x, y, g.getFontMetrics().stringWidth(label) + 16, 30);
            g.setColor(Color.WHITE);
            g.drawString(label, x + 8, y + 22);
        }
        g.dispose();
        ImageIO.write(all, "jpg", out.resolve("sheet-" + view + ".jpg").toFile());
    }

    // ---- what blocks look like ---------------------------------------------------------------------------------

    private void look(int[][][] faces, int i, String n, int grass, int leaves) {
        if (UNDRAWN.contains(n) || n.endsWith("air")) return;
        kind[i] = SOLID;
        if (n.equals("water") || n.equals("lava")) {
            kind[i] = n.equals("water") ? FLUID : SOLID;
            int[] t = n.equals("water") ? tint(texture("water_still"), WATER) : texture("lava_still");
            faces[i] = new int[][]{t, t, t};
            return;
        }
        String bare = n.replace("smooth_", ""), log = n.replace("_wood", "_log").replace("hyphae", "stem");
        int[] top, side, bottom;
        switch (n) {
            case "cocoa" -> top = side = bottom = texture("cocoa_stage2");
            case "magma_block" -> top = side = bottom = texture("magma");
            case "snow_block" -> top = side = bottom = texture("snow");
            case "smooth_quartz" -> top = side = bottom = texture("quartz_block_bottom");
            default -> {
                top = texture(n + "_top", n, bare + "_top", log);
                side = texture(n + "_side", n, bare + "_top", log);
                bottom = texture(n + "_bottom", n + "_top", n, bare + "_top", log);
            }
        }
        if (n.equals("grass_block")) {
            top = tint(top, grass);
            int[] fringe = tint(texture("grass_block_side_overlay"), grass);
            for (int p = 0; p < 256; p++) if (fringe[p] >>> 24 > 100) side[p] = fringe[p];
        }
        if (n.equals("grass_block") || n.equals("podzol") || n.equals("mycelium")) bottom = texture("dirt");
        if (n.endsWith("leaves")) {
            kind[i] = LEAVES;
            // As the game draws them there: azalea leaves are an oak's, and only a cherry keeps its own colour (PlanetLeaves).
            if (n.contains("azalea")) side = texture("oak_leaves");
            if (!n.contains("cherry")) top = side = bottom = tint(side, n.contains("spruce") ? 0x619961 : n.contains("birch") ? 0x80A755 : leaves); // these two are one colour everywhere
        } else if (n.startsWith("moss_")) {
            top = side = bottom = tint(texture("grass_block_top"), dark(grass));
        } else if (side != null && holed(side) && !n.contains("glass") && !n.equals("ice")) {
            kind[i] = PLANT;
            if (n.contains("grass") && !n.contains("seagrass") || n.contains("fern")) side = tint(side, grass);
            if (n.equals("vine")) side = tint(side, leaves);
            top = bottom = side;
        }
        if (side == null || top == null) {
            System.err.println("No texture for " + n);
            int[] grey = new int[256];
            Arrays.fill(grey, 0xff888888);
            top = side = bottom = grey;
        }
        faces[i] = new int[][]{top, side, bottom};
    }

    /** Moss is a shade darker than the grass. */
    private static int dark(int c) {
        return (c >> 16 & 255) * 4 / 5 << 16 | (c >> 8 & 255) * 4 / 5 << 8 | (c & 255) * 4 / 5;
    }

    /** The first of these textures there is, or null. */
    private static int[] texture(String... names) {
        for (String n : names) {
            File f = new File(textures, n + ".png");
            if (!f.exists()) continue;
            try {
                BufferedImage b = ImageIO.read(f);
                int step = Math.max(1, b.getWidth() / 16);
                int[] out = new int[256];
                for (int v = 0; v < 16; v++) for (int u = 0; u < 16; u++) out[v * 16 + u] = b.getRGB(u * step, v * step);
                return out;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return null;
    }

    private static boolean holed(int[] texture) {
        int holes = 0;
        for (int p : texture) if (p >>> 24 < 100) holes++;
        return holes > 40;
    }

    private static int[] tint(int[] texture, int by) {
        int[] out = new int[256];
        for (int i = 0; i < 256; i++) {
            int p = texture[i], r = (p >> 16 & 255) * (by >> 16 & 255) / 255, g = (p >> 8 & 255) * (by >> 8 & 255) / 255, b = (p & 255) * (by & 255) / 255;
            out[i] = p & 0xff000000 | r << 16 | g << 8 | b;
        }
        return out;
    }

    // ---- following a ray ---------------------------------------------------------------------------------------

    private int at(int x, int y, int z) {
        return x < 0 || z < 0 || x >= side || z >= side || y < 0 || y >= TALL ? 0 : blocks[(y * side + z) * side + x] & 0xffff;
    }

    private int top(int x, int z) {
        for (int y = TALL - 1; y > 0; y--) {
            int k = kind[at(x, y, z)];
            if (k != AIR && k != PLANT) return y;
        }
        return 0;
    }

    /** The first face a ray meets, into {@code hit}; for a shadow ({@code hit} null) only whether there is one. */
    private boolean cast(double ox, double oy, double oz, double dx, double dy, double dz, double max, Hit hit) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = 1 / Math.max(1e-9, Math.abs(dx)), iy = 1 / Math.max(1e-9, Math.abs(dy)), iz = 1 / Math.max(1e-9, Math.abs(dz));
        double tx = (dx > 0 ? x + 1 - ox : ox - x) * ix, ty = (dy > 0 ? y + 1 - oy : oy - y) * iy, tz = (dz > 0 ? z + 1 - oz : oz - z) * iz, t = 0;
        int axis = -1;
        if (hit != null) hit.water = -1;
        while (t < max) {
            if (y < 0 || y >= TALL && dy >= 0 || x < 0 && dx < 0 || x >= side && dx > 0 || z < 0 && dz < 0 || z >= side && dz > 0) return false;
            int b = at(x, y, z), k = kind[b];
            if (k == FLUID && hit != null && hit.water < 0) hit.water = t;
            if (k != AIR && k != FLUID && t > 0) {
                double px = ox + dx * t - x, py = oy + dy * t - y, pz = oz + dz * t - z, far = t;
                int colour = 0;
                if (k == PLANT) {
                    // Two crossed panes. They throw no shadow here.
                    double best = 1e9;
                    for (int pane = 0; pane < 2 && hit != null; pane++) {
                        double den = pane == 0 ? dx - dz : dx + dz, s = (pane == 0 ? pz - px : 1 - px - pz) / den, qx = px + dx * s, qy = py + dy * s;
                        if (Math.abs(den) < 1e-6 || s < 0 || s > best || qx < 0 || qx >= 1 || qy < 0 || qy >= 1) continue;
                        int c = faces[region(x, z)][b][1][(15 - (int) (qy * 16)) * 16 + (int) (qx * 16)];
                        if (c >>> 24 < 100) continue;
                        best = s;
                        colour = c;
                    }
                    far = t + best;
                } else {
                    double u = axis == 0 ? pz : px, v = axis == 1 ? pz : 1 - py;
                    colour = faces[region(x, z)][b][axis != 1 ? 1 : sy < 0 ? 0 : 2][texel(v) * 16 + texel(u)];
                    if (k == SOLID) colour |= 0xff000000;
                }
                if (colour >>> 24 >= 100) {
                    if (hit == null) return true;
                    hit.far = far;
                    hit.colour = colour;
                    hit.axis = k == PLANT ? 1 : axis;
                    hit.sign = k == PLANT ? 1 : axis == 0 ? -sx : axis == 1 ? -sy : -sz;
                    hit.glow = names[b].equals("lava") || names[b].equals("shroomlight") || names[b].endsWith("froglight") || names[b].equals("sea_lantern") ? 1.1 : names[b].equals("magma_block") ? 0.8 : 0;
                    hit.x = x;
                    hit.y = y;
                    hit.z = z;
                    return true;
                }
            }
            if (tx < ty && tx < tz) {
                t = tx;
                tx += ix;
                x += sx;
                axis = 0;
            } else if (ty < tz) {
                t = ty;
                ty += iy;
                y += sy;
                axis = 1;
            } else {
                t = tz;
                tz += iz;
                z += sz;
                axis = 2;
            }
        }
        return false;
    }

    private static int texel(double v) {
        return Math.max(0, Math.min(15, (int) (v * 16)));
    }

    // ---- the pictures ------------------------------------------------------------------------------------------

    /** Standing on the first pad, a little over a player's eye, looking at the most varied stretch of skyline. */
    private BufferedImage fromThePad() {
        return from(side / 2, side / 2, top(side / 2, side / 2) + 6, -1);
    }

    /** Standing on open ground well inside a region, looking where most of it is; null if there is none of it here. */
    private BufferedImage fromRegion(int region) {
        int bestX = -1, bestZ = -1;
        double best = 0;
        for (int x = 40; x < side - 40; x += 6) for (int z = 40; z < side - 40; z += 6) {
            if (region(x, z) != region) continue;
            double in = 0;
            for (int w = 0; w < 24; w++) for (int r = 12; r <= 84; r += 12) if (region((int) (x + Math.cos(w * Math.PI / 12) * r), (int) (z + Math.sin(w * Math.PI / 12) * r)) == region) in++;
            int y = top(x, z), over = 0;
            if (kind[at(x, y, z)] != SOLID || kind[at(x, y + 1, z)] == FLUID) continue;
            for (int i = -9; i <= 9; i += 3) for (int j = -9; j <= 9; j += 3) if (top(x + i, z + j) > y + 5) over++;
            if (in - 12 * over > best) {
                best = in - 12 * over;
                bestX = x;
                bestZ = z;
            }
        }
        return bestX < 0 ? null : from(bestX, bestZ, top(bestX, bestZ) + 7, region);
    }

    /** @param region the region to look into, or -1 for any */
    private BufferedImage from(int x, int z, double cy, int region) {
        double cx = x + .5, cz = z + .5, best = -1e9, turn = 0;
        for (int q = 0; q < 16; q++) {
            double w = q * Math.PI / 8, sum = 0, squares = 0;
            for (int s = -4; s <= 4; s++) {
                double up = -9;
                for (int r = 20; r < 156; r += 4) up = Math.max(up, (top((int) (cx + Math.cos(w + s * .12) * r), (int) (cz + Math.sin(w + s * .12) * r)) - cy) / r);
                sum += up;
                squares += up * up;
            }
            double varied = squares / 9 - sum * sum / 81 + .002 * sum;
            for (int r = 8; r <= 96 && region >= 0; r += 8) for (int s = -4; s <= 4; s++) if (region((int) (cx + Math.cos(w + s * .12) * r), (int) (cz + Math.sin(w + s * .12) * r)) == region) varied += .0015;
            if (varied > best) {
                best = varied;
                turn = w;
            }
        }
        return picture(cx, cy, cz, turn, Math.toRadians(-4), 190);
    }

    /** An isle, an arch or a table from the ground a way off, from whichever side shows most of it. */
    private BufferedImage ofRise(int x, int z, int high, int reach, double runs) {
        double far = reach * 2.2 + 18, best = -1e9, bx = 0, by = 0, bz = 0, turn = 0;
        int low = high + 64; // the samples count up from the bottom of the world
        for (int q = 0; q < 32; q++) {
            double w = q * Math.PI / 16, cx = x + .5 - Math.cos(w) * far, cz = z + .5 - Math.sin(w) * far, cy = top((int) cx, (int) cz) + 5, seen = 0;
            for (int up = -30; up <= 4; up += 4) for (int side = -reach; side <= reach; side += 6) {
                double dx = x - Math.sin(w) * side - cx, dy = low + up - cy, dz = z + Math.cos(w) * side - cz, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (!cast(cx, cy, cz, dx / length, dy / length, dz / length, length - reach, null)) seen++;
            }
            seen += 30 * Math.abs(Math.sin(w - runs)); // an arch is seen across
            if (cy > low - 14) seen -= 60; // from below, to see what it hangs over
            if (seen > best) {
                best = seen;
                bx = cx;
                by = cy;
                bz = cz;
                turn = w;
            }
        }
        return picture(bx, by, bz, turn, Math.atan2(low - reach * .5 - 8 - by, far), 260);
    }

    /** A site, from a little above it: from its front (a skeleton's head, or else its door), and where least stands in the way. */
    private BufferedImage ofSite(String what, int x, int z, int turns) {
        double best = -1e9, bx = 0, by = 0, bz = 0, turn = 0, foot, far = switch (what) { case "tower" -> 36; case "bones", "wreck", "dock" -> 33; case "causeway" -> 72; case "idol", "observatory", "ring", "mine" -> 30; default -> 25; }, front = turns * Math.PI / 2 + (what.equals("bones") ? Math.PI : 0), aim = what.equals("tower") ? 12 : what.equals("vault") || what.equals("well") || what.equals("ring") ? 0 : what.equals("causeway") ? 8 : 4;
        List<Integer> round = new ArrayList<>();
        for (int i = -24; i <= 24; i += 6) for (int j = -24; j <= 24; j += 6) if (Math.hypot(i, j) > 14) round.add(top(x + i, z + j));
        round.sort(null);
        foot = round.get(round.size() / 2);
        for (int q = 0; q < 24; q++) {
            double w = q * Math.PI / 12, cx = x + .5 - Math.cos(w) * far, cz = z + .5 - Math.sin(w) * far, cy = Math.max(top((int) cx, (int) cz) + 3, foot + (what.equals("tower") ? 12 : 13)), seen = 0;
            for (int i = -14; i <= 14; i += 4) for (int j = -14; j <= 14; j += 4) {
                double dx = x + i - cx, dy = top(x + i, z + j) + 1.5 - cy, dz = z + j - cz, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (!cast(cx, cy, cz, dx / length, dy / length, dz / length, length - 1, null)) seen++;
            }
            double off = Math.abs(Math.IEEEremainder(w + Math.PI - front, 2 * Math.PI)); // half to one side shows more than straight on
            seen -= Math.abs(off - .6) * 16;
            if (seen > best) {
                best = seen;
                bx = cx;
                by = cy;
                bz = cz;
                turn = w;
            }
        }
        return picture(bx, by, bz, turn, Math.atan2(foot + aim - by, far), 190);
    }

    // ---- battlefields (FieldSampler) ------------------------------------------------------------------------------

    /** The colour of deep water. */
    private double[] deep = {32, 71, 136};

    /** A battlefield: from the air behind one army, through a soldier's eyes on both sides, and from straight above as a map with what is worth holding marked. */
    private void field(String[] p, String[] field, Path out) throws IOException {
        double[] water = rgb(Integer.decode(field[1]));
        for (int k = 0; k < 3; k++) deep[k] = water[k] * .58;
        List<String> list = Arrays.asList(names);
        int snow = list.indexOf("snow"), white = snow, grass = list.indexOf("grass_block");
        if (snow > 0) { // a dusting has no height here: it whitens the ground it lies on
            for (int[][][] f : faces) look(f, snow, "snow_block", 0, 0);
            for (int i = side * side; i < blocks.length; i++) if (blocks[i] == snow && blocks[i - side * side] != grass) blocks[i] = 0;
        }
        if (snow > 0) for (int i = side * side; i < blocks.length; i++) if (blocks[i] == snow && blocks[i - side * side] == grass) {
            blocks[i - side * side] = (short) white;
            blocks[i] = 0;
        }
        boolean ns = field[2].equals("NS");
        int m = side / 2;
        double turn = ns ? -Math.PI / 2 : Math.PI, back = 75 + 9; // the southern or the eastern army, looking over the middle
        double ax = ns ? 0 : 1, az = ns ? 1 : 0;
        double eye = 0;
        for (int sign = 1; sign >= -1; sign -= 2) {
            double x = m + ax * back * sign + .5, z = m + az * back * sign + .5;
            eye = top((int) x, (int) z) + 1 + 1.62;
            ImageIO.write(picture(x, eye, z, turn + (sign < 0 ? Math.PI : 0), Math.toRadians(1), 620), "jpg", out.resolve(p[0] + (sign > 0 ? "-eye.jpg" : "-eye2.jpg")).toFile());
        }
        ImageIO.write(picture(m + ax * 215 + az * 70, top(m, m) + 118, m + az * 215 - ax * 70, turn - (ns ? .3 : -.3), Math.toRadians(-28), 900), "jpg", out.resolve(p[0] + "-air.jpg").toFile());
        ImageIO.write(map(p, field, ns), "png", out.resolve(p[0] + "-map.png").toFile());
    }

    /** Straight down on the middle 336 blocks, three dots to a block, lit so slopes show. */
    private BufferedImage map(String[] p, String[] field, boolean ns) {
        int across = 336, dot = 3, from = side / 2 - across / 2;
        BufferedImage out = new BufferedImage(across * dot, across * dot, BufferedImage.TYPE_INT_RGB);
        fog = fogs[0];
        sky = skies[0];
        IntStream.range(0, across * dot).parallel().forEach(j -> {
            Hit hit = new Hit();
            for (int i = 0; i < across * dot; i++) {
                double[] c = colour(from + (i + .5) / dot, TALL - 1, from + (j + .5) / dot, new double[]{0, -1, 0}, 5000, hit);
                out.setRGB(i, j, (int) Math.min(255, c[0]) << 16 | (int) Math.min(255, c[1]) << 8 | (int) Math.min(255, c[2]));
            }
        });
        return out;
    }

    /** From over one corner, looking down across all of it. */
    private BufferedImage fromTheAir() {
        int high = 0;
        for (int x = 0; x < side; x += 8) for (int z = 0; z < side; z += 8) high = Math.max(high, top(x, z));
        double cy = Math.min(TALL - 10, Math.max(top(side / 2, side / 2) + 95, high + 25));
        return picture(16, cy, 16, Math.toRadians(45), Math.toRadians(-27), 1000);
    }

    private BufferedImage picture(double ox, double oy, double oz, double turn, double tilt, double haze) {
        breathe((int) ox, (int) oz);
        BufferedImage out = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
        double cp = Math.cos(tilt), sp = Math.sin(tilt), cw = Math.cos(turn), sw = Math.sin(turn);
        IntStream.range(0, HIGH).parallel().forEach(j -> {
            Hit hit = new Hit();
            for (int i = 0; i < WIDE; i++) {
                double[] sum = new double[3];
                for (int s = 0; s < 2; s++) {
                    double u = (2 * (i + .25 + .5 * s) / WIDE - 1) * VIEW * WIDE / HIGH, v = (1 - 2 * (j + .25 + .5 * s) / HIGH) * VIEW, ahead = cp - v * sp;
                    double[] d = unit(ahead * cw - u * sw, sp + v * cp, ahead * sw + u * cw), c = colour(ox, oy, oz, d, haze, hit);
                    for (int k = 0; k < 3; k++) sum[k] += c[k] / 2;
                }
                out.setRGB(i, j, (int) Math.min(255, sum[0]) << 16 | (int) Math.min(255, sum[1]) << 8 | (int) Math.min(255, sum[2]));
            }
        });
        return out;
    }

    private double[] colour(double ox, double oy, double oz, double[] d, double haze, Hit hit) {
        double[] c = new double[3];
        double up = Math.max(0, Math.min(1, d[1] * 2.2 + .05));
        for (int k = 0; k < 3; k++) c[k] = fog[k] + (sky[k] - fog[k]) * up;
        if (space && d[1] > .02 && star(d)) c[0] = c[1] = c[2] = 200;
        if (!cast(ox, oy, oz, d[0], d[1], d[2], haze * 1.4, hit)) return c;
        double t = hit.far, nx = hit.axis == 0 ? hit.sign : 0, ny = hit.axis == 1 ? hit.sign : 0, nz = hit.axis == 2 ? hit.sign : 0;
        double sun = nx * SUN[0] + ny * SUN[1] + nz * SUN[2];
        if (sun > 0 && cast(ox + d[0] * t + nx * 1e-3, oy + d[1] * t + ny * 1e-3, oz + d[2] * t + nz * 1e-3, SUN[0], SUN[1], SUN[2], 160, null)) sun = 0;
        // Darker in corners: how many of the nine blocks before the face are full.
        int bx = hit.x + (int) nx, by = hit.y + (int) ny, bz = hit.z + (int) nz, shut = 0;
        for (int e = -1; e <= 1; e++) for (int w = -1; w <= 1; w++) {
            int k = kind[hit.axis == 0 ? at(bx, by + e, bz + w) : hit.axis == 1 ? at(bx + e, by, bz + w) : at(bx + e, by + w, bz)];
            if (k == SOLID || k == LEAVES) shut++;
        }
        double base = ny > 0 ? .55 : ny < 0 ? .3 : hit.axis == 0 ? .42 : .47, light = Math.max((base + .75 * Math.max(0, sun)) * (1 - .05 * Math.min(shut, 8)), hit.glow);
        double lost = Math.max(0, Math.min(1, (t - haze * .45) / (haze * .75)));
        lost = lost * lost * (3 - 2 * lost);
        double[] block = rgb(hit.colour);
        for (int k = 0; k < 3; k++) {
            double v = block[k] * light;
            if (hit.water >= 0) {
                double murk = 1 - .55 * Math.exp(-(t - hit.water) / 7);
                v = v * (1 - murk) + deep[k] * murk;
            }
            c[k] = v + (c[k] - v) * lost;
        }
        return c;
    }

    private static boolean star(double[] d) {
        long q = (long) Math.floor(Math.atan2(d[2], d[0]) * 260) * 73856093L ^ (long) Math.floor(d[1] * 260) * 19349663L;
        q = (q ^ q >>> 13) * 0x5bd1e995L;
        return ((q ^ q >>> 15) & 1023) < 3;
    }

    private static double[] rgb(int c) {
        return new double[]{c >> 16 & 255, c >> 8 & 255, c & 255};
    }

    private static double[] unit(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / l, y / l, z / l};
    }
}
