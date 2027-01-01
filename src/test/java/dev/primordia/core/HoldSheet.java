package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.ItemHold;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.ToolHold;
import dev.primordia.core.part.PartLookup;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bodies with Minecraft's things in their hands and jaws, drawn with no game running: a row for each body, a column for each item.
 * {@code HoldSheet out.png minecraftTextures widthEach yaw item,item world:row:index[:arm]...}; the textures are a folder with Minecraft's own
 * {@code item} and {@code block} pictures. {@code CLOSE=1} looks at the hand. An arm given takes the place of the body's own.
 */
public final class HoldSheet {
    static final PartLookup PARTS = RealParts.PARTS;

    /** A turn, a size and a move in the rig's space: where a point of an item's model, in sixteenths, is. */
    record Mat(Vec3 x, Vec3 y, Vec3 z, Vec3 o) {
        static final Mat ONE = new Mat(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), Vec3.ZERO);
        Vec3 at(double a, double b, double c) { return o.add(x.scale(a)).add(y.scale(b)).add(z.scale(c)); }
        Vec3 way(Vec3 v) { return x.scale(v.x()).add(y.scale(v.y())).add(z.scale(v.z())); }
        Mat move(double a, double b, double c) { return new Mat(x, y, z, at(a, b, c)); }
        Mat size(double k) { return new Mat(x.scale(k), y.scale(k), z.scale(k), o); }
        Mat turn(Vec3 axis, double degrees) {
            double r = Math.toRadians(degrees);
            return new Mat(way(BodyMesher.rotate(ONE.x, axis, r)), way(BodyMesher.rotate(ONE.y, axis, r)), way(BodyMesher.rotate(ONE.z, axis, r)), o);
        }
    }

    /** Where Minecraft's own third person hand puts each kind of item: turn, move and size, from its models. */
    private static double[] shown(String item) {
        return switch (kind(item)) {
            case "handheld" -> new double[]{0, -90, 55, 0, 4, 0.5, 0.85};
            case "block" -> new double[]{75, 45, 0, 0, 2.5, 0, 0.375};
            case "bow" -> new double[]{-80, 260, -40, -1, -2, 2.5, 0.9};
            case "shield" -> new double[]{0, 90, 0, 10, 6, -4, 1};
            default -> new double[]{0, 0, 0, 0, 3, 1, 0.55};
        };
    }

    static String kind(String item) {
        if (item.matches(".*(pickaxe|sword|axe|shovel|hoe|stick|bone)")) return "handheld";
        if (item.matches(".*(log|planks|stone|dirt|cobblestone|block)")) return "block";
        return item.startsWith("bow") ? "bow" : item.startsWith("crossbow") ? "crossbow" : item.equals("trident") ? "trident" : item.equals("shield") ? "shield" : "flat";
    }

    /** As {@code CreatureRenderer.renderHeldItem} held everything up to 0.48.0. */
    static Mat before(String item, Vec3 at, Vec3 forward, boolean mouth) {
        Vec3 d = mouth ? forward.add(new Vec3(0, -0.6, 0)).normalize() : forward, to = new Vec3(-d.x(), d.y(), d.z()), from = new Vec3(0, -1, 0);
        Mat m = Mat.ONE.move(-at.x(), at.y(), at.z());
        Vec3 axis = from.cross(to);
        if (axis.length() > 1e-6) m = m.turn(axis.normalize(), Math.toDegrees(Math.atan2(axis.length(), from.dot(to))));
        if (mouth) m = m.turn(Mat.ONE.y, 90);
        m = m.turn(Mat.ONE.x, -90).turn(Mat.ONE.y, 180).size(0.7);
        double[] s = shown(item);
        m = m.move(s[3] / 16, s[4] / 16, s[5] / 16).turn(Mat.ONE.x, s[0]).turn(Mat.ONE.y, s[1]).turn(Mat.ONE.z, s[2]).size(s[6] / 16).move(-8, -8, -8);
        Vec3 flip = new Vec3(-1, 1, 1); // the game's x is the rig's the other way round
        return new Mat(mul(m.x, flip), mul(m.y, flip), mul(m.z, flip), mul(m.o, flip));
    }

    private static Vec3 mul(Vec3 a, Vec3 b) { return new Vec3(a.x() * b.x(), a.y() * b.y(), a.z() * b.z()); }

    static ItemHold.Kind what(String item) {
        return switch (kind(item)) {
            case "handheld" -> ItemHold.Kind.TOOL;
            case "block" -> ItemHold.Kind.BLOCK;
            case "bow" -> ItemHold.Kind.BOW;
            case "crossbow" -> ItemHold.Kind.CROSSBOW;
            case "trident" -> ItemHold.Kind.TRIDENT;
            case "shield" -> ItemHold.Kind.SHIELD;
            default -> item.contains("torch") ? ItemHold.Kind.STEM : item.contains("bucket") ? ItemHold.Kind.HANGS : ItemHold.Kind.SMALL;
        };
    }

    /** The same body with this in its main hand. */
    static CreatureRig.Motion holding(CreatureRig.Motion m, String item) {
        if (item.equals("none")) return m;
        var p = m.life().fight().with(dev.primordia.core.anim.FightPose.Ch.GRIP, 1);
        return m.withLife(m.life().fighting(p.with(dev.primordia.core.anim.FightPose.Ch.HAFT, ItemHold.haft(what(item))).with(dev.primordia.core.anim.FightPose.Ch.PINCH, ItemHold.pinched(what(item)) ? 1 : 0), m.life().kit()));
    }

    /** As the game holds it now. */
    static Mat now(String item, dev.primordia.core.look.Grasp g, boolean other, double radius, double tipped, double raised) {
        ItemHold.Kind k = what(item);
        ItemHold.Put h = ItemHold.held(k, g, other, radius, tipped, raised);
        Vec3 o = h.point(0, 0, 0);
        return new Mat(h.point(1, 0, 0).sub(o), h.point(0, 1, 0).sub(o), h.point(0, 0, 1).sub(o), o);
    }

    private static final Map<String, Img> PNG = new HashMap<>();

    static Img png(String dir, String name) {
        return PNG.computeIfAbsent(name, n -> {
            try {
                BufferedImage b = ImageIO.read(new File(dir, n + ".png"));
                int w = b.getWidth(), h = b.getHeight();
                return new Img(w, h, b.getRGB(0, 0, w, h, null, 0, w));
            } catch (Exception e) {
                throw new IllegalArgumentException(n, e);
            }
        });
    }

    /** Draws an item with its model's sixteenths where {@code m} says. */
    static void item(LookPreview r, LookPreview.Cam c, String dir, String item, Mat m) {
        String kind = kind(item);
        if (kind.equals("block")) {
            Img side = png(dir, "block/" + item), top = item.endsWith("log") ? png(dir, "block/" + item + "_top") : side;
            solid(r, c, m, 0, 0, 0, 16, 16, 16, side, top, 0);
            return;
        }
        if (kind.equals("trident")) { // its shaft and its three points, about as its model has them
            Img iron = png(dir, "block/prismarine");
            solid(r, c, m, -0.5, -27, -0.5, 1, 27, 1, iron, iron, 0);
            solid(r, c, m, -2.5, -1, -0.5, 5, 1, 1, iron, iron, 0);
            for (int x = -2; x < 3; x += 2) solid(r, c, m, x - 0.5, 0, -0.5, 1, 4, 1, iron, iron, 0);
            return;
        }
        if (kind.equals("shield")) { // drawn from the corner of its block
            Img wood = png(dir, "block/dark_oak_planks"), iron = png(dir, "block/iron_block");
            solid(r, c, m, -6, -11, 1, 12, 22, 1, wood, wood, 0);
            solid(r, c, m, -6.2, -11.2, 1.2, 12.4, 1.2, 1, iron, iron, 0);
            solid(r, c, m, -6.2, 10, 1.2, 12.4, 1.2, 1, iron, iron, 0);
            solid(r, c, m, -1, -3, -5, 2, 6, 6, wood, wood, 0);
            return;
        }
        Img flat = png(dir, (item.equals("torch") ? "block/" : "item/") + item);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int col = flat.get(x, y);
            if ((col >>> 24) > 127) solid(r, c, m, x, 15 - y, 7.5, 1, 1, 1, null, null, col & 0xFFFFFF);
        }
    }

    private static final float[][] WHOLE = {{0, 16}, {16, 16}, {16, 0}, {0, 0}};

    private static void solid(LookPreview r, LookPreview.Cam c, Mat m, double x, double y, double z, double w, double h, double d, Img side, Img top, int flat) {
        double[][] q = {{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}, {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1}, {0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0}, {1, 0, 0, 1, 0, 1, 1, 1, 1, 1, 1, 0},
                {0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1}, {0, 1, 0, 1, 1, 0, 1, 1, 1, 0, 1, 1}};
        Vec3[] out = {m.z.scale(-1), m.z, m.x.scale(-1), m.x, m.y.scale(-1), m.y};
        for (int f = 0; f < 6; f++) {
            Vec3[] p = new Vec3[4];
            for (int k = 0; k < 4; k++) p[k] = m.at(x + w * q[f][k * 3], y + h * q[f][k * 3 + 1], z + d * q[f][k * 3 + 2]);
            Img t = f > 3 ? top : side;
            r.quad(c, p, t == null ? null : WHOLE, t, flat, LookPreview.light(out[f].normalize()), false);
        }
    }

    /** A body made ready to be drawn. */
    static final class Who {
        final Genome g;
        final CreatureRig rig;
        final CreatureLook look;
        final Img skin;

        Who(String id) {
            String[] s = id.split(":");
            Genome of = RealParts.species(Long.parseLong(s[0]), Integer.parseInt(s[1]), Integer.parseInt(s[2]));
            if (s.length > 3) {
                List<PartPlacement> parts = new ArrayList<>(of.parts());
                parts.removeIf(p -> PARTS.get(p.partId()).orElseThrow().slot().is(dev.primordia.core.part.PartSlot.ARM));
                if (!s[3].equals("none")) parts.add(LookPreview.p("arm_" + s[3], 0.72, 100, true));
                of = of.withParts(parts);
            }
            g = of;
            rig = new CreatureRig(g, PARTS);
            look = CreatureLook.build(g, PARTS, rig, RealParts.art());
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            skin = LivingSkin.of(look, look.mesh(PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE)).atlas();
        }
    }

    public static void main(String[] a) throws Exception {
        String tex = a[1];
        int each = Integer.parseInt(a[2]);
        double yaw = Double.parseDouble(a[3]);
        String[] items = a[4].split(",");
        int rows = a.length - 5;
        LookPreview r = new LookPreview(each * items.length, each * rows);
        CreatureRig.Motion still = new CreatureRig.Motion(0, 1, 0, 0);
        for (int row = 0; row < rows; row++) {
            Who w = new Who(a[5 + row]);
            CreatureRig.Pose pose = w.rig.pose(still, CreatureRig.FLAT, w.look.lift());
            BodyMesher.Hold hold = BodyMesher.holdPoint(w.g, PARTS, w.rig, pose, still, 0);
            Vec3 at = ToolHold.of(w.g, PARTS, w.rig, w.look, "").now(hold, pose, still).at();
            boolean before = System.getenv("BEFORE") != null, close = System.getenv("CLOSE") != null;
            for (int i = 0; i < items.length; i++) {
                CreatureRig.Motion m = before ? still : holding(still, items[i]);
                BodyMesher.Built built = BodyMesher.built(w.g, PARTS, w.rig, pose, m, 0, w.look, FaceInput.NONE);
                dev.primordia.core.look.Grasp grasp = dev.primordia.core.look.Grasp.of(w.g, PARTS, w.rig, pose, m, 0, w.look, built.mesh());
                double tall = 0;
                for (OrientedBox b : built.boxes()) for (int k = 0; k < 8; k++) tall = Math.max(tall, b.corner(k).y());
                LookPreview.Cam c = close && grasp.right() != null ? LookPreview.Cam.orbit(grasp.right().at(), yaw, 15, 1.7, i * each, row * each, each, each)
                        : LookPreview.Cam.orbit(new Vec3(0, tall * 0.5, at.z() * 0.55), yaw, 10, Math.max(tall, 1.1) * 0.68 / Math.tan(Math.toRadians(15)), i * each, row * each, each, each);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                for (OrientedBox b : built.boxes()) r.box(c, b, w.skin, 0x888888, false);
                if (!items[i].equals("none")) item(r, c, tex, items[i], before ? before(items[i], at, hold.forward(), hold.inMouth())
                        : now(items[i], grasp, false, w.g.maxRadius(), 0, 0));
            }
        }
        r.save(a[0]);
    }
}
