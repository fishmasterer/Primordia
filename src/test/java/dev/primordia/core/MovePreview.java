package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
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
 * Bodies on their feet without the game: each stands, walks, runs flat out, turns both ways, leaps a ditch, lands running, stops and backs up.
 * As a film (60 pictures a second in a folder) or a contact sheet, bodies side by side.
 * Usage: java -cp ... dev.primordia.core.MovePreview (folder | sheet.png) [bodies of LookoutPreview, as 5,1] [first tick] [ticks between pictures] [last tick]
 */
public final class MovePreview {
    private static final int W = 640, H = 480;
    private static final double GRAVITY = 0.08;

    private record Tick(Vec3 at, double yaw, double eyeYaw) {}

    /** What the player asks for at a tick: speed, blocks a tick, and turning, degrees a tick. */
    private static double want(int t) { return t < 10 ? 0 : t < 50 ? 0.09 : t < 90 ? 0.18 : t < 205 ? 0.29 : t < 235 ? 0 : t < 265 ? -0.12 : 0; }

    private static double turn(int t) { return t >= 105 && t < 125 ? 6 : t >= 130 && t < 150 ? -6 : 0; }

    private static final int LEAP = 172, END = 280;

    /** With -Dledge=2: they sprint at a ledge that high instead, and go over it ({@link dev.primordia.core.companion.Scramble}). */
    private static final double LEDGE = Double.parseDouble(System.getProperty("ledge", "0")), EDGE = 9;

    /** With -Dpounce=true: they sprint, slide, pounce out of the slide, and pounce again out of a crouch ({@link dev.primordia.core.companion.Pounce}). */
    private static final boolean POUNCE = Boolean.getBoolean("pounce");

    /** How far off they are seen from: -Dfar=3.8 is close up. */
    private static final double FAR = Double.parseDouble(System.getProperty("far", "5.2"));

