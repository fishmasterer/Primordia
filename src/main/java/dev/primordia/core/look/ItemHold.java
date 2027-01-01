package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Vec3;

/**
 * How a body holds each kind of Minecraft's things (docs/holding.md): which point of the item is in the grip, which way up it is and how big.
 * A tool stands in a fist and lies across the jaws; a bucket hangs from its handle; a block is carried under the paw. No game classes.
 */
public final class ItemHold {
    private ItemHold() {}

    /** What an item is to the hand that takes it. */
    public enum Kind {
        /** On a handle that goes up to the right of its picture: tools, swords, sticks. */
        TOOL,
        /** The same with its picture the other way round: a fishing rod. */
        ROD,
        /** Upright in its picture, with a stem: torches, flowers, saplings. */
        STEM,
        /** Small and flat: food, gems, books. */
        SMALL,
        /** Hangs from a handle at its top: buckets, lanterns. */
        HANGS,
        /** A solid block. */
        BLOCK,
        BOW, CROSSBOW, SHIELD, TRIDENT
    }

    /**
     * Where an item is in the rig's space: its model's axes, and the point of it, in its model's sixteenths, that is at {@code at}.
     *
     * @param size of 16 of its sixteenths, in blocks
     */
    public record Put(Vec3 at, Vec3 x, Vec3 y, Vec3 z, Vec3 grip, double size) {
        /** Where a point of the model is. */
        public Vec3 point(double a, double b, double c) {
            double k = size / 16;
            return at.add(x.scale((a - grip.x()) * k)).add(y.scale((b - grip.y()) * k)).add(z.scale((c - grip.z()) * k));
        }
    }

    /** How far a tool that floats tips over in a blow, radians: it leans ahead to begin with. */
    private static final double LEVEL = 0.9;

    private static final double HALF = Math.sqrt(0.5);

    /** How big a thing is made for a body of this thickness. */
    static double size(Kind k, double radius) {
        double by = KinWear.toolSize(radius);
        return by * switch (k) {
            case TOOL, ROD, BOW, CROSSBOW, TRIDENT -> 0.85;
            case STEM -> 1;
            case SHIELD -> 0.7;
            case SMALL, HANGS -> 0.55;
            case BLOCK -> 0.42;
        };
    }

    /**
     * @param s      where it is held
     * @param where  what holds it
     * @param tipped how far over ahead a tool is tipped by the blow or the work it does, radians
     * @param raised how far a shield is brought before the body, or a bow is aimed, 0 to 1
     */
    public static Put of(Kind k, Grasp.Spot s, Where where, double radius, double tipped, double raised) {
        double size = size(k, radius);
        Put p = switch (where) {
            case HAND -> s.tips() && pinched(k) ? tips(k, s, size) : s.floats() ? afloat(k, hand(k, s, size, raised), s) : hand(k, s, size, raised);
            case JAWS -> jaws(k, s, size);
            case FLANK -> flank(k, s, size, raised);
        };
        if (tipped == 0 || where == Where.FLANK || where == Where.HAND && k == Kind.SMALL && s.haft().length() < 0.5 || k == Kind.BLOCK || k == Kind.SHIELD) return p;
        if (where == Where.JAWS) { // it lies crosswise: a blow swings its head round to the front
            if (k == Kind.SMALL) return new Put(p.at.add(Vec3.UP.scale(Math.max(0, tipped) * size)), p.x, p.y, p.z, p.grip, p.size); // tossed up, and caught
            double by = -0.9 * Math.max(-0.5, Math.min(1.3, tipped));
            Vec3 up = s.palm().scale(-1);
            return new Put(p.at, BodyMesher.rotate(p.x, up, by), BodyMesher.rotate(p.y, up, by), BodyMesher.rotate(p.z, up, by), p.grip, p.size);
        }
        if (s.haft().length() > 0.5) { // it turns with the wrist
            Vec3 axis = s.haft().cross(s.along()).normalize();
            return new Put(p.at, BodyMesher.rotate(p.x, axis, tipped), BodyMesher.rotate(p.y, axis, tipped), BodyMesher.rotate(p.z, axis, tipped), p.grip, p.size);
        }
        if (s.floats()) tipped = Math.min(tipped, LEVEL); // with no hand on it, it comes down level and not into the ground
        Vec3 flat = s.along().flatDir(), right = Vec3.UP.cross(flat.length() < 1e-3 ? new Vec3(0, 0, 1) : flat).normalize();
        return new Put(p.at, BodyMesher.rotate(p.x, right, tipped), BodyMesher.rotate(p.y, right, tipped), BodyMesher.rotate(p.z, right, tipped), p.grip, p.size);
    }

