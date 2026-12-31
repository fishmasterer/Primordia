package dev.primordia.core;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Shove;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.battle.BoutSim;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.battle.Shows;
import dev.primordia.core.battle.Side;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.weapon.Design;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Bouts of the colosseum (docs/championships.md) drawn without the game, but fought by its own rules and moved by its own animator:
 * {@code BoutPreview out.mp4 seed tier each species species...} films so many a side of these species, {@code world:row:index} and
 * after an @ a troop or a weapon's design if it is one or wears one, each side taking turns to have one; {@code BoutPreview sides out.png species...} has each draw back to, strike from and guard the four sides.
 * {@code BoutPreview tribe out.mp4} films tribe bodies striking as they do in the open world now, and beside them with the colosseum's moves and weight.
 */
public final class BoutPreview {
    private static final int W = 1280, H = 720, SAND = 0xD9C48C, SAND_TOO = 0xD2BC82, OURS = 0x3C6FB5, THEIRS = 0xB5443C;
    private static final PartLookup PARTS = WeaponLook.with(TroopParts.with(RealParts.PARTS));
    private static final ArtLookup ART = WeaponLook.artWith(RealParts.art());
    /** Frames for each tick, and ticks at most. */
    private static final int SUB = 2, LONG = 900;

    /** One body, and what is drawn of it. */
    private static final class Actor {
        final Genome body;
        final CreatureRig rig;
        final CreatureLook look;
        final FightStyle.Kit kit;
        final RigAnimator anim = new RigAnimator();
        final double size, wide, deep;
        final Shows shows = new Shows();
        final Shove shove = new Shove();
        double x, z, yaw, px, pz, pyaw;
        int hurt, since;
        Shows.Move move = Shows.Move.NONE;

        final PartLookup parts;
        final dev.primordia.core.battle.Arms arms;

        /** @param with a troop's id, or a weapon's design, or "" */
        Actor(Genome g, String with, int tier, int seed, int colour) {
            Troop troop = Troop.byId(with).orElse(null);
            Design made = Design.parse(with).orElse(null);
            TroopLook.Look as = troop == null ? null : TroopLook.of(g, troop, RealParts.PARTS);
            if (made != null) g = WeaponLook.on(g, List.of(made), PARTS);
            parts = PARTS;
            body = as == null ? g : as.genome();
            g = body;
            rig = new CreatureRig(g, parts);
            look = as == null ? CreatureLook.build(g, parts, rig, ART) : CreatureLook.build(g, parts, rig, ART, as.body().of(colour));
            kit = troop == null ? FightStyle.of(g, tier, made == null ? null : made.family()) : FightStyle.of(troop);
            arms = dev.primordia.core.battle.Arms.of(kit);
            anim.seed(seed);
            size = BodyFit.of(g, rig).scale();
            double[] s = BodyFit.stands(g, rig);
            wide = Math.max(0.6, Math.min(3, s[0] * size));
            deep = Math.max(wide, Math.min(4, s[1] * size));
        }

        void step(int tick, boolean out) { step(tick, out, true); }

        /** @param styled whether it fights with the moves of its parts, or as any creature bites in the open world */
        void step(int tick, boolean out, boolean styled) {
            if (hurt > 0) hurt--;
            double turned = Math.IEEEremainder(yaw - pyaw, 2 * Math.PI), dx = x - px, dz = z - pz, sin = Math.sin(yaw), cos = Math.cos(yaw);
            double progress = move.ticks() <= 0 || move.phase() == Phase.STRIKE ? 1 : Math.min(1, (tick - since) / (double) move.ticks());
            shove.tick(out);
            anim.fights(styled ? kit : null, !out, false, out).tick(rig.plan(), body.spineLength(), new RigAnimator.Move((dz * sin - dx * cos) / size, (dx * sin + dz * cos) / size, 0, true, Math.toDegrees(turned), 1, false, false, false),
                    new RigAnimator.Cues(hurt, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true, new RigAnimator.Combat(Kind.SNAP, move.phase(), progress, move.ticks(), styled ? move.blow() : null, styled ? move.side() : null)));
        }

