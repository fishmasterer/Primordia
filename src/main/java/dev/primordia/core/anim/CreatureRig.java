package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartLookup;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a posed skeleton for a genome at a point in the step cycle, in entity-local space:
 * +z = forward (head), +y = up, +x = the creature's right, origin on the ground under the body centre.
 *
 * <p>This is the M1 prototype: renderers draw it as lines first, then attach part models to the same points.
 * Ground is assumed flat at y = 0 here; the in-world renderer replaces {@link #groundHeight} with raycasts.
 */
public final class CreatureRig {
    /** Thigh and shin are each this fraction of a leg's reach, so the leg stands slightly bent. */
    static final double BONE_FRACTION = 0.55;
    static final double STAND_FRACTION = 0.9;
    static final double LIFT_FRACTION = 0.25;
    /** How far apart front and back a standing body's feet are, of a walking step: enough that it doesn't stand like a table. */
    static final double STANCE = 0.25;
    /** Hips sit this fraction of the body radius below the spine, near the belly. */
    static final double HIP_DROP = 0.7;

    /**
     * shoulder = where the leg leaves the spine; draw a link from it to the hip. trail = how far the foot streams out behind in a glide, 0 to 1.
     * tread = what the foot does of its own.
     */
    public record LegPose(GaitPlanner.Leg leg, Vec3 shoulder, Vec3 hip, Vec3 knee, Vec3 foot, boolean planted, double trail, Tread tread) {
        public LegPose(GaitPlanner.Leg leg, Vec3 shoulder, Vec3 hip, Vec3 knee, Vec3 foot, boolean planted) {
            this(leg, shoulder, hip, knee, foot, planted, 0, Tread.FLAT);
        }
    }

    public record Pose(List<Vec3> spine, List<LegPose> legs, double bodyHeight) {}

    @FunctionalInterface
    public interface GroundHeight { double at(double x, double z); }

    public static final GroundHeight FLAT = (x, z) -> 0;

    /** How far over its feet and how far under them a body looks for ground, in rig units. */
    public static final double LOOK_UP = 1.0, LOOK_DOWN = 2.5;

    private final Genome genome;
    private final GaitPlanner.GaitPlan plan;
    private final double bodyHeight;
    /** Shift from the raw spine (tail pinned at body height) so the hips sit at body height and the body is centred. */
    private final double anchorY, anchorZ;
    /** Whether the body has wings: only winged bodies fly with their whole body (bob, tucked legs, banking). */
    private final boolean winged;
    /** Whether this is a wild longneck, whose neck stands up by its whole bend (see {@link #neckRaise}). */
    private final boolean longNeck;
    /** The neck its body holds the head on, or null ({@link Neck}). */
    private final Neck neck;

    /** How far out from its hip a foot stands, as a share of the leg's reach. */
    static final double SPLAY = 0.3, SCULPTED_SPLAY = 0.1;

    /**
     * How far out from its hip a foot stands, as a share of the leg's reach. A sculpted body
     * ({@link dev.primordia.core.look.BodyKit}) stands with its legs under it, as an upright walker must.
     */
    public double splay() { return splay; }

    private final double splay;

    private final boolean apex;

    public CreatureRig(Genome genome, PartLookup parts) {
        this.genome = genome;
        this.longNeck = dev.primordia.core.wild.WildDesigns.longNecked(genome);
        this.neck = Neck.of(genome);
        this.apex = dev.primordia.core.look.ApexLook.of(genome) != null;
        // An apex's wings are for show: it leaps on its legs.
        this.winged = !apex && genome.parts().stream().anyMatch(p -> parts.get(p.partId()).map(d -> d.slot().is(dev.primordia.core.part.PartSlot.WING)).orElse(false));
        this.plan = GaitPlanner.plan(GaitPlanner.extractLegs(genome, parts), apex);
        // Many thin legs under a narrow stance would cross, so only two or four stand straight.
        this.splay = plan.legs().size() <= 4 && genome.parts().stream().anyMatch(p -> dev.primordia.core.look.BodyKit.is(p.partId())) ? SCULPTED_SPLAY : SPLAY;
        double meanReach = plan.legs().stream().mapToDouble(l -> l.leg().reach() * standFraction(l.leg()) / STAND_FRACTION).average().orElse(0);
        // Crawlers rest their belly on the ground.
        // Legs hang from the belly (HIP_DROP below the spine), so the body stands that much higher.
        double meanHipDrop = plan.legs().stream().mapToDouble(l -> HIP_DROP * radiusAt(l.leg().seg())).average().orElse(0);
        this.bodyHeight = plan.legs().isEmpty() ? genome.maxRadius() : STAND_FRACTION * meanReach + meanHipDrop;
        // bodyHeight is how high the spine stands where the legs join it. A spine bent up behind the hips (say an
        // upright torso) would otherwise lift the hips off the legs, so pin the legs' mean spine point there instead.
        double legY = plan.legs().stream().mapToDouble(l -> spinePoint(genome, bodyHeight, l.leg().seg()).y()).average().orElse(bodyHeight);
        // With no legs to hold it up, it lies on whatever hangs lowest, however its spine is bent.
        this.anchorY = plan.legs().isEmpty() ? -lowest(genome) : bodyHeight - legY;
        double zLo = Double.MAX_VALUE, zHi = -Double.MAX_VALUE;
        for (int i = 0; i <= 16; i++) {
            double z = spinePoint(genome, bodyHeight, i / 16.0).z();
            zLo = Math.min(zLo, z);
            zHi = Math.max(zHi, z);
        }
        this.anchorZ = -(zLo + zHi) / 2; // a straight spine is already centred; an upright one is pulled back over the origin
    }

    /** The lowest a body reaches along its raw spine, whose tail end is at 0. */
    private double lowest(Genome genome) {
        double low = Double.MAX_VALUE;
        for (int i = 0; i <= 32; i++) low = Math.min(low, spinePoint(genome, bodyHeight, i / 32.0).y() - radiusAt(i / 32.0));
        return low;
    }

    public GaitPlanner.GaitPlan plan() { return plan; }

    public boolean winged() { return winged; }

    /**
     * How far out each leg's foot stands from where it would, and how far ahead, by the leg's index: what {@link FootLanes} found for the feet this
     * body is drawn with. The look sets it when it is built, before the body is first posed; null for none. Nothing but the drawn legs heeds it.
     */
    public void stand(FootLanes.Stance stance) {
        fold = stance == null ? 0 : stance.fold();
        stand = stance == null ? null : stance.feet();
    }

    private volatile Vec3[] stand;
    private volatile double fold;

    /** How far the toes of its feet are held together, 0 to 1. */
    public double footFold() { return fold; }

    /** How big a leg's foot is drawn, of its size, to have room beside the others. */
    public double footSize(int leg) {
        Vec3[] s = stand;
        return s == null || leg >= s.length ? 1 : 1 - s[leg].y();
    }

    /** Which way a foot points under a body that heads this way there: with lanes to keep to, nearly straight on, however the body curves. */
    public Vec3 toward(Vec3 body) {
        return stand == null ? body : body.scale(1 - KEEP_LANE).add(new Vec3(0, 0, KEEP_LANE)).normalize();
    }

    public double bodyHeight() { return bodyHeight; }

    /** Spine point at s in [0, 1] (0 = tail). Pitch bends are applied cumulatively from tail to head. */
    public Vec3 spinePoint(double s) {
        return spinePoint(genome, bodyHeight, s).add(new Vec3(0, anchorY, anchorZ)).add(neckRaise(s));
    }

    /** Where along the spine a long neck leaves the shoulders, and where it meets the head. */
    public static final double NECK_FROM = 0.75, NECK_TO = 0.875;
    /** How long a long neck is, as a share of the spine's length. */
    static final double NECK_LENGTH = 0.58;

    public boolean longNeck() { return longNeck; }

    /** The neck its body holds the head on, or null if the head sits where the spine ends. */
    public Neck neck() { return neck; }

    /** A spine point as if the head sat at the spine's end: what a body's size, hitbox and eyes go by. A wild longneck's always went by its raised head. */
    public Vec3 bodyPoint(double s) { return longNeck ? spinePoint(s) : spinePoint(s).sub(neckRaise(s)); }

    /** How long the neck is, in blocks: by how long the body is and how thick, for a barrel needs more neck to clear its shoulders. A wild longneck's goes by its length alone. */
    public double neckLength() {
        return longNeck || neck == null ? NECK_LENGTH * genome.spineLength() : neck.length() * (0.5 * genome.spineLength() + 1.5 * genome.maxRadius());
    }

    /** Where along the spine an arm is held: no further up than the shoulders, so that it doesn't swing with the neck. */
    public double armSeg(double seg) {
        return Math.max(0, Math.min(neck == null ? 1 : NECK_FROM, seg));
    }

    /** How steeply a long neck climbs at rest, radians: its plan's whole bend, where other spines turn a quarter of theirs. */
    public double neckHeading() {
        if (longNeck || neck == null) return Math.toRadians(Math.max(-90, Math.min(90, pitchAt(genome.segments(), NECK_TO))));
        double back = heading(pitchAt(genome.segments(), NECK_FROM));
        return Math.toRadians(Math.max(-60, Math.min(85, back + neck.lift() * Math.max(0, 1 - Math.abs(back) / 90))));
    }

    /**
     * How far a long neck moves a spine point from where the gentle spine has it. The body and its legs stay where
     * they were; only the neck and the head on it move. Nothing for any other body.
     */
    private Vec3 neckRaise(double s) {
        if (neck == null || s <= NECK_FROM) return Vec3.ZERO;
        double at = Math.min(s, NECK_TO), run = (at - NECK_FROM) / (NECK_TO - NECK_FROM) * neckLength();
        Vec3 plain = spinePoint(genome, bodyHeight, at).sub(spinePoint(genome, bodyHeight, NECK_FROM));
        double h = neckHeading();
        return new Vec3(0, Math.sin(h) * run, Math.cos(h) * run).sub(plain);
    }

    /** Where the head is at rest, in the body's own frame; {@code level}: with a long neck held out level, as in a charge. */
    public Vec3 headPoint(boolean level) {
        if (neck == null || !level) return spinePoint(1);
        Vec3 head = spinePoint(1).sub(spinePoint(NECK_TO));
        return spinePoint(NECK_FROM).add(new Vec3(0, 0, neckLength())).add(head);
    }

    /** {@link #neckPose(Pose, Motion, double, double, boolean)} for what rides the head beside the body's own mesh: a held item, a crest. */
    public Pose neckPose(Pose pose, Motion motion, double attack, boolean downed) {
        return neckPose(pose, motion, attack, motion == null ? 0 : motion.life().eat(), downed);
    }

    /**
     * The pose with a long neck swung from the shoulders for this frame: down until the mouth meets the ground to eat or
     * sleep, level to bite, charge, fly or lie downed, and nodding with each step. Any other body's pose is returned as it is.
     *
     * @param eat how far the head is down to eat, 0..1
     */
    public Pose neckPose(Pose pose, Motion motion, double attack, double eat, boolean downed) {
        if (neck == null) return pose;
        List<Vec3> spine = pose.spine();
        int from = (int) Math.round(NECK_FROM * (spine.size() - 1)), to = (int) Math.round(NECK_TO * (spine.size() - 1));
        Vec3 root = spine.get(from), run = spine.get(to).sub(root);
        double length = run.length(), rest = Math.asin(run.y() / length);
        Life life = motion == null ? Life.NONE : motion.life();
        double h = rest + 0.3 * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK);
        double level = Math.max(life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW), 0.5 * life.windup(dev.primordia.core.companion.MoveRules.Pose.CROUCH));
        level = Math.max(level, 0.6 * life.spent());
        if (motion != null) {
            h += NECK_NOD * Math.sin(4 * Math.PI * motion.cyclePhase()) * motion.moving();
            level = Math.max(level, 0.8 * flight(motion));
            // Work: the neck swings in time with the head's own chop.
            level = Math.max(level, 0.7 * life.work() * Math.pow(Math.max(0, Math.sin(2 * Math.PI * 1.1 * motion.timeSeconds())), 2));
        }
        double held = life.fight(FightPose.Ch.NECK);
        if (life.fight(FightPose.Ch.ON) > 0.5) attack = 0;
        level = Math.max(level, held);
        h += 0.3 * Math.max(0, Math.min(1, -6 * life.fight(FightPose.Ch.REACH))); // drawn back before a blow
        if (attack > 0) level = Math.max(level, Math.sin(Math.PI * Math.min(1, attack)));
        if (downed) level = 1; // it lies on its side: the neck lies along the ground too
        h *= 1 - Math.min(1, level);
        // Low enough that the head, tipped down as it eats, has its mouth at the feet.
        double low = Math.asin(Math.max(-0.95, Math.min(0, (HEAD_HANG * radiusAt(0.9) - root.y()) / length)));
        h += (low - h) * (downed ? 0 : Math.max(0, Math.min(1, Math.max(eat, life.rest()))));
        Vec3 shift = root.add(run.flatDir().scale(Math.cos(h) * length)).add(Vec3.UP.scale(Math.sin(h) * length)).sub(spine.get(to));
        List<Vec3> out = new ArrayList<>(spine);
        for (int i = to; i < out.size(); i++) out.set(i, spine.get(i).add(shift));
        return new Pose(out, pose.legs(), pose.bodyHeight());
    }

    /** How far a long neck nods with each step, radians, and how far a lowered head hangs below its end, against the head's radius. */
    static final double NECK_NOD = Math.toRadians(4), HEAD_HANG = 1.6;

    /** The highest point of the resting spine and the body round it, in blocks above the ground. */
    public double top() {
        double top = bodyHeight + genome.maxRadius();
        return neck != null ? Math.max(top, spinePoint(1).y() + radiusAt(1)) : top;
    }

    /** The highest any point of the resting spine and the body round it reaches, bends and all, in blocks above the ground. */
    public double highest() {
        double top = bodyHeight + genome.maxRadius();
        for (int i = 0; i <= 16; i++) top = Math.max(top, spinePoint(i / 16.0).y() + radiusAt(i / 16.0));
        return top;
    }

    /** How big a picture of it at rest has to be, in blocks, with a little room round it. */
    public double viewSize() {
        return Math.max(genome.spineLength() + 0.6, Math.max(bodyHeight + genome.maxRadius() * 2, highest() + 0.2) + 0.4);
    }

    /** Lowest and highest point of the rest spine relative to its tail, in blocks: how much bends add to height. */
    public static double[] spineRise(Genome genome) {
        double lo = 0, hi = 0;
        for (int i = 1; i <= 16; i++) {
            double y = spinePoint(genome, 0, i / 16.0).y();
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        return new double[]{lo, hi};
    }

    static Vec3 spinePoint(Genome genome, double bodyHeight, double s) {
        List<SpineSegment> segs = genome.segments();
        double len = genome.spineLength();
        // Walk along the spine in small steps, turning by the interpolated pitch.
        int steps = 32;
        double y = bodyHeight, z = -len / 2;
        double ds = len / steps;
        double target = Math.max(0, Math.min(1, s));
        for (int i = 0; i < steps; i++) {
            double t0 = (double) i / steps;
            if (t0 >= target) break;
            double frac = Math.min(1.0 / steps, target - t0) * steps;
            double pitch = Math.toRadians(heading(pitchAt(segs, t0)));
            z += Math.cos(pitch) * ds * frac;
            y += Math.sin(pitch) * ds * frac;
        }
        return new Vec3(0, y, z);
    }

    /**
     * How far a body is stretched out level by its glide, 0 to 1. The wings lie in the plane of the back they grow on, so a body that
     * stands upright lies down on the air to spread them level with the ground. It stands up again as its feet reach for the ground.
     */
    public double level(Motion m) { return flight(m) * m.glide() * (1 - m.descend()); }

    /**
     * The spine with every bend straightened by {@code level} (0 as at rest, 1 a level line), at 0 to {@link #STEPS} along it. Straight, its
     * middle is over the feet, as high as the hips are at rest. A long neck is left as it is at rest, for {@link #neckPose} to level.
     */
    private Vec3[] stretched(double level) {
        Vec3[] out = new Vec3[STEPS + 1];
        double y = 0, z = 0, ds = genome.spineLength() / STEPS;
        for (int i = 0; i <= STEPS; i++) {
            out[i] = new Vec3(0, y, z);
            double pitch = Math.toRadians(heading(pitchAt(genome.segments(), (double) i / STEPS))) * (1 - level);
            z += Math.cos(pitch) * ds;
            y += Math.sin(pitch) * ds;
        }
        // Between where its middle is at rest and where it is on the wings.
        Vec3 middle = spinePoint(0.5).sub(neckRaise(0.5)), to = new Vec3(0, middle.y() + (bodyHeight - middle.y()) * level, middle.z() * (1 - level));
        Vec3 shift = to.sub(out[STEPS / 2]);
        for (int i = 0; i <= STEPS; i++) out[i] = out[i].add(shift).add(neckRaise((double) i / STEPS));
        return out;
    }

    private static final int STEPS = 32;

    /** A point at s in [0, 1] of a {@link #stretched} spine; null stands for the spine at rest. */
    private Vec3 spineAt(Vec3[] stretched, double s) {
        if (stretched == null) return spinePoint(s);
        double at = Math.max(0, Math.min(1, s)) * STEPS;
        int i = Math.min(STEPS - 1, (int) at);
        return stretched[i].add(stretched[i + 1].sub(stretched[i]).scale(at - i));
    }

    /** Bends up to this many degrees stay gentle: the spine turns a quarter of the bend. */
    static final double GENTLE_BEND = 75;

    /**
     * Which way the spine heads, in degrees above horizontal, for a vertebra bend. Small bends are gentle (a quarter
     * of the bend) so ordinary bodies keep a soft curve; past {@link #GENTLE_BEND} the spine turns faster, reaching
     * straight up (or down) at the editor's largest bend, so a body can stand fully upright on two legs.
     */
    static double heading(double bendDeg) {
        double a = Math.min(Math.abs(bendDeg), dev.primordia.core.genome.GenomeEdits.MAX_PITCH);
        double gentle = 0.25 * GENTLE_BEND;
        double h = a <= GENTLE_BEND ? 0.25 * a
                : gentle + (a - GENTLE_BEND) * (90 - gentle) / (dev.primordia.core.genome.GenomeEdits.MAX_PITCH - GENTLE_BEND);
        return Math.copySign(h, bendDeg);
    }

    public double radiusAt(double s) {
        List<SpineSegment> segs = genome.segments();
        if (s <= segs.get(0).t()) return segs.get(0).radius();
        for (int i = 1; i < segs.size(); i++) {
            SpineSegment a = segs.get(i - 1), b = segs.get(i);
            if (s <= b.t()) {
                double f = (s - a.t()) / (b.t() - a.t());
                return a.radius() + f * (b.radius() - a.radius());
            }
        }
        return segs.get(segs.size() - 1).radius();
    }

    private static double pitchAt(List<SpineSegment> segs, double s) {
        if (s <= segs.get(0).t()) return segs.get(0).pitchDeg();
        for (int i = 1; i < segs.size(); i++) {
            SpineSegment a = segs.get(i - 1), b = segs.get(i);
            if (s <= b.t()) {
                double f = (s - a.t()) / (b.t() - a.t());
                return a.pitchDeg() + f * (b.pitchDeg() - a.pitchDeg());
            }
        }
        return segs.get(segs.size() - 1).pitchDeg();
    }

    /**
     * @param cyclePhase global step-cycle phase (accumulate {@code plan().frequency(speed) * dt} each frame)
     * @param ground     ground height under a local (x, z); use {@link #FLAT} for the editor preview
     */
    public Pose pose(double cyclePhase, GroundHeight ground) {
        return pose(new Motion(cyclePhase, 0, 0, 0), ground);
    }

    /**
     * Everything that animates besides leg phase.
     *
     * @param cyclePhase  global step-cycle phase
     * @param timeSeconds a steadily increasing clock, for idle breathing
     * @param bend        sideways spine curvature from {@link SpineSpring}; positive curves head and tail to +x
     * @param moving      0 = standing still, 1 = walking (blend between idle and walk motion)
     * @param life        reactions and activities layered on top (hurt, eat, work, celebrate, rest, ...)
     * @param soar        what the wings do in a glide, and the lean into its turns
     * @param rise        which way a leap goes: 1 up off its feet, 0 over the top, -1 down to the ground
     * @param flow        what runs through it as it moves: run and gallop, weight, and what trails after
     * @param carriage    how it leans into turns, starts and stops on its feet, and whether it climbs
     */
    public record Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                         double stride, double airborne, double swim, double crouch, double land, double glide, Life life,
                         double descend, double touchdown, Soar soar, double rise, Carriage carriage, Flow flow) {
        public Motion {
            if (life == null) life = Life.NONE;
        }

        public Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                      double stride, double airborne, double swim, double crouch, double land, double glide, Life life,
                      double descend, double touchdown, Soar soar, double rise) {
            this(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, life, descend, touchdown, soar, rise, Carriage.NONE, Flow.NONE);
        }

        public Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                      double stride, double airborne, double swim, double crouch, double land, double glide, Life life,
                      double descend, double touchdown, Soar soar) {
            this(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, life, descend, touchdown, soar, 0);
        }

        public Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                      double stride, double airborne, double swim, double crouch, double land, double glide, Life life,
                      double descend, double touchdown) {
            this(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, life, descend, touchdown, Soar.NONE);
        }

        public Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                      double stride, double airborne, double swim, double crouch, double land, double glide, Life life) {
            this(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, life, 0, 0);
        }

        /** A walking or standing motion on the ground (the editor preview and older callers). */
        public Motion(double cyclePhase, double timeSeconds, double bend, double moving) {
            this(cyclePhase, timeSeconds, bend, moving, 1, 0, 0, 0, 0, 0);
        }

        public Motion(double cyclePhase, double timeSeconds, double bend, double moving,
                      double stride, double airborne, double swim, double crouch, double land, double glide) {
            this(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, Life.NONE);
        }

        public Motion withLife(Life l) {
            return new Motion(cyclePhase, timeSeconds, bend, moving, stride, airborne, swim, crouch, land, glide, l, descend, touchdown, soar, rise, carriage, flow);
        }
    }

    // ------------------------------------------------------------------------------------- on its feet

    /** How steeply a climber's back stands, radians: nearly upright, with its belly to the ladder. */
    static final double CLIMB_PITCH = Math.toRadians(80);

    /**
     * How far a body on its feet leans over into a turn, radians, positive to its right. Turn all that is drawn of it about the ground
     * under its middle by this: {@link #pose} has already put the feet where they then come down on the ground.
     */
    public double lean(Motion m) {
        double roll = plan.legs().size() < 2 || plan.legs().size() > 4 ? 0 : WALK_ROLL * m.flow().walk() * m.moving() * Math.sin(2 * Math.PI * (m.cyclePhase() - 0.05));
        return (m.carriage().lean() + roll) * (1 - m.airborne()) * (1 - m.swim()) * (1 - m.carriage().climb()) * (1 - Math.min(1, Math.abs(m.life().fight(FightPose.Ch.ON))));
    }

    /** Where a climber hangs: turned nose up about its middle by {@code pitch}, and moved up and back from the wall, in rig units. */
    public record Hang(double pitch, double up, double back) {}

    /**
     * A climber walks up the wall: the ground it stands on is tipped up to be the ladder. A body that stands upright already is tipped the less.
     *
     * @param wall how far the ladder is from the middle of where it stands, in rig units
     * @return null for a body that doesn't climb
     */
    public Hang hang(Motion m, double wall) {
        double k = m.carriage().climb();
        if (k <= 1e-3) return null;
        Vec3 back = spinePoint(0.9).sub(spinePoint(0.1));
        double stands = Math.max(0, Math.min(CLIMB_PITCH, Math.atan2(back.y(), Math.max(1e-6, back.z()))));
        double pitch = CLIMB_PITCH - stands, len = genome.spineLength();
        // Its feet, or its belly, are on the ladder, and its hind end no lower than it stood.
        double out = plan.legs().isEmpty() || pitch < 0.5 ? genome.maxRadius() : bodyHeight;
        double up = Math.max(0, len / 2 * Math.sin(pitch) - bodyHeight * (1 - Math.cos(pitch)));
        return new Hang(pitch * k, up * k, (out - wall) * Math.min(1, 1.6 * k)); // back from the wall first, so that its head doesn't go through
    }

    // ------------------------------------------------------------------------------------- flight

    /** Wingbeats per second for full wings; the look beats the wings on the same clock so the body rides each stroke. */
    public static final double FLAP_HZ = 3;
    /** How far the body rises and falls with each wingbeat, as a fraction of standing height (at least 0.05 blocks). */
    static final double FLAP_BOB = 0.12;
    /** Nose-up tip on each downstroke, and the most a winged body banks into a turn, radians. */
    static final double FLAP_PITCH = 0.12, MAX_BANK = 0.6;
    /** A landing flare tips the nose up this far, radians. */
    static final double FLARE_PITCH = 0.35;
    /** Just after touchdown the body rocks back this far, radians, as the wings brake. */
    static final double TOUCHDOWN_PITCH = 0.12;

    /**
     * How much the body is flying, 0..1: airborne with wings, and not swimming. Wingless bodies never fly; they
     * keep the plain jump and fall pose.
     */
    public double flight(Motion m) {
        return winged ? m.airborne() * (1 - m.swim()) : 0;
    }

    /** The wingbeat's phase angle, radians; the wings are highest at a quarter and lowest at three quarters. */
    public static double flapAngle(double timeSeconds) {
        return 2 * Math.PI * FLAP_HZ * timeSeconds;
    }

    /**
     * Extra nose-up body pitch from flight, radians: a tip up on each downstroke, a level hold in a glide with a
     * slow porpoise, and a flare as the feet reach for the ground.
     */
    public double flightPitch(Motion m) {
        double fly = flight(m), beat = fly * (1 - m.glide()), hold = fly * m.glide();
        double t = m.timeSeconds();
        return -FLAP_PITCH * beat * Math.cos(flapAngle(t))
                + 0.04 * hold * Math.sin(2 * Math.PI * 0.35 * t)
                + 0.2 * fly * m.soar().heave()
                + FLARE_PITCH * fly * m.descend() * (1 - 0.3 * m.glide()) * (1 - m.soar().tuck()) + TOUCHDOWN_PITCH * touchdownCurve(m.touchdown()) * (winged ? 1 : 0)
                + fly * m.flow().skid() * (0.16 + 0.05 * Math.sin(2 * Math.PI * 1.3 * t)) + fly * m.flow().nose();
    }

    /**
     * Bank angle from flight, radians, positive dips the creature's right side: it leans into turns, and rocks
     * gently in a glide.
     */
    public double flightRoll(Motion m) {
        double fly = flight(m);
        double bank = MAX_BANK * Math.max(-1, Math.min(1, m.bend() / 0.8)) * (1 - m.glide()) + m.soar().bank();
        double rock = 0.04 * m.glide() * (1 - m.soar().tuck()) * Math.sin(2 * Math.PI * 0.4 * m.timeSeconds() + 0.7);
        return fly * (bank + rock);
    }

    /** The wing flare after touchdown, 0..1. */
    public static double touchdownFlare(double touchdown) { return touchdownCurve(touchdown); }

    /** The flare after touchdown rises fast and settles: 0 at the start and end of the 0..1 countdown. */
    static double touchdownCurve(double k) {
        return k <= 0 || k >= 1 ? 0 : Math.sin(Math.PI * Math.sqrt(1 - k));
    }

    /** Feet off the ground (jumping, falling, swimming) blend toward hanging this far below the hips, as a fraction of reach. */
    static final double HANG_FRACTION = 0.75;
    /** Sneaking lowers the body by this fraction of its standing height; a hard landing by up to this much. */
    static final double SNEAK_DROP = 0.2, LAND_DROP = 0.3;
    /** Paddling strokes: how far a foot sweeps fore and aft, and up and down, as fractions of leg reach. */
    static final double PADDLE_REACH = 0.45, PADDLE_LIFT = 0.2;
    /** Up-and-down bob of a floating body, in blocks. */
    static final double SWIM_BOB = 0.035;
    /** Sideways undulation for legless bodies and swimmers, as a fraction of body length. */
    static final double WAVE = 0.07;

    /** How far the body can tilt to follow terrain, as rise over run. */
    static final double MAX_SLOPE = 0.6;

    public Pose pose(Motion m, GroundHeight ground) { return pose(m, ground, 0); }

    /**
     * @param lift how much higher than its spine alone asks for the body is held, so that nothing it wears is in the ground
     *             ({@link dev.primordia.core.look.CreatureLook#lift}); its legs grow by as much, so its feet stay on the ground
     */
    public Pose pose(Motion m, GroundHeight land, double lift) {
        double climb = m.carriage().climb(), leans = lean(m), cl = Math.cos(leans), sl = Math.sin(leans);
        // What a climber walks on is the ladder, which is flat.
        GroundHeight ground = climb > 0 ? (x, z) -> land.at(x, z) * (1 - climb) : land;
        double free = Math.max(m.airborne(), m.swim()); // 0 = feet on the ground, 1 = hanging or paddling
        // Off the ground, stop following the terrain below (it may be far away); fully let go by 80% free.
        double onGround = 1 - smooth(Math.min(1, free * 1.25));
        Terrain fitted = onGround <= 0 ? new Terrain(0, 0) : fitTerrain(ground);
        Terrain terrain = new Terrain(fitted.lift() * onGround, fitted.slope() * onGround);
        Life life = m.life();
        // A troop lets go of its fight in the air; an apex leaps, swims and dies there, and does it in its own way.
        FightPose fight = apex ? life.fight() : life.fight().times(onGround);
        double leaps = m.airborne() * (1 - m.swim()) * (1 - flight(m)), folded = fight.get(FightPose.Ch.FOLD);
        double t = m.timeSeconds(), still = 1 - m.moving();
        Flow flow = m.flow();
        double walkBob = apex ? -0.02 * Math.cos(4 * Math.PI * m.cyclePhase()) * m.moving() : 0; // any other body has one for each point of its spine, see stream
        double duty = flow.duty(plan);
        // Resting bodies breathe slower and deeper.
        double breathe = (0.012 + 0.012 * life.rest()) * Math.sin(2 * Math.PI * (0.25 - 0.1 * life.rest()) * t) * still * (1 + 0.6 * fight.get(FightPose.Ch.FIDGET));
        // Asleep: a deep sigh now and then, and the body curls round to its sleeping side, head toward tail.
        breathe += SIGH * sigh(life.seed(), t) * life.rest();
        double bend = m.bend() + SLEEP_CURL * life.rest() * life.sleepSide() + fight.get(FightPose.Ch.TWIST);
        Extra extra = extra(m, life, onGround);
        extra = new Extra(extra.slope(), extra.sway(), extra.back(), extra.shake(), extra.time(), flight(m), m.glide(), flapAngle(t), apex ? null : stream(m, duty, onGround));

        Extra calm = new Extra(extra.slope(), extra.sway(), extra.back(), 0, 0); // what its legs hold up, without what its steps send through it

        // Floating bodies rise and fall gently on the water.
        double floatBob = SWIM_BOB * Math.sin(2 * Math.PI * 0.5 * m.timeSeconds()) * m.swim();
        // Flying bodies rise on each downstroke and sink on the upstroke; a glide drifts slowly up and down.
        double fly = flight(m), beat = fly * (1 - m.glide()), hold = fly * m.glide();
        double flap = flapAngle(t);
        double flapBob = Math.max(0.05, FLAP_BOB * bodyHeight) * (-Math.sin(flap) * beat + (0.3 * Math.sin(2 * Math.PI * 0.35 * t) + 1.2 * m.soar().heave()) * hold);
        double bob = (walkBob + breathe) * (1 - m.airborne()) + floatBob + flapBob;
        // Legless bodies slither, and every body undulates while swimming, harder when it swims forward.
        double waveAmp = WAVE * genome.spineLength() * Math.max(plan.legs().isEmpty() ? m.moving() : 0, m.swim() * (0.7 + 0.8 * m.moving())) * (1 + 0.6 * flow.run()) * (1 - 0.8 * flow.slide());

        double level = level(m);
        Vec3[] line = level > 1e-3 ? stretched(level) : null;

        // Pass 1: hips and foot targets at the fitted body height.
        int n = plan.legs().size();
        // In a fight the body leans about its hind legs, and goes forward over its feet as far as the legs allow; the rest is a step.
        double len = genome.spineLength(), over = fight.get(FightPose.Ch.REACH) * len, step0 = fight.get(FightPose.Ch.STEP) * len;
        double meanReach = plan.legs().stream().mapToDouble(l -> l.leg().reach()).average().orElse(0);
        double braced = clampTo(over, OVER_FEET * meanReach);
        double turned = Math.toRadians(fight.get(FightPose.Ch.SPIN)); // a step goes towards the foe, whichever way it has turned
        Vec3 ahead = new Vec3(-step0 * Math.sin(turned), 0, over + step0 * Math.cos(turned));
        double up = fight.get(FightPose.Ch.LEAN), lean = Math.atan(reared(up) + (up - reared(up)) * fight.get(FightPose.Ch.FEET));
        // Without legs it can't rear about its hind feet: its hind end stays on the ground and the rest rises in a curve, as a snake's does.
        boolean coils = n == 0 && lean > 0;
        Vec3 about = coils ? spinePoint(COIL_FROM) : lean == 0 || n == 0 ? new Vec3(0, bodyHeight, 0) : spinePoint(plan.legs().stream().mapToDouble(l -> l.leg().seg()).min().orElse(0.5));
        int paws = fight.get(FightPose.Ch.PAW) * still <= 0.01 ? -1 : frontLeg(life.sleepSide());
        // With more than two legs the hindmost pair kicks, with two only one of them.
        double rearmost = plan.legs().stream().mapToDouble(l -> l.leg().seg()).min().orElse(0);
        int kicks = n == 2 ? plan.legs().get(0).leg().index() : -1;
        Vec3[] attach = new Vec3[n], hip = new Vec3[n], target = new Vec3[n];
        boolean[] planted = new boolean[n];
        Tread[] tread = new Tread[n];
        Vec3[] lanes = stand;
        double crouch = 0, sway = 0, ledge = 0;
        for (int i = 0; i < n; i++) {
            attach[i] = shape(tipped(spineAt(line, plan.legs().get(i).leg().seg()), about, lean), terrain, bend, bob, waveAmp, m.cyclePhase(), extra).add(ahead);
            sway += (attach[i].x() - ahead.x()) / n;
        }
        for (int i = 0; i < n; i++) {
            GaitPlanner.LegPhase lp = plan.legs().get(i);
            GaitPlanner.Leg leg = lp.leg();
            double r = radiusAt(leg.seg());
            hip[i] = attach[i].add(new Vec3(leg.side() * r * 0.8, -r * HIP_DROP, 0));

            double phase = m.cyclePhase() + flow.offset(plan, lp);
            planted[i] = FootCycle.isPlanted(phase, duty);
            // Longer strides at speed; the cycle frequency accounts for it so planted feet still don't slide.
            double stride = plan.stepLength() * Math.max(1, m.stride());
            Vec3 step = FootCycle.footOffset(phase, duty, stride, (LIFT_FRACTION + RUN_LIFT * flow.run() + WALK_LIFT * flow.walk()) * leg.reach());
            if (flow.run() > 0 && !planted[i]) { // a running foot is flung up behind as it leaves the ground, and reaches out before it comes down
                double s = (FootCycle.wrap(phase) - duty) / (1 - duty);
                step = step.add(new Vec3(0, 0.16 * Math.sin(2 * Math.PI * s) * (1 - s), -0.2 * Math.sin(Math.PI * s) * Math.cos(Math.PI * s)).scale(flow.run() * leg.reach()));
                if (step.y() < 0) step = new Vec3(step.x(), 0, step.z());
            }
            if (!apex) { // standing still the feet come in under the hips; an apex's stance is part of its sculpture
                double walking = Math.min(1, 4 * m.moving());
                step = new Vec3(step.x(), step.y() * walking, step.z() * (STANCE + (1 - STANCE) * walking));
            }
            if (flow.slide() > 0) { // down on its haunches: the front feet held out before it, one ahead of the other, and the hind ones drawn up under it
                boolean front = leg.seg() > FRONT_LEG_SEG || n == 2;
                double out = (front ? 0.95 : 0.55) + (i % 2 == 0 ? 0.13 : -0.13) + 0.02 * Math.sin(2 * Math.PI * 9 * t + 2 * i);
                step = step.add(new Vec3(0, 0, out * leg.reach()).sub(step).scale(flow.slide()));
            }
            Vec3 lane = lanes == null || leg.index() >= lanes.length ? Vec3.ZERO : lanes[leg.index()];
            double fx = hip[i].x() + leg.side() * (splay * leg.reach() + lane.x()) - (lanes == null ? 0 : KEEP_LANE * onGround * (attach[i].x() - ahead.x() - sway)), fz = hip[i].z() - braced + step.z() + lane.z();
            Vec3 grounded = onGround <= 0 ? Vec3.ZERO : new Vec3(fx, ground.at(fx, fz) + step.y(), fz);
            // Off the ground the feet hang under the hips: tucked in the air, paddling in water. A paddle is a
            // round stroke (forward high, back low) as wide as a good share of the leg, so it reads from afar.
            double paddle = m.swim() * (1 - m.airborne() * 0.5);
            double a = 2 * Math.PI * phase;
            double strokeZ = PADDLE_REACH * leg.reach() * Math.cos(a), strokeY = PADDLE_LIFT * leg.reach() * Math.sin(a);
            Vec3 hanging0 = new Vec3(fx + leg.side() * (0.1 * leg.reach() * paddle - lane.x()),
                    hip[i].y() - HANG_FRACTION * leg.reach() + (strokeY * paddle + 0.5 * step.y() * (1 - paddle)) * (1 - m.airborne()),
                    hip[i].z() + strokeZ * paddle - 0.15 * leg.reach() * m.airborne());
            Vec3 hanging = hanging0;
            if (leaps > 0) hanging = hanging.add(leaping(m.rise(), flow.pounce(), hip[i], leg, i).sub(hanging).scale(leaps));
            if (fly > 0) {
                // Flying: front legs fold up under the chest and hind legs trail back along the belly, rocking a
                // little with each stroke; coming down they swing forward and reach for the ground.
                boolean front = leg.seg() > FRONT_LEG_SEG;
                double rock = 0.06 * leg.reach() * Math.sin(flap - 1.2) * beat;
                Vec3 tucked = front
                        ? new Vec3(hip[i].x() + leg.side() * 0.05 * leg.reach(), hip[i].y() - 0.35 * leg.reach() + rock, hip[i].z() + 0.3 * leg.reach())
                        : new Vec3(hip[i].x() + leg.side() * 0.05 * leg.reach(), hip[i].y() - 0.3 * leg.reach() + rock, hip[i].z() - 0.75 * leg.reach());
                Vec3 reaching = new Vec3(fx, hip[i].y() - 0.95 * leg.reach(), hip[i].z() + 0.25 * leg.reach());
                if (flow.skid() > 0) // braced against the water, one foot a little before the other, and shaken by it
                    reaching = reaching.add(new Vec3(leg.side() * 0.08, 0.1 + 0.05 * Math.sin(2 * Math.PI * 7 * t + 2.1 * i), 0.24 + 0.14 * Math.sin(2 * Math.PI * 1.3 * t + Math.PI * (i % 2))).scale(flow.skid() * leg.reach()));
                // In a glide all of them stream out behind, close under the body.
                Vec3 trailing = new Vec3(hip[i].x() - leg.side() * 0.04 * leg.reach(), hip[i].y() - (front ? 0.1 : 0.06) * leg.reach(), hip[i].z() - (front ? 0.7 : 0.97) * leg.reach());
                tucked = tucked.add(trailing.sub(tucked).scale(m.glide()));
                Vec3 inAir = tucked.add(reaching.sub(tucked).scale(m.descend()));
                hanging = hanging.add(inAir.sub(hanging).scale(fly));
            }
            hanging = hanging.add(new Vec3(leg.side() * lane.x(), 0, lane.z())); // the same lanes off the ground
            if (lanes != null) hanging = new Vec3(leg.side() * Math.max(leg.side() * hanging.x(), leg.side() * fx), hanging.y(), hanging.z()); // folded up, no nearer to the one across from it
            if (leans != 0) grounded = new Vec3(grounded.x() * cl - grounded.y() * sl, grounded.y() * cl + grounded.x() * sl, grounded.z()); // the body leans over its feet, and they stay
            target[i] = grounded.scale(onGround).add(hanging.scale(1 - onGround));
            if (i == paws) {
                // Scraping the ground: up and forward, then hard back along it.
                double k = fight.get(FightPose.Ch.PAW) * still, s = 2 * Math.PI * 1.6 * t;
                target[i] = target[i].add(new Vec3(0, 0.16 * leg.reach() * Math.max(0, Math.sin(s)) * k, 0.22 * leg.reach() * Math.cos(s) * k));
            }
            double feet = leg.seg() > FRONT_LEG_SEG ? fight.get(FightPose.Ch.FEET) : 0, kick = leg.index() == kicks || plan.legs().size() > 2 && leg.seg() <= rearmost + 0.02 ? fight.get(FightPose.Ch.KICK) : 0;
            feet *= 1 - leaps; // in a leap they have enough to do
            kick *= 1 - leaps;
            if (feet > 0) target[i] = target[i].add(new Vec3(0, 0.6 * leg.reach() * feet, 0.3 * leg.reach() * feet));
            if (kick > 0) target[i] = target[i].add(new Vec3(0, 0.75 * leg.reach() * kick, -0.95 * leg.reach() * kick));
            // Drawn in against the body, as those of something that has no more use for them.
            if (folded > 0) target[i] = target[i].add(new Vec3(hip[i].x() + leg.side() * 0.12 * leg.reach(), hip[i].y() - 0.4 * leg.reach(), hip[i].z() + (i % 2 == 0 ? 0.16 : -0.06) * leg.reach()).sub(target[i]).scale(folded));
            // Dreaming: now and then the paws paddle as if running.
            double dream = dream(life.seed(), t) * life.rest() * onGround;
            if (dream > 0) target[i] = target[i].add(new Vec3(0, 0, 0.12 * leg.reach() * dream * Math.sin(2 * Math.PI * 5 * t + i * 1.7)));
            // Scratching: one hind leg on the sleeping side lifts to scratch behind the shoulder.
            double scratch = life.actHold(Personality.Act.SCRATCH) * onGround;
            if (scratch > 0 && i == scratchLeg(life.sleepSide())) {
                Vec3 itch = new Vec3(hip[i].x() + leg.side() * 0.25 * leg.reach(), hip[i].y() - 0.15 * leg.reach(),
                        hip[i].z() + 0.55 * leg.reach() + 0.12 * leg.reach() * Math.sin(2 * Math.PI * 7 * t));
                target[i] = target[i].add(itch.sub(target[i]).scale(scratch));
                planted[i] = false;
            }

            // Standing, with nothing else to do; an apex's feet are part of its sculpture, and one that sits, slides or fights has them still.
            double calm0 = still * onGround * (1 - life.rest()) * (1 - Math.min(1, Math.abs(fight.get(FightPose.Ch.ON)))), walks = Math.min(1, 4 * m.moving()) * (1 - flow.slide());
            tread[i] = apex ? Tread.FLAT : Tread.of(phase, duty, walks, 1 - onGround, m.swim(), Math.max(climb, i == paws ? fight.get(FightPose.Ch.PAW) * still : scratch), step.y(), calm0, t, life.seed() * 31 + i * 377L);

            if (onGround > 0 && apex && planted[i]) crouch = Math.max(crouch, crouchNeeded(hip[i], target[i], leg) * onGround);
            else if (onGround > 0 && !apex) {
                Vec3 held = shape(tipped(spineAt(line, leg.seg()), about, lean), terrain, bend, 0, 0, 0, calm).add(ahead).add(hip[i].sub(attach[i]));
                double even = walkingCrouch(m, leg, stride, step.z(), held, braced, ground, lane);
                // Over an edge the foot goes further down than where it stands at rest, and the body goes down with it, little by little as the foot comes down.
                double under = ground.at(fx, fz), edge = Math.min(1, Math.max(0, Math.max(ground.at(fx, hip[i].z() - braced), terrain.lift() + terrain.slope() * fz) - under) / 0.04);
                if (edge > 0) {
                    double s = planted[i] ? 0 : (FootCycle.wrap(phase) - duty) / (1 - duty), weight = smooth(Math.max(0, Math.max(1 - s / 0.4, 1 - (1 - s) / 0.4)));
                    ledge = Math.max(ledge, edge * weight * onGround);
                    even += edge * weight * Math.max(0, crouchNeeded(hip[i], new Vec3(target[i].x(), target[i].y() - step.y() * onGround, target[i].z()), leg) - even);
                }
                crouch = Math.max(crouch, even * onGround);
            }
        }
        // Pass 2: crouch just enough that every planted foot reaches the ground (e.g. stepping off a ledge).
        double most = MAX_CROUCH + EDGE_CROUCH * ledge;
        crouch = Math.min(crouch, most * bodyHeight);
        // Sneaking and landing lower the body on bent legs (crawlers just flatten a little).
        // Resting lies down; a flinch ducks a little.
        // Tells: a pouncer sinks onto its haunches, a charger drops its shoulders; a spent body sags.
        double squat = (flow.sink() * (1 + fight.get(FightPose.Ch.WEIGHT)) + slideLow() * flow.slide() + RUN_LOW * (1 + fight.get(FightPose.Ch.STOOP)) * flow.run() * (1 - Math.min(1, Math.abs(fight.get(FightPose.Ch.ON)))) + SNEAK_DROP * m.crouch() + LAND_DROP * m.land() * (1 + fight.get(FightPose.Ch.WEIGHT)) + REST_DROP * life.rest() + HURT_DROP * life.hurt()
                + low(fight.get(FightPose.Ch.SINK)) * (1 - 1.5 * Math.max(0, clampTo(fight.get(FightPose.Ch.LEAN), 0.4))) // rearing up, it can't crouch as well
                + TELL_CROUCH * life.windup(dev.primordia.core.companion.MoveRules.Pose.CROUCH) + 0.1 * life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW) + SPENT_DROP * life.spent()
                + 0.1 * life.windup(dev.primordia.core.companion.MoveRules.Pose.SWIPE) + 0.08 * life.windup(dev.primordia.core.companion.MoveRules.Pose.TAIL_HIGH)
                // Idle acts: sitting settles the rear, a stretch dips low, a scratch sits back a little.
                + 0.14 * life.actHold(Personality.Act.SIT) + 0.1 * life.actHold(Personality.Act.STRETCH) + 0.1 * life.actHold(Personality.Act.SCRATCH))
                * onGround * (n == 0 ? 0.3 : 1);
        double maxCrouch = MAX_CROUCH + (REST_DROP + 0.1 - MAX_CROUCH) * Math.min(1, life.rest());
        maxCrouch = Math.max(maxCrouch, slideLow() * flow.slide());
        crouch = Math.min(crouch + squat * bodyHeight, Math.max(most, maxCrouch) * bodyHeight);
        // A celebration hops the whole body, feet and all.
        double hop = CELEBRATE_HOP * bodyHeight * Math.abs(Math.sin(2 * Math.PI * 0.9 * t)) * life.celebrate() * onGround
                // A playful hop on the spot: three quick bounces.
                + 0.7 * CELEBRATE_HOP * bodyHeight * Math.abs(Math.sin(Math.PI * 3 * life.actT())) * life.actHold(Personality.Act.HOP) * onGround
                + hop(fight.get(FightPose.Ch.HOP)) * bodyHeight;
        double rise = hop - crouch + lift;
        if (n == 0 && onGround > 0) {
            // It lies on its belly: a dip, a nod or a breath may tip it, but never press any of it into the ground.
            double under = 0;
            for (int i = 0; i <= 16; i++) {
                Vec3 p = shape(tipped(spineAt(line, i / 16.0), about, coils ? lean * coil(i / 16.0) : lean), terrain, bend, bob, waveAmp, m.cyclePhase(), extra).add(ahead);
                under = Math.max(under, terrain.lift() + terrain.slope() * p.z() + radiusAt(i / 16.0) - p.y() - (hop - crouch));
            }
            rise += under * onGround;
        }
        Vec3 down = new Vec3(0, rise, 0);

        List<Vec3> spine = new ArrayList<>();
        for (int i = 0; i <= 8; i++) {
            // A long neck is added after the body is shaped, so a turn or a slope does not fling its far end about.
            Vec3 raise = neckRaise(i / 8.0);
            spine.add(shape(tipped(spineAt(line, i / 8.0).sub(raise), about, coils ? lean * coil(i / 8.0) : lean), terrain, bend, bob, waveAmp, m.cyclePhase(), extra).add(ahead).add(raise).add(down));
        }

        List<LegPose> legs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            GaitPlanner.Leg leg = plan.legs().get(i).leg();
            Vec3 h = hip[i].add(down);
            // A body held higher stands on legs that much longer, bent as before: its feet never leave the ground for it.
            double bone = BONE_FRACTION * (leg.reach() + Math.max(0, lift) / STAND_FRACTION);
            Vec3 lifted = target[i].add(new Vec3(0, hop, 0));
            Vec3 knee = LegIK.solveKnee(h, lifted, bone, bone, poleFor(leg));
            Vec3 foot = LegIK.reachedFoot(h, lifted, bone, bone);
            legs.add(new LegPose(leg, attach[i].add(down), h, knee, foot, planted[i] && hop < 0.01, fly * m.glide() * (1 - m.descend()), tread[i]));
        }
        return new Pose(spine, legs, bodyHeight + terrain.lift() + rise);
    }

    /**
     * Where a foot is in a leap. Off the ground the hind legs push until they are stretched out behind and the front ones fold under the chest;
     * over the top all of them are drawn up; and on the way down they reach out ahead for the ground, the front ones first.
     */
    private Vec3 leaping(double rise, double pounce, Vec3 hip, GaitPlanner.Leg leg, int i) {
        boolean front = leg.seg() > FRONT_LEG_SEG && plan.legs().stream().anyMatch(l -> l.leg().seg() <= FRONT_LEG_SEG);
        double r = leg.reach(), out = leg.side() * r, late = (i % 2 == 0 ? 1 : -1) * 0.07; // never all of them at once
        Vec3 push = front ? new Vec3(0.25 * splay * out, -0.45 * r, (0.35 + late) * r) : new Vec3(0.35 * splay * out, -0.78 * r, (-0.88 + late) * r),
                tuck = front ? new Vec3(0.4 * splay * out, (-0.42 + late) * r, 0.3 * r) : new Vec3(0.5 * splay * out, (-0.3 + late) * r, 0.18 * r),
                reach = front ? new Vec3(0.8 * splay * out, -0.88 * r, (0.42 + late) * r) : new Vec3(0.9 * splay * out, -0.8 * r, (0.55 + late) * r);
        if (pounce > 0) { // stretched out from the claws of its front feet to those of its hind ones, till they swing under it to land
            push = push.add((front ? new Vec3(0.2 * splay * out, -0.22 * r, (0.9 + late) * r) : new Vec3(0.25 * splay * out, -0.42 * r, (-0.88 + late) * r)).sub(push).scale(pounce));
            tuck = tuck.add((front ? new Vec3(0.25 * splay * out, -0.35 * r, (0.88 + late) * r) : new Vec3(0.3 * splay * out, -0.3 * r, (-0.85 + late) * r)).sub(tuck).scale(pounce));
            if (!front) reach = reach.add(new Vec3(0.5 * splay * out, -0.6 * r, (0.1 + late) * r).sub(reach).scale(pounce));
        }
        double k = Math.max(-1, Math.min(1, rise));
        return hip.add(k > 0 ? tuck.add(push.sub(tuck).scale(smooth(k))) : tuck.add(reach.sub(tuck).scale(smooth(-k))));
    }

    /** How low a body slides, of its height: until its belly nearly brushes the ground, sitting back as it is. */
    private double slideLow() {
        double clear = bodyHeight - radiusAt(0.4) * 1.1 - SLIDE_NOSE * 0.3 * genome.spineLength();
        return Math.max(0.1, Math.min(SLIDE_LOW, clear / Math.max(1e-6, bodyHeight)));
    }

    /** How far a fighting body goes over its planted feet, of its legs' reach. */
    static final double OVER_FEET = 0.4;

    /** How deep a fighting body gets down: past a sixth of its height only a quarter as far as it means to, or thick legs would fold into the ground. */
    private static double low(double sink) { return sink <= 0.17 ? sink : 0.17 + 0.25 * (sink - 0.17); }

    /** Off the ground, or into it with its legs pulled in; a little below none is only the swing of a pose settling. */
    private static double hop(double hop) { return Math.max(hop, 0) + Math.min(hop + 0.1, 0); }

    /** How far it rears up, likewise: what is behind its hind legs goes down as the rest goes up. */
    private static double reared(double lean) { return lean <= 0.2 ? lean : 0.2 + 0.6 * (lean - 0.2); }

    private static double clampTo(double v, double most) { return Math.max(-most, Math.min(most, v)); }

    /** Where along a legless body its rise begins, and how much of the whole lean a point of its spine has: none behind that, all of it near the head. */
    public static final double COIL_FROM = 0.3;

    public static double coil(double s) {
        double k = Math.max(0, Math.min(1, (s - COIL_FROM) / 0.45));
        return k * k * (3 - 2 * k);
    }

    /** A point of the body turned nose up by an angle about another. */
    private static Vec3 tipped(Vec3 p, Vec3 about, double angle) {
        if (angle == 0) return p;
        double y = p.y() - about.y(), z = p.z() - about.z(), sin = Math.sin(angle), cos = Math.cos(angle);
        return new Vec3(p.x(), about.y() + y * cos + z * sin, about.z() + z * cos - y * sin);
    }

    /** The front-most leg on one side of a body with front legs, or -1. */
    private int frontLeg(int side) {
        int best = -1;
        double seg = FRONT_LEG_SEG;
        for (int i = 0; i < plan.legs().size(); i++) {
            GaitPlanner.Leg l = plan.legs().get(i).leg();
            if (Math.signum(l.side()) == side && l.seg() > seg) {
                seg = l.seg();
                best = i;
            }
        }
        return best;
    }

    /** How far the whole body is turned to its right by what it does, degrees: whoever draws it turns it. */
    public static double spin(Motion m) {
        return m == null ? 0 : m.life().fight(FightPose.Ch.SPIN) * (1 - m.swim());
    }

    /** How far the whole body is rolled over onto its right side by a fall, degrees: whoever draws it rolls it. */
    public static double keel(Motion m) {
        return m == null ? 0 : m.life().fight(FightPose.Ch.KEEL);
    }

    /** How far a body that keels over is lifted, so that its flank lies on the ground, and its back if it rolls on. */
    public double flank(Motion m) {
        double widest = 0;
        for (int i = 1; i < 8; i++) widest = Math.max(widest, radiusAt(i / 8.0));
        double over = Math.toRadians(keel(m));
        return widest * Math.abs(Math.sin(over)) + (bodyHeight + widest) * Math.max(0, -Math.cos(over));
    }

    /** How much of the curve its body makes, into a turn or as it walks, the feet don't follow where they have lanes: one would come into another's. */
    static final double KEEP_LANE = 0.8;

    /** The most the body may crouch, as a fraction of its standing height. */
    static final double MAX_CROUCH = 0.4;

    /** How much further it crouches for a foot that goes down over an edge. */
    static final double EDGE_CROUCH = 0.13;

    /** How far out of the half step a walking body bends its legs for; beyond that a foot comes up on its toes. */
    private static final double TOES = 0.9;

    /**
     * How far the hip must drop for a leg to walk, the same all through the step: a body that sank for every foot as it came down would twitch with
     * each of them. Standing, for the foot as it stands.
     */
    private double walkingCrouch(Motion m, GaitPlanner.Leg leg, double stride, double at, Vec3 hip, double braced, GroundHeight ground, Vec3 lane) {
        double walking = Math.min(1, 4 * m.moving()), out = Math.abs(at) + (TOES * stride / 2 - Math.abs(at)) * walking + Math.abs(lane.z());
        double fx = hip.x() + leg.side() * (splay * leg.reach() + lane.x()), fz = hip.z() - braced, reach = 2 * BONE_FRACTION * leg.reach() * 0.98;
        double wide = Math.min(0.8 * reach, Math.hypot(fx - hip.x(), out + Math.abs(braced)));
        return Math.max(0, hip.y() - ground.at(fx, fz) - Math.sqrt(reach * reach - wide * wide));
    }

    /** How far the hip must drop for a straight-ish leg (98% of full length) to reach the target. */
    static double crouchNeeded(Vec3 hip, Vec3 target, GaitPlanner.Leg leg) {
        double reach = 2 * BONE_FRACTION * leg.reach() * 0.98;
        double dx = hip.x() - target.x(), dz = hip.z() - target.z();
        double horizontal2 = dx * dx + dz * dz;
        if (horizontal2 >= reach * reach) return 0; // too far sideways; crouching won't help
        double allowedHipY = target.y() + Math.sqrt(reach * reach - horizontal2);
        return Math.max(0, hip.y() - allowedHipY);
    }

    /** Body lift and tilt fitted to the ground under the feet's rest positions. */
    record Terrain(double lift, double slope) {}

    Terrain fitTerrain(GroundHeight ground) { return fitTerrain(restFeet(), ground); }

    /** Where it asks for the ground: under each leg's foot at rest, or under both ends of a body with no legs. */
    Vec3[] restFeet() {
        if (plan.legs().isEmpty()) return new Vec3[]{new Vec3(0, 0, -genome.spineLength() / 2), new Vec3(0, 0, genome.spineLength() / 2)};
        Vec3[] out = new Vec3[plan.legs().size()];
        for (int i = 0; i < out.length; i++) {
            GaitPlanner.Leg leg = plan.legs().get(i).leg();
            out[i] = new Vec3(leg.side() * (radiusAt(leg.seg()) * 0.8 + splay * leg.reach()), 0, spinePoint(leg.seg()).z());
        }
        return out;
    }

    static Terrain fitTerrain(Vec3[] feet, GroundHeight ground) {
        // Least-squares line through (z, height) of each rest foot: lift at z = 0, slope along z.
        double n = 0, sz = 0, sh = 0, szz = 0, szh = 0;
        for (Vec3 foot : feet) {
            double z = foot.z(), h = ground.at(foot.x(), z);
            n++; sz += z; sh += h; szz += z * z; szh += z * h;
        }
        double denom = n * szz - sz * sz;
        double slope = Math.abs(denom) < 1e-9 ? 0 : (n * szh - sz * sh) / denom;
        slope = clampSlope(slope);
        double lift = (sh - slope * sz) / n;
        return new Terrain(lift, slope);
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    private static double clampSlope(double s) { return Math.max(-MAX_SLOPE, Math.min(MAX_SLOPE, s)); }

    /** Applies terrain lift and tilt, sideways bend, vertical bob and the life layer to a rest-pose spine point. */
    private Vec3 shape(Vec3 p, Terrain t, double bend, double bob, double waveAmp, double cyclePhase, Extra e) {
        double len = Math.max(0.1, genome.spineLength());
        // A travelling wave runs from head to tail; the head moves least so the view stays steady.
        double along = 0.5 - p.z() / len; // 0 at the head, 1 at the tail
        double wave = waveAmp * along * Math.sin(2 * Math.PI * (cyclePhase - along));
        // A wet shake twists the body in opposite directions front and back.
        double shake = e.shake() * len * Math.sin(2 * Math.PI * 6 * e.time()) * (along - 0.5);
        Stream s = e.stream();
        double fore = Math.max(0, 0.5 - along) * 2, aft = Math.max(0, along - 0.5) * 2;
        if (s != null && s.flow() != Flow.NONE) { // the neck is ahead of the turn, and the tail has not come to it yet
            double turn = s.bend(), tail = Math.min(1, aft), mid = s.flow().mid() - turn, tip = s.flow().tip() - turn;
            bend += (s.flow().look() - turn) * 0.8 * Math.min(1, fore) + (tail < 0.5 ? mid * 2 * tail : mid + (tip - mid) * (2 * tail - 1));
        }
        double x = p.x() + bend * p.z() * p.z() + wave + e.sway() + shake + (s == null ? 0 : s.x(p.z() / len, len));
        double y = p.y() + (s == null ? 0 : s.y(p.z() / len, len)) + t.lift() + (t.slope() + e.slope()) * p.z() + bob;
        double z = p.z() * (s == null ? 1 : s.draw()) + e.back();
        if (e.fly() > 0) {
            // In flight the neck stretches forward to lead, and the tail streams out behind: it trails each stroke
            // in a wave running down it, and steers with a slow sweep in a glide.
            double tail = Math.max(0, along - 0.5) * 2, neck = Math.max(0, 0.5 - along) * 2;
            double beat = e.fly() * (1 - e.glide());
            y += len * (0.06 * tail * tail * Math.sin(e.flap() - 1.6 - 1.5 * tail) * beat + 0.03 * tail * e.fly());
            x += len * 0.05 * tail * Math.sin(2 * Math.PI * 0.4 * e.time()) * e.glide() * e.fly();
            z += len * (0.06 * neck * neck - 0.04 * tail) * e.fly();
            y -= len * 0.03 * neck * e.fly();
        }
        return new Vec3(x, y, z);
    }

    /**
     * The life layer's whole-body shaping: extra nose-down slope, sideways sway, a shift backwards (flinch) and the
     * shake amount, all in rig units.
     */
    /** How much higher a running foot is lifted, of its reach, and how much lower a running body is held, of its height. */
    static final double SLIDE_LOW = 0.6, RUN_LIFT = 0.2, RUN_LOW = 0.05;
    /** How far a sliding body sits back on its haunches, rise over run. */
    static final double SLIDE_NOSE = 0.2;
    /** How much higher a walking foot is lifted, of its reach, and how far a walking body rolls over the leg it stands on, radians. */
    static final double WALK_LIFT = 0.08, WALK_ROLL = 0.1;

    /**
     * The wave a step sends along the spine: each point rises and falls a little after the one before it, the back bends and stretches in a
     * gallop, and shoulders and hips swing against each other in a walk.
     *
     * @param on    how much it is on its feet and moving
     * @param duty  the share of a step a foot is down
     * @param tall  the height the legs hold it at
     * @param bend  the turn its middle makes
     * @param dive  how a pounce tips it; on wings it stays level
     * @param twice whether there are two footfalls to a step: all but a gallop and a hop
     */
    record Stream(Flow flow, double phase, double on, double duty, double tall, double twice, boolean legs, boolean upright, double bend, double dive) {
        double run() { return flow.run(); }

        private double beat(double late) {
            double p = phase - late;
            // Lowest with its weight on its feet, highest in between.
            double two = -Math.cos(4 * Math.PI * (p - duty / 2)), one = Math.cos(2 * Math.PI * (p - 0.88)) + 0.25 * Math.cos(4 * Math.PI * (p - 0.9));
            return two * twice * (0.022 + 0.07 * run() + 0.03 * flow.walk()) + one * (1 - twice) * 0.19;
        }

        /** @param at from -0.5 at the tail to 0.5 at the head */
        double y(double at, double len) {
            double tail = Math.max(0, Math.min(1, -2 * at)), head = Math.max(0, Math.min(1, 2 * at));
            double walk = flow.walk() * on, y = len * 0.5 * tail * tail * flow.rise() * 0.5 + (flow.nose() + SLIDE_NOSE * flow.slide() + 0.42 * dive) * at * len;
            if (!legs || on <= 0) return y;
            // The tail swings wide and late; the head is held steadier than the shoulders.
            // In a walk on four legs the shoulders sink as the hips rise, for their feet come down between each other's.
            y += on * tall * beat(0.13 * tail - 0.03 * head - (upright ? 0 : 0.25 * (at + 0.5) * flow.walk())) * (1 + (0.9 - 1.5 * walk) * tail - 0.45 * head);
            double g = 1 - twice;
            // Gathered, the back is arched with all feet under it; stretched, it sags between them.
            y += on * g * len * 0.15 * Math.cos(2 * Math.PI * (phase - 0.93)) * (0.33 - 4 * at * at);
            // The front goes up as the hind feet push, and down onto the front feet.
            y += on * g * len * 0.26 * at * Math.cos(2 * Math.PI * (phase - 0.17));
            // The head nods with each front foot, no further for a long neck, which would bob like a toy's. The tail only sways.
            y += walk * tall * 0.035 * head * head * Math.sin(4 * Math.PI * (phase - 0.12));
            // A trot and a run nod twice.
            return y + on * twice * run() * len * 0.035 * at * Math.sin(4 * Math.PI * (phase - 0.1));
        }

        double x(double at, double len) {
            if (!legs || on <= 0) return 0;
            double tail = Math.max(0, -2 * at);
            // On two legs the weight goes from foot to foot; on more the back snakes from hips to shoulders.
            double snake = upright ? 0.022 * Math.sin(2 * Math.PI * phase) : (0.045 + 0.055 * flow.walk()) * at * 2 * Math.sin(2 * Math.PI * phase);
            return on * len * twice * (snake * (1 - 0.4 * run()) + (0.05 + 0.08 * flow.walk()) * tail * tail * Math.sin(2 * Math.PI * (phase - (0.2 + 0.15 * flow.walk()) * tail)));
        }

        /** A gathered body is shorter, and a stretched one longer. */
        double draw() { return legs ? 1 + 0.08 * Math.abs(dive) - 0.08 * on * (1 - twice) * Math.cos(2 * Math.PI * (phase - 0.93)) : 1; }
    }

    private Stream stream(Motion m, double duty, double onGround) {
        double calm = onGround * (1 - Math.min(1, Math.abs(m.life().fight(FightPose.Ch.ON))));
        double twice = switch (plan.gait()) {
            case HOP -> 0;
            case TROT -> 1 - m.flow().gallop();
            default -> 1;
        };
        return new Stream(m.flow(), m.cyclePhase(), m.moving() * calm * (1 - m.flow().slide()) * (1 + m.life().fight(FightPose.Ch.BOB)), duty, bodyHeight, twice, !plan.legs().isEmpty(), plan.legs().size() == 2, m.bend(), m.flow().dive() * (1 - flight(m)));
    }

    record Extra(double slope, double sway, double back, double shake, double time, double fly, double glide, double flap, Stream stream) {
        Extra(double slope, double sway, double back, double shake, double time) {
            this(slope, sway, back, shake, time, 0, 0, 0, null);
        }
    }

    /** Running leans the body this far forward (rise over run) at the longest stride. */
    static final double RUN_LEAN = 0.12;
    /** Idle weight shift, side to side, as a fraction of body length. */
    static final double WEIGHT_SHIFT = 0.025;
    /** A working body dips its front this far (rise over run) at the bottom of each chop. */
    static final double WORK_DIP = 0.28;
    /** Resting lowers the body by this fraction of its height; a flinch by this much. */
    static final double REST_DROP = 0.5, HURT_DROP = 0.12;
    /** Celebration hops, as a fraction of standing height. */
    static final double CELEBRATE_HOP = 0.25;
    /** Tell poses: how low a pouncer crouches (fraction of height) and how far a biter rears back (rise over run). */
    static final double TELL_CROUCH = 0.3, TELL_REAR = 0.16;
    /** A stomp's tell lifts the front this much (rise over run). */
    static final double TELL_REAR_UP = 0.4;
    /** A spent body sags this fraction of its height. */
    static final double SPENT_DROP = 0.1;

    /** Asleep, the body curls this much (spine curvature, as for turning) toward its sleeping side. */
    static final double SLEEP_CURL = 1.0;
    /** A sleeping sigh lifts the body this far, blocks. */
    static final double SIGH = 0.035;
    /** A play-bow stretch tips the front down this much, and sitting tips it up this much (rise over run). */
    static final double STRETCH_DIP = 0.42, SIT_TILT = 0.38;

    /** A deep sigh in sleep: a 2.5-second swell every 12 to 25 seconds, 0..1. */
    static double sigh(long seed, double t) {
        double f = dev.primordia.core.look.Quirks.burst(seed ^ 0x51A7L, t, 12, 13, 2.5);
        return f < 0 ? 0 : Math.sin(Math.PI * f / 2.5);
    }

    /** A dream: paws paddle and ears twitch for a second every 7 to 18 seconds of sleep, 0..1. */
    public static double dream(long seed, double t) {
        double f = dev.primordia.core.look.Quirks.burst(seed ^ 0xD8EAL, t, 7, 11, 1.1);
        return f < 0 ? 0 : Math.sin(Math.PI * f / 1.1);
    }

    /** The hind leg that scratches: the back-most leg on the sleeping side, or -1 for a legless body. */
    int scratchLeg(int side) {
        int best = -1;
        double seg = Double.MAX_VALUE;
        for (int i = 0; i < plan.legs().size(); i++) {
            GaitPlanner.Leg l = plan.legs().get(i).leg();
            if (Math.signum(l.side()) == side && l.seg() < seg) {
                seg = l.seg();
                best = i;
            }
        }
        return best;
    }

    Extra extra(Motion m, Life life, double onGround) {
        double len = Math.max(0.1, genome.spineLength());
        double t = m.timeSeconds(), still = 1 - m.moving();
        double run = m.moving() * Math.max(0, Math.min(1, (m.stride() - 1) / 0.7));
        double chop = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 1.1 * t)), 2);
        double slope = (-RUN_LEAN * run + m.carriage().tilt() * (1 - Math.min(1, Math.abs(life.fight(FightPose.Ch.ON)))) - WORK_DIP * life.work() * chop - 0.12 * life.eat() + 0.1 * life.celebrate()
                + 0.06 * life.hurt()
                // Rearing back lifts the front; a charger and a pouncer point their front down; spent bodies pant.
                + TELL_REAR * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK) - 0.14 * life.windup(dev.primordia.core.companion.MoveRules.Pose.HEAD_LOW) - 0.08 * life.windup(dev.primordia.core.companion.MoveRules.Pose.CROUCH)
                - 0.06 * life.spent() + 0.025 * Math.sin(2 * Math.PI * 2.5 * t) * life.spent()
                // A stomp rears the front right up; a swipe leans in; a tail slam dips the front to lift the tail.
                + TELL_REAR_UP * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_UP) - 0.05 * life.windup(dev.primordia.core.companion.MoveRules.Pose.SWIPE) - 0.1 * life.windup(dev.primordia.core.companion.MoveRules.Pose.TAIL_HIGH)
                // Idle acts: a play-bow stretch dips the front, sitting drops the rear, a yawn and a scratch lift the
                // front a little.
                - STRETCH_DIP * life.actHold(Personality.Act.STRETCH) + SIT_TILT * life.actHold(Personality.Act.SIT)
                + 0.06 * life.actHold(Personality.Act.YAWN) + 0.18 * life.actHold(Personality.Act.SCRATCH)) * onGround;
        double fidget = still * (1 - life.busy());
        double sway = WEIGHT_SHIFT * (1 + life.fight(FightPose.Ch.FIDGET)) * len * Math.sin(2 * Math.PI * 0.17 * t) * fidget
                + 0.05 * len * Math.sin(2 * Math.PI * 0.9 * t) * life.celebrate();
        return new Extra(slope, sway, -0.1 * len * life.hurt() - 0.1 * len * life.windup(dev.primordia.core.companion.MoveRules.Pose.REAR_BACK), 0.12 * life.shake(), t);
    }

    /**
     * Which way a knee bends. Front legs bend back like elbows; the rest bend forward like knees.
     * A little outward splay on side legs keeps left and right legs from crossing under the body.
     */
    static Vec3 poleFor(GaitPlanner.Leg leg) {
        double forward = leg.seg() > FRONT_LEG_SEG ? -1 : 1;
        if (leg.bend() < 0) forward = -forward; // a flipped joint, like a bird's knee
        return new Vec3(0.3 * leg.side(), 0, forward).normalize();
    }

    /** A bent knee stands lower: up to this much less of the leg's reach at full bend. */
    static final double BEND_DROP = 0.3;

    /** Fraction of reach a leg stands at, lower the more its joint is bent either way. */
    static double standFraction(GaitPlanner.Leg leg) {
        return STAND_FRACTION - BEND_DROP * Math.min(1, Math.abs(leg.bend()));
    }

    /** Legs attached further forward than this count as front legs. */
    static final double FRONT_LEG_SEG = 0.6;
}
