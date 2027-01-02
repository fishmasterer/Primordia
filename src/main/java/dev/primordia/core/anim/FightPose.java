package dev.primordia.core.anim;

/**
 * How a troop holds itself in a fight at one moment, on top of its walk: a number for each {@link Ch}, all 0 for a body at peace.
 * {@link CreatureRig} moves the body by it, the look the head, the tail and the parts, and the renderer turns the whole
 * ({@link Ch#SPIN}). {@link FightStyle} has the poses and {@link FightMoves} plays them.
 *
 * @param key which of its troop's few shared poses stands for this one far off, 0 for none ({@link MeshLod.Keyframes})
 */
public record FightPose(double[] of, int key) {
    /** What can be moved. Lengths are shares of the body's own, so that every species does the same thing in its own size. */
    public enum Ch {
        /** Whether it fights at all, 0 to 1. */
        ON,
        /** The front of the body up, rise over run, about its hind feet; down where it is negative. */
        LEAN,
        /** The body down on bent legs, of its height. */
        SINK,
        /** The body forward over its feet, of its length. */
        REACH,
        /** Towards the foe with the feet, whichever way it has turned. */
        STEP,
        /** Off the ground, of its height. */
        HOP,
        /** The whole body turned to its right, degrees. */
        SPIN,
        /** The spine bent, both ends to its right. */
        TWIST,
        /** A front foot scraping the ground. */
        PAW,
        /** The head down, to its right and tipped over to its right, radians. */
        HEAD, YAW, ROLL,
        /** A long neck held out level, 0 to 1. */
        NECK,
        /** The mouth open, radians. */
        JAW,
        /** The tail up, and round to the body's left, radians. */
        TAIL, CURL,
        /** Its parts shown off: a shield spread, a crest or quills up, a sac full. Below 0 they lie flat or empty. */
        FLARE,
        /** Its parts at work: pincers shut at 1 and wide open at -1, a trunk held out at 1 and curled at -1, a shield tipped forward, a club's tail straight. */
        WORK,
        /** The whole body rolled over onto its right side, degrees: whoever draws it turns it, as with {@link #SPIN}. */
        KEEL,
        /** Its front feet lifted off the ground, and a hind foot kicked out behind, 0 to 1. */
        FEET, KICK,
        /** A club's tail brought over the back to come down ahead, 0 to 1. */
        OVER,
        /** Both arms swung forward and up, the right one further than the left, the elbows folded, and both held out to the sides: radians. */
        ARMS, SWAY, ELBOW, WIDE,
        /** The tool it holds tipped over ahead: 0 as it is carried, a quarter turn level, more points it down; back over the shoulder below 0. Radians. */
        TOOL,
        /** How far a tool in a hand is aimed by the work, and not by the way the forearm points: 0 to 1. */
        AIM,
        /** Out of its shell, which is then not drawn on it: 1 or 0. */
        BARE,
        /** Its legs drawn in against its body, as those of something dead: 0 to 1. */
        FOLD,
        /** The head held level however the body under it is tipped, so that it looks where its owner does: 0 to 1. */
        LEVEL,
        /** The fingers of its right and its left hand closed round what is in them: 0 to 1. */
        GRIP, GRIP_LEFT,
        /** How far the arms go only where the next eight say, and not with the plain swing of a blow: 0 to 1. */
        OWN,
        /** The main hand's arm alone: its upper arm forward and up, held out to its side, its elbow folded, and its forearm turned in before the chest. Radians. */
        ARM, OUT, BEND, IN,
        /** The same of the other arm. */
        ARM_LEFT, OUT_LEFT, BEND_LEFT, IN_LEFT,
        /** How far that is a handle: the hand is turned thumb up and its fingers go round it. 0 to 1; below 0 the palm stays down, as for a bucket's. */
        HAFT, HAFT_LEFT,
        /** How roused it is against a foe, with its free arms up: 0 to 1. */
        ROUSED,
        /** How far that is a thing a pincer takes between its two tips, as it does all but handles ({@link dev.primordia.core.look.ItemHold#pinched}): 0 to 1. Other hands don't mind it. */
        PINCH, PINCH_LEFT,
        /**
         * How much wider than any body's its own movements are, as a share; tighter below 0 ({@link Poise}): the tail as it sways and trails, the jaws
         * in a bite, the rise and fall of its steps, its weight shifting as it stands, and how deep a landing presses it.
         */
        LOOSE, BITE, BOB, FIDGET, WEIGHT,
        /** How much lower than any body it runs, as a share of how low that is. */
        STOOP
    }

    private static final int N = Ch.values().length;
    public static final FightPose NONE = new FightPose(new double[N], 0);

    /** A pose of some channels, each followed by its number. */
    static FightPose of(Object... v) {
        double[] out = new double[N];
        for (int i = 0; i < v.length; i += 2) out[((Ch) v[i]).ordinal()] = ((Number) v[i + 1]).doubleValue();
        return new FightPose(out, 0);
    }

    public double get(Ch c) {
        return of[c.ordinal()];
    }

    public FightPose with(Ch c, double to) {
        double[] out = of.clone();
        out[c.ordinal()] = to;
        return new FightPose(out, key);
    }

    public FightPose plus(Ch c, double more) {
        return more == 0 ? this : with(c, get(c) + more);
    }

    /** This and {@code k} of another on top of it. */
    FightPose plus(FightPose o, double k) {
        if (k == 0) return this;
        double[] out = of.clone();
        for (int i = 0; i < N; i++) out[i] += o.of[i] * k;
        return new FightPose(out, key);
    }

    FightPose key(int k) {
        return new FightPose(of, k);
    }

    /** On the way to another pose; the key is the one it is nearer to. */
    FightPose to(FightPose o, double t) {
        if (t <= 0) return this;
        if (t >= 1) return o;
        double[] out = new double[N];
        for (int i = 0; i < N; i++) out[i] = of[i] + (o.of[i] - of[i]) * t;
        return new FightPose(out, t < 0.5 ? key : o.key);
    }

    /** Whether so little is left of it that nobody would see it go. */
    boolean faint() {
        for (double v : of) if (Math.abs(v) > 0.004) return false;
        return true;
    }

    /** The same pose by {@code k}, all but how far the body turns and its parts work, which go as far as they must. */
    FightPose bolder(double k) {
        double[] out = of.clone();
        for (Ch c : Ch.values()) if (c != Ch.ON && c != Ch.SPIN && c != Ch.CURL && c != Ch.WORK && c != Ch.NECK && c != Ch.KEEL && c != Ch.FEET && c != Ch.KICK && c != Ch.OVER && c.compareTo(Ch.ARMS) < 0) out[c.ordinal()] *= k;
        return new FightPose(out, key);
    }

    /** All of it by {@code k}: 0 is a body at peace. */
    FightPose times(double k) {
        return k >= 1 ? this : NONE.to(this, k).key(key);
    }

    /** The same to the other side. */
    FightPose mirrored() {
        double[] out = of.clone();
        for (Ch c : new Ch[]{Ch.SPIN, Ch.TWIST, Ch.YAW, Ch.ROLL, Ch.CURL, Ch.KEEL, Ch.SWAY}) out[c.ordinal()] = -out[c.ordinal()];
        return new FightPose(out, key);
    }

    /** The same way round, turned less than half a circle. */
    FightPose unwound() {
        double s = get(Ch.SPIN), u = s - 360 * Math.rint(s / 360);
        return s == u ? this : with(Ch.SPIN, u);
    }
}
