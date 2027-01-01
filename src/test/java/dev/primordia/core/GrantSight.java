package dev.primordia.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.anim.GrantPoses;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.fx.GrantFx;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.moment.View;
import dev.primordia.core.wild.ApexDesign;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What can be seen in the scenes of docs/apex-moves.md, worked out without the game: the same bodies, poses, places and views. Tells how much of
 * the player is hidden behind the apex and the foes, and how deep a fallen apex is in the ground. {@code GrantSight out.png body...} draws them.
 */
public final class GrantSight {
    private GrantSight() {}

    private static final ArtLookup ART = RealParts.art();
    /** Seconds that are looked at: while it lies or bows, as its light goes over, and once the move is made. */
    static final double[] TIMES = {1.2, 2.4, 4, 5.4, 6.4, 8.5};
    /** Player bodies: the smallest there is, one of a middling size and the largest. */
    static final double[] HEIGHTS = {BodyFit.MIN_HEIGHT, 1.4, BodyFit.MAX_HEIGHT};

    /** Every apex that teaches a move, by its body. */
    static Map<String, Genome> apexes() {
        Map<String, Genome> out = new TreeMap<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/apex"))) {
            for (Path f : files.sorted().toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                String body = json.has("body") ? json.get("body").getAsString() : "";
                if (GrantBeats.known(body)) out.put(body, ApexDesign.read(json, new UUID(1, 2), RealParts.PARTS));
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return out;
    }

    /** A body, moved and drawn as the game does it. */
    static final class Actor {
        final Genome g;
        final CreatureRig rig;
        final CreatureLook look;
        final RigAnimator anim = new RigAnimator();

        Actor(Genome g, String apex) {
            this.g = g;
            rig = new CreatureRig(g, RealParts.PARTS);
            look = CreatureLook.build(g, RealParts.PARTS, rig, ART);
            anim.apex(apex);
        }

        void tick() {
            anim.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, 0, 0, true, 0, 1, false, false, false));
        }

        List<OrientedBox> at(double[] at, double yaw, double scale) { return at(at, yaw, scale, 1); }

