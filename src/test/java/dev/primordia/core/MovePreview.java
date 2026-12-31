package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Carriage;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * A body on its feet without the game: it sets off, runs, turns both ways, stops, backs up, and climbs a ladder. Left as it was before
 * {@link Carriage}, right as it is. As a film (40 pictures a second in a folder) or a contact sheet.
 * Usage: java -cp ... dev.primordia.core.MovePreview (folder | sheet.png)
 */
public final class MovePreview {
    private static final int END = 260, W = 640, H = 540;
    private static final int LADDER = 180;

    private record Tick(Vec3 at, double yaw) {}

    public static void main(String[] args) throws IOException {
        File to = new File(args.length > 0 ? args[0] : "move");
        boolean sheet = to.getName().endsWith(".png");
        if (!sheet) to.mkdirs();
        var g = FlightPreview.flier();
        var rig = new CreatureRig(g, LookPreview.PARTS);
        var look = CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
        double scale = 1.8 / Math.max(0.2, rig.bodyHeight() + g.maxRadius());
        RigAnimator[] a = {new RigAnimator(), new RigAnimator()};
        Tick now = new Tick(Vec3.ZERO, 0);
        double speed = 0;
        int every = 10, cols = 4, cw = 480, ch = 202, shown = 0;
        BufferedImage all = sheet ? new BufferedImage(cw * cols, ch * ((END + every - 1) / every / cols + 1), BufferedImage.TYPE_INT_RGB) : null;
        for (int t = 0; t < END; t++) {
            Tick was = now;
            boolean ladder = t >= LADDER;
            if (t == LADDER) was = now = new Tick(new Vec3(now.at.x(), 0, now.at.z()), 0);
            double want = t < 15 ? 0 : t < 115 ? 0.28 : t < 140 ? 0 : t < 172 ? -0.13 : 0;
            speed += (want - speed) * 0.45;
            double turn = t >= 45 && t < 70 ? 7 : t >= 75 && t < 100 ? -7 : 0, yaw = now.yaw + turn, r = Math.toRadians(yaw);
            double climb = !ladder || t < LADDER + 5 ? 0 : t < LADDER + 40 ? 0.118 : t < LADDER + 50 ? 0 : -0.15;
            Vec3 by = ladder ? new Vec3(0, climb, 0) : new Vec3(Math.sin(r) * speed, 0, Math.cos(r) * speed);
            boolean hangs = ladder && now.at.y() + climb > 0;
            now = new Tick(new Vec3(now.at.x() + by.x(), Math.max(0, now.at.y() + by.y()), now.at.z() + by.z()), yaw);
            double dy = now.at.y() - was.at.y();
            a[0].tick(rig.plan(), g.spineLength(), new RigAnimator.Move(by.x(), by.z(), dy, !hangs, turn, scale, false, false, false));
            a[1].tick(rig.plan(), g.spineLength(), new RigAnimator.Move(by.x(), by.z(), dy, !hangs, turn, scale, false, false, false, ladder ? 0 : speed, hangs));
            for (int k = 0; k < (sheet ? 1 : 2); k++) {
                if (sheet && t % every != 0) continue;
                var two = new BufferedImage(W * 2, H, BufferedImage.TYPE_INT_RGB);
                Graphics2D pen = two.createGraphics();
                for (int i = 0; i < 2; i++) pen.drawImage(picture(was, now, k / 2.0, i == 0, ladder, a[i], g, rig, look, scale), i * W, 0, null);
                pen.dispose();
                if (sheet) {
                    pen = all.createGraphics();
                    pen.drawImage(two.getScaledInstance(cw, ch, java.awt.Image.SCALE_AREA_AVERAGING), shown % cols * cw, shown / cols * ch, null);
                    pen.dispose();
                    shown++;
                } else ImageIO.write(two, "png", new File(to, String.format("f%04d.png", shown++)));
            }
        }
        if (sheet) ImageIO.write(all, "png", to);
    }

