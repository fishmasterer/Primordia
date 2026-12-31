package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.SkidRules;
import dev.primordia.core.companion.WingRules;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A player's glide without the game: the real {@link WingRules} and {@link RigAnimator} from tick to tick over a made-up valley, with the
 * camera as {@code WingsClient} sets it. Two wingbeats, a level glide, two turns, a dive, a climb with the last wingbeat, and a landing.
 * As a film (60 pictures a second in a folder) or a contact sheet, seen from behind and from the side.
 * Over water it ends in a skid ({@link dev.primordia.core.companion.SkidRules}) instead, with white flecks for the spray.
 * Usage: java -cp ... dev.primordia.core.GlidePreview (folder | sheet.png [first tick] [ticks between pictures] [water])
 */
public final class GlidePreview {
    private static final int END = 330;

    /** A tick as it is drawn; positions between two are mixed. The world here is the game's with x the other way round, as rigs have it. */
    private record Tick(Vec3 at, double yaw, double view, double tilt, double lean, double out, double rush) {
        Tick to(Tick o, double k) {
            return new Tick(at.add(o.at.sub(at).scale(k)), mix(yaw, o.yaw, k), mix(view, o.view, k), mix(tilt, o.tilt, k), mix(lean, o.lean, k), mix(out, o.out, k), mix(rush, o.rush, k));
        }

        private static double mix(double a, double b, double k) { return a + (b - a) * k; }
    }

    private record Block(Vec3 at, double wide, double high, int colour) {}

