package dev.primordia.core.look;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The head pieces that are drawn upright (tools/art/redesign/fine_heads.py): cowl, casque, jowls, gills, and curled, goat and warden horns;
 * and the warden's glowing chest. Their models stand as the creature does, +X out to the side, +Y up and -Z toward the snout, wherever on the
 * head they are put; the one on the left is the mirror image of the one on the right. They sit on the skull and never on the shoulder
 * behind it, and are as big as the skull asks for: a longneck's is a quarter as wide as a hopper's.
 */
final class HeadPieces {
    private HeadPieces() {}

    private static final String P = "primordia:";
    static final String CHEST = P + "warden_chest";
    private static final Set<String> HEAD = Set.of(P + "head_cowl", P + "head_casque", P + "head_jowls", P + "gill_slits", P + "horns_ram",
            P + "horns_goat", P + "warden_horns", P + "axolotl_gills");

    /** The part without its tier. */
    private static String base(String id) {
        int n = id.length();
        return n > 2 && id.charAt(n - 2) == '_' && Character.isDigit(id.charAt(n - 1)) ? id.substring(0, n - 2) : id;
    }

    static boolean is(String id) { return HEAD.contains(base(id)); }

    /** Half the width, in blocks, of the skull they are drawn for. */
    private static final double SKULL = 4.6 / 24;

    /** How big a piece is on a skull this wide (half its width, in blocks): it grows with it, but by less. What hangs grows least, or it would drag on the ground. */
    static double fit(String id, double half) {
        return half <= 0 ? 1 : Math.max(0.62, Math.min(base(id).endsWith("jowls") ? 1.12 : 1.5, Math.pow(half / SKULL, 0.7)));
    }

    /** How alarmed a swing makes them, 0..1: up fast and down again before it is over, so that nothing snaps back when it ends. */
    static double alarm(double attack) { return Math.max(0, Math.min(1, 4 * Math.min(attack, 1 - attack))); }

    /** The biggest solid box of a head, or null. */
    static OrientedBox skull(List<OrientedBox> out, int from, int to) {
        double most = 0;
        OrientedBox best = null;
        for (int i = from; i < to; i++) {
            OrientedBox b = out.get(i);
            double v = b.hx() * b.hy() * b.hz();
            if (v > most) { most = v; best = b; }
        }
        return best;
    }

    /** How far from the middle of the skull the middle of a box may be, of the skull's own size, for it to be a part of it and not an ear, a horn or a topknot. */
    private static final double NEAR = 1.05;

    /** The boxes of a head that a piece may sit on. */
    static List<OrientedBox> seats(List<OrientedBox> out, int from, int to) {
        OrientedBox s = skull(out, from, to);
        if (s == null) return List.of();
        List<OrientedBox> on = new java.util.ArrayList<>();
        for (int i = from; i < to; i++) {
            Vec3 d = out.get(i).center().sub(s.center());
            if (Math.abs(d.dot(s.ax())) <= NEAR * s.hx() && Math.abs(d.dot(s.ay())) <= NEAR * s.hy() && Math.abs(d.dot(s.az())) <= NEAR * s.hz()) on.add(out.get(i));
        }
        return on;
    }

    /** Round which side of the head each was drawn to sit, degrees from its top: put elsewhere, a piece is turned by as much as it was moved. */
    static double home(String id) {
        return switch (base(id).substring(P.length())) {
            case "head_jowls" -> 115;
            case "gill_slits" -> 92;
            case "horns_ram" -> 80;
            case "horns_goat" -> 32;
            case "warden_horns" -> 62;
            case "axolotl_gills" -> 84;
            default -> 0;
        };
    }

    /**
     * How a piece stands at {@code at}, a frame of the hide whose +Y looks out of it: upright where it was drawn for, and turned with the
     * hide anywhere else, on the head or off it. {@code side} -1 is the mirror image, for the left.
     */
    static CreatureLook.Frame stand(CreatureLook.Frame at, String id, double side) {
        double back = Math.toRadians(home(id)) * side;
        Vec3 y = at.y().scale(Math.cos(back)).sub(at.x().scale(Math.sin(back))), x = at.x().scale(Math.cos(back)).add(at.y().scale(Math.sin(back)));
        return new CreatureLook.Frame(at.o(), x.scale(side), y, at.z());
    }

    /** Ram horns were once drawn lying down, and stood up by a roll of the placement itself: that much of it is taken off again. */
    static PartShape shape(PartPlacement p) {
        PartShape s = p.shape();
        return base(p.partId()).equals(P + "horns_ram") && s.roll() != 0 ? s.withRoll(s.roll() + 80) : s;
    }

