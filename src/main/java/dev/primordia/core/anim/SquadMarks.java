package dev.primordia.core.anim;

import dev.primordia.core.civ.war.GuardRules.Kit;

import java.util.ArrayList;
import java.util.List;

/**
 * What tells a town's troops apart (docs/squads.md): a cloth in the town's colour over the back of every one, with leather
 * straps from tier II, iron edges and shoulders from tier III, and gold ones with a crest at tier IV; and a small banner on one of
 * each squad. The body under them is {@link dev.primordia.core.look.TroopLook}'s. Built from the posed spine as
 * {@link TrainingMarks} is.
 */
public final class SquadMarks {
    private SquadMarks() {}

    private static final int BEARER = 1 << 24, SERVES = 1 << 30, OWN = 1 << 31;
    /** A citizen in no squad: its species at its plainest, as it will look when it is called up, and no cloth. */
    public static final int PLAIN = 1;

    /** The marks as the one number a creature sends its clients: colour, banner, kind, tier and branch. 0 is no marks at all. */
    public static int of(int rgb, boolean bearer, Kit kind, int tier, int branch) {
        return SERVES | kind.ordinal() << 28 | (branch == 2 ? 1 : 0) << 27 | Math.max(0, Math.min(3, tier - 1)) << 25 | (bearer ? BEARER : 0) | rgb & 0xFFFFFF;
    }

    /** The same marks on one of the player's own species, whose body stays as its player made it. */
    public static int own(int marks) {
        return marks | OWN;
    }

    public static boolean isOwn(int marks) {
        return (marks & OWN) != 0;
    }

    /** What of the marks changes the body itself: 0 for none of it. */
    public static int body(int marks) {
        return marks == 0 || marks == PLAIN ? marks : marks & ~(0xFFFFFF | BEARER);
    }

    public static int rgb(int marks) {
        return marks & 0xFFFFFF;
    }

    public static Kit kind(int marks) {
        return Kit.values()[marks >> 28 & 3];
    }

    /** 1 to 4. */
    public static int tier(int marks) {
        return (marks >> 25 & 3) + 1;
    }

    /** 1 or 2 from tier III on, 0 below it. */
    public static int branch(int marks) {
        return tier(marks) < 3 ? 0 : (marks >> 27 & 1) + 1;
    }

    /** The marks' boxes in rig space: {@code BASE} is the town's cloth, {@code DETAIL} leather and wood, {@code WHITE} iron and {@code ACCENT} gold. */
    public static List<OrientedBox> boxes(int marks, CreatureRig rig, CreatureRig.Pose pose) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1, tier = tier(marks);
        if ((marks & SERVES) == 0 || n < 1) return out;
        int back = n / 2;
        // A foot soldier has a strip down the back; better ones a cloth that hangs over both sides.
        double wide = tier == 1 ? 0.5 : 0.8, drop = tier == 1 ? 0 : tier == 2 ? 0.35 : 0.5;
        out.add(on(spine, rig, back, n, (r, len) -> new double[]{0, 1.0 * r + 0.03, 0, wide * r, 0.025, len * 0.7}, OrientedBox.Paint.BASE));
        for (int side = -1; side <= 1; side += 2) {
            final int s = side;
            if (drop > 0) out.add(on(spine, rig, back, n, (r, len) -> new double[]{s * (r + 0.04), (1 - drop) * r, 0, 0.025, drop * r, len * 0.7}, OrientedBox.Paint.BASE));
            if (tier == 2) out.add(on(spine, rig, back, n, (r, len) -> new double[]{s * (r + 0.05), 0.1 * r, 0, 0.03, 0.95 * r, 0.045}, OrientedBox.Paint.DETAIL));
            if (tier >= 3) {
                OrientedBox.Paint metal = tier == 4 ? OrientedBox.Paint.ACCENT : OrientedBox.Paint.WHITE;
                out.add(on(spine, rig, back, n, (r, len) -> new double[]{s * (r + 0.05), (1 - 2 * drop) * r, 0, 0.035, 0.035, len * 0.75}, metal));
                out.add(on(spine, rig, back, n, (r, len) -> new double[]{s * (0.95 * r + 0.05), 1.0 * r + 0.04, len * 0.45, 0.4 * r, 0.05, len * 0.3}, metal));
                // The branch's mark on each flank: one stud for the first, two for the second.
                for (int k = 0; k < branch(marks); k++) {
                    final double z = branch(marks) == 1 ? 0 : k * 0.5 - 0.25;
                    out.add(on(spine, rig, back, n, (r, len) -> new double[]{s * (r + 0.07), 0.55 * r, z * len, 0.025, 0.06, 0.06}, metal));
                }
            }
        }
        if ((marks & BEARER) != 0) {
            out.add(on(spine, rig, back, n, (r, len) -> new double[]{0, r + 0.45, 0, 0.025, 0.45, 0.025}, OrientedBox.Paint.DETAIL));
            out.add(on(spine, rig, back, n, (r, len) -> new double[]{0, r + 0.68, -0.2, 0.012, 0.2, 0.18}, OrientedBox.Paint.BASE));
        }
        return out;
    }

    private static OrientedBox on(List<Vec3> spine, CreatureRig rig, int i, int n, TrainingMarks.Shape shape, OrientedBox.Paint paint) {
        return TrainingMarks.onSection(spine, rig, i, n, shape, paint);
    }

    /** The colour a box of {@link #boxes} is drawn in, opaque. */
    public static int colour(int marks, OrientedBox.Paint paint) {
        return 0xFF000000 | switch (paint) {
            case BASE -> rgb(marks);
            case DETAIL -> 0x6B4A2B;
            case WHITE -> 0xB4B9BE;
            case ACCENT -> 0xE2B33C;
        };
    }
}