    public static void main(String[] args) throws IOException {
        File to = new File(args.length > 0 ? args[0] : "glide");
        boolean sheet = to.getName().endsWith(".png");
        int first = args.length > 1 ? Integer.parseInt(args[1]) : 0, every = args.length > 2 ? Integer.parseInt(args[2]) : 6;
        if (!sheet) to.mkdirs();
        var g = FlightPreview.flier();
        var rig = new CreatureRig(g, LookPreview.PARTS);
        var look = CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
        var a = new RigAnimator();
        var w = new WingRules.Wings(2, 0);
        double scale = 1.8 / Math.max(0.2, rig.bodyHeight() + g.maxRadius());
        int cols = 6, rows = 4, cw = sheet ? 320 : 960, ch = sheet ? 240 : 540, shown = 0;
        boolean water = args.length > 3 && args[3].equals("water"), skid = false;
        List<Block> valley = water ? lake() : valley();
        BufferedImage all = sheet ? new BufferedImage(cw * cols, ch * rows * 2, BufferedImage.TYPE_INT_RGB) : null;
        int lakeSize = valley.size();
        WingRules.Flight f = WingRules.Flight.open(0, 0, 0.1, 0.2);
        Tick now = new Tick(new Vec3(0, 50, 0), 0, 0, 8, 0, 0, 0);
        boolean down = false;
        int rest = 0;
        for (int t = 0; t < END && rest < (water ? 8 : 20) && (!sheet || shown < cols * rows); t++) {
            Tick was = now;
            double high = now.at.y();
            if (t == 6 || t == 18 || t == 178) {
                f = f.flap(w);
                a.flap();
            }
            double yaw = t > 60 && t <= 100 ? 55 : t > 100 && t < 145 ? -25 : 0, tilt = t > 134 && t <= 156 ? 46 : t > 156 && t <= 192 ? -35 : t > 240 && high < 6 ? 0 : t > 200 ? 14 : 8;
            if (skid) yaw = 35;
            double view = now.view + clamp((yaw - now.view) * 0.15, 5);
            tilt = now.tilt + clamp((tilt - now.tilt) * 0.18, 6);
            if (skid) {
                f = SkidRules.step(f, view, false, 1);
                down = SkidRules.over(f);
            } else if (!down) f = WingRules.step(f, view, -tilt, !water && t > 240 && high < 4, w);
            if (water && !skid && high + f.up() <= 0 && SkidRules.begins(f)) {
                f = SkidRules.touch(f);
                skid = true;
            }
            Vec3 at = now.at.add(down ? Vec3.ZERO : new Vec3(-f.dx(), f.up(), f.dz()));
            down |= at.y() <= 0 && !skid;
            if (skid && !down) {
                at = new Vec3(at.x(), 0, at.z());
                var rnd = new Random(t);
                for (int i = 0; i < 8; i++) {
                    double side = (i % 2 == 0 ? 1 : -1) * (0.3 + rnd.nextDouble() * f.fore() * 2);
                    valley.add(new Block(at.add(new Vec3(side, 0.05 + rnd.nextDouble() * 0.5 * f.fore(), -0.3 - rnd.nextDouble())), 0.05, 0.05, 0xF4FAFF));
                }
                if (valley.size() > lakeSize + 40) valley.subList(lakeSize, lakeSize + 8).clear();
            } else if (down) {
                at = new Vec3(at.x(), 0, at.z());
                rest++;
            }
            double body = now.yaw + clamp((f.yaw() - now.yaw) * 0.6, 12);
            a.landing(skid && !down || !down && f.up() < 0 && at.y() + Math.min(-2, f.up() * 7) < 0);
            a.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(at.x() - was.at.x(), at.z() - was.at.z(), at.y() - was.at.y(), down, body - now.yaw, scale, false, false, !down));
            now = new Tick(at, body, view, tilt, now.lean + ((down ? 0 : clamp((view - f.yaw()) / 30, 1)) - now.lean) * 0.18,
                    now.out + ((down ? 0 : 1) - now.out) * 0.1, now.rush + (WingRules.rush(down ? 0 : f.speed()) - now.rush) * 0.2);
            if (sheet) {
                if (t < first || (t - first) % every != 0) continue;
                int ox = shown % cols * cw, oy = shown / cols * ch;
                shown++;
                Graphics2D pen = all.createGraphics();
                pen.drawImage(picture(cw, ch, was, now, 1, false, a, g, rig, look, scale, valley), ox, oy, null);
                pen.drawImage(picture(cw, ch, was, now, 1, true, a, g, rig, look, scale, List.of()), ox, oy + rows * ch, null);
                pen.dispose();
            } else if (t >= first) for (int k = 0; k < 3; k++)
                ImageIO.write(picture(cw, ch, was, now, k / 3.0, false, a, g, rig, look, scale, valley), "png", new File(to, String.format("f%04d.png", shown++)));
        }
        if (sheet) ImageIO.write(all, "png", to);
    }

    private static BufferedImage picture(int cw, int ch, Tick was, Tick now, double pt, boolean side, RigAnimator a, dev.primordia.core.genome.Genome g,
                                         CreatureRig rig, CreatureLook look, double scale, List<Block> valley) {
        LookPreview r = new LookPreview(cw, ch);
        Tick s = was.to(now, pt);
        Vec3 eyes = s.at.add(new Vec3(0, 1.62, 0));
        double az = Math.toRadians(side ? s.yaw + 90 : s.view), el = Math.toRadians(side ? 5 : s.tilt), roll = Math.toRadians(side ? 0 : -7 * s.lean);
        Vec3 dir = new Vec3(Math.sin(az) * Math.cos(el), -Math.sin(el), Math.cos(az) * Math.cos(el)), right = dir.cross(Vec3.UP).normalize(), up = right.cross(dir).normalize();
        Vec3 eye = side ? eyes.sub(dir.scale(6)) : eyes.add(up.scale(1.1 * s.out)).add(right.scale(0.9 * s.lean * s.out)).sub(dir.scale(4 * (1 + 0.6 * s.out)));
        double focal = ch / 2.0 / Math.tan(Math.toRadians((70 + 9 * s.rush) / 2));
        var c = new LookPreview.Cam(eye, right.scale(Math.cos(roll)).add(up.scale(Math.sin(roll))), up.scale(Math.cos(roll)).sub(right.scale(Math.sin(roll))), dir, focal, 0, 0, cw, ch);
        r.clear(0x78A7FF, 0xC9DDF5, c);
        for (Block b : valley) {
            Vec3 d = b.at.sub(eye);
            double far = d.dot(dir);
            if (far < 1 || far > 150) continue;
            r.box(c, new OrientedBox(b.at, new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), b.wide, b.high, b.wide, OrientedBox.Paint.BASE), look.atlas(), haze(b.colour, far / 150), false);
        }
        CreatureRig.Motion m = a.motion((float) pt);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        double pitch = a.pitch((float) pt) + rig.flightPitch(m), bank = rig.flightRoll(m), y = Math.toRadians(s.yaw);
        Vec3 mid = new Vec3(0, pose.bodyHeight(), 0);
        for (OrientedBox b : BodyMesher.build(g, LookPreview.PARTS, rig, pose, m, 0, look, new FaceInput(0, 0, 0x5EEDL, false, false))) {
            int flat = b.skin() != null ? 0 : switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            r.box(c, new OrientedBox(s.at.add(yaw(FlightPreview.turn(b.center().sub(mid), pitch, bank).add(mid), y).scale(scale)), yaw(FlightPreview.turn(b.ax(), pitch, bank), y),
                    yaw(FlightPreview.turn(b.ay(), pitch, bank), y), yaw(FlightPreview.turn(b.az(), pitch, bank), y), thin(b.hx() * scale), thin(b.hy() * scale), thin(b.hz() * scale), b.paint(), b.skin()), look.atlas(), flat, false);
        }
        var out = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
        // The rig's right is the game's left.
        for (int j = 0; j < ch; j++) for (int i = 0; i < cw; i++) out.setRGB(cw - 1 - i, j, r.rgb[j * cw + i]);
        return out;
    }

    /** Water in squares. */
    private static List<Block> lake() {
        List<Block> out = new ArrayList<>();
        for (int x = -60; x <= 60; x++) for (int z = -4; z <= 138; z++) out.add(new Block(new Vec3(x * 2, -1, z * 2), 1, 1, (x + z & 1) == 0 ? 0x3F76E4 : 0x4A80EA));
        return out;
    }

    /** Grass in squares, with trees and stones on it. */
    private static List<Block> valley() {
        var rnd = new Random(5);
        List<Block> out = new ArrayList<>();
        for (int x = -20; x <= 20; x++) for (int z = -4; z <= 46; z++) {
            out.add(new Block(new Vec3(x * 6, -3, z * 6), 3, 3, (x + z & 1) == 0 ? 0x6FA544 : 0x79B04C));
            if (rnd.nextInt(9) != 0 || Math.abs(x - 2) < 3 && z > 14) continue;
            double tall = 3 + rnd.nextInt(6), px = x * 6 + rnd.nextInt(3), pz = z * 6 + rnd.nextInt(3);
            out.add(new Block(new Vec3(px, tall / 2, pz), 0.5, tall / 2, 0x6B4F2E));
            out.add(new Block(new Vec3(px, tall + 1, pz), 2.5, 1, 0x3F7A2C));
            out.add(new Block(new Vec3(px, tall + 2.5, pz), 1.5, 0.5, 0x4A8A33));
        }
        return out;
    }

    /** A web is drawn without its edges, which have no picture of their own. */
    private static double thin(double half) { return half < 0.006 ? 1e-4 : half; }

    private static int haze(int colour, double k) {
        k = Math.min(1, k * k);
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((colour >> s & 255) * (1 - k) + (0xC9DDF5 >> s & 255) * k) << s;
        return out;
    }

    private static Vec3 yaw(Vec3 v, double r) { return new Vec3(v.x() * Math.cos(r) + v.z() * Math.sin(r), v.y(), v.z() * Math.cos(r) - v.x() * Math.sin(r)); }

    private static double clamp(double v, double most) { return Math.max(-most, Math.min(most, v)); }
}
