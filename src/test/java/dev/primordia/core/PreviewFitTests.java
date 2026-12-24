package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.PreviewFit;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static dev.primordia.core.CoreTests.check;

/**
 * The inventory's body preview ({@link PreviewFit}): every body shape fits whole and centred in vanilla's 49 x 70
 * player box at every view the mouse can turn it to. Run from CoreTests; {@code main} draws a sheet of the shapes.
 */
final class PreviewFitTests {
    private PreviewFitTests() {}

    /** Vanilla's inventory player box (leftPos + 26 .. 75, topPos + 8 .. 78), and the preview's view settings. */
    static final int W = 49, H = 70, MARGIN = 3;
    static final double YAW = 210, PITCH = 10, YAW_SWING = 15, PITCH_SWING = 10;

    record Shape(String name, Genome genome) {}

    static Genome body(String name, List<SpineSegment> spine, double length, List<PartPlacement> parts, Paint paint) {
        List<PartPlacement> all = new ArrayList<>(parts);
        all.add(LookPreview.p("mouth_basic", 1.0, 0, false));
        all.add(LookPreview.p("eyes_basic", 0.95, 30, true));
        return new Genome(Genome.CURRENT_FORMAT, new UUID(name.hashCode(), 9), name, new UUID(3, 4), spine, length, all, paint, 1, 0);
    }

    static List<Shape> shapes() {
        Paint green = new Paint(0x5E9E4A, 0xE0D49A, 0x2F4A26, "spots"), red = new Paint(0xB0473A, 0xF0C080, 0x4A1E18, "stripes"),
                blue = new Paint(0x4A78B0, 0xC8E0F0, 0x1E2E4A, "plain"), sand = new Paint(0xC09A5A, 0xF0E0B0, 0x5A4020, "spots");
        List<SpineSegment> plain = List.of(new SpineSegment(0, 0.25, 0), new SpineSegment(0.5, 0.4, -5), new SpineSegment(1, 0.25, 10));
        List<Shape> s = new ArrayList<>();
        s.add(new Shape("starter", LookPreview.starter(green)));
        s.add(new Shape("long", body("long", List.of(new SpineSegment(0, 0.15, 0), new SpineSegment(0.25, 0.3, 0), new SpineSegment(0.5, 0.35, 0),
                new SpineSegment(0.75, 0.3, 0), new SpineSegment(1, 0.22, 0)), 3.6,
                LocomotionSheet.with(List.of(LookPreview.p("leg_stout", 0.3, 90, true), LookPreview.p("leg_stout", 0.7, 90, true)),
                        LookPreview.p("fin_tail", 0.0, 0, false)), red)));
        s.add(new Shape("tall", body("tall", List.of(new SpineSegment(0, 0.2, 0), new SpineSegment(0.5, 0.3, 30), new SpineSegment(1, 0.22, 60)), 1.6,
                LocomotionSheet.legs("leg_strider"), sand)));
        s.add(new Shape("winged", body("winged", plain, 1.2,
                LocomotionSheet.with(LocomotionSheet.legs("leg_fast"), LookPreview.p("wing_membrane", 0.6, 75, true)), blue)));
        s.add(new Shape("round", body("round", List.of(new SpineSegment(0, 0.5, 0), new SpineSegment(0.5, 0.9, 0), new SpineSegment(1, 0.55, 0)), 1.4,
                LocomotionSheet.legs("leg_armored"), green)));
        s.add(new Shape("tiny", body("tiny", List.of(new SpineSegment(0, 0.1, 0), new SpineSegment(1, 0.12, 0)), 0.45,
                LocomotionSheet.legs("leg_jumper"), red)));
        return s;
    }

    static List<OrientedBox> rest(Genome g) {
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureRig.Motion m = new CreatureRig.Motion(0, 0, 0, 0);
        return BodyMesher.build(g, LookPreview.PARTS, rig, rig.pose(m, CreatureRig.FLAT), m, 0);
    }

    /** Where a rig point lands in the box, the way the GUI pose stack puts it (x right, y down). */
    static double[] screen(Vec3 p, PreviewFit.Fit fit, double yaw, double pitch) {
        double x = -(p.x() - fit.centre().x()), y = p.y() - fit.centre().y(), z = p.z() - fit.centre().z();
        double a = Math.toRadians(yaw), t = Math.toRadians(-pitch);
        double x1 = Math.cos(a) * x + Math.sin(a) * z, z1 = -Math.sin(a) * x + Math.cos(a) * z;
        double y2 = Math.cos(t) * y - Math.sin(t) * z1, z2 = Math.sin(t) * y + Math.cos(t) * z1;
        // Z 180 flips x and y; the GUI's y grows downward, so up in the rig is up on screen.
        return new double[]{W / 2.0 - x1 * fit.scale(), H / 2.0 - y2 * fit.scale(), z2};
    }