        List<OrientedBox> boxes(float pt) {
            CreatureRig.Motion m = anim.motion(pt);
            CreatureRig.Pose pose = rig.pose(m, CreatureRig.FLAT);
            double at = pyaw + Math.IEEEremainder(yaw - pyaw, 2 * Math.PI) * pt - Math.toRadians(CreatureRig.spin(m)), sin = Math.sin(at), cos = Math.cos(at);
            Vec3 to = new Vec3(px + (x - px) * pt + shove.x(pt), 0, pz + (z - pz) * pt + shove.z(pt));
            List<OrientedBox> out = new ArrayList<>();
            for (OrientedBox b : look.mesh(parts, rig, pose, m, 0, new FaceInput(0, 0, 1234, false, false)).boxes())
                out.add(new OrientedBox(turn(b.center().scale(size), sin, cos).add(to), turn(b.ax(), sin, cos), turn(b.ay(), sin, cos), turn(b.az(), sin, cos), b.hx() * size, b.hy() * size, b.hz() * size, b.paint(), b.skin()));
            return out;
        }
    }

    /** From the rig's own space, whose +x is the creature's right, to the ground's, where that is -x of one who looks along +z. */
    private static Vec3 turn(Vec3 v, double sin, double cos) {
        return new Vec3(-v.x() * cos + v.z() * sin, v.y(), v.z() * cos + v.x() * sin);
    }

    /** What follows the @ of a species: what it is armed with. */
    private static String with(String s) {
        return s.contains("@") ? s.substring(s.indexOf('@') + 1) : "";
    }

