package dev.primordia.core.anim;

import java.util.List;
import java.util.function.Function;

/**
 * Distance level of detail for creature meshes, so a crowd of one species costs little more than one creature.
 *
 * <ul>
 *   <li>{@link Tier#FULL} (near): a fresh pose every frame, feet raycast to the ground, face tracking.</li>
 *   <li>{@link Tier#REDUCED} (mid): the posed mesh is rebuilt once per game tick instead of every frame (the body
 *       itself still moves smoothly; only limb poses step at 20 Hz).</li>
 *   <li>{@link Tier#KEYFRAME} (far): no per-creature mesh at all. Each species keeps {@link #WALK_FRAMES} walk
 *       poses and one idle pose, built once, and a creature borrows the one nearest its step phase.</li>
 * </ul>
 *
 * Past {@link Tier#FULL}, the smallest pieces (toes, teeth, spike tips, under 2.5 px across) are left out too:
 * redesigned creatures carry 100 to 150 boxes, and those pieces are under a screen pixel that far away.
 *
 * Distances grow with the creature's scale, so a big apex keeps its detail as far as it looks big.
 */
public final class MeshLod {
    private MeshLod() {}

    public enum Tier { FULL, REDUCED, KEYFRAME }

    /** Blocks (at scale 1) out to which a creature gets {@link Tier#FULL} detail. */
    public static final double FULL_DISTANCE = 24;
    /** Blocks (at scale 1) out to which a creature gets {@link Tier#REDUCED} detail; past it, keyframes. */
    public static final double REDUCED_DISTANCE = 48;
    /** Walk poses cached per species for the keyframe tier. */
    public static final int WALK_FRAMES = 8;

    public static Tier tier(double distanceSq, double scale) {
        double s = Math.max(1, scale);
        if (distanceSq < sq(FULL_DISTANCE * s)) return Tier.FULL;
        if (distanceSq < sq(REDUCED_DISTANCE * s)) return Tier.REDUCED;
        return Tier.KEYFRAME;
    }

    /** Which cached fighting pose stands in for a troop that isn't walking, or 0 for none ({@link FightPose#key}). */
    public static int fightframe(CreatureRig.Motion m) {
        if (m == null || m.life().kit() == null) return 0;
        int k = m.life().fight().key();
        return k == 1 && m.moving() >= 0.5 ? 0 : k;
    }

    /** Which cached walk pose stands in for a step phase: 0..WALK_FRAMES-1, or WALK_FRAMES for the idle pose. */
    public static int keyframe(CreatureRig.Motion m) {
        if (m == null || m.moving() < 0.5) return WALK_FRAMES;
        double p = m.cyclePhase() - Math.floor(m.cyclePhase());
        return (int) Math.floor(p * WALK_FRAMES + 0.5) % WALK_FRAMES;
    }

    /** The motion a keyframe was built from: a plain walk at that phase, or standing still. */
    public static CreatureRig.Motion keyframeMotion(int frame) {
        if (frame >= WALK_FRAMES) return new CreatureRig.Motion(0, 0, 0, 0);
        return new CreatureRig.Motion((double) frame / WALK_FRAMES, 0, 0, 1);
    }

    /** Boxes whose largest half-extent is under this many pixels are dropped past {@link Tier#FULL}. */
    public static final double SMALL_HALF_PX = 1.25;

    /** The boxes worth drawing past {@link Tier#FULL}: everything but the smallest pieces. Eyes stay whole ({@code CreatureLook} marks their pieces): one without a pupil is blank, and a pupil without its eye floats. */
    public static List<OrientedBox> withoutSmall(List<OrientedBox> boxes) {
        double limit = SMALL_HALF_PX / 16.0;
        List<OrientedBox> out = new java.util.ArrayList<>(boxes.size());
        for (OrientedBox b : boxes) if (Math.max(b.hx(), Math.max(b.hy(), b.hz())) >= limit || b.skin() != null && b.paint() == OrientedBox.Paint.WHITE) out.add(b);
        return out;
    }