    private static BufferedImage picture(Tick was, Tick now, double pt, boolean old, boolean ladder, RigAnimator a, dev.primordia.core.genome.Genome g,
                                         CreatureRig rig, CreatureLook look, double scale) {
        LookPreview r = new LookPreview(W, H);
        Vec3 at = was.at.add(now.at.sub(was.at).scale(pt));
        double yaw = Math.toRadians(was.yaw + (now.yaw - was.yaw) * pt);
        double az = Math.toRadians(ladder ? 125 : 150), el = Math.toRadians(ladder ? 8 : 16);
        Vec3 dir = new Vec3(Math.sin(az) * Math.cos(el), -Math.sin(el), Math.cos(az) * Math.cos(el)), right = dir.cross(Vec3.UP).normalize(), up = right.cross(dir).normalize();
        Vec3 eye = at.add(new Vec3(0, 0.9, 0)).sub(dir.scale(5));
        var c = new LookPreview.Cam(eye, right, up, dir, H / 2.0 / Math.tan(Math.toRadians(30)), 0, 0, W, H);
        r.clear(0x78A7FF, 0xC9DDF5, c);
        int cx = (int) Math.floor(at.x()), cz = (int) Math.floor(at.z());
        for (int x = cx - 9; x <= cx + 9; x++) for (int z = cz - 9; z <= cz + 9; z++) {
            Vec3 b = new Vec3(x + 0.5, -0.5, z + 0.5);
            if (b.sub(eye).dot(dir) > 0.6) box(r, c, look, b, 0.5, 0.5, 0.5, (x + z & 1) == 0 ? 0x6FA544 : 0x79B04C);
        }
        double wall = 0.3;
        if (ladder) {
            for (int y = 0; y < 7; y++) box(r, c, look, new Vec3(at.x(), y + 0.5, at.z() + wall + 0.19 + 0.5), 0.5, 0.5, 0.5, (y & 1) == 0 ? 0x8C8C8C : 0x7F7F7F);
            for (int y = 0; y < 28; y++) box(r, c, look, new Vec3(at.x(), y * 0.25 + 0.12, at.z() + wall + 0.05), 0.4, 0.05, 0.05, 0x9C7442);
        }
        CreatureRig.Motion m = a.motion((float) pt);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        double pitch = a.pitch((float) pt) + rig.flightPitch(m), lean = rig.lean(m), over = 0, back = 0;
        if (old) {
            m = new CreatureRig.Motion(m.cyclePhase(), m.timeSeconds(), m.bend(), m.moving(), m.stride(), m.airborne(), m.swim(), m.crouch(), m.land(), m.glide(), m.life(), m.descend(), m.touchdown(), m.soar(), m.rise());
            pose = rig.pose(m, CreatureRig.FLAT);
            lean = 0;
        }
        var hang = rig.hang(m, wall / scale);
        if (hang != null) {
            pitch += hang.pitch();
            over = hang.up();
            back = hang.back();
        }
        Vec3 mid = new Vec3(0, pose.bodyHeight(), 0), moved = new Vec3(0, over, -back);
        for (OrientedBox b : BodyMesher.build(g, LookPreview.PARTS, rig, pose, m, 0, look, new FaceInput(0, 0, 0x5EEDL, false, false))) {
            int flat = b.skin() != null ? 0 : switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            Vec3 o = FlightPreview.turn(turn(b.center(), lean).sub(mid), pitch, 0).add(mid).add(moved);
            r.box(c, new OrientedBox(at.add(yaw(o, yaw).scale(scale)), axis(b.ax(), lean, pitch, yaw), axis(b.ay(), lean, pitch, yaw), axis(b.az(), lean, pitch, yaw),
                    thin(b.hx() * scale), thin(b.hy() * scale), thin(b.hz() * scale), b.paint(), b.skin()), look.atlas(), flat, false);
        }
        var out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) out.setRGB(i, j, r.rgb[j * W + i]);
        return out;
    }

    private static Vec3 axis(Vec3 v, double lean, double pitch, double yaw) { return yaw(FlightPreview.turn(turn(v, lean), pitch, 0), yaw); }

    /** The lean about the ground, as {@code CreatureRenderer} does it. */
    private static Vec3 turn(Vec3 v, double r) { return new Vec3(v.x() * Math.cos(r) + v.y() * Math.sin(r), v.y() * Math.cos(r) - v.x() * Math.sin(r), v.z()); }

    private static Vec3 yaw(Vec3 v, double r) { return new Vec3(v.x() * Math.cos(r) + v.z() * Math.sin(r), v.y(), v.z() * Math.cos(r) - v.x() * Math.sin(r)); }

    private static double thin(double half) { return half < 0.006 ? 1e-4 : half; }

    private static void box(LookPreview r, LookPreview.Cam c, CreatureLook look, Vec3 at, double x, double y, double z, int colour) {
        r.box(c, new OrientedBox(at, new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), x, y, z, OrientedBox.Paint.BASE), look.atlas(), colour, false);
    }
}