    private static Genome species(String s) {
        String[] v = s.split("@")[0].split(":");
        return RealParts.species(Long.parseLong(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]));
    }

    private static void floor(LookPreview r, LookPreview.Cam c, int half) {
        for (int x = -half; x < half; x++) for (int z = -half; z < half; z++)
            r.quad(c, new Vec3[]{new Vec3(x, 0, z), new Vec3(x + 1, 0, z), new Vec3(x + 1, 0, z + 1), new Vec3(x, 0, z + 1)}, null, null, (x + z & 1) == 0 ? SAND : SAND_TOO, 1, false);
    }

    /** A flat ring of its side's colour round its feet. */
    private static void ring(LookPreview r, LookPreview.Cam c, double x, double z, double wide, int colour) {
        for (int i = 0; i < 20; i++) {
            double a = i * Math.PI / 10, b = (i + 1) * Math.PI / 10, in = wide, out = wide + 0.08;
            r.quad(c, new Vec3[]{new Vec3(x + Math.cos(a) * in, 0.02, z + Math.sin(a) * in), new Vec3(x + Math.cos(b) * in, 0.02, z + Math.sin(b) * in), new Vec3(x + Math.cos(b) * out, 0.02, z + Math.sin(b) * out),
                    new Vec3(x + Math.cos(a) * out, 0.02, z + Math.sin(a) * out)}, null, null, colour, 1, false);
        }
    }

    private static LookPreview.Cam cam(Vec3 to, double yaw, double pitch, double across, int ox, int oy, int w, int h) {
        LookPreview.Cam o = LookPreview.Cam.orbit(to, yaw, pitch, 30, ox, oy, w, h);
        return new LookPreview.Cam(o.eye(), o.right(), o.up(), o.fwd(), w / across * 30, ox, oy, w, h);
    }

    private static BufferedImage image(LookPreview r) {
        BufferedImage bi = new BufferedImage(r.w, r.h, BufferedImage.TYPE_INT_RGB);
        System.arraycopy(r.rgb, 0, ((DataBufferInt) bi.getRaster().getDataBuffer()).getData(), 0, r.rgb.length);
        return bi;
    }

    private static Graphics2D pen(BufferedImage bi, int size) {
        Graphics2D g = bi.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        g.setColor(new Color(0x1B2A30));
        return g;
    }

    private static void sides(String[] a) throws Exception {
        int w = 170, h = 150, n = a.length - 2;
        LookPreview r = new LookPreview(w * 12, h * n);
        for (int row = 0; row < n; row++) for (Side s : Side.values()) for (int k = 0; k < 3; k++) {
            Actor one = new Actor(species(a[row + 2]), with(a[row + 2]), 5, 7 + row, OURS);
            one.move = k == 2 ? new Shows.Move(Phase.GUARD, 14, null, s) : new Shows.Move(Phase.TELL, 12, s == Side.HIGH ? BlowKind.HEAVY : BlowKind.QUICK, s);
            for (int t = 0; t < 8; t++) {
                Shows.Move m = one.move;
                one.move = Shows.Move.NONE;
                one.step(t, false);
                one.move = m;
            }
            one.since = 8;
            for (int t = 9; t <= (k == 0 ? 15 : 20); t++) one.step(t, false);
            LookPreview.Cam c = cam(new Vec3(0, one.deep * 0.33, 0), 155, 14, one.deep * 1.9, (s.ordinal() * 3 + k) * w, row * h, w, h);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            floor(r, c, 4);
            for (OrientedBox b : one.boxes(1)) r.box(c, b, one.look.atlas(), OURS, false);
        }
        BufferedImage bi = image(r);
        Graphics2D g = pen(bi, 13);
        for (int row = 0; row < n; row++) for (Side s : Side.values()) for (int k = 0; k < 3; k++) g.drawString(s + (k == 0 ? " drawn" : k == 1 ? " lands" : " guard"), (s.ordinal() * 3 + k) * w + 5, row * h + 15);
        javax.imageio.ImageIO.write(bi, "png", new java.io.File(a[1]));
    }

    private record Drawn(double x, double z, double wide, int side, List<OrientedBox> boxes, CreatureLook look) {}

    private static byte[] frame(LookPreview.Cam c, List<Drawn> all) {
        LookPreview r = new LookPreview(W, H);
        r.clear(0x9CC7F0, 0xD7E8F7, c);
        floor(r, c, 14);
        for (Drawn o : all) {
            ring(r, c, o.x, o.z, o.wide, o.side);
            for (OrientedBox b : o.boxes) r.box(c, b, o.look.atlas(), OURS, false);
        }
        byte[] out = new byte[W * H * 3];
        for (int i = 0; i < W * H; i++) {
            int v = r.rgb[i];
            out[i * 3] = (byte) (v >> 16);
            out[i * 3 + 1] = (byte) (v >> 8);
            out[i * 3 + 2] = (byte) v;
        }
        return out;
    }

    /** Kin with arms and without, each with a club, an axe and a spear in its hold, through two blows apiece: does the weapon go where the blow does? */
    private static void held(String out) throws Exception {
        int w = 190, h = 170, cols = 10;
        Genome[] who = {who(FightStyle.BLADE, 0), who(FightStyle.JAWS, 0)};
        dev.primordia.core.tribe.Weapon[] all = dev.primordia.core.tribe.Weapon.values();
        LookPreview r = new LookPreview(w * cols, h * who.length * all.length);
        for (int row = 0; row < who.length * all.length; row++) {
            Genome g = who[row / all.length];
            String tool = all[row % all.length].tool();
            Actor o = new Actor(g, "", 3, 21 + row, OURS);
            FightStyle.Kit kit = FightStyle.of(g, all[row % all.length]);
            int col = 0;
            for (int t = 0; t < 70 && col < cols; t++) {
                int at = t % 34 - 6;
                Phase ph = at < 0 ? Phase.NONE : at < 12 ? Phase.TELL : at < 16 ? Phase.STRIKE : at < 24 ? Phase.RECOVERY : Phase.NONE;
                o.anim.fights(kit, true, false, false).tick(o.rig.plan(), g.spineLength(), RigAnimator.Move.walking(0, 0, 0, true, 0),
                        new RigAnimator.Cues(0, dev.primordia.core.anim.Activity.NONE, false, false, 1, false, false, true, new RigAnimator.Combat(Kind.SNAP, ph, ph == Phase.TELL ? at / 12.0 : 1, 12)));
                if (at != -2 && at != 11 && at != 13 && at != 16 && at != 20) continue;
                CreatureRig.Motion m = o.anim.motion(1);
                CreatureRig.Pose pose = o.rig.pose(m, CreatureRig.FLAT);
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.6, 0.3), -118, 12, 4.6 * Math.max(1, g.spineLength() / 1.3), col++ * w, row * h, w, h);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                floor(r, c, 4);
                for (OrientedBox b : o.look.mesh(PARTS, o.rig, pose, m, 0, FaceInput.NONE).boxes()) r.box(c, b, o.look.atlas(), OURS, false);
                var hold = dev.primordia.core.anim.BodyMesher.holdPoint(g, PARTS, o.rig, pose, m, 0);
                KinLineUp.hold(r, c, tool, dev.primordia.core.look.ToolHold.of(g, PARTS, o.rig, o.look, tool).now(hold, pose, m), dev.primordia.core.look.KinWear.toolSize(g.maxRadius()));
            }
        }
        javax.imageio.ImageIO.write(image(r), "png", new java.io.File(out));
    }

    /** The first wild body that fights with this before anything else. */
    private static Genome who(FightStyle style, int skip) {
        for (long world = 3; world < 40; world++) for (int row = 0; row < WildSheet.BIOMES.length; row++) for (int i = 0; i < 3; i++) {
            Genome g = RealParts.species(world, row, i);
            if (FightStyle.of(g, 3, null).stance() == style && skip-- == 0) return g;
        }
        throw new IllegalStateException("no " + style);
    }

    private static void tribe(String out) throws Exception {
        FightStyle[] styles = {FightStyle.HORN, FightStyle.CLUB, FightStyle.JAWS};
        String[] names = {"Horns", "Tail club", "Jaws"};
        int fps = 20 * SUB, scene = 210, h = H / 2;
        Process ff = new ProcessBuilder("ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", W + "x" + H, "-r", "" + fps, "-i", "-", "-pix_fmt", "yuv420p", "-c:v", "libx264", "-crf", "20", "-preset", "veryfast", "-movflags", "+faststart", out).inheritIO().redirectInput(ProcessBuilder.Redirect.PIPE).start();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        java.util.ArrayDeque<java.util.concurrent.Future<byte[]>> frames = new java.util.ArrayDeque<>();
        try (OutputStream to = ff.getOutputStream()) {
            for (int n = 0; n < styles.length; n++) {
                Genome ours = who(styles[n], 0), theirs = who(styles[(n + 1) % styles.length], 2 + n);
                Actor[][] pair = new Actor[2][];
                double[][] push = new double[2][2];
                for (int k = 0; k < 2; k++) pair[k] = new Actor[] {new Actor(ours, "", 3, 11, OURS), new Actor(theirs, "", 3, 12, THEIRS)};
                double apart = Math.max(1.3, (pair[0][0].deep + pair[0][1].deep) / 2 * 1.1);
                for (Actor[] two : pair) for (int i = 0; i < 2; i++) {
                    two[i].x = two[i].px = (i * 2 - 1) * apart / 2;
                    two[i].yaw = two[i].pyaw = i == 0 ? Math.PI / 2 : -Math.PI / 2;
                }
                List<List<BlowKind>> kinds = List.of(List.copyOf(pair[0][0].kit.kinds()), List.copyOf(pair[0][1].kit.kinds()));
                double high = 0;
                for (Actor o : pair[0]) for (OrientedBox b : o.boxes(1)) high = Math.max(high, b.center().y() + 0.2);
                double across = Math.max(apart + pair[0][0].deep + pair[0][1].deep, high * 1.35 * W / h), tall = high * 0.55;
                String title = names[n];
                int began = 0, turn = -1;
                BlowKind blow = BlowKind.QUICK;
                Side side = Side.HIGH;
                for (int t = 1; t <= scene; t++) {
                    if (t >= 15 && (turn < 0 || t - began >= blow.wind + 26) && t < scene - 40) {
                        turn++;
                        began = t;
                        // Ours strikes twice for each blow of theirs.
                        List<BlowKind> of = kinds.get(turn % 3 == 2 ? 1 : 0);
                        blow = of.get((turn * 2 / 3) % of.size());
                        side = Side.values()[turn % 4];
                    }
                    int at = t - began, by = turn % 3 == 2 ? 1 : 0;
                    for (int k = 0; k < 2; k++) for (int i = 0; i < 2; i++) {
                        Actor o = pair[k][i];
                        o.px = o.x;
                        o.pyaw = o.yaw;
                        double home = (i * 2 - 1) * apart / 2;
                        o.x += push[k][i];
                        push[k][i] *= 0.55;
                        if (Math.abs(push[k][i]) < 0.03) o.x += Math.max(-0.06, Math.min(0.06, home - o.x)); // and walks up again
                        Shows.Move m = turn < 0 || i != by || at > blow.wind + 14 ? Shows.Move.NONE : at < blow.wind ? new Shows.Move(Phase.TELL, blow.wind, blow, side)
                                : at < blow.wind + 4 ? new Shows.Move(Phase.STRIKE, 4, blow, side) : new Shows.Move(Phase.RECOVERY, 10, null, null);
                        if (!m.equals(o.move)) {
                            o.move = m;
                            o.since = t;
                        }
                        if (turn >= 0 && at == blow.wind && i != by) {
                            o.hurt = 10;
                            push[k][i] = (i * 2 - 1) * 0.25;
                            if (k == 1) {
                                boolean heavy = blow == BlowKind.HEAVY || blow == BlowKind.SHOVE;
                                o.shove.kick(i * 2 - 1, 0, heavy ? 0.45 : 0.22, heavy ? 3 : 2);
                                o.anim.hold(heavy ? 3 : 2);
                                pair[k][by].anim.hold(heavy ? 3 : 2);
                            }
                        }
                    }
                    for (int k = 0; k < 2; k++) for (Actor o : pair[k]) o.step(t, false, k == 1);
                    for (int sub = 1; sub <= SUB; sub++) {
                        float pt = sub / (float) SUB;
                        List<List<Drawn>> halves = new ArrayList<>();
                        for (Actor[] two : pair) {
                            List<Drawn> all = new ArrayList<>();
                            for (int i = 0; i < 2; i++) all.add(new Drawn(two[i].px + (two[i].x - two[i].px) * pt, 0, two[i].wide * 0.6, i == 0 ? OURS : THEIRS, two[i].boxes(pt), two[i].look));
                            halves.add(all);
                        }
                        frames.add(pool.submit(() -> {
                            LookPreview r = new LookPreview(W, H);
                            for (int k = 0; k < 2; k++) {
                                LookPreview.Cam c = cam(new Vec3(0, tall, 0), 192, 10, across, 0, k * h, W, h);
                                r.clear(0x9CC7F0, 0xD7E8F7, c);
                                floor(r, c, 16);
                                for (Drawn o : halves.get(k)) {
                                    ring(r, c, o.x, o.z, o.wide, o.side);
                                    for (OrientedBox b : o.boxes) r.box(c, b, o.look.atlas(), OURS, false);
                                }
                            }
                            BufferedImage bi = image(r);
                            Graphics2D g = pen(bi, 34);
                            g.drawString(title + ": now", 24, 50);
                            g.drawString(title + ": new", 24, h + 50);
                            g.fillRect(0, h - 2, W, 4);
                            byte[] px = new byte[W * H * 3];
                            for (int i = 0; i < W * H; i++) {
                                int v = bi.getRGB(i % W, i / W);
                                px[i * 3] = (byte) (v >> 16);
                                px[i * 3 + 1] = (byte) (v >> 8);
                                px[i * 3 + 2] = (byte) v;
                            }
                            return px;
                        }));
                    }
                    while (frames.size() > 24) to.write(frames.poll().get());
                }
            }
            while (!frames.isEmpty()) to.write(frames.poll().get());
        }
        pool.shutdown();
        ff.waitFor();
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("held")) {
            held(a[1]);
            return;
        }
        if (a[0].equals("tribe")) {
            tribe(a[1]);
            return;
        }
        if (a[0].equals("sides")) {
            sides(a);
            return;
        }
        long seed = Long.parseLong(a[1]);
        int tier = Integer.parseInt(a[2]), each = Integer.parseInt(a[3]);
        BoutSim sim = new BoutSim(each == 1 ? 6 : 10, seed);
        List<Actor> actors = new ArrayList<>();
        for (int i = 0; i < each * 2; i++) {
            Actor o = new Actor(species(a[4 + i % (a.length - 4)]), with(a[4 + i % (a.length - 4)]), tier, 100 + i, i % 2 == 0 ? OURS : THEIRS);
            actors.add(o);
            double row = i / 2 - (each - 1) / 2.0;
            Fighter f = sim.add(i % 2, tier, new Battle.Body(120, 4, 0.14, Math.max(1.4, o.wide / 2 + 0.9), o.wide, o.deep), o.kit.kinds(), o.arms, (i % 2 * 2 - 1) * (each == 1 ? 4.5 : 6), row * 3);
            o.x = o.px = f.x;
            o.z = o.pz = f.z;
            o.yaw = o.pyaw = Math.atan2(f.faceX, f.faceZ);
        }
        Process ff = new ProcessBuilder("ffmpeg", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", W + "x" + H, "-r", "" + 20 * SUB, "-i", "-", "-pix_fmt", "yuv420p", "-c:v", "libx264", "-crf", "20", "-preset", "veryfast", "-movflags", "+faststart", a[0]).inheritIO().redirectInput(ProcessBuilder.Redirect.PIPE).start();
        double cx = 0, cz = 0, across = each == 1 ? 8 : 15;
        int after = 0;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        java.util.ArrayDeque<java.util.concurrent.Future<byte[]>> frames = new java.util.ArrayDeque<>();
        try (OutputStream to = ff.getOutputStream()) {
            for (int t = 1; t <= LONG && after < 30; t++) {
                if (sim.over()) after++;
                else sim.tick();
                int now = sim.bout.now();
                double mx = 0, mz = 0;
                int up = 0;
                for (int i = 0; i < actors.size(); i++) {
                    Actor o = actors.get(i);
                    Fighter f = sim.bout.fighters().get(i);
                    o.px = o.x;
                    o.pz = o.z;
                    o.pyaw = o.yaw;
                    if (f.up()) {
                        o.x = f.x;
                        o.z = f.z;
                        o.yaw = Math.atan2(f.faceX, f.faceZ);
                        mx += f.x;
                        mz += f.z;
                        up++;
                    }
                    if (sim.turned(f)) o.shows.jolted(now);
                    if (sim.hit(f)) o.hurt = 10;
                    Shows.Move m = o.shows.of(f, now);
                    if (m != o.move) {
                        o.move = m;
                        o.since = t;
                    }
                }
                for (BoutSim.Hit h : sim.hits()) {
                    double l = Math.max(1e-6, Math.hypot(h.to().x - h.by().x, h.to().z - h.by().z)), wx = (h.to().x - h.by().x) / l, wz = (h.to().z - h.by().z) / l;
                    Actor by = actors.get(h.by().id), on = actors.get(h.to().id);
                    if (h.impact().hold() > 0) by.anim.hold(h.impact().hold());
                    if (h.impact().kind() == dev.primordia.core.battle.Impact.Kind.GUARDED) {
                        by.shove.kick(-wx, -wz, h.impact().shove(), h.impact().hold());
                        by.anim.reel();
                    } else on.shove.kick(wx, wz, h.impact().shove(), h.impact().hold());
                    if (h.impact().hold() > 0) on.anim.hold(h.impact().hold());
                }
                for (int i = 0; i < actors.size(); i++) actors.get(i).step(t, !sim.bout.fighters().get(i).up());
                double far = 0;
                for (Fighter f : sim.bout.fighters()) if (f.up() && up > 0) far = Math.max(far, Math.hypot(f.x - mx / up, f.z - mz / up));
                across += (Math.max(each == 1 ? 8 : 11, far * 2.2 + 6) - across) * 0.03;
                if (up > 0) {
                    cx += (mx / up - cx) * 0.06;
                    cz += (mz / up - cz) * 0.06;
                }
                LookPreview.Cam c = cam(new Vec3(cx, 0.8, cz), 15 + t * 0.06, each == 1 ? 9 : 20, across, 0, 0, W, H);
                for (int sub = 1; sub <= SUB; sub++) {
                    float pt = sub / (float) SUB;
                    List<Drawn> all = new ArrayList<>();
                    for (int i = 0; i < actors.size(); i++) {
                        Actor o = actors.get(i);
                        all.add(new Drawn(o.px + (o.x - o.px) * pt, o.pz + (o.z - o.pz) * pt, o.wide * 0.6, i % 2 == 0 ? OURS : THEIRS, o.boxes(pt), o.look));
                    }
                    frames.add(pool.submit(() -> frame(c, all)));
                }
                while (frames.size() > 24) to.write(frames.poll().get());
            }
            while (!frames.isEmpty()) to.write(frames.poll().get());
        }
        pool.shutdown();
        ff.waitFor();
    }
}