    /**
     * Where a body has something of this kind. The main hand is its right one, or its jaws; the other is its left one, or its flank.
     * A shield is slung at the flank of a body without arms, whichever hand it is in.
     */
    public static Put held(Kind k, Grasp g, boolean other, double radius, double tipped, double raised) {
        Grasp.Spot hand = other ? g.left() : g.right();
        if (hand != null) return of(k, hand, Where.HAND, radius, tipped, raised);
        return other || k == Kind.SHIELD ? of(k, g.flank(), Where.FLANK, radius, 0, raised) : of(k, g.jaws(), Where.JAWS, radius, tipped, raised);
    }

    public enum Where { HAND, JAWS, FLANK }

    /** An item whose handle goes to {@code up} and whose edge faces {@code ahead}, by how its picture is drawn. */
    private static Put stood(Kind k, Vec3 at, Vec3 up, Vec3 ahead, double size) {
        Vec3 u = up.normalize(), e = ahead.sub(u.scale(ahead.dot(u)));
        e = e.length() < 1e-3 ? u.upAcross() : e.normalize();
        return switch (k) {
            case TOOL -> new Put(at, u.sub(e).scale(HALF), u.add(e).scale(HALF), u.cross(e).normalize(), new Vec3(4.5, 4.5, 8), size);
            case ROD -> new Put(at, u.add(e).scale(HALF), u.sub(e).scale(HALF), e.cross(u).normalize(), new Vec3(4, 4, 8), size);
            case BOW -> new Put(at, u.sub(e).scale(HALF), u.add(e).scale(HALF), u.cross(e).normalize(), new Vec3(5, 11, 8), size);
            case CROSSBOW -> { // it lies flat: its arms are across, and it shoots along the edge
                yield new Put(at, u.sub(e).scale(HALF), u.add(e).scale(HALF), u.cross(e).normalize(), new Vec3(10.5, 5.5, 8), size);
            }
            case TRIDENT -> new Put(at, e, u, e.cross(u).normalize(), new Vec3(0, -15, 0), size);
            default -> new Put(at, e, u, e.cross(u).normalize(), new Vec3(8, 1.5, 8), size);
        };
    }

    /** The way of a handle: as the fist has it, leaning a little ahead; or {@code plain}, for a hand that isn't drawn closed round it. */
    private static Vec3 round(Grasp.Spot s, Vec3 plain, double lean) {
        double k = s.haft().length();
        return k < 1e-3 ? plain : plain.normalize().scale(1 - k).add(s.haft()).add(s.along().scale(lean * k));
    }

    /** How a hand closes on it ({@link dev.primordia.core.anim.FightPose.Ch#HAFT}): 1 a fist round it, thumb up; -1 palm down, as on a bucket's handle; 0 for neither. */
    public static int haft(Kind k) {
        return switch (k) {
            case TOOL, ROD, STEM, SMALL, BOW, TRIDENT -> 1;
            case HANGS -> -1;
            case CROSSBOW, SHIELD, BLOCK -> 0;
        };
    }

    /** Whether a pincer has it between its tips; what has a handle, or is aimed, it takes in its fist. */
    public static boolean pinched(Kind k) { return k == Kind.SMALL || k == Kind.BLOCK || k == Kind.HANGS; }

    /** Out ahead of the two tips of a pincer, which have it by its near edge. */
    private static Put tips(Kind k, Grasp.Spot s, double size) {
        Vec3 up = s.palm().scale(-1);
        return switch (k) {
            case BLOCK -> new Put(s.at(), up.cross(s.along()).normalize(), up, s.along(), new Vec3(8, 8, 1.5), size);
            case HANGS -> hand(k, s, size, 0);
            default -> new Put(s.at(), s.along(), up, s.along().cross(up).normalize(), new Vec3(3, 8, 8), size);
        };
    }

    private static Put hand(Kind k, Grasp.Spot s, double size, double raised) {
        Vec3 ahead = s.along().flatDir(), out = s.out().sub(Vec3.UP.scale(s.out().y()));
        if (ahead.length() < 1e-3) ahead = new Vec3(0, 0, 1);
        out = out.length() < 1e-3 ? s.out() : out.normalize();
        double px = size / 16;
        return switch (k) {
            case TOOL, ROD, TRIDENT -> stood(k, s.at(), round(s, out.scale(0.3).add(Vec3.UP.scale(0.85)).add(ahead.scale(0.45)), 0.2), s.haft().length() > 0.5 ? s.along() : ahead, size);
            case STEM -> stood(k, s.at(), round(s, out.scale(0.2).add(Vec3.UP).add(ahead.scale(0.2)), 0), ahead, size);
            case BOW -> stood(k, s.at(), round(s, Vec3.UP.add(out.scale(0.35 * (1 - raised))).add(ahead.scale(0.25 * (1 - raised))), 0), ahead, size);
            case CROSSBOW -> stood(k, s.at(), out, ahead, size);
            case SMALL -> { // its lower end in the fist and the rest out past the thumb; or before the fingers of a hand that isn't drawn closed
                double k1 = s.haft().length();
                Vec3 up = round(s, Vec3.UP, 0.1).normalize(), to = ahead.sub(up.scale(ahead.dot(up))).normalize();
                yield new Put(s.at().add(s.along().scale(0.8 * s.room() * (1 - k1))), to, up, to.cross(up).normalize(), new Vec3(6 + 2 * k1, 4 - 1.5 * k1, 8), size);
            }
            case HANGS -> { // its handle goes the way the fingers close round
                Vec3 across = s.haft().length() > 0.5 ? out : ahead;
                yield new Put(s.at(), across, Vec3.UP, across.cross(Vec3.UP).normalize(), new Vec3(8, 14.5, 8), size);
            }
            case BLOCK -> new Put(s.at().add(s.along().scale(0.5 * s.room())), out, Vec3.UP, out.cross(Vec3.UP).normalize(), new Vec3(8, 16, 8), size);
            case SHIELD -> { // on the outside of the forearm, and turned ahead to block
                Vec3 face = out.scale(1 - raised).add(ahead.scale(0.25 + raised)).normalize();
                yield new Put(s.at().add(face.scale(2 * px)), Vec3.UP.cross(face).normalize(), Vec3.UP, face, new Vec3(0, 0, -1), size);
            }
        };
    }