    public static void main(String[] args) throws IOException {
        File to = new File(args.length > 0 ? args[0] : "move");
        boolean sheet = to.getName().endsWith(".png");
        if (!sheet) to.mkdirs();
        int[] who = java.util.Arrays.stream((args.length > 1 ? args[1] : "5,1").split(",")).mapToInt(Integer::parseInt).toArray();
        int first = args.length > 2 ? Integer.parseInt(args[2]) : 0, every = args.length > 3 ? Integer.parseInt(args[3]) : 8, last = args.length > 4 ? Integer.parseInt(args[4]) : END;
        int n = who.length, cw = W * 3 / 4, ch = H * 3 / 4, cols = Math.max(1, 4 / n), shown = 0;
        var g = new dev.primordia.core.genome.Genome[n];
        var rig = new CreatureRig[n];
        var look = new CreatureLook[n];
        var a = new RigAnimator[n];
        double[] scale = new double[n];
        for (int i = 0; i < n; i++) {
            g[i] = who[i] < 10 ? LookoutPreview.body(who[i]) : RealParts.species(who[i], who[i] / 10 % 10, 0);
            rig[i] = new CreatureRig(g[i], RealParts.PARTS);
            look[i] = CreatureLook.build(g[i], RealParts.PARTS, rig[i], RealParts.art());
            a[i] = new RigAnimator();
            scale[i] = 1.6 / Math.max(0.2, rig[i].bodyHeight() + g[i].maxRadius());
        }
        BufferedImage all = sheet ? new BufferedImage(cw * n * cols, ch * (((last - first + every - 1) / every + cols - 1) / cols), BufferedImage.TYPE_INT_RGB) : null;
        Tick now = new Tick(Vec3.ZERO, 0, 0);
        double speed = 0, up = 0;
        var climb = new dev.primordia.core.companion.Scramble();
        var pounce = new dev.primordia.core.companion.Pounce();
        double went = 0;
        double before = dev.primordia.core.companion.Scramble.before(java.util.stream.IntStream.range(0, n).mapToDouble(i -> g[i].spineLength() * scale[i]).max().orElse(1), 0.28);
        for (int t = 0; t < last; t++) {
            Tick was = now;
            speed += ((LEDGE > 0 ? t < 8 || t > 75 ? 0 : 0.28 : want(t)) - speed) * 0.45;
            if (t == LEAP) up = 0.42;
            double go = speed, floor = now.at.z() > EDGE - 0.299 ? LEDGE : 0;
            if (LEDGE > 0) {
                if (climb.ready() && now.at.y() < LEDGE && EDGE - 0.3 - now.at.z() <= Math.max(1e-3, before))
                    climb.takes(LEDGE, 0.28, 0, 1, dev.primordia.core.companion.Scramble.climbs(rig[0].plan(), 1.6), Math.max(0, EDGE - 0.3 - now.at.z()));
                double[] v = climb.tick(now.at.y(), true);
                if (v != null) {
                    up = v[1];
                    go = v[2];
                }
                if (now.at.y() + up < LEDGE && now.at.z() < EDGE - 0.299) go = Math.min(go, EDGE - 0.3 - now.at.z());
                floor = now.at.z() + go > EDGE - 0.299 ? LEDGE : 0;
            }
            boolean sneaks = POUNCE && (t >= 40 && t < 54 || t >= 100 && t < 118);
            if (POUNCE) {
                boolean stands = now.at.y() <= 0;
                speed = t < 8 ? 0 : sneaks ? 0 : stands ? speed + ((t > 88 ? 0 : 0.28) - speed) * 0.4 : went * 0.91;
                var does = pounce.tick(dev.primordia.core.companion.Pounce.Body.of(rig[0].plan(), 1.6, 0.4),
                        new dev.primordia.core.companion.Pounce.Tick(true, stands, sneaks, t == 53 || t == 117, true, t < 88, now.at.x(), now.at.z(), 0, 0, false));
                if (does != null) {
                    speed = does.z();
                    if (does.leaps()) up = does.up();
                }
                went = go = speed;
            }
            double yaw = now.yaw + (LEDGE > 0 || POUNCE ? 0 : turn(t)), r = Math.toRadians(yaw), y = Math.max(floor, now.at.y() + up);
            boolean ground = y <= floor;
            up = ground ? 0 : (up - GRAVITY) * 0.98;
            Vec3 at = new Vec3(now.at.x() + Math.sin(r) * go, y, now.at.z() + Math.cos(r) * go);
            now = new Tick(at, yaw, now.eyeYaw + (yaw - now.eyeYaw) * 0.08);
            Vec3 by = at.sub(was.at);
            for (int i = 0; i < n; i++) {
                a[i].scrambles(climb.on());
                a[i].slides(pounce.slides());
                a[i].tick(rig[i].plan(), g[i].spineLength(), new RigAnimator.Move(by.x(), by.z(), by.y(), ground, LEDGE > 0 || POUNCE ? 0 : turn(t), scale[i], false, sneaks, false, LEDGE > 0 ? by.z() : speed, climb.on()));
            }
            if (t < first || sheet && (t - first) % every != 0) continue;
            for (int k = 0; k < (sheet ? 1 : 3); k++) {
                var row = new BufferedImage(W * n, H, BufferedImage.TYPE_INT_RGB);
                Graphics2D pen = row.createGraphics();
                for (int i = 0; i < n; i++) pen.drawImage(picture(was, now, sheet ? 1 : k / 3.0, a[i], g[i], rig[i], look[i], scale[i]), i * W, 0, null);
                pen.dispose();
                if (sheet) {
                    pen = all.createGraphics();
                    pen.drawImage(row.getScaledInstance(cw * n, ch, java.awt.Image.SCALE_AREA_AVERAGING), shown % cols * cw * n, shown / cols * ch, null);
                    pen.dispose();
                    shown++;
                } else ImageIO.write(row, "png", new File(to, String.format("f%04d.png", shown++)));
            }
        }
        if (sheet) ImageIO.write(all, "png", to);
    }

