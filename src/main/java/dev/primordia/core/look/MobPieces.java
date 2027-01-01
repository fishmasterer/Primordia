package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook.Frame;
import dev.primordia.core.look.CreatureLook.Hold;
import dev.primordia.core.look.CreatureLook.Mount;
import dev.primordia.core.part.PartTiers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The parts that Minecraft's own mobs are known by (tools/art/redesign/fine_mobs.py): how each stands on the hide wherever it is put, and how it
 * moves. Those that go round a body (a blaze's rods, a guardian's spikes) are one drawing set many times.
 */
final class MobPieces {
    private MobPieces() {}

    private static final String P = "primordia:";
    static final String WITHER = P + "wither_heads", BLAZE = P + "blaze_rods", MUSHROOMS = P + "mooshroom_caps", SPIKES = P + "guardian_spikes", PODS = P + "creeper_pods";
    private static final java.util.Set<String> ON_HIDE = java.util.Set.of(WITHER, BLAZE, MUSHROOMS, SPIKES, PODS);

    static boolean is(String id) { return ON_HIDE.contains(PartTiers.baseOf(id)) || BeastPieces.is(id); }

    private static String id(PartPlacement p) { return PartTiers.baseOf(p.partId()); }

    /** The hide at a place on the body or the head: +Y out of it, -Z ahead. {@code nth} tells the places of one part apart. */
    interface Hide { Frame at(double seg, double angle, int nth); }

    /** How its owner is: each 0..1, but {@code t} in seconds. */
    record Mood(double t, double threat, double moving, double rest, double cheer) {}

    private static final double PX = 1 / 16.0;

    /** {@code middle} is a frame inside the body at the part's place, its +Y up and +Z ahead; {@code fit} how big the body asks for it to be. */
    static List<Mount> draw(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Frame middle, Mood m, double fit, Vec3 stretch, long seed) {
        double off = (seed & 0xFFFF) / 65536.0;
        Vec3 size = stretch.scale(LocomotionLook.size(p.scale()) * fit);
        if (BeastPieces.is(p.partId())) return BeastPieces.draw(look, out, art, p, hide, middle, m, size, off);
        List<Mount> held = new ArrayList<>();
        switch (id(p)) {
            case BLAZE -> rods(look, out, art, p, hide, middle, m, size, off, held);
            case PODS -> pods(look, out, art, p, hide, m, size, off, held);
            case SPIKES -> spikes(look, out, art, p, hide, m, size, off, held);
            default -> {
                for (int k = 0; k < (p.mirror() ? 2 : 1); k++) {
                    double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg(), side = Math.sin(Math.toRadians(angle)) < -1e-6 ? -1 : 1;
                    Frame on = hide.at(p.seg(), angle, k), f;
                    var shape = k == 0 ? p.shape() : p.shape().mirrored();
                    Map<String, Vec3> pose = new HashMap<>();
                    held.add(new Mount(Hold.SURFACE, on, 1, 1, on.o()));
                    if (id(p).equals(WITHER)) {
                        double back = Math.toRadians(58) * side;
                        Vec3 y = on.y().scale(Math.cos(back)).sub(on.x().scale(Math.sin(back))), x = on.x().scale(Math.cos(back)).add(on.y().scale(Math.sin(back)));
                        f = new Frame(on.o(), x.scale(side), y, on.z());
                        head(pose, m, off + 0.37 * k);
                    } else { // toadstools grow up, whatever they grow on
                        Vec3 y = on.y().scale(0.45).add(Vec3.UP.scale(on.y().dot(Vec3.UP) < -0.5 ? 0 : 0.75)).normalize(), z = on.z().sub(y.scale(on.z().dot(y))).normalize();
                        f = new Frame(on.o(), y.cross(z).normalize().scale(side), y, z);
                        caps(pose, m, off + 0.2 * k);
                    }
                    look.pose(out, art, CreatureLook.turned(f, shape), pose, 0, 0, b -> true, size);
                }
            }
        }
        return held;
    }

