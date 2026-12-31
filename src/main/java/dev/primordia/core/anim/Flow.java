package dev.primordia.core.anim;

/**
 * What runs through a body as it moves, so that no part of it stops or starts together with the rest: how far its walk has become a run and
 * its run a gallop, its weight sinking and springing back, and its tail trailing after the turns and drops its middle made before.
 *
 * @param walk   0 for a body that nothing moves tick by tick, 1 a walk: its weight goes over from leg to leg, and on four legs each foot comes down by itself
 * @param run    0 a walk, 1 a run: each foot is down for less of the step, and the body is in the air between
 * @param gallop 0 a trot, 1 a gallop, for a body on four legs: hind feet, then front feet, with the back bending between
 * @param sink   how far the weight presses the body down (over 0) or throws it up (below 0), of its standing height
 * @param nose   which way that tips it, as rise over run: the front takes a landing after the hips
 * @param mid    the bend that has reached the root of the tail, and {@code tip} its end, as {@link CreatureRig.Motion#bend}
 * @param rise   how far the root of the tail is left below (under 0) or above a body that goes up or down, and {@code riseTip} its end, radians
 * @param look   how far ahead of the body the neck has turned, as {@code bend}
 * @param wing   how far folded wings are lifted off the sides, 0 to 1: they float in a drop and are pressed shut by a landing (below 0)
 * @param skid   how hard the feet plough water, 0 to 1
 * @param slide  how far it is down in a slide over the ground, 0 to 1
 * @param pounce how far it is stretched out in a pounce, 0 to 1
 * @param dive   how it is tipped in one: 1 nose up as it leaves the ground, below 0 nose down to it
 */
