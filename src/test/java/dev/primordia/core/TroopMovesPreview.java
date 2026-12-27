package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Troops fighting (docs/troop-moves.md), drawn without the game but moved by its own code: {@code TroopMovesPreview sheet out.png yaw
 * species troop...} draws each troop's moves as a row of moments, and {@code film dir yaw columns species troop...} a frame for each
 * 1/30 second of all of them side by side. {@code blows out.png yaw species troop} has one troop make each of its
 * blows in turn. A species is {@code world:row:index}; a troop may have its own as {@code troop@world:row:index}, and {@code #n} after
 * it for the n-th of its kind, who has other ways.
 */
public final class TroopMovesPreview {
    private static final PartLookup PARTS = TroopParts.with(RealParts.PARTS);
    private static final dev.primordia.core.look.ArtLookup ART = RealParts.art();
    /** Ticks: a blow, a guard that takes one, a second blow, a shot if it has one or a run, a hit, a cheer, a fall. */
    static final int BLOW = 24, GUARD = 60, SECOND = 92, SHOT = 130, HIT = 172, CHEER = 188, FALL = 242, LENGTH = 270;
    private static final int WIND = 12, DRAW = 10;

    /** One troop and what it does. */
    static final class Actor {
        final Troop troop;
        final TroopLook.Look of;
        final CreatureRig rig;
        final CreatureLook look;
        final FightStyle.Kit kit;
        final RigAnimator anim = new RigAnimator();
        final double reach;
        int tick;
        int since;
        Phase phase = Phase.NONE;
        Kind kind = Kind.SNAP;
        int length;
        boolean script = true;

        Actor(Genome species, Troop t) {
            this(species, t, 1234);
        }

        Actor(Genome species, Troop t, long seed) {
            troop = t;
            of = TroopLook.of(species, t, RealParts.PARTS);
            rig = new CreatureRig(of.genome(), PARTS);
            look = CreatureLook.build(of.genome(), PARTS, rig, ART, of.body().of(0x3C6FB5));
            kit = FightStyle.of(t);
            anim.seed(seed);
            double front = 0;
            for (OrientedBox b : boxes(0, false)) if (b.center().x() * b.center().x() < 0.2) for (int k = 0; k < 8; k++) front = Math.max(front, b.corner(k).z());
            reach = front;
        }

        void say(Phase p, Kind k, int ticks) {
            if (p == phase && k == kind && ticks == length) return;
            phase = p;
            kind = k;
            length = ticks;
            since = tick;
        }

        void step() {
            tick++;
            int t = script ? tick : 0;
            boolean shoots = !kit.shots().isEmpty();
            if (t == BLOW || t == SECOND) say(Phase.TELL, Kind.SNAP, WIND);
            else if (t == BLOW + WIND || t == SECOND + WIND) say(Phase.STRIKE, Kind.SNAP, 4);
            else if (t == GUARD) say(Phase.GUARD, Kind.SNAP, 14);
            else if (t == GUARD + 12) say(Phase.GUARD, Kind.SNAP, 1);
            else if (shoots && t == SHOT) say(Phase.TELL, Kind.SPIT, DRAW);
            else if (shoots && t == SHOT + DRAW) say(Phase.STRIKE, Kind.SPIT, 4);
            else if (t == BLOW + WIND + 4 || t == SECOND + WIND + 4 || t == GUARD + 16 || t == SHOT + DRAW + 4) say(Phase.NONE, Kind.SNAP, 0);
            boolean runs = !shoots && t >= SHOT && t < SHOT + 30;
            double progress = length <= 0 || phase == Phase.STRIKE ? 1 : Math.min(1, (tick - since) / (double) length);
            anim.fights(kit, true, false, t >= FALL).tick(rig.plan(), of.genome().spineLength(), new RigAnimator.Move(0, runs ? 0.32 : 0, 0, true, 0, 1, false, false, false),
                    new RigAnimator.Cues(t >= HIT && t < HIT + 10 ? HIT + 10 - t : 0, dev.primordia.core.anim.Activity.NONE, false, t >= CHEER && t < FALL - 6, 1, false, false, true, new RigAnimator.Combat(kind, phase, progress, length)));
        }

        /** Its boxes at its true size, turned as it is. */
        List<OrientedBox> boxes(float pt, boolean marks) {
            CreatureRig.Motion m = tick == 0 ? new CreatureRig.Motion(0, 1, 0, 0) : anim.motion(pt);
            CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
            double s = of.body().size(), spin = Math.toRadians(CreatureRig.spin(m)), sin = Math.sin(spin), cos = Math.cos(spin);
            List<OrientedBox> out = new ArrayList<>(), all = new ArrayList<>(look.mesh(PARTS, rig, pose, m, 0, new FaceInput(0, 0, 1234, false, false)).boxes());
            if (marks) all.addAll(SquadMarks.boxes(SquadMarks.of(0x3C6FB5, false, troop), rig, pose));
            double keel = Math.toRadians(CreatureRig.keel(m)), ks = Math.sin(keel), kc = Math.cos(keel);
            java.util.function.UnaryOperator<Vec3> as = v -> turn(new Vec3(v.x() * kc + v.y() * ks, v.y() * kc - v.x() * ks, v.z()), sin, cos);
            Vec3 flank = new Vec3(0, rig.flank(m) * s, 0);
            for (OrientedBox b : all) out.add(new OrientedBox(as.apply(b.center().scale(s)).add(flank), as.apply(b.ax()), as.apply(b.ay()), as.apply(b.az()), b.hx() * s, b.hy() * s, b.hz() * s, b.paint(), b.skin()));
            return out;
        }

        String doing() {
            int t = tick;
            if (t >= BLOW && t < GUARD - 4 || t >= SECOND && t < SHOT - 6) return "strikes";
            if (t >= GUARD && t < GUARD + 18) return "guards";
            if (t >= SHOT && t < SHOT + 30) return !kit.shots().isEmpty() ? "shoots" : "charges";
            if (t >= HIT && t < CHEER) return "is hit";
            if (t >= CHEER && t < FALL) return "cheers";
            if (t >= FALL) return "falls";
            return "stands ready";
        }
    }

    private static Vec3 turn(Vec3 v, double sin, double cos) {
        return new Vec3(v.x() * cos + v.z() * sin, v.y(), v.z() * cos - v.x() * sin);
    }

    private static void draw(LookPreview r, Actor a, float pt, double yaw, double wide, int ox, int oy, int w, int h) {
        LookPreview.Cam o = LookPreview.Cam.orbit(new Vec3(0, 1.05, 0.35), yaw, 12, 60, ox, oy, w, h), c = new LookPreview.Cam(o.eye(), o.right(), o.up(), o.fwd(), w / wide * 60, ox, oy, w, h);
        r.clear(0x9CC7F0, 0xD7E8F7, c);
        for (int x = -4; x < 4; x++) for (int z = -4; z < 5; z++)
            r.quad(c, new Vec3[]{new Vec3(x, 0, z), new Vec3(x + 1, 0, z), new Vec3(x + 1, 0, z + 1), new Vec3(x, 0, z + 1)}, null, null, (x + z & 1) == 0 ? 0xD9C88C : 0xD2C084, 1, false);
        // A post as wide as a foe, where a foe would stand.
        double at = a.reach + 0.45, up = 0.55;
        r.box(c, new OrientedBox(new Vec3(0, up, at + 0.3), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.12, up, 0.12, OrientedBox.Paint.BASE), null, 0x7A5230, false);
        r.box(c, new OrientedBox(new Vec3(0, up * 1.2, at + 0.3), new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.35, 0.09, 0.09, OrientedBox.Paint.BASE), null, 0x8C6238, false);
        for (OrientedBox b : a.boxes(pt, true)) r.box(c, b, a.look.atlas(), 0x3C6FB5, false);
    }

    private static Genome species(String s) {
        String[] v = s.split(":");
        return RealParts.species(Long.parseLong(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]));
    }

    private static List<Actor> actors(String[] a, int from) {
        List<Actor> out = new ArrayList<>();
        for (int i = from + 1; i < a.length; i++) {
            String[] n = a[i].split("#"), t = n[0].split("@");
            out.add(new Actor(species(t.length > 1 ? t[1] : a[from]), Troop.byId(t[0]).orElseThrow(), n.length > 1 ? Long.parseLong(n[1]) : 1234));
        }
        return out;
    }

    private static BufferedImage image(LookPreview r) {
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        bi.setRGB(0, 0, r.w, r.h, r.rgb, 0, r.w);
        return bi;
    }

    private static Graphics2D pen(BufferedImage bi, int size) {
        Graphics2D g = bi.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        g.setColor(new Color(0x1B2A30));
        return g;
    }

    /** {@code blows out.png|dir yaw species troop}: one troop makes each blow it knows in turn, as rows of moments or as a film, with its name. */
    private static void blows(String[] a) throws Exception {
        boolean film = !a[1].endsWith(".png");
        double yaw = Double.parseDouble(a[2]);
        Actor one = actors(a, 3).get(0);
        List<String> all = RigAnimator.blows(one.kit, false);
        int turn = 40, w = film ? 960 : 230, h = film ? 720 : 200;
        int[] at = {8, 16, 18, 20, 22, 23, 25, 30};
        LookPreview sheet = film ? null : new LookPreview(w * at.length, h * all.size());
        if (film) new File(a[1]).mkdirs();
        one.script = false;
        for (int n = 0, f = 0; n < all.size(); n++) {
            one.anim.nextBlow(all.get(n), n % 2 == 0);
            String name = switch (all.get(n)) { // plainer words for whoever watches
                case "hammer" -> "Slam with its back turned";
                case "feint" -> "Headbutt";
                case "jab" -> "Backward thrust";
                case "overhead" -> "Overhead slam";
                case "comet" -> "Leaping whirl";
                case "stomp" -> "Front-foot stomp";
                case "back_kick" -> "Hind-leg kick";
                case "barge" -> "Shoulder barge";
                default -> Character.toUpperCase(all.get(n).charAt(0)) + all.get(n).substring(1).replace('_', ' ');
            };
            for (int t = 0; t < turn; t++) {
                if (t == 6) one.say(Phase.TELL, Kind.SNAP, 16);
                if (t == 22) one.say(Phase.STRIKE, Kind.SNAP, 4);
                if (t == 26) one.say(Phase.NONE, Kind.SNAP, 0);
                one.step();
                if (!film) for (int k = 0; k < at.length; k++) if (at[k] == t) draw(sheet, one, 1, yaw, 5.6, k * w, n * h, w, h);
                for (int sub = 0; film && sub < 3; sub++) { // 60 frames a second
                    LookPreview r = new LookPreview(w, h);
                    draw(r, one, (sub + 1) / 3f, yaw, 7, 0, 0, w, h);
                    BufferedImage bi = image(r);
                    Graphics2D g = pen(bi, 34);
                    g.drawString(name, 24, 50);
                    g.setFont(g.getFont().deriveFont(18f));
                    g.drawString((n + 1) + " of " + all.size() + (t >= 6 && t < 22 ? "  winding up" : t >= 22 && t < 26 ? "  LANDS" : ""), 26, 78);
                    ImageIO.write(bi, "png", new File(a[1], String.format("f%05d.png", f++)));
                }
            }
        }
        if (film) return;
        BufferedImage bi = image(sheet);
        Graphics2D g = pen(bi, 13);
        for (int n = 0; n < all.size(); n++) for (int k = 0; k < at.length; k++) g.drawString(k == 0 ? all.get(n) : at[k] == 22 ? "LANDS" : "", k * w + 5, n * h + 15);
        ImageIO.write(bi, "png", new File(a[1]));
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("sheet")) {
            int[] at = {20, BLOW + 4, BLOW + 8, BLOW + 10, BLOW + WIND, BLOW + WIND + 3, BLOW + WIND + 7, GUARD + 10, SHOT + 6, SHOT + DRAW, HIT + 2, CHEER + 14, CHEER + 24, FALL + 5, FALL + 14};
            List<Actor> all = actors(a, 3);
            int w = 210, h = 190;
            LookPreview r = new LookPreview(w * at.length, h * all.size());
            for (int row = 0; row < all.size(); row++) for (int k = 0; k < at.length; k++) {
                Actor one = all.get(row);
                while (one.tick < at[k]) one.step();
                draw(r, one, 1, Double.parseDouble(a[2]), 4.2, k * w, row * h, w, h);
            }
            BufferedImage bi = image(r);
            Graphics2D g = pen(bi, 12);
            String[] names = {"ready", "", "wound up", "", "LANDS", "", "back", "guard", "shot/charge", "", "hit", "cheer", "cheer", "falls", "fallen"};
            for (int row = 0; row < all.size(); row++) for (int k = 0; k < at.length; k++) g.drawString(k == 0 ? all.get(row).troop.id() : names[k], k * w + 5, row * h + 14);
            ImageIO.write(bi, "png", new File(a[1]));
            return;
        }
        if (a[0].equals("blows")) {
            blows(a);
            return;
        }
        int cols = Integer.parseInt(a[3]), w = Integer.getInteger("cell", 420), h = w * 9 / 10;
        List<Actor> all = actors(a, 4);
        new File(a[1]).mkdirs();
        int rows = (all.size() + cols - 1) / cols;
        for (int f = 0; f < LENGTH * 3 / 2; f++) {
            double t = f / 1.5;
            LookPreview r = new LookPreview(w * cols, h * rows);
            for (int i = 0; i < all.size(); i++) {
                Actor one = all.get(i);
                while (one.tick < (int) t + 1) one.step();
                draw(r, one, (float) (t - (int) t), Double.parseDouble(a[2]), 5.6, i % cols * w, i / cols * h, w, h);
            }
            BufferedImage bi = image(r);
            Graphics2D g = pen(bi, 18);
            for (int i = 0; i < all.size(); i++) {
                Actor one = all.get(i);
                String name = one.troop.id().replace('_', ' ');
                g.drawString(Character.toUpperCase(name.charAt(0)) + name.substring(1) + ": " + one.doing(), i % cols * w + 12, i / cols * h + 26);
            }
            ImageIO.write(bi, "png", new File(a[1], String.format("f%04d.png", f)));
        }
    }
}
