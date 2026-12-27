package dev.primordia.core.weapon;

/** What a design's pieces come to at their sizes: how hard it is to swing, its length in blocks past the joint, and its weight. */
record Heft(double swing, double length, double weight) {
    static Heft of(Design d) {
        double blade = d.bladeSize() / 100.0, knuckle = d.knuckleSize() / 100.0, bone = d.boneSize() / 100.0, spur = d.spurSize() / 100.0;
        double lb = d.blade().size * blade, lo = d.bone().size * bone;
        double wb = d.blade().weight * blade, wk = d.knuckle().weight * knuckle, wo = d.bone().weight * bone, ws = d.spur().weight * spur;
        // How hard it is to swing round the joint; a spur behind it balances the blade.
        double swing = wb * sq(lo + lb / 2) + wk * sq(lo) + wo * sq(lo / 2);
        return new Heft(swing * (1 - .25 * ws / 1.1), lb + lo, wb + wk + wo + ws);
    }

    /** How easily a weapon of this tier swings against the first one's 1: better material carries its weight better. */
    double ease(Heft first, double tier) { return Math.pow(first.swing * (1 + .6 * (tier - 1)) / swing, .22); }

    private static double sq(double v) { return v * v; }
}
