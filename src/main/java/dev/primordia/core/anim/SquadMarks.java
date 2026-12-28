package dev.primordia.core.anim;

import dev.primordia.core.civ.war.Troop;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What tells a town's troops apart (docs/squads.md): a cloth in the town's colour over the back of every one, with leather
 * straps from tier II, iron edges and shoulders from tier III, and gold ones with a crest at tier IV; and a small banner on one of
 * each squad. The body under them is {@link dev.primordia.core.look.TroopLook}'s. Built from the posed spine as
 * {@link TrainingMarks} is.
 */
public final class SquadMarks {
    private SquadMarks() {}

    // The town's colour in 5 bits a channel, the banner, and the troop's place in the list from 1.
    private static final int COLOUR = 0x7FFF, BEARER = 1 << 15, TROOP = 17, TROOPS = (1 << 12) - 1;
    /** A citizen in no squad: its species at its plainest, as it will look when it is called up, and no cloth. */
    public static final int PLAIN = 1 << 30;

    /** The marks as the one number a creature sends its clients: colour, banner and troop. 0 is no marks at all. */
    public static int of(int rgb, boolean bearer, Troop troop) {
        return (troop.index() + 1 & TROOPS) << TROOP | (bearer ? BEARER : 0) | (rgb >> 19 & 31) << 10 | (rgb >> 11 & 31) << 5 | rgb >> 3 & 31;
    }

    /** What of the marks changes the body itself: 0 for none of it. */
    public static int body(int marks) {
        return marks & ~(COLOUR | BEARER);
    }

    public static int rgb(int marks) {
        int r = marks >> 10 & 31, g = marks >> 5 & 31, b = marks & 31;
        return (r << 3 | r >> 2) << 16 | (g << 3 | g >> 2) << 8 | b << 3 | b >> 2;
    }

    /** The troop it is, or nothing for a citizen. */
    public static Optional<Troop> troop(int marks) {
        return Troop.at((marks >> TROOP & TROOPS) - 1);
    }

    /** How good its gear looks, 1 to 4. */
    public static int tier(int marks) {
        return troop(marks).map(t -> Math.min(4, t.tier())).orElse(1);
    }

    /** Which of its line's branches it is on, 1 or 2; 0 before the first and where there is only one. */
    private static int branch(int marks) {
        Troop t = troop(marks).orElse(null);
        while (t != null && !t.first()) {
            Troop from = t.from().get(0);
            if (from.into().size() > 1) return Math.min(2, from.into().indexOf(t.id()) + 1);
            t = from;
        }
        return 0;
    }

    /** The marks' boxes in rig space: {@code BASE} is the town's cloth, {@code DETAIL} leather and wood, {@code WHITE} iron and {@code ACCENT} gold. */
    public static List<OrientedBox> boxes(int marks, CreatureRig rig, CreatureRig.Pose pose) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1, tier = tier(marks);
        if (troop(marks).isEmpty() || n < 1) return out;
        int back = n / 2, branch = branch(marks);
        // A line that grows its own parts is told by them, and wears no more than the town's colour.
        if (!troop(marks).orElseThrow().lands().isEmpty()) tier = 1;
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
                for (int k = 0; k < branch; k++) {
                    final double z = branch == 1 ? 0 : k * 0.5 - 0.25;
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

    /**
     * The cloth a colosseum's fighter wears in the colour of its side, large enough to be told from any way round: over most of the back and down
     * both flanks, close to the body as it is drawn. All of it is {@code BASE}, but for the hem.
     *
     * @param body the boxes of the body itself
     */
    public static List<OrientedBox> ringCloth(CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> body) {
        List<OrientedBox> out = new ArrayList<>();
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        for (int i = (int) (n * 0.3); i < Math.max(1, Math.ceil(n * 0.75)) && i < n; i++) {
            double[] fits = fit(on(spine, rig, i, n, (r, len) -> new double[]{0, 0, 0, r, r, len}, OrientedBox.Paint.BASE), body);
            double wide = fits[0] + 0.02, top = fits[1] + 0.02;
            out.add(on(spine, rig, i, n, (r, len) -> new double[]{0, top, 0, wide + 0.02, 0.02, len}, OrientedBox.Paint.BASE));
            for (int side = -1; side <= 1; side += 2) {
                final int s = side;
                out.add(on(spine, rig, i, n, (r, len) -> new double[]{s * wide, (top - 0.4 * r) / 2, 0, 0.02, (top + 0.4 * r) / 2, len}, OrientedBox.Paint.BASE));
                out.add(on(spine, rig, i, n, (r, len) -> new double[]{s * wide, -0.4 * r, 0, 0.025, 0.035, len + 0.01}, OrientedBox.Paint.WHITE));
            }
        }
        return out;
    }

    /** How far a stretch of the trunk really reaches to its side and up, as it is drawn: no further than its rig says, and no less than half of that. */
    private static double[] fit(OrientedBox part, List<OrientedBox> body) {
        double wide = 0, top = 0;
        for (OrientedBox b : body) {
            Vec3 d = b.center().sub(part.center());
            double x = Math.abs(d.dot(part.ax())), y = d.dot(part.ay());
            if (Math.abs(d.dot(part.az())) > part.hz() + reach(b, part.az()) || x > 0.8 * part.hx() || Math.abs(y) > part.hy()) continue;
            wide = Math.max(wide, x + reach(b, part.ax()));
            top = Math.max(top, y + reach(b, part.ay()));
        }
        return new double[]{Math.clamp(wide, part.hx() * 0.5, part.hx() * 1.1), Math.clamp(top, part.hy() * 0.5, part.hy() * 1.25)};
    }

    private static double reach(OrientedBox b, Vec3 way) {
        return Math.abs(b.ax().dot(way)) * b.hx() + Math.abs(b.ay().dot(way)) * b.hy() + Math.abs(b.az().dot(way)) * b.hz();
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
