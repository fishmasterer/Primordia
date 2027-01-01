package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.body.BodyBar;
import dev.primordia.core.body.BodyBar.Ail;
import dev.primordia.core.body.BodyBar.Coat;
import dev.primordia.core.body.BodyBar.Food;
import dev.primordia.core.body.BodyBar.Plate;
import dev.primordia.core.body.BodyBar.State;
import dev.primordia.core.body.BodyEnds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.Barding.Style;
import dev.primordia.core.look.BardingPainter;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The body over the hotbar ({@link BodyBar}) in many states, each a picture of its own, without the game: {@code ./gradlew bodyBarSheet -Pout=/tmp/bars}. */
public final class BodyBarSheet {
    /** Picture pixels to a dot, and room round the bar for the head and the tail. */
    static final int K = 2, LEFT = 24, UP = 34, RIGHT = 20, DOWN = 8;

    static BufferedImage draw(Genome g, State s, double blink) {
        BufferedImage o = new BufferedImage((BodyBar.W + LEFT + RIGHT) * K, (BodyBar.H + UP + DOWN) * K, BufferedImage.TYPE_INT_ARGB);
        Img bar = BodyBar.paint(coat(g), s);
        for (int y = 0; y < bar.h() * K; y++) for (int x = 0; x < bar.w() * K; x++) o.setRGB(LEFT * K + x, UP * K + y, bar.get(x / K, y / K));
        CreatureRig rig = new CreatureRig(g, RealParts.PARTS);
        CreatureLook look = CreatureLook.build(g, RealParts.PARTS, rig, RealParts.art());
        var m = new CreatureRig.Motion(0, 1, 0, 0).withLife(Life.NONE);
        var mesh = look.mesh(RealParts.PARTS, rig, rig.pose(m, CreatureRig.FLAT, look.lift()), m, 0, new FaceInput(blink, 0, 0, false, false));
        BodyEnds tail = BodyEnds.tail(g, RealParts.PARTS, mesh), head = BodyEnds.head(g, RealParts.PARTS, mesh);
        if (s.health() >= 0.9995) end(o, tail, look, BodyBar.TIP_X, BodyBar.TIP_Y, BodyBar.tailScale(tail));
        end(o, head, look, BodyBar.NECK_X, BodyBar.NECK_Y, BodyBar.headScale(head));
        return o;
    }

    static Coat coat(Genome g) { return new Coat(g.paint(), g.id().getLeastSignificantBits()); }

    /** One end with its joint at a dot of the bar, {@code scale} dots to a block. */
    private static void end(BufferedImage o, BodyEnds end, CreatureLook look, double x, double y, double scale) {
        if (end.boxes().isEmpty()) return;
        int w = o.getWidth(), h = o.getHeight();
        LookPreview r = new LookPreview(w, h);
        Arrays.fill(r.depth, Float.MAX_VALUE);
        double far = 1000; // as good as no perspective
        Vec3 fwd = new Vec3(-1, -0.06, -0.2).normalize(), right = fwd.cross(Vec3.UP).normalize(), up = right.cross(fwd).normalize();
        double px = (LEFT + x) * K, py = (UP + y) * K;
        // The head looks left: ahead (z) is to the left of the picture.
        Vec3 eye = end.joint().sub(fwd.scale(far));
        var cam = new LookPreview.Cam(eye, right, up, fwd, scale * K * far, 0, 0, (int) Math.round(px * 2), (int) Math.round(py * 2));
        var wide = new LookPreview.Cam(cam.eye(), cam.right(), cam.up(), cam.fwd(), cam.focal(), 0, 0, cam.vw(), cam.vh());
        for (OrientedBox b : end.boxes()) r.box(new LookPreview.Cam(wide.eye(), wide.right(), wide.up(), wide.fwd(), wide.focal(), (int) Math.round(px) - w / 2, (int) Math.round(py) - h / 2, w, h), b, look.atlas(), 0xBBBBBB, false);
        for (int i = 0; i < w * h; i++) if (r.depth[i] == Float.MAX_VALUE) { // its own dark line
            int X = i % w, Y = i / w;
            boolean by = false;
            for (int d = 1; d <= K && !by; d++) by = X >= d && r.depth[i - d] != Float.MAX_VALUE || X + d < w && r.depth[i + d] != Float.MAX_VALUE || Y >= d && r.depth[i - d * w] != Float.MAX_VALUE || Y + d < h && r.depth[i + d * w] != Float.MAX_VALUE;
            if (by) o.setRGB(X, Y, 0xFF140D0B);
        } else o.setRGB(i % w, i / w, 0xFF000000 | r.rgb[i]);
    }

    static List<Plate> plates(Object... of) {
        List<Plate> out = new ArrayList<>();
        for (int i = 0; i < of.length; i += 3) {
            Style st = (Style) of[i];
            for (int k = 0; k < (int) of[i + 1]; k++) out.add(new Plate(st, tones(st), (boolean) of[i + 2]));
        }
        return out;
    }

    static int[] tones(Style s) {
        return switch (s) {
            case LEATHER -> new int[]{0x3A1C12, 0x5E2C1B, 0x8A4327, 0xB05C35, 0xCF7D4C, 0xEBA673};
            case HIDE -> new int[]{0x2E1F13, 0x4A321E, 0x6E4B2C, 0x8C643C, 0xAE8250, 0xCFA670};
            case CHAIN -> new int[]{0x2C2E33, 0x474A50, 0x6A6E75, 0x8D9299, 0xB2B7BC, 0xD9DDE0};
            case PLATE -> new int[]{0x4A4E55, 0x737980, 0x9AA0A6, 0xBFC4C8, 0xDDE0E2, 0xFFFFFF};
            case GOLD -> new int[]{0x6B3F0C, 0x9C6413, 0xD0931F, 0xF0BC35, 0xFFE069, 0xFFF8C0};
            case GEM -> new int[]{0x0E4F52, 0x17797A, 0x23A7A1, 0x4BD9CC, 0x8FF3E6, 0xE0FFFA};
            case DARK -> new int[]{0x17131A, 0x2A242D, 0x3F3743, 0x574D59, 0x766A76, 0xA2949F};
            case SHELL -> new int[]{0x12351A, 0x1F5326, 0x2F7733, 0x459A42, 0x6ABF58, 0xA6E386};
        };
    }