    /** What moves them this frame: {@code threat} 0..1, {@code moving} 0..1, {@code rest} 0..1, {@code fly} 0..1. */
    static void move(Map<String, Vec3> pose, String id, double t, double threat, double moving, double rest, double fly, double cheer, long seed) {
        double off = (seed & 0xFFFF) / 65536.0 * 2 * Math.PI, calm = 1 - 0.7 * rest;
        switch (base(id).substring(P.length())) {
            case "head_cowl" -> { // spreads when it threatens, and swells a little with each breath
                double open = Math.max(threat, 0.7 * cheer), breath = Math.sin(2 * Math.PI * 0.25 * t + off);
                for (int s = 0; s < 2; s++) for (int k = 0; k < 4; k++)
                    put(pose, "hood" + k + (s == 0 ? "r" : "l"), new Vec3(0, (s == 0 ? 1 : -1) * ((k == 0 ? 26 : 4) * open + 1.5 * breath * calm - 10 * fly), 0));
            }
            case "head_jowls" -> { // heavy: they swing late, and shake with each step
                for (int k = 0; k < 1; k++) {
                    double lag = 0.6 * k, step = Math.sin(2 * Math.PI * 1.9 * t + off - lag), slow = Math.sin(2 * Math.PI * 0.4 * t + off - lag);
                    double by = 10 * moving * step + 3 * (1 - moving) * calm * slow + 16 * threat * Math.sin(2 * Math.PI * 3 * t - lag);
                    put(pose, "lobe" + k, new Vec3(by + 14 * fly, 0, 0.6 * by));
                    put(pose, "tip" + k, new Vec3(0.8 * by + 10 * fly, 0, 0.5 * by));
                }
            }
            case "gill_slits" -> { // open one after the other, quicker on the move
                for (int k = 0; k < 4; k++) {
                    double wave = Math.max(0, wave(0.45, 0.9, moving, t, off - 0.8 * k));
                    put(pose, "flap" + k, new Vec3(0, 20 * wave * calm + 14 * threat, 0));
                }
            }
            case "axolotl_gills" -> { // wave slowly, trail behind on the move, flick forward now and then
                double flick = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 0.17 * t + off)), 12) * calm;
                for (int k = 0; k < 3; k++) for (int j = 0; j < 3; j++) {
                    double w = wave(0.4, 0.8, moving, t, off - 0.7 * j - 0.9 * k);
                    put(pose, "gill" + k + "_" + j, new Vec3(0, (-6 - 4 * j) * w * calm + (j == 0 ? 16 * flick - 14 * moving - 26 * fly + 20 * threat : -5 * moving), 4 * w * calm));
                }
            }
            case "warden_horns" -> { // a shiver runs up them when they hear something
                double hear = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 0.23 * t + off)), 8) * calm, buzz = Math.sin(2 * Math.PI * 7 * t);
                double go = Math.max(hear, threat);
                put(pose, "ear0", new Vec3(3 * go * buzz + 8 * moving + 14 * fly - 10 * threat, 0, 10 * go + 1.5 * Math.sin(2 * Math.PI * 0.25 * t + off)));
                put(pose, "ear1", new Vec3(-4 * go * buzz, 0, 7 * go));
            }
            case "horns_ram", "horns_goat" -> put(pose, "horn0", new Vec3(-10 * threat - 8 * cheer * Math.abs(Math.sin(2 * Math.PI * 0.9 * t)), 0, 0));
            default -> { }
        }
    }

    /** One slow wave that goes over into a quicker one: a wave whose pace changed would race at every start and stop. */
    private static double wave(double slow, double quick, double moving, double t, double at) {
        return (1 - moving) * Math.sin(2 * Math.PI * slow * t + at) + moving * Math.sin(2 * Math.PI * quick * t + at);
    }

    private static void put(Map<String, Vec3> pose, String bone, Vec3 r) { pose.merge(bone, r, Vec3::add); }

    /** How much bigger than at rest the warden's heart is: two beats close together and a pause, quicker in a fight or on the move. */
    static double beat(double t, double moving, double threat, long seed) {
        double off = (seed & 0xFFFF) / 65536.0, go = Math.max(threat, 0.6 * moving);
        return 1 + 0.22 * ((1 - go) * thump(0.75 * t + off) + go * thump(1.6 * t + off));
    }

    private static double thump(double u) {
        u -= Math.floor(u);
        return Math.exp(-sq((u - 0.12) / 0.06)) + 0.7 * Math.exp(-sq((u - 0.36) / 0.06));
    }

    private static double sq(double v) { return v * v; }
}