    /** A head that looks about on its own, now up, now round, mutters, and lunges and snaps when its owner fights. */
    private static void head(Map<String, Vec3> pose, Mood m, double off) {
        double t = m.t, a = 2 * Math.PI * off, calm = 1 - 0.8 * m.rest;
        double yaw = calm * (22 * Math.sin(2 * Math.PI * 0.13 * t + a) + 9 * Math.sin(2 * Math.PI * 0.31 * t + 2 * a)) * (1 - m.threat), nod = calm * 7 * Math.sin(2 * Math.PI * 0.21 * t + a);
        double chew = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 0.19 * t + a)), 6) * Math.abs(Math.sin(2 * Math.PI * 2.2 * t)) * calm;
        pose.put("neck0", new Vec3(-22 * m.threat + 30 * m.rest, 0, 4 * Math.sin(2 * Math.PI * 0.25 * t + a)));
        pose.put("neck1", new Vec3(-20 * m.threat + 14 * m.rest, 0.4 * yaw, 0));
        pose.put("neck2", new Vec3(-10 * m.threat, 0.3 * yaw, 0));
        pose.put("neck3", new Vec3(8 * m.rest, 0.2 * yaw, 0));
        pose.put("skull", new Vec3(nod + 38 * m.threat - 34 * m.rest - 14 * m.cheer, 0.6 * yaw, 6 * Math.sin(2 * Math.PI * 0.17 * t + a) * calm));
        pose.put("jaw", new Vec3(-12 * chew - 30 * m.threat - 18 * m.cheer + 14 * m.rest, 0, 0));
    }

    /** Toadstools nod on their stems, each in its own time, and bounce with every step. */
    private static void caps(Map<String, Vec3> pose, Mood m, double off) {
        for (int i = 0; i < 3; i++) {
            double a = 2 * Math.PI * (off + 0.31 * i), slow = Math.sin(2 * Math.PI * 0.35 * m.t + a), quick = Math.sin(2 * Math.PI * 1.9 * m.t + a);
            double by = (3 + i) * ((1 - m.moving) * slow * (1 - 0.6 * m.rest) + 1.3 * m.moving * quick) + 9 * m.cheer * quick;
            pose.put("stem" + i, new Vec3(by, 0, 0.7 * by));
            pose.put("cap" + i, new Vec3(-0.6 * by, 0, 0.8 * by));
        }
    }

    /** Where the middle of each powder pod is in the drawing, front to back: they stand as far apart on the hide, however long the body is. */
    private static final double PODS_SIZE = 0.8;
    private static final double[] PODDED = {-11, -3.5, 5, 12.2};

    /** Powder pods nod on the hide, each in its own time. Roused, they swell and shake, light splits their seams, and their wicks burn. */
    private static void pods(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Mood m, Vec3 size, double off, List<Mount> held) {
        double go = Math.max(m.threat, 0.6 * m.cheer), fast = Math.sin(2 * Math.PI * 5 * m.t);
        boolean head = p.seg() >= CreatureLook.HEAD_SEG, burns = go > 0.12, lit = burns && fast > -0.5;
        double least = head ? CreatureLook.HEAD_SEG : 0.03, most = head ? 1 : CreatureLook.HEAD_SEG - 0.01, from = Math.max(least, p.seg() - 0.08), to = Math.min(most, p.seg() + 0.08);
        double apart = PODS_SIZE * PX * size.z() * (to - from) / Math.max(0.01, hide.at(from, p.angleDeg(), 8).o().distanceTo(hide.at(to, p.angleDeg(), 9).o()));
        for (int k = 0; k < (p.mirror() ? 2 : 1); k++) for (int i = 0; i < PODDED.length; i++) {
            double seg = Math.max(least, Math.min(most, p.seg() - apart * PODDED[i]));
            double angle = k == 0 ? p.angleDeg() : 360 - p.angleDeg();
            Frame row = hide.at(p.seg(), angle, 10 + k), f = hide.at(seg, angle, PODDED.length * k + i);
            if (i == 0) held.add(new Mount(Hold.SURFACE, row, 1, 1, row.o()));
            // They stand in one row that follows the hide up and down a little, and never down into a gap in it.
            double by = Math.max(-2.5, Math.min(3, f.o().sub(row.o()).dot(row.y()) / PX));
            f = new Frame(row.o().sub(row.z().scale(PODDED[i] * PODS_SIZE * PX * size.z())).add(row.y().scale(by * PX)), row.x(), row.y(), row.z());
            f = CreatureLook.turned(f, k == 0 ? p.shape() : p.shape().mirrored());
            double w = Math.sin(2 * Math.PI * (0.35 * m.t + off) + 1.7 * i), step = Math.sin(2 * Math.PI * 1.9 * m.t + 1.1 * i) * m.moving;
            double grow = PODS_SIZE + 0.02 * w * (1 - 0.5 * m.rest) + 0.24 * go;
            Map<String, Vec3> pose = Map.of("pod" + i, new Vec3(2.5 * w + 4 * step + 3 * go * fast, 0, 2 * w + 3 * step), "wick" + i, new Vec3(6 * w + 9 * step + 12 * m.rest, 0, 0));
            Frame at = new Frame(f.o().add(f.z().scale(PODDED[i] * PX * size.z() * grow)), f.x(), f.y(), f.z());
            String own = "" + i;
            look.pose(out, art, at, pose, 0, 0, b -> b.name().endsWith(own) && (lit || !b.name().startsWith("hot")) && (burns || !b.name().startsWith("ember")), size.scale(grow));
        }
    }

    /** Where a guardian's spikes stand: along the body from the part's place, and degrees round from it. */
    private static final double[][] RING = {{0.07, 0}, {0.07, 48}, {0.07, -48}, {0.07, 94}, {0.07, -94}, {-0.09, 24}, {-0.09, -24}, {-0.09, 72}, {-0.09, -72}};

    /** Spikes breathe in and out by turns, lie half drawn in while their owner runs or rests, and all shoot out at once in a fight. */
    private static void spikes(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Mood m, Vec3 size, double off, List<Mount> held) {
        for (int i = 0; i < RING.length; i++) {
            double wave = 0.5 + 0.5 * Math.sin(2 * Math.PI * (0.28 * m.t + off) - 0.9 * i);
            double out_ = Math.max(Math.max(m.threat * 1.25, m.cheer), (0.62 + 0.38 * wave) * (1 - 0.25 * m.moving) * (1 - 0.5 * m.rest));
            boolean head = p.seg() >= CreatureLook.HEAD_SEG;
            double seg = head ? Math.max(CreatureLook.HEAD_SEG, p.seg() + 0.4 * RING[i][0]) : Math.max(0.02, Math.min(CreatureLook.HEAD_SEG - 0.01, p.seg() + RING[i][0]));
            Frame f = hide.at(seg, p.angleDeg() + RING[i][1], i);
            if (i == 0) held.add(new Mount(Hold.SURFACE, f, 1, 1, f.o()));
            f = CreatureLook.turned(f, p.shape());
            double small = i < 5 ? 1 : 0.85;
            look.pose(out, art, f, Map.of(), 0, 0, b -> b.name().equals("collar"), size.scale(small));
            look.pose(out, art, f, Map.of("spike", new Vec3(-14, 0, 0)), 0, 0, b -> b.name().equals("spike"), new Vec3(size.x() * small, size.y() * small * out_, size.z() * small));
        }
    }

    private static final int RODS = 14;

    /** Rods hang in a crown round the body, points outward, and turn about it; they rise and fall by turns, and spin faster and stand further out in a fight. */
    private static void rods(CreatureLook look, List<OrientedBox> out, PartArt art, PartPlacement p, Hide hide, Frame middle, Mood m, Vec3 size, double off, List<Mount> held) {
        double wide = 0;
        for (int i = 0; i < 5; i++) wide = Math.max(wide, hide.at(p.seg(), -90 + 45 * i, i).o().distanceTo(middle.o()));
        Frame top = hide.at(p.seg(), 0, 2);
        held.add(new Mount(Hold.SURFACE, top, 1, 1, top.o()));
        Frame mid = CreatureLook.turned(middle, p.shape());
        for (int i = 0; i < RODS; i++) {
            boolean outer = i % 2 == 0;
            double a = 2 * Math.PI * ((double) i / RODS + (0.05 + 0.02 * m.moving) * m.t + off), bob = Math.sin(2 * Math.PI * (0.4 * m.t) + 2.4 * i);
            Vec3 y = mid.y().scale(Math.cos(a)).add(mid.x().scale(Math.sin(a)));
            double low = Math.max(0.3, Math.min(1, 1.15 + 0.85 * Math.cos(a))); // they burn low as they pass between the legs
            double far = wide * (0.8 + 0.2 * low) + PX * size.y() * low * (6 + (outer ? 3.5 : 0) + 1.2 * bob * (1 - 0.6 * m.rest) + 4 * m.threat - 2 * m.rest);
            Vec3 o = mid.o().add(y.scale(far)).add(mid.z().scale(PX * (outer ? -2 : 1.5)));
            look.pose(out, art, new Frame(o, y.cross(mid.z()).normalize(), y, mid.z()), Map.of("rod", new Vec3(outer ? 26 : 8, 0, 0)), 0, 0, b -> true, size.scale(low * (outer ? 1.15 : 0.9)));
        }
    }

    /** Tail ends: an abdomen that pumps and curls its sting under to strike, and a brush whose curve runs down it a beat behind the tail. */
    static void tail(Map<String, Vec3> pose, String id, double t, double moving, double wags, double calm, double attack, double cycle) {
        if (id.equals(P + "bee_stinger")) {
            double pump = 3 * Math.sin(2 * Math.PI * 0.8 * t) * calm, hit = Math.sin(Math.PI * Math.min(1, Math.max(0, attack)));
            pose.put("sting0", new Vec3(pump - 16 * hit, 0, 0));
            pose.put("sting1", new Vec3(-pump - 20 * hit, 0, 0));
            pose.put("sting2", new Vec3(1.5 * pump - 18 * hit, 0, 0));
        } else if (id.equals(P + "fox_brush")) {
            for (int i = 0; i < 5; i++) {
                double idle = Math.sin(2 * Math.PI * 0.3 * t - 0.7 * i), run = Math.sin(2 * Math.PI * cycle - 1.3 - 0.8 * i), wag = Math.sin(2 * Math.PI * 1.1 * t - 0.8 * i);
                pose.put("brush" + i, new Vec3((i < 2 ? 7 : -5) * moving + 2 * idle * calm, 5 * idle * calm * (1 - moving) + 7 * run * moving + 12 * wag * wags, 0));
            }
        }
    }
}
