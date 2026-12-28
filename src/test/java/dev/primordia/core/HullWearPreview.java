package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.HullWear;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ShipLayout;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Draws a ship being hit, with the marks, glow and shield the game draws ({@link HullWear}), by {@link LookPreview}'s software
 * rasteriser. Particles (sparks and smoke) are the game's own and are not in it. Usage: outDir [hull] [film]
 */
public final class HullWearPreview {
    static final int W = 720, H = 460;
    static int[] skin;
    static int skinHigh;
    static final int[] SOOT = HullWear.soot(), GLOW = HullWear.glow();

    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]);
        dir.mkdirs();
        ShipLayout l = ShipLayout.starter(dev.primordia.core.voyage.Hull.byId(a.length > 1 ? a[1] : "dart").orElseThrow());
        ShipMesh.Model m = ShipMesh.model(l);
        ModuleSkin s = ModuleSkin.current();
        skin = s.paint();
        skinHigh = s.height;
        List<HullWear.Quad> quads = HullWear.quads(m);
        float[] way = {0.62f, 0.45f, 0.64f};
        if (a.length > 2) {
            film(dir, m, quads, way);
            return;
        }
        BufferedImage out = new BufferedImage(W * 3, H * 2, BufferedImage.TYPE_INT_RGB);
        cell(out, 0, m, quads, null, 0, true, "Before: every hit turns it red");
        HullWear w = hurt(quads, m, new float[]{1, 0.9f}, way, false);
        cell(out, 1, m, quads, w, 1, false, "After: a flash where the shot lands");
        w = hurt(quads, m, new float[]{1, 0.9f}, way, false);
        for (int i = 0; i < 14; i++) step(w, 0.9f, 1, m, quads);
        cell(out, 2, m, quads, w, 0, false, "then embers cooling in the mark");
        w = hurt(quads, m, new float[]{1, 0.8f}, way, true);
        for (int i = 0; i < 5; i++) step(w, 1, 0.8f, m, quads);
        cell(out, 3, m, quads, w, 0, false, "The shield takes a hit");
        w = hurt(quads, m, new float[]{0.55f, 0.55f}, null, false);
        cell(out, 4, m, quads, w, 0, false, "Hull at 55%");
        w = hurt(quads, m, new float[]{0.2f, 0.2f}, null, false);
        for (int i = 0; i < 200 && w.lamps(0) > 0.7f; i++) step(w, 0.2f, 1, m, quads);
        cell(out, 5, m, quads, w, 0, false, "Hull at 20%, lamps failing");
        ImageIO.write(out, "png", new File(dir, "wear.png"));
    }

    static void film(File dir, ShipMesh.Model m, List<HullWear.Quad> quads, float[] way) throws Exception {
        HullWear w = new HullWear();
        float hull = 1, pool = 1;
        for (int t = 0; t < 150; t++) {
            if (t == 10) { w.warded(way); pool = 0.6f; }
            if (t == 34) { w.warded(way); pool = 0; }
            if (t == 62) { w.struck(way); hull = 0.88f; }
            if (t == 82) { w.struck(way); hull = 0.55f; }
            if (t == 102) { w.struck(new float[]{0.3f, 0.9f, 0.3f}); hull = 0.3f; }
            step(w, hull, pool, m, quads);
            BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
            cell(out, 0, m, quads, w, 0, false, "Shield " + Math.round(pool * 100) + "%   Hull " + Math.round(hull * 100) + "%");
            ImageIO.write(out, "png", new File(dir, String.format("f%03d.png", t)));
        }
    }

    static void step(HullWear w, float hull, float pool, ShipMesh.Model m, List<HullWear.Quad> quads) {
        w.tick(42, hull, pool, HullWear.most(m.frame()), () -> quads);
    }

    static HullWear hurt(List<HullWear.Quad> quads, ShipMesh.Model m, float[] share, float[] way, boolean ward) {
        HullWear w = new HullWear();
        step(w, ward ? 1 : share[0], 1, m, quads);
        if (way != null) {
            if (ward) w.warded(way);
            else w.struck(way);
        }
        step(w, ward ? 1 : share[1], ward ? share[1] : 1, m, quads);
        return w;
    }

    static Vec3 v(float x, float y, float z) {
        // The rasteriser's x runs the other way.
        return new Vec3(-x / 16, y / 16, z / 16);
    }

    static void cell(BufferedImage out, int at, ShipMesh.Model m, List<HullWear.Quad> quads, HullWear w, float partial, boolean red, String says) {
        LookPreview r = new LookPreview(W, H);
        ShipMesh.Frame f = m.frame();
        LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, f.high() / 2, 0), 135, 24, Math.max(f.hl(), f.hw()) * 4.1, 0, 0, W, H);
        r.clear(0x27324A, 0x55688A, c);
        float lamps = w == null ? 1 : w.lamps(0);
        for (ShipMesh.Face q : m.faces()) {
            if (q.box().mat() == ShipMesh.Mat.FLAME) continue;
            Vec3[] p = new Vec3[4];
            for (int k = 0; k < 4; k++) p[k] = v(q.corners()[k][0], q.corners()[k][1], q.corners()[k][2]);
            float[][] uv = {{q.u(), q.v()}, {q.u() + q.w(), q.v()}, {q.u() + q.w(), q.v() + q.h()}, {q.u(), q.v() + q.h()}};
            Vec3 n = switch (q.side()) { case 'u' -> new Vec3(0, 1, 0); case 'd' -> new Vec3(0, -1, 0); case 's' -> new Vec3(0, 0, 1); case 'n' -> new Vec3(0, 0, -1); case 'e' -> new Vec3(-1, 0, 0); default -> new Vec3(1, 0, 0); };
            int tint = q.box().mat() == ShipMesh.Mat.HULL ? q.box().tone(-1) : q.box().mat() == ShipMesh.Mat.TRIM ? 0x368CA0 : 0xFFFFFF;
            double shade = q.box().mat().lit() ? lamps : LookPreview.light(n);
            face(r, c, p, uv, (tx, ty) -> skin[ty * ModuleSkin.WIDTH + tx], ModuleSkin.WIDTH, skinHigh, (under, col) -> {
                int rgb = 0;
                for (int k = 0; k < 24; k += 8) {
                    double x = (col >> k & 255) * (tint >> k & 255) / 255.0;
                    if (red) x = x * 0.7 + (k == 16 ? 255 : 0) * 0.3; // the game's overlay: three tenths of full red
                    rgb |= (int) Math.min(255, x * shade) << k;
                }
                return rgb;
            }, 0, true);
        }
        if (w != null) {
            for (HullWear.Scar s : w.scars()) {
                List<HullWear.Corner[]> laid = HullWear.lay(s, quads);
                for (HullWear.Corner[] q : laid) laid(r, c, q, SOOT, (under, col) -> {
                    int rgb = 0;
                    for (int k = 0; k < 24; k += 8) rgb |= Math.min(255, 2 * (under >> k & 255) * (col >> k & 255) / 255) << k;
                    return rgb;
                });
                float hot = 1 - w.age(s.born(), partial) / HullWear.EMBERS;
                if (hot > 0) for (HullWear.Corner[] q : laid) laid(r, c, q, GLOW, (under, col) -> LookPreview.add(under, LookPreview.scale(col, hot)));
            }
            for (HullWear.Strike s : w.strikes()) {
                float age = w.age(s.born(), partial);
                if (s.spot() == null) HullWear.shield(f, s, age, (q, bright) -> {
                    Vec3[] p = new Vec3[4];
                    for (int k = 0; k < 4; k++) p[k] = v(q[k][0] * 16, q[k][1] * 16, q[k][2] * 16);
                    int col = LookPreview.scale(0x73E5FF, bright);
                    face(r, c, p, new float[4][2], (x, y) -> col, 1, 1, LookPreview::add, 0, false);
                });
                else if (age < HullWear.FLASH) {
                    float half = HullWear.flash(s.share(), age) * 8;
                    for (float[][] q : HullWear.star(s.spot(), half)) {
                        Vec3[] p = new Vec3[4];
                        for (int k = 0; k < 4; k++) p[k] = v(q[k][0], q[k][1], q[k][2]);
                        int t = HullWear.TEXELS, top = HullWear.LOOKS * t;
                        face(r, c, p, new float[][]{{0, top}, {t, top}, {t, top + t}, {0, top + t}}, (x, y) -> GLOW[y * t + x], t, top + t, (u, col) -> LookPreview.add(u, LookPreview.scale(col, 1 - age / HullWear.FLASH)), 0, false);
                    }
                }
            }
        }
        java.awt.Graphics2D g = out.createGraphics();
        BufferedImage bi = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, W, H, r.rgb, 0, W);
        g.drawImage(bi, at % 3 * W, at / 3 * H, null);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 20));
        g.setColor(java.awt.Color.WHITE);
        g.drawString(says, at % 3 * W + 14, at / 3 * H + 30);
        g.dispose();
    }

    interface Tex { int get(int x, int y); }

    interface Mix { int mix(int under, int col); }

    static void laid(LookPreview r, LookPreview.Cam c, HullWear.Corner[] q, int[] tex, Mix mix) {
        Vec3[] p = new Vec3[4];
        float[][] uv = new float[4][];
        int t = HullWear.TEXELS, h = t * (HullWear.LOOKS + 1);
        for (int k = 0; k < 4; k++) {
            p[k] = v(q[k].x(), q[k].y(), q[k].z());
            uv[k] = new float[]{q[k].u() * t, q[k].v() * h};
        }
        face(r, c, p, uv, (x, y) -> tex[y * t + x], t, h, mix, 0.03, false);
    }

    /** A quad with its own way of mixing in; {@code nearer} pulls it toward the eye as polygon offset does. */
    static void face(LookPreview r, LookPreview.Cam c, Vec3[] p, float[][] uv, Tex tex, int tw, int th, Mix mix, double nearer, boolean writes) {
        for (int half = 0; half < 2; half++) {
            int[] id = half == 0 ? new int[]{0, 1, 2} : new int[]{0, 2, 3};
            double[] a = c.project(p[id[0]]), b = c.project(p[id[1]]), d = c.project(p[id[2]]);
            if (a[2] < 0.05 || b[2] < 0.05 || d[2] < 0.05) continue;
            double area = (b[0] - a[0]) * (d[1] - a[1]) - (d[0] - a[0]) * (b[1] - a[1]);
            if (Math.abs(area) < 1e-9) continue;
            int x0 = (int) Math.max(0, Math.min(a[0], Math.min(b[0], d[0]))), x1 = (int) Math.min(W - 1, Math.max(a[0], Math.max(b[0], d[0])) + 1);
            int y0 = (int) Math.max(0, Math.min(a[1], Math.min(b[1], d[1]))), y1 = (int) Math.min(H - 1, Math.max(a[1], Math.max(b[1], d[1])) + 1);
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
                double px = x + 0.5, py = y + 0.5;
                double wa = ((b[0] - px) * (d[1] - py) - (d[0] - px) * (b[1] - py)) / area, wb = ((d[0] - px) * (a[1] - py) - (a[0] - px) * (d[1] - py)) / area, wd = 1 - wa - wb;
                if (wa < 0 || wb < 0 || wd < 0) continue;
                double z = 1 / (wa / a[2] + wb / b[2] + wd / d[2]);
                int i = y * r.w + x;
                if (z - nearer >= r.depth[i]) continue;
                float[] ua = uv[id[0]], ub = uv[id[1]], ud = uv[id[2]];
                int tx = (int) Math.floor((wa * ua[0] / a[2] + wb * ub[0] / b[2] + wd * ud[0] / d[2]) * z), ty = (int) Math.floor((wa * ua[1] / a[2] + wb * ub[1] / b[2] + wd * ud[1] / d[2]) * z);
                int col = tex.get(Math.max(0, Math.min(tw - 1, tx)), Math.max(0, Math.min(th - 1, ty)));
                if (col >>> 24 != 0 && col >>> 24 < 25) continue;
                r.rgb[i] = mix.mix(r.rgb[i], col);
                if (writes) r.depth[i] = (float) z;
            }
        }
    }
}