    /** The same with its middle in the air before the palm, as far off as it takes to clear the hand whichever way up it is. */
    private static Put afloat(Kind k, Put p, Grasp.Spot s) {
        double[][] ends = switch (k) {
            case TOOL, ROD -> new double[][]{{2, 14}, {2, 14}, {7.5, 8.5}};
            case BLOCK -> new double[][]{{0, 16}, {0, 16}, {0, 16}};
            case SHIELD -> new double[][]{{-6, 6}, {-11, 11}, {-4, 2}};
            case TRIDENT -> new double[][]{{-2, 2}, {-27, 4}, {-0.5, 0.5}};
            case STEM, SMALL, HANGS, BOW, CROSSBOW -> new double[][]{{3, 13}, {1, 15}, {7.5, 8.5}};
        };
        Vec3 middle = p.point((ends[0][0] + ends[0][1]) / 2, (ends[1][0] + ends[1][1]) / 2, (ends[2][0] + ends[2][1]) / 2);
        double deep = 0;
        for (int i = 0; i < 8; i++) {
            double a = ends[0][i & 1], b = ends[1][i >> 1 & 1], c = ends[2][i >> 2];
            if (k == Kind.TOOL && a != b || k == Kind.ROD && a == b) continue; // its picture goes corner to corner
            deep = Math.max(deep, middle.sub(p.point(a, b, c)).dot(s.palm()));
        }
        return new Put(p.at.add(s.at().add(s.palm().scale(s.room() + deep)).sub(middle)), p.x, p.y, p.z, p.grip, p.size);
    }

    private static Put jaws(Kind k, Grasp.Spot s, double size) {
        Vec3 up = s.palm().scale(-1);
        return switch (k) {
            // Crosswise as a dog has a stick, its edge ahead and a little down.
            case TOOL, ROD, TRIDENT, CROSSBOW -> stood(k, s.at(), s.out().add(up.scale(0.12)), k == Kind.CROSSBOW ? s.along() : s.along().add(s.palm().scale(0.35)), size);
            case BOW -> stood(k, s.at(), s.out().add(up.scale(0.12)), s.along().add(s.palm().scale(0.35)), size);
            case STEM -> stood(k, s.at(), s.out().add(up.scale(0.55)), s.along(), size);
            case SMALL -> new Put(s.at().add(s.along().scale(s.room())), s.along(), up, s.along().cross(up).normalize(), new Vec3(4, 8, 8), size);
            case HANGS -> new Put(s.at().add(s.along().scale(0.5 * s.room())), s.out(), Vec3.UP, s.out().cross(Vec3.UP).normalize(), new Vec3(8, 14.5, 8), size);
            case BLOCK -> new Put(s.at(), s.out(), up, s.out().cross(up).normalize(), new Vec3(8, 9, 3), 0.85 * size);
            case SHIELD -> new Put(s.at(), s.out(), up, s.out().cross(up).normalize(), new Vec3(0, 6, -1), size);
        };
    }

    /** Slung at its side; a shield comes round before its chest to block. */
    private static Put flank(Kind k, Grasp.Spot s, double size, double raised) {
        Vec3 off = s.palm(), ahead = s.out(), at = s.at().add(off.scale(0.03));
        return switch (k) {
            case SHIELD -> new Put(at.add(off.scale(size / 16)), Vec3.UP.cross(off).normalize(), Vec3.UP, off, new Vec3(0, 0, 0), size);
            case TOOL, ROD, BOW, TRIDENT, CROSSBOW, STEM -> stood(k, at, Vec3.UP.add(ahead.scale(k == Kind.STEM ? 0.3 : -0.8)), ahead, size);
            default -> new Put(at.add(off.scale(k == Kind.BLOCK ? size / 2 : 0)), ahead, Vec3.UP, ahead.cross(Vec3.UP).normalize(), new Vec3(8, 8, 8), size);
        };
    }
}
