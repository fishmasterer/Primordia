package dev.primordia.core;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.tribe.TribeLifeRules;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders a tribe camp before and after camp life, with {@link LookPreview}'s software rasteriser: the same seven
 * members (two of them hatchlings) at dusk, first as they behave today (scattered, standing about), then at the dusk
 * gathering ({@link TribeLifeRules}), then in the day (two chatting, the hatchlings playing tag). Frames of the
 * gathering are written too, for a GIF. Usage: java -cp ... dev.primordia.core.TribeLifePreview outDir
 */
public final class TribeLifePreview {
    record Member(double x, double z, double faceX, double faceZ, boolean baby, Activity act, double speed, double eatAt) {}

    static final int W = 960, H = 540;

    public static void main(String[] args) throws IOException {
        String dir = args.length > 0 ? args[0] : "tribe-life";
        new File(dir).mkdirs();
        Genome g = LifePreview.member(new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"));
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
        int n = 7;

        // Before: today, dusk at the Totem. Members stand wherever their last stroll ended, facing anywhere.
        List<Member> before = List.of(
                new Member(-4.5, 2.0, 1, 0.3, false, Activity.NONE, 0, -1), new Member(3.8, -2.6, -0.4, 1, false, Activity.NONE, 0, -1),
                new Member(5.6, 3.4, 0.2, -1, false, Activity.NONE, 0, -1), new Member(-2.0, -5.0, 1, 0.1, false, Activity.NONE, 0, -1),
                new Member(-6.0, -1.8, 0, 1, false, Activity.NONE, 0, -1), new Member(1.6, 5.2, -1, -0.2, true, Activity.NONE, 0, -1),
                new Member(6.6, -0.4, -1, 0.4, true, Activity.NONE, 0, -1));
        render(dir + "/before-dusk.png", g, rig, look, before, 60, false, 0x3A3F6B, 0xE89A66, "Today, at dusk: everyone stands wherever they stopped");

        // After: the dusk gathering. A ring round the lit campfire, a third dancing, one eating, all facing the fire.
        long t0 = 40; // a moment with three dancers
        List<Member> ring = gathering(n, t0);
        render(dir + "/after-dusk.png", g, rig, look, ring, 60, true, 0x3A3F6B, 0xE89A66,
                "After, at dusk: the tribe gathers at the fire, dances in turns and eats");
        // The gathering as frames, ticking the schedule.
        for (int f = 0; f < 48; f++) {
            render(String.format("%s/dusk-%03d.png", dir, f), g, rig, look, gathering(n, t0 + f * 5L), 60 + f * 5, true, 0x3A3F6B, 0xE89A66, null);
        }

        // After, by day: two idle members chat face to face, the hatchlings chase each other, the rest at work.
        List<Member> day = List.of(
                new Member(-3.4, -2.4, 1, 0, false, Activity.NONE, 0, -1), new Member(-1.7, -2.4, -1, 0, false, Activity.CELEBRATE, 0, -1),
                new Member(4.5, -3.5, 0, 1, false, Activity.WORK, 0, -1), new Member(5.5, 2.5, -1, 0.2, false, Activity.WORK, 0, -1),
                new Member(-6.0, 1.5, 0, 1, false, Activity.NONE, 0.25, -1),
                new Member(1.0, 3.6, 1, -0.6, true, Activity.NONE, 0.38, -1), new Member(2.6, 2.6, 1, -0.6, true, Activity.CELEBRATE, 0.38, -1));
        render(dir + "/after-day.png", g, rig, look, day, 60, true, 0x8FC1EE, 0xD7E8F7,
                "After, by day: idle members chat, hatchlings play tag, workers work");
    }

    static List<Member> gathering(int n, long tick) {
        List<Member> out = new ArrayList<>();
        double r = TribeLifeRules.ringRadius(n);
        for (int i = 0; i < n; i++) {
            double[] o = TribeLifeRules.ringSlot(i, n, r);
            boolean eats = false;
            for (int k = 0; k < 30; k++) eats |= TribeLifeRules.eatsAt(i, tick - k);
            out.add(new Member(o[0], o[1], -o[0], -o[1], i >= 5, TribeLifeRules.atHearth(i, tick), 0, eats ? 1 : -1));
        }
        return out;
    }

    static void render(String path, Genome g, CreatureRig rig, CreatureLook look, List<Member> ms, int ticks, boolean fire,
                       int skyTop, int skyBottom, String caption) throws IOException {
        LookPreview r = new LookPreview(W, H);
        LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.6, 0), 200, 26, 19, 0, 0, W, H);
        r.clear(skyTop, skyBottom, c);
        // A wide patch of grass and a worn dirt circle round the camp.
        for (int gx = -10; gx < 10; gx++)
            for (int gz = -10; gz < 10; gz++) {
                boolean worn = Math.hypot(gx + 0.5, gz + 0.5) < (fire ? 2.2 : 1.6);
                int col = worn ? (((gx + gz) & 1) == 0 ? 0x8A6A4A : 0x806244) : (((gx + gz) & 1) == 0 ? 0x6FA048 : 0x679843);
                r.quad(c, new Vec3[]{new Vec3(gx, 0, gz), new Vec3(gx + 1, 0, gz), new Vec3(gx + 1, 0, gz + 1), new Vec3(gx, 0, gz + 1)}, null, null, col, 1.0, false);
            }
        // The Totem stands behind the hearth.
        Vec3 totem = new Vec3(0, 0, fire ? 3.6 : 0);
        if (fire) totem = new Vec3(-1.2, 0, 4.6);
        block(r, c, totem.add(new Vec3(0, 0.75, 0)), 0.42, 0.75, 0.42, 0x7A5634);
        block(r, c, totem.add(new Vec3(0, 1.75, 0)), 0.5, 0.25, 0.5, 0xC8A060);
        block(r, c, totem.add(new Vec3(0, 2.25, 0)), 0.35, 0.25, 0.35, 0xD9573B);
        if (fire) campfire(r, c, ticks);
        for (int i = 0; i < ms.size(); i++) creature(r, c, g, rig, look, ms.get(i), ticks, i);
        BufferedImage bi = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        int[] px = r.rgb.clone();
        // Dusk grading: everything a little darker and warmer, with firelight round the hearth.
        double[] fc = c.project(new Vec3(0, 0.5, 0));
        boolean dusk = skyTop == 0x3A3F6B;
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                if (!dusk) break;
                int p = px[y * W + x];
                double d = Math.hypot(x - fc[0], (y - fc[1]) * 1.6);
                double glow = fire ? Math.max(0, 1 - d / 330.0) : 0;
                double dim = 0.62 + 0.45 * glow;
                int rr = (int) Math.min(255, ((p >> 16) & 255) * dim + 70 * glow * glow);
                int gg = (int) Math.min(255, ((p >> 8) & 255) * dim * 0.93 + 30 * glow * glow);
                int bb = (int) Math.min(255, (p & 255) * dim * 0.85);
                px[y * W + x] = (rr << 16) | (gg << 8) | bb;
            }
        bi.setRGB(0, 0, W, H, px, 0, W);
        if (caption != null) {
            java.awt.Graphics2D gfx = bi.createGraphics();
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gfx.setColor(new java.awt.Color(0, 0, 0, 140));
            gfx.fillRect(0, H - 40, W, 40);
            gfx.setColor(java.awt.Color.WHITE);
            gfx.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 20));
            gfx.drawString(caption, 16, H - 13);
            gfx.dispose();
        }
        ImageIO.write(bi, "png", new File(path));
    }

    static void block(LookPreview r, LookPreview.Cam c, Vec3 centre, double hx, double hy, double hz, int col) {
        r.box(c, new OrientedBox(centre, new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), hx, hy, hz, OrientedBox.Paint.BASE), null, col, false);
    }

    /** Crossed logs, a stone ring and a flickering flame. */
    static void campfire(LookPreview r, LookPreview.Cam c, int tick) {
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            block(r, c, new Vec3(Math.sin(a) * 0.75, 0.1, Math.cos(a) * 0.75), 0.16, 0.1, 0.16, 0x8C8C8C);
        }
        r.box(c, new OrientedBox(new Vec3(0, 0.12, 0), new Vec3(0.8, 0, 0.6).normalize(), new Vec3(0, 1, 0), new Vec3(-0.6, 0, 0.8).normalize(),
                0.55, 0.1, 0.1, OrientedBox.Paint.BASE), null, 0x6B4A2B, false);
        r.box(c, new OrientedBox(new Vec3(0, 0.2, 0), new Vec3(-0.6, 0, 0.8).normalize(), new Vec3(0, 1, 0), new Vec3(-0.8, 0, -0.6).normalize(),
                0.55, 0.1, 0.1, OrientedBox.Paint.BASE), null, 0x5E4026, false);
        double f = 0.85 + 0.15 * Math.sin(tick * 0.9) * Math.sin(tick * 0.37);
        r.box(c, new OrientedBox(new Vec3(0, 0.45 * f, 0), new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), 0.26, 0.25 * f, 0.26,
                OrientedBox.Paint.BASE), null, 0xFF8A1E, false);
        r.box(c, new OrientedBox(new Vec3(0.02, 0.62 * f, -0.02), new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), 0.14, 0.24 * f, 0.14,
                OrientedBox.Paint.BASE), null, 0xFFD54A, false);
    }

    static void creature(LookPreview r, LookPreview.Cam c, Genome g, CreatureRig rig, CreatureLook look, Member m, int ticks, int i) {
        RigAnimator a = new RigAnimator();
        for (int t = 0; t < ticks; t++) {
            boolean eating = m.eatAt() >= 0;
            a.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, m.speed(), 0, true, 0, 1, false, false, false),
                    new RigAnimator.Cues(0, m.act(), eating, false, 1, m.act() == Activity.CELEBRATE, false, true));
        }
        CreatureRig.Motion mo = a.motion(0);
        mo = new CreatureRig.Motion(mo.cyclePhase(), mo.timeSeconds() + i * 1.7, mo.bend(), mo.moving(), mo.stride(), mo.airborne(), mo.swim(),
                mo.crouch(), mo.land(), mo.glide(), mo.life());
        CreatureRig.Pose pose = rig.pose(mo, CreatureRig.FLAT);
        List<OrientedBox> boxes = BodyMesher.build(g, LookPreview.PARTS, rig, pose, mo, 0, look, new FaceInput(0, 0, 0x5EEDL + i, false,
                m.act() == Activity.CELEBRATE));
        double yaw = Math.atan2(m.faceX(), m.faceZ()), s = m.baby() ? 0.55 : 1.0;
        double cs = Math.cos(yaw), sn = Math.sin(yaw);
        java.util.function.Function<Vec3, Vec3> rot = v -> new Vec3(v.x() * cs + v.z() * sn, v.y(), -v.x() * sn + v.z() * cs);
        Vec3 at = new Vec3(m.x(), 0, m.z());
        for (int k = 0; k < 24; k++) {
            double a0 = 2 * Math.PI * k / 24, a1 = 2 * Math.PI * (k + 1) / 24;
            r.tri(c, at.add(new Vec3(0, 0.002, 0)), at.add(new Vec3(0.55 * s * Math.sin(a0), 0.002, 0.6 * s * Math.cos(a0))),
                    at.add(new Vec3(0.55 * s * Math.sin(a1), 0.002, 0.6 * s * Math.cos(a1))), null, null, 0x4F7034, 1.0, false);
        }
        for (OrientedBox b : boxes) {
            OrientedBox t = new OrientedBox(rot.apply(b.center()).scale(s).add(at), rot.apply(b.ax()), rot.apply(b.ay()), rot.apply(b.az()),
                    b.hx() * s, b.hy() * s, b.hz() * s, b.paint(), b.skin());
            int flat = 0;
            if (b.skin() == null) flat = switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            r.box(c, t, look.atlas(), flat, false);
        }
    }
}