    /** A pose and the boxes built from it. {@code wear} = what worn armour hangs on, at every tier; null when unknown. */
    public record Posed(CreatureRig.Pose pose, List<OrientedBox> boxes, int bodyBoxes, dev.primordia.core.look.Grasp grasp, dev.primordia.core.look.WearPoints wear) {
        /** {@code grasp} = where its hands and jaws are; null when unknown. */
        public Posed with(dev.primordia.core.look.Grasp g) { return new Posed(pose, boxes, bodyBoxes, g, wear); }
        public Posed wearing(dev.primordia.core.look.WearPoints w) { return new Posed(pose, boxes, bodyBoxes, grasp, w); }
        public Posed(CreatureRig.Pose pose, List<OrientedBox> boxes, int bodyBoxes) { this(pose, boxes, bodyBoxes, null, null); }

        /** {@code bodyBoxes} = how many boxes at the start are the body kit; -1 when unknown. */
        public Posed(CreatureRig.Pose pose, List<OrientedBox> boxes) { this(pose, boxes, -1); }
    }

    /** A pose and its boxes, small ones dropped when {@code reduce}, keeping count of the body kit at the start. */
    public static Posed posed(CreatureRig.Pose pose, List<OrientedBox> built, int bodyBoxes, boolean reduce) {
        if (!reduce) return new Posed(pose, built, bodyBoxes);
        if (bodyBoxes <= 0 || bodyBoxes > built.size()) return new Posed(pose, withoutSmall(built), -1);
        List<OrientedBox> body = withoutSmall(built.subList(0, bodyBoxes));
        List<OrientedBox> out = new java.util.ArrayList<>(body);
        out.addAll(withoutSmall(built.subList(bodyBoxes, built.size())));
        return new Posed(pose, out, body.size());
    }

    /**
     * One species' far-distance poses, built lazily from {@code build} (motion to boxes) and kept until the
     * species is dropped. Safe to share between every creature with the same genome.
     */
    public static final class Keyframes {
        private final Function<CreatureRig.Motion, Posed> build;
        private final Posed[] frames = new Posed[WALK_FRAMES + 1];
        /** Of a troop: how it stands ready, guards and strikes, by {@link #fightframe}. */
        private final java.util.Map<Integer, Posed> fights = new java.util.HashMap<>();

        public Keyframes(Function<CreatureRig.Motion, Posed> build) { this.build = build; }

        public Posed get(CreatureRig.Motion m) {
            int fight = fightframe(m);
            if (fight != 0) return fights.computeIfAbsent(fight, f -> small(new CreatureRig.Motion(0, 0, 0, 0).withLife(Life.NONE.fighting(FightMoves.shared(m.life().kit(), f), m.life().kit()))));
            int k = keyframe(m);
            Posed f = frames[k];
            if (f == null) frames[k] = f = small(keyframeMotion(k));
            return f;
        }

        private Posed small(CreatureRig.Motion m) {
            Posed b = build.apply(m);
            return new Posed(b.pose(), List.copyOf(withoutSmall(b.boxes()))).with(b.grasp()).wearing(b.wear());
        }

        /** How many poses have been built so far (for tests and the debug overlay). */
        public int built() {
            int n = fights.size();
            for (Posed f : frames) if (f != null) n++;
            return n;
        }
    }

    /**
     * One creature's last mid-distance mesh, reused until the game tick changes.
     */
    public static final class TickCache {
        private Posed posed;
        private long tick = Long.MIN_VALUE;

        /** The cached mesh if it was built this tick, else null. */
        public Posed get(long gameTick) { return gameTick == tick ? posed : null; }

        public Posed put(long gameTick, Posed p) {
            tick = gameTick;
            posed = p;
            return p;
        }

        public void invalidate() { tick = Long.MIN_VALUE; posed = null; still = new Posed[Tier.values().length]; }

        /** Meshes for a body that never moves (Remains), one per detail tier, kept until invalidated. */
        private Posed[] still = new Posed[Tier.values().length];

        /** The still mesh built for this tier, or null. */
        public Posed still(Tier t) { return still[t.ordinal()]; }

        public Posed putStill(Tier t, Posed p) {
            still[t.ordinal()] = p;
            return p;
        }
    }

    private static double sq(double v) { return v * v; }
}
