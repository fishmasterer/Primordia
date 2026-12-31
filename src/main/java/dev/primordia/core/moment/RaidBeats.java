package dev.primordia.core.moment;

/**
 * A Gloam raid as it looks to whoever is at the colony (docs/space-moments.md): a ring of dark runs in and the lamps go out behind it, a raider
 * pulls crates up in a red beam, and the lamps come back one by one, or at the next dawn. The player keeps the controls all the while, and all of
 * it is drawn: no lamp is touched.
 */
public final class RaidBeats {
    private RaidBeats() {}

    /** What the server tells of. A new one goes last: its place is what is sent. */
    public enum Phase { COMES, PULLS, WON, LOST }

    /** How far out the dark begins and lamps go out, in blocks, and how much farther it has faded to nothing. */
    public static final double FAR = 48, FADES = 32;
    /** The share of a lamp's light that is left, so that nobody has to look for the ground. The night's own light is never touched. */
    public static final double FLOOR = 0.3;
    /** Seconds all the lamps take to come back, and one of them. */
    public static final double BACK = 4, LAMP = 0.5;
    /** Seconds a crate takes up the beam, and a raider to come down. */
    public static final double RISES = 2.4, FALLS = 2.2;
    /** Lamps that are drawn going out and coming back, and crates for the most a raid can take, which is a quarter. */
    public static final int LAMPS = 40, CRATES = 8;
    private static final double MOST = 0.25;
    /** How far beyond its middle a raider comes down at least: past the houses. */
    public static final double BEYOND = 44;

    /** How far the lamps are out, 0 to 1, as the ring comes in. */
    public static double comes(LightRing ring, double t) { return Ease.soft(ring.starts(), ring.starts() + ring.lasts(), t); }

    /** How far this lamp of so many is lit again, seconds after the raid was beaten. The nearest come first. */
    public static double lit(int i, int of, double t) {
        double at = of <= 1 ? 0 : (BACK - LAMP) * i / (of - 1);
        return Ease.soft(at, at + LAMP, t);
    }

    /** How far they are still out all together: it is never brighter than the lamps that burn again say. */
    public static double back(int of, double t) {
        if (of <= 0) return 1 - Ease.soft(0, BACK, t);
        double lit = 0;
        for (int i = 0; i < of; i++) lit += lit(i, of, t);
        return 1 - lit / of;
    }

    /** What is left of the dark this far from the colony's middle. */
    public static double reach(double away) { return 1 - Ease.soft(FAR, FAR + FADES, away); }

    /** Crates in the beam for the share of the store it takes. None for nothing. */
    public static int crates(int takes, int had) { return takes <= 0 || had <= 0 ? 0 : Math.clamp((int) Math.ceil(CRATES * (double) takes / had / MOST), 1, CRATES); }

    /** How far up the beam this crate is, 0 to 1, or -1 before it leaves the ground or once it is aboard. */
    public static double crate(int i, double t) {
        double u = (t - i * RISES / 3) / RISES;
        return u < 0 || u >= 1 ? -1 : u;
    }

    /** A raider's way down, 0 to 1: slowly at first, then all at once. */
    public static double falls(double t) {
        double u = Math.clamp(t / FALLS, 0, 1);
        return u * u;
    }
}
