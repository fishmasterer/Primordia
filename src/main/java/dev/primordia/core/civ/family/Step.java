package dev.primordia.core.civ.family;

/** How much at home a family is. It never goes back a step. */
public enum Step {
    NEW(0, 0),
    /** Its grown members are gifted at the family's trade, and a young one hatches when there is a place for it. */
    SETTLED(2, 2),
    /** It gives its trade's {@link Trade.Help}. */
    ROOTED(3, 3);

    /** How many wants must be met, on how many of the town's days, to reach it. */
    public final int wants, days;

    Step(int wants, int days) {
        this.wants = wants;
        this.days = days;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean atLeast(Step s) {
        return compareTo(s) >= 0;
    }

    /** The step after this one; the last stays. */
    public Step next() {
        return this == ROOTED ? this : values()[ordinal() + 1];
    }
}
