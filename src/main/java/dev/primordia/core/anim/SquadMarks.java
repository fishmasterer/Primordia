package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * What tells a town's squads apart (docs/squads.md): a cloth in the town's colour over the back of every member, a small banner on
 * one of them, and a tall crest on the head of a Veteran. Built from the posed spine as {@link TrainingMarks} is.
 */
public final class SquadMarks {
    private SquadMarks() {}

    private static final int SERVES = 1 << 26, VETERAN = 1 << 25, BEARER = 1 << 24;

    /** The marks as the one number a creature sends its clients; 0 is no marks at all. */
    public static int of(int rgb, boolean bearer, boolean veteran) {
        return SERVES | (veteran ? VETERAN : 0) | (bearer ? BEARER : 0) | rgb & 0xFFFFFF;
    }

    public static int rgb(int marks) {
        return marks & 0xFFFFFF;
    }

    /** The marks' boxes in rig space. Those in the town's colour have the paint {@code BASE}, the banner's pole {@code DETAIL}. */
    public static List<OrientedBox> boxes(int marks, CreatureRig rig, CreatureRig.Pose pose) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        if ((marks & SERVES) == 0 || n < 1) return out;
        int back = n / 2;
        out.add(TrainingMarks.onSection(spine, rig, back, n, (r, len) -> new double[]{0, 0.9 * r + 0.02, 0, 0.75 * r, 0.02, len * 0.6}, OrientedBox.Paint.BASE));
        for (int side = -1; side <= 1; side += 2) {
            final int s = side;
            out.add(TrainingMarks.onSection(spine, rig, back, n, (r, len) -> new double[]{s * (r + 0.02), 0.45 * r, 0, 0.02, 0.45 * r, len * 0.6}, OrientedBox.Paint.BASE));
        }
        if ((marks & BEARER) != 0) {
            out.add(TrainingMarks.onSection(spine, rig, back, n, (r, len) -> new double[]{0, r + 0.45, 0, 0.025, 0.45, 0.025}, OrientedBox.Paint.DETAIL));
            out.add(TrainingMarks.onSection(spine, rig, back, n, (r, len) -> new double[]{0, r + 0.68, -0.2, 0.012, 0.2, 0.18}, OrientedBox.Paint.BASE));
        }
        if ((marks & VETERAN) != 0) for (int i = 0; i < 3; i++) {
            final int k = i;
            out.add(TrainingMarks.onSection(spine, rig, n - 1, n, (r, len) -> new double[]{0, r + 0.16 - 0.03 * k, (0.35 - 0.35 * k) * len, 0.03, 0.16 - 0.03 * k, len * 0.15}, OrientedBox.Paint.BASE));
        }
        return out;
    }
}