        List<OrientedBox> at(double[] at, double yaw, double scale, float pt) {
            CreatureRig.Motion m = anim.motion(pt);
            CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT, look.lift());
            double turn = Math.toRadians(-(yaw + CreatureRig.spin(m))), s = Math.sin(turn), c = Math.cos(turn), keel = Math.toRadians(CreatureRig.keel(m)), ks = Math.sin(keel), kc = Math.cos(keel);
            java.util.function.UnaryOperator<Vec3> as = v -> {
                double x = v.x() * kc - v.y() * ks, y = v.x() * ks + v.y() * kc;
                return new Vec3(x * c + v.z() * s, y, v.z() * c - x * s);
            };
            Vec3 to = new Vec3(at[0], at[1] + (keel == 0 ? 0 : rig.flank(m) * scale), at[2]);
            List<OrientedBox> out = new ArrayList<>();
            for (OrientedBox b : look.mesh(RealParts.PARTS, rig, pose, m, 0, new FaceInput(0, 0, 1234, false, false)).boxes())
                out.add(new OrientedBox(as.apply(b.center().scale(scale)).add(to), as.apply(b.ax()), as.apply(b.ay()), as.apply(b.az()), b.hx() * scale, b.hy() * scale, b.hz() * scale, b.paint(), b.skin()));
            return out;
        }
    }

    /** One scene with one player in it, at a second. */
    record Frame(List<OrientedBox> player, List<OrientedBox> others, CreatureLook playerLook, CreatureLook apexLook, View view) {}

    static Frame frame(Genome apex, String body, boolean friend, Genome player, double high, double t) {
        double size = 2;
        GrantBeats.Stage stage = new GrantBeats.Stage(0, 0, 0, 0, GrantBeats.grown(body, size));
        double[] lies = friend ? new double[3] : GrantBeats.lies(body), mark = GrantBeats.marks(1)[0], beside = GrantBeats.beside(body, friend);
        boolean done = t >= GrantBeats.LANDS;
        Actor a = new Actor(apex, body), p = new Actor(player, null);
        double[] by = stage.at(mark[0] + beside[0], 0, mark[1] + beside[1]);
        for (int i = 0; i < 6; i++) {
            if (friend) a.anim.staged(GrantPoses.apex(body, t));
            else if (done) a.anim.staged(GrantPoses.spirit(body, t));
            else a.anim.dies(GrantPoses.fallen(body), true);
            a.tick();
            p.anim.staged(GrantPoses.player(body, friend, t));
            p.tick();
        }
        List<OrientedBox> others = new ArrayList<>(done ? a.at(by, stage.yaw() + beside[2], friend ? size : size * 1.2) : a.at(stage.at(lies[0], 0, lies[1]), stage.yaw() + lies[2], size));
        if (done) for (int i = 0; i < GrantFx.foes(body, friend); i++) {
            double[] f = GrantFx.foe(body, i, t);
            Actor foe = new Actor(player, null);
            foe.anim.staged(GrantPoses.thrown(f[4]));
            foe.tick();
            others.addAll(foe.at(stage.at(mark[0] + f[0], f[1], mark[1] + f[2]), stage.yaw() + f[3], 1));
        }
        double yaw = done ? stage.yaw() + beside[3] : stage.facing(mark, new double[]{0, 0});
        double scale = high / (BodyFit.of(player, RealParts.PARTS).height() / BodyFit.of(player, RealParts.PARTS).scale());
        return new Frame(p.at(stage.at(mark[0], 0, mark[1]), yaw, scale), others, p.look, a.look, GrantBeats.view(stage, friend, mark, 1, t, 0));
    }

    private static LookPreview.Cam cam(View v, int ox, int oy, int w, int h) {
        double y = Math.toRadians(v.yaw()), p = Math.toRadians(v.pitch());
        Vec3 dir = new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)), right = dir.cross(Vec3.UP).normalize();
        return new LookPreview.Cam(new Vec3(v.x(), v.y(), v.z()), right, right.cross(dir).normalize(), dir, h / 2.0 / Math.tan(Math.toRadians(v.fov() / 2)), ox, oy, w, h);
    }

    /** How much of the player can't be seen for something in front of it, 0 to 1; out of the picture counts too. */
    static double hidden(Frame f) {
        int w = 256, h = 144;
        LookPreview one = new LookPreview(w, h), all = new LookPreview(w, h), wide = new LookPreview(3 * w, 3 * h);
        LookPreview.Cam c = cam(f.view, 0, 0, w, h);
        one.clear(0, 0, c);
        all.clear(0, 0, c);
        LookPreview.Cam out = new LookPreview.Cam(c.eye(), c.right(), c.up(), c.fwd(), c.focal(), 0, 0, 3 * w, 3 * h);
        wide.clear(0, 0, out);
        for (OrientedBox b : f.player) {
            one.box(c, b, f.playerLook.atlas(), 0xFFFFFF, false);
            wide.box(out, b, f.playerLook.atlas(), 0xFFFFFF, false);
        }
        for (OrientedBox b : f.others) all.box(c, b, f.apexLook.atlas(), 0xFFFFFF, false);
        int seen = 0, whole = 0;
        for (int i = 0; i < w * h; i++) if (one.depth[i] < Float.MAX_VALUE && one.depth[i] < all.depth[i]) seen++;
        for (float d : wide.depth) if (d < Float.MAX_VALUE) whole++;
        return whole == 0 ? 1 : 1 - (double) seen / whole;
    }

    /** The furthest any corner of a beaten apex moves from one frame to the next while it lies there, 120 frames a second, in blocks. */
    static double shakes(Genome g, String body) {
        Actor a = new Actor(g, body);
        List<OrientedBox> was = null;
        double most = 0;
        for (int tick = -6; tick < (int) (GrantBeats.LANDS * 20); tick++) {
            a.anim.dies(GrantPoses.fallen(body), true);
            a.tick();
            for (int sub = 0; sub < 6; sub++) {
                List<OrientedBox> now = a.at(new double[3], 0, 2, sub / 6f);
                if (was != null && tick >= 0) for (int i = 0; i < now.size(); i++) for (int k = 0; k < 8; k += 7) most = Math.max(most, now.get(i).corner(k).sub(was.get(i).corner(k)).length());
                was = now;
            }
        }
        return most;
    }

    /** How a fallen apex lies: the share of its bulk that is under the ground, and how far above it its lowest point is, in blocks. */
    static double[] lies(Genome g, String body) {
        Actor a = new Actor(g, body);
        for (int i = 0; i < 8; i++) {
            a.anim.dies(DeathMotion.ticks(body, true), true);
            a.tick();
        }
        double under = 0, all = 0, low = 9;
        for (OrientedBox b : a.at(new double[3], 0, 2)) {
            double bulk = b.hx() * b.hy() * b.hz(), n = 0;
            for (int k = 0; k < 8; k++) low = Math.min(low, b.corner(k).y());
            for (int i = 0; i < 27; i++) {
                double u = (i % 3 - 1) * 0.67, v = (i / 3 % 3 - 1) * 0.67, q = (i / 9 - 1) * 0.67;
                if (b.center().y() + b.ax().y() * b.hx() * u + b.ay().y() * b.hy() * v + b.az().y() * b.hz() * q < 0) n++;
            }
            under += bulk * n / 27;
            all += bulk;
        }
        return new double[]{under / all, low};
    }

    public static void main(String[] args) throws IOException {
        Map<String, Genome> apexes = apexes();
        Genome player = LookPreview.starter(dev.primordia.core.genome.Paint.DEFAULT);
        List<String> rows = new ArrayList<>();
        for (var e : apexes.entrySet()) {
            double[] l = lies(e.getValue(), e.getKey());
            System.out.printf("%-10s under ground %.0f%%, lowest %.2f%n", e.getKey(), 100 * l[0], l[1]);
            for (boolean friend : new boolean[]{true, false}) {
                StringBuilder s = new StringBuilder(friend ? "   friend " : "   beaten ");
                for (double high : HEIGHTS) {
                    s.append(" | ").append(high).append(":");
                    for (double t : TIMES) s.append(String.format(" %3.0f", 100 * hidden(frame(e.getValue(), e.getKey(), friend, player, high, t))));
                }
                System.out.println(s);
            }
            if (args.length > 1 && (args[1].equals("all") || List.of(args).contains(e.getKey()))) rows.add(e.getKey());
        }
        if (args.length == 0 || rows.isEmpty()) return;
        boolean friends = List.of(args).contains("friend");
        double high = Double.parseDouble(System.getProperty("high", "1.4"));
        int w = 384, h = 216;
        LookPreview r = new LookPreview(w * TIMES.length, h * rows.size());
        for (int y = 0; y < rows.size(); y++) for (int x = 0; x < TIMES.length; x++) {
            Frame f = frame(apexes.get(rows.get(y)), rows.get(y), friends, player, high, TIMES[x]);
            LookPreview.Cam c = cam(f.view, x * w, y * h, w, h);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            for (int i = -14; i < 14; i++) for (int k = -14; k < 14; k++)
                r.quad(c, new Vec3[]{new Vec3(i, 0, k), new Vec3(i + 1, 0, k), new Vec3(i + 1, 0, k + 1), new Vec3(i, 0, k + 1)}, null, null, (i + k & 1) == 0 ? 0x6FA048 : 0x679843, 1, false);
            for (OrientedBox b : f.others) r.box(c, b, f.apexLook.atlas(), 0xB08060, false);
            for (OrientedBox b : f.player) r.box(c, b, f.playerLook.atlas(), 0x40C0FF, false);
        }
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        ImageIO.write(bi, "png", new File(args[0]));
    }
}