    private static BufferedImage picture(Tick was, Tick now, double pt, RigAnimator a, dev.primordia.core.genome.Genome g, CreatureRig rig, CreatureLook look, double scale) {
        LookPreview r = new LookPreview(W, H);
        Vec3 at = was.at.add(now.at.sub(was.at).scale(pt));
        double yaw = Math.toRadians(was.yaw + (now.yaw - was.yaw) * pt);
        double az = Math.toRadians(was.eyeYaw + (now.eyeYaw - was.eyeYaw) * pt - 68), el = Math.toRadians(9);
        Vec3 dir = new Vec3(Math.sin(az) * Math.cos(el), -Math.sin(el), Math.cos(az) * Math.cos(el)), right = dir.cross(Vec3.UP).normalize(), up = right.cross(dir).normalize();
        Vec3 eye = new Vec3(at.x(), 1.0 + at.y() * (LEDGE > 0 ? 0.8 : 0.4), at.z()).sub(dir.scale(FAR));
        var c = new LookPreview.Cam(eye, right, up, dir, H / 2.0 / Math.tan(Math.toRadians(27)), 0, 0, W, H);
        r.clear(0x78A7FF, 0xC9DDF5, c);
        int cx = (int) Math.floor(at.x()), cz = (int) Math.floor(at.z());
        for (int x = cx - 14; x <= cx + 14; x++) for (int z = cz - 14; z <= cz + 14; z++) {
            double high = LEDGE > 0 && z >= EDGE ? LEDGE : 0;
            Vec3 b = new Vec3(x + 0.5, high - 0.5, z + 0.5);
            if (high > 1 && z < EDGE + 1) for (int k = 1; k <= high; k++) box(r, c, look, new Vec3(x + 0.5, high - k - 0.5, z + 0.5), 0.5, 0.5, 0.5, (x + k & 1) == 0 ? 0x8A6A48 : 0x7E6040);
            if (b.sub(eye).dot(dir) > 0.6) box(r, c, look, b, 0.5, 0.5, 0.5, (x + z & 1) == 0 ? 0x6FA544 : 0x79B04C);
            Vec3 tree = new Vec3(x + 0.5, high + 1.5, z + 0.5);
            if (Math.floorMod(x * 7 + z * 13, 37) == 0 && tree.sub(eye).dot(dir) > 9) box(r, c, look, tree, 0.3, 1.5, 0.3, 0x6B4F2E);
        }
        CreatureRig.Motion m = a.motion((float) pt);
        CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
        double pitch = a.pitch((float) pt) + rig.flightPitch(m), bank = rig.flightRoll(m), lean = 0 + rig.lean(m);
        Vec3 mid = new Vec3(0, pose.bodyHeight(), 0), lift = new Vec3(0, a.stepOffset((float) pt), 0);
        CreatureRig.Hang hang = rig.hang(m, 0.3 / scale);
        for (OrientedBox b : BodyMesher.build(g, RealParts.PARTS, rig, pose, m, 0, look, new FaceInput(0, 0, 0x5EEDL, false, false))) {
            int flat = b.skin() != null ? 0 : switch (b.paint()) {
                case BASE -> g.paint().base();
                case ACCENT -> g.paint().accent();
                case DETAIL -> g.paint().detail();
                case WHITE -> 0xF2EFE6;
            };
            Vec3 o = turn(FlightPreview.turn(b.center().sub(mid), pitch, bank).add(mid), lean);
            Vec3 ax = axis(b.ax(), lean, pitch, bank, yaw), ay = axis(b.ay(), lean, pitch, bank, yaw), az2 = axis(b.az(), lean, pitch, bank, yaw);
            if (hang != null && LEDGE > 0) { // tipped up to the wall, as CreatureRenderer does it; it faces straight ahead here
                o = FlightPreview.turn(o.sub(mid), hang.pitch(), 0).add(mid).add(new Vec3(0, hang.up(), -hang.back()));
                ax = FlightPreview.turn(ax, hang.pitch(), 0);
                ay = FlightPreview.turn(ay, hang.pitch(), 0);
                az2 = FlightPreview.turn(az2, hang.pitch(), 0);
            }
            r.box(c, new OrientedBox(at.add(lift).add(yaw(o, yaw).scale(scale)), ax, ay, az2,
                    thin(b.hx() * scale), thin(b.hy() * scale), thin(b.hz() * scale), b.paint(), b.skin()), look.atlas(), flat, false);
        }
        var out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) out.setRGB(i, j, r.rgb[j * W + i]);
        return out;
    }

    private static Vec3 axis(Vec3 v, double lean, double pitch, double bank, double yaw) { return yaw(turn(FlightPreview.turn(v, pitch, bank), lean), yaw); }

    /** The lean about the ground, as {@code CreatureRenderer} does it. */
    private static Vec3 turn(Vec3 v, double r) { return new Vec3(v.x() * Math.cos(r) + v.y() * Math.sin(r), v.y() * Math.cos(r) - v.x() * Math.sin(r), v.z()); }

    private static Vec3 yaw(Vec3 v, double r) { return new Vec3(v.x() * Math.cos(r) + v.z() * Math.sin(r), v.y(), v.z() * Math.cos(r) - v.x() * Math.sin(r)); }

    private static double thin(double half) { return half < 0.006 ? 1e-4 : half; }

    private static void box(LookPreview r, LookPreview.Cam c, CreatureLook look, Vec3 at, double x, double y, double z, int colour) {
        r.box(c, new OrientedBox(at, new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), x, y, z, OrientedBox.Paint.BASE), look.atlas(), colour, false);
    }
}
