package dev.primordia.core.battle;

/**
 * What a blow does, whatever part makes it and however it looks. The rules, the AI and players answer to the kind; the sixty or so
 * animations ({@code core/anim/FightStyle}) are sorted into them.
 */
public enum BlowKind {
    /** Lands soon and is hard to see, and does less: a thrust, a snap, a peck. Guard it. */
    QUICK(8, 0.75, 0, 8, false),
    /** Hits up to three in an arc before it: a whirl, a low sweep. Step back from it. */
    SWEEP(13, 0.6, 20, 16, true),
    /** Slow and hard. A guard only halves it, and breaks: a slam, a stab down. Step aside, and it is open for long. */
    HEAVY(18, 1.5, 6, 26, true),
    /** Pushes back and off balance, and nobody can guard it: a barge, a kick, a ram. Whoever is braced for it stays. */
    SHOVE(11, 0.25, -18, 10, false),
    /** Pins the foe, and the one who holds: pincers, a wrench of the jaws. A friend of the pinned makes it let go. */
    HOLD(12, 0.5, 0, 12, false);

    /** Ticks it is wound up for. */
    public final int wind;
    /** What the damage is multiplied by. */
    public final double times;
    /** Ticks longer or shorter it takes to recover from, and for how many it is open after one that met nobody. */
    final int rests, open;
    /** Whether there is time to strike first at one who winds it up. */
    public final boolean slow;

    BlowKind(int wind, double times, int rests, int open, boolean slow) {
        this.wind = wind;
        this.times = times;
        this.rests = rests;
        this.open = open;
        this.slow = slow;
    }

    /** Whether a guard turns it aside. The others are to be stepped away from, or braced against: they glint red. */
    public boolean guarded() {
        return this != HEAVY && this != SHOVE;
    }
}