    static List<Food> food(Food... f) { return List.of(f); }

    static State state(double hp, double most, double food) {
        return new State(hp / most, hp / most, BodyBar.bones(most), 0, food, food, food > 16, food(Food.PLANT, Food.PLANT, Food.MEAT, Food.PLANT), Food.PLANT, List.of(), false, Ail.NONE, false, 0, 4);
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        int[][] who = {{3, 0}, {1, 0}, {2, 1}, {4, 1}, {0, 1}, {5, 0}, {3, 1}, {2, 0}, {0, 0}, {4, 0}};
        Map<String, BufferedImage> out = new TreeMap<>();
        for (int i = 0; i < who.length; i++) {
            Genome g = RealParts.species(77, who[i][0], who[i][1]);
            out.put("who-" + i, draw(g, state(new double[]{20, 15, 24, 7, 30, 18, 11, 20, 33, 9}[i], new double[]{20, 20, 26, 20, 30, 24, 20, 22, 40, 18}[i], new double[]{20, 13, 17, 5, 9, 15, 18, 11, 20, 2}[i]), 0));
        }
        ImageIO.write(stack(new ArrayList<>(out.values())), "png", new File(dir, "who.png"));
        for (var e : out.entrySet()) ImageIO.write(e.getValue(), "png", new File(dir, e.getKey() + ".png"));
        List<BufferedImage> how = new ArrayList<>();
        Genome[] g = new Genome[5];
        String[] coats = {"stripes", "spots", "patches", "rosettes", "saddle"};
        for (int i = 0; i < 5; i++) {
            Genome w = RealParts.species(77, who[i][0], who[i][1]);
            g[i] = GenomeEdits.withPaint(w, new Paint(w.paint().base(), w.paint().accent(), w.paint().detail(), coats[i]));
        }
        List<Food> mixed = food(Food.MEAT, Food.MEAT, Food.ODD, Food.PLANT, Food.MEAT);
        List<Plate> iron = plates(Style.PLATE, 1, false, Style.PLATE, 3, false, Style.PLATE, 2, false, Style.PLATE, 1, false), many = plates(Style.GOLD, 1, false, Style.GEM, 4, false, Style.CHAIN, 2, true, Style.LEATHER, 1, false),
                dark = plates(Style.DARK, 2, false, Style.DARK, 4, true, Style.DARK, 3, false, Style.DARK, 1, false), hide = plates(Style.SHELL, 1, false, Style.HIDE, 2, false, Style.LEATHER, 1, false);
        how.add(draw(g[0], new State(1, 1, 10, 0, 20, 20, true, mixed, null, iron, false, Ail.NONE, false, 0, 4), 0));
        how.add(draw(g[1], new State(0.55, 0.75, 10, 0, 11, 17, false, mixed, Food.MEAT, many, true, Ail.NONE, false, 0, 4), 0));
        how.add(draw(g[2], new State(0.8, 0.8, 13, 0.4, 14, 14, false, mixed, null, dark, false, Ail.NONE, false, 0, 4), 0));
        how.add(draw(g[3], new State(0.12, 0.12, 10, 0, 3, 3, false, mixed, null, hide, false, Ail.NONE, false, 0.8, 4), 0.5));
        ImageIO.write(draw(g[1], new State(0, 0, 10, 0, 9, 9, false, mixed, null, iron, false, Ail.NONE, false, 0, 4), 1), "png", new File(dir, "dead.png"));
        how.add(draw(g[4], new State(0.7, 0.7, 15, 0, 18, 18, true, mixed, null, List.of(), false, Ail.NONE, true, 0, 16), 0));
        Ail[] ails = {Ail.POISON, Ail.WITHER, Ail.FROST, Ail.FIRE, Ail.NONE};
        for (int i = 0; i < 5; i++) how.add(draw(g[i], new State(0.85 - 0.1 * i, 0.85 - 0.1 * i, 10, 0, 16 - 3 * i, 16 - 3 * i, false, mixed, null, List.of(), false, ails[i], false, 0, 9), 0));
        for (int i = 0; i < how.size(); i++) ImageIO.write(how.get(i), "png", new File(dir, "how-" + i + ".png"));
        ImageIO.write(stack(how), "png", new File(dir, "how.png"));
    }

    static BufferedImage stack(List<BufferedImage> all) {
        int w = all.get(0).getWidth(), h = all.get(0).getHeight(), rows = (all.size() + 1) / 2;
        BufferedImage o = new BufferedImage(w * 2, h * rows, BufferedImage.TYPE_INT_RGB);
        var g = o.createGraphics();
        for (int y = 0; y < o.getHeight(); y += h) for (int x = 0; x < o.getWidth(); x += 40) { g.setColor(new java.awt.Color(y / h % 2 == 0 ? 0x6E8F4A : 0xC9BA8A)); g.fillRect(x, y, 40, h); }
        for (int i = 0; i < all.size(); i++) g.drawImage(all.get(i), i % 2 * w, i / 2 * h, null);
        return o;
    }
}