public record Flow(double walk, double run, double gallop, double sink, double nose, double mid, double tip, double rise, double riseTip, double look, double wing, double skid, double slide, double pounce, double dive) {
    public static final Flow NONE = new Flow(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

    public Flow to(Flow o, double k) {
        if (this == o) return this;
        return new Flow(m(walk, o.walk, k), m(run, o.run, k), m(gallop, o.gallop, k), m(sink, o.sink, k), m(nose, o.nose, k), m(mid, o.mid, k), m(tip, o.tip, k), m(rise, o.rise, k),
                m(riseTip, o.riseTip, k), m(look, o.look, k), m(wing, o.wing, k), m(skid, o.skid, k), m(slide, o.slide, k), m(pounce, o.pounce, k), m(dive, o.dive, k));
    }

    private static double m(double a, double b, double k) { return a + (b - a) * k; }

    /** The share of a step a running foot is on the ground, for four legs or more and for two, and for the ripple of many. */
    private static final double RUN_FOUR = 0.34, RUN_TWO = 0.36, RUN_MANY = 0.55;
    /** The share of a walking step a foot of four is on the ground: three of them hold it up while one swings. */
    private static final double WALK_FOUR = 0.66;

    /** The share of each step a foot is on the ground at this much of a run. */
    public double duty(GaitPlanner.GaitPlan plan) {
        double least = switch (plan.gait()) {
            case BIPED, HOP -> RUN_TWO;
            case TROT -> RUN_FOUR;
            case WAVE -> RUN_MANY;
            case CRAWL -> plan.duty();
        };
        return plan.duty() + (Math.min(plan.duty(), least) - plan.duty()) * run + (plan.gait() == GaitPlanner.Gait.TROT ? (WALK_FOUR - plan.duty()) * walk : 0);
    }

    /**
     * Where in the step a leg is, with a trot turned into a gallop: the hind feet land one just after the other, and then the front feet.
     * In a walk each front foot comes down a quarter of a step after the hind foot on its side.
     */
    public double offset(GaitPlanner.GaitPlan plan, GaitPlanner.LegPhase leg) {
        if (gallop <= 0 && walk <= 0 || plan.gait() != GaitPlanner.Gait.TROT) return leg.offset();
        double seg = leg.leg().seg(), mean = plan.legs().stream().mapToDouble(l -> l.leg().seg()).average().orElse(0.5);
        double to = seg > mean ? (leg.offset() < 0.25 ? 0.38 : 0.5) : leg.offset() < 0.25 ? 0 : 0.88;
        return leg.offset() + (to - leg.offset()) * gallop + (seg > mean ? 0.25 * walk : 0);
    }

    /** A weight on a spring. */
    private static final class Spring {
        private final double stiff, damp;
        double at, speed;

        Spring(double hertz, double ratio) {
            double w = 2 * Math.PI * hertz;
            stiff = w * w;
            damp = 2 * w * ratio;
        }

        /** A tick, in two halves so that it stays steady. */
        double to(double target, double most) {
            for (int i = 0; i < 2; i++) {
                speed += (stiff * (target - at) - damp * speed) / 40;
                at += speed / 40;
            }
            if (Math.abs(at) > most) {
                at = Math.copySign(most, at);
                speed = 0;
            }
            return at;
        }
    }

    /** Blocks a tick. */
    static final double POUNCES = 0.42;

    /** The flow from tick to tick. */
    static final class Moves {
        private Flow now = NONE, was = NONE;
        private double run, gallop, runs, gallops, slide, skid, lastDy, pounce, dive;
        private boolean pounces;
        private int up;
        private boolean grounded = true;
        // Each further from the middle is slower and swings longer.
        private final Spring sink = new Spring(2.3, 0.38), nose = new Spring(1.9, 0.35), look = new Spring(3.2, 0.7), mid = new Spring(1.9, 0.42), tip = new Spring(1.4, 0.32),
                rise = new Spring(1.8, 0.4), riseTip = new Spring(1.3, 0.3), wing = new Spring(2.0, 0.35);

        Flow at(double pt) { return was.to(now, pt); }

        Flow next() { return now; }

        /**
         * @param speed  over the ground, rig blocks a second
         * @param reach  the legs' mean reach, rig blocks
         * @param dy     up or down this tick, rig blocks
         * @param turn   radians a second
         * @param free   whether nothing else holds the body: 0 for a sculpted apex, which moves in its own way
         * @param ploughs how fast its feet plough water, 0 for not
         * @param slides  whether it slides over the ground
         * @param go      how fast it goes over the ground, blocks a tick
         */
        void tick(double speed, double reach, double dy, double turn, boolean ground, boolean water, boolean climbs, double free, double ploughs, boolean slides, double go) {
            was = now;
            if (free <= 0) {
                now = NONE;
                return;
            }
            // A leg swings like a pendulum: long ones walk at a speed at which short ones already run.
            double fr = reach <= 0 ? 0 : speed * speed / (9.8 * reach);
            boolean feet = ground && !water && !climbs;
            if (feet) {
                // Eased at both ends: the feet are already on their way when the step changes.
                runs += (smooth((fr - 0.35) / 1.1) - runs) * 0.3;
                gallops += (smooth((fr - 2.5) / 1.1) - gallops) * 0.18;
                run += (runs - run) * 0.3;
                gallop += (gallops - gallop) * 0.18;
            } else if (water || climbs) {
                run = runs *= 0.8;
                gallop = gallops *= 0.8;
            }
            if (ground && !grounded && lastDy < -0.12) { // down: all the speed of the fall goes into the legs
                sink.speed += Math.min(4.2, -lastDy * 6.5);
                nose.speed -= Math.min(2.4, -lastDy * 3);
                wing.speed -= Math.min(6, -lastDy * 9);
            } else if (!ground && grounded && dy > 0.12) { // off: the push that threw it up stretches it
                sink.speed -= 2.2;
                nose.speed += 1.3;
                wing.speed += 3;
            }
            if (ploughs > 0 && skid < 0.05) { // onto the water
                sink.speed += 1.6;
                nose.speed += 2.6;
            }
            skid += ((ploughs > 0 ? Math.min(1, 0.35 + ploughs) : 0) - skid) * 0.35;
            if (slides && slide < 0.05) nose.speed += 1.2; // thrown down on its haunches
            slide += ((slides ? 1 : 0) - slide) * (slides ? 0.45 : 0.3);
            if (!slides && slide < 1e-3) slide = 0;
            up = ground ? 0 : up + 1;
            // Whoever still goes this fast after it has left the ground has pounced: a jump out of a sprint is slower by then.
            pounces = !ground && !water && !climbs && (pounces || up > 1 && up < 5 && go > POUNCES);
            pounce += ((pounces ? 1 : 0) - pounce) * (ground ? 0.5 : 0.55);
            dive += ((pounces ? Math.max(-0.7, Math.min(1, dy * 4)) : 0) - dive) * 0.45;
            if (!pounces && pounce < 1e-3) pounce = 0;
            grounded = ground;
            lastDy = ground ? 0 : dy;
            double c = SpineSpring.targetForTurnRate(turn);
            double m = mid.to(1.25 * c, 1.3), hang = water ? 0 : Math.max(-0.6, Math.min(0.75, -dy * (dy < 0 ? 1.1 : 1.5)));
            now = new Flow(1 - run, run, gallop, sink.to(0, 0.32), nose.to(0, 0.2), m, tip.to(1.5 * m, 1.7), rise.to(hang, 0.8), riseTip.to(1.2 * rise.at, 1), look.to(1.5 * c, 1),
                    wing.to(ground || water ? 0 : Math.max(0, -dy) * 0.8, 0.8), skid, slide, pounce, dive);
        }

        private static double smooth(double x) {
            x = Math.max(0, Math.min(1, x));
            return x * x * (3 - 2 * x);
        }
    }
}