    static void run() {
        Random r = new Random(5);
        for (Shape sh : shapes()) {
            List<OrientedBox> boxes = rest(sh.genome());
            PreviewFit.Fit fit = PreviewFit.fit(boxes, W, H, MARGIN, YAW, PITCH, YAW_SWING, PITCH_SWING);
            boolean inside = true;
            double minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
            for (int v = 0; v < 40; v++) {
                double yaw = YAW + (r.nextDouble() * 2 - 1) * YAW_SWING, pitch = PITCH + (r.nextDouble() * 2 - 1) * PITCH_SWING;
                if (v == 0) { yaw = YAW; pitch = PITCH; }
                for (OrientedBox b : boxes) for (int i = 0; i < 8; i++) {
                    double[] q = screen(b.corner(i), fit, yaw, pitch);
                    inside &= q[0] >= MARGIN - 0.01 && q[0] <= W - MARGIN + 0.01 && q[1] >= MARGIN - 0.01 && q[1] <= H - MARGIN + 0.01;
                    if (v == 0) { minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minY = Math.min(minY, q[1]); maxY = Math.max(maxY, q[1]); }
                }
            }
            check("preview: the " + sh.name() + " body stays inside the inventory box at every mouse angle", inside);
            check("preview: the " + sh.name() + " body fills the box (not shrunk to a dot)", maxX - minX > W * 0.55 || maxY - minY > H * 0.55);
            check("preview: the " + sh.name() + " body is centred", Math.abs((minX + maxX) / 2 - W / 2.0) < W * 0.2 && Math.abs((minY + maxY) / 2 - H / 2.0) < H * 0.2);
        }
    }

    /** Draws each shape in the box at the base view and turned both ways: java -cp ... PreviewFitTests out.png */
    public static void main(String[] args) throws IOException {
        List<Shape> shapes = shapes();
        int px = 4, pad = 10, label = 18;
        double[][] views = {{YAW, PITCH}, {YAW - YAW_SWING, PITCH - PITCH_SWING}, {YAW + YAW_SWING, PITCH + PITCH_SWING}};
        int cw = W * px + pad, ch = H * px + pad + label;
        int iw = cw * shapes.size() + pad, ih = ch * views.length + pad;
        BufferedImage img = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D gfx = img.createGraphics();
        gfx.setColor(new java.awt.Color(0xC6C6C6));
        gfx.fillRect(0, 0, iw, ih);
        for (int si = 0; si < shapes.size(); si++) {
            Genome g = shapes.get(si).genome();
            List<OrientedBox> boxes = rest(g);
            PreviewFit.Fit fit = PreviewFit.fit(boxes, W, H, MARGIN, YAW, PITCH, YAW_SWING, PITCH_SWING);
            for (int vi = 0; vi < views.length; vi++) {
                int ox = pad + si * cw, oy = pad + vi * ch + label;
                int[] rgb = new int[W * px * H * px];
                float[] depth = new float[rgb.length];
                java.util.Arrays.fill(depth, Float.MAX_VALUE);
                for (OrientedBox b : boxes) {
                    int col = switch (b.paint()) {
                        case BASE -> g.paint().base();
                        case ACCENT -> g.paint().accent();
                        case DETAIL -> g.paint().detail();
                        case WHITE -> 0xF2EFE6;
                    };
                    for (int f = 0; f < 6; f++) {
                        int[] idx = OrientedBox.FACES.get(f);
                        double shade = LookPreview.light(b.faceNormal(f));
                        double[][] q = new double[4][];
                        for (int k = 0; k < 4; k++) {
                            q[k] = screen(b.corner(idx[k]), fit, views[vi][0], views[vi][1]);
                            q[k][0] *= px;
                            q[k][1] *= px;
                        }
                        fill(rgb, depth, W * px, H * px, q[0], q[1], q[2], LookPreview.scale(col, shade));
                        fill(rgb, depth, W * px, H * px, q[0], q[2], q[3], LookPreview.scale(col, shade));
                    }
                }
                BufferedImage cell = new BufferedImage(W * px, H * px, BufferedImage.TYPE_INT_RGB);
                cell.setRGB(0, 0, W * px, H * px, rgb, 0, W * px);
                gfx.drawImage(cell, ox, oy, null);
                gfx.setColor(new java.awt.Color(0x373737));
                gfx.drawRect(ox - 1, oy - 1, W * px + 1, H * px + 1);
                gfx.setColor(new java.awt.Color(0x202020));
                gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 12));
                gfx.drawString(shapes.get(si).name() + (vi == 0 ? "" : vi == 1 ? " (mouse up-left)" : " (mouse down-right)"), ox, oy - 5);
            }
        }
        gfx.dispose();
        ImageIO.write(img, "png", new File(args.length > 0 ? args[0] : "preview-fit.png"));
    }

    static void fill(int[] rgb, float[] depth, int w, int h, double[] a, double[] b, double[] c, int col) {
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
        if (Math.abs(area) < 1e-9) return;
        int x0 = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0])))), x1 = (int) Math.min(w - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
        int y0 = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1])))), y1 = (int) Math.min(h - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            double qx = x + 0.5, qy = y + 0.5;
            double w0 = ((b[0] - qx) * (c[1] - qy) - (c[0] - qx) * (b[1] - qy)) / area;
            double w1 = ((c[0] - qx) * (a[1] - qy) - (a[0] - qx) * (c[1] - qy)) / area;
            double w2 = 1 - w0 - w1;
            if (w0 < 0 || w1 < 0 || w2 < 0) continue;
            float z = (float) (w0 * a[2] + w1 * b[2] + w2 * c[2]);
            int i = y * w + x;
            // Larger z is further from the viewer after the flip; keep the nearest.
            if (z >= depth[i]) continue;
            depth[i] = z;
            rgb[i] = col;
        }
    }
}
