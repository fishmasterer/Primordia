package dev.primordia.core.civ.rival;

/**
 * What a city makes of a good by how much of it it has (Bannerlord plan, "prices that follow stock"), from far too much to
 * almost none. The credits are {@code IncomeTuning}'s; the Trade bar fills by them too, and a wanted
 * crate counts double.
 */
public enum PriceBand {
    GLUT("We're drowning in it.", "far too much", 1),
    PLENTY("We have enough.", "plenty", 2),
    FAIR("A fair price.", "its usual share", 3),
    SHORT("We need this.", "too little", 6),
    SCARCE("Name your price.", "almost none", 8);

    /** The keeper's words for it, and how much of it the city has. */
    public final String says, has;
    /** What a crate adds to the Trade bar, before the city's trait. */
    public final int loyalty;

    PriceBand(String says, String has, int loyalty) {
        this.says = says;
        this.has = has;
        this.loyalty = loyalty;
    }

    /** This many bands dearer, or cheaper below 0, as far as there are bands. */
    public PriceBand dearer(int steps) {
        return values()[Math.max(0, Math.min(values().length - 1, ordinal() + steps))];
    }

    /** Whether the city is short of it: what a want is while nobody has filled it. */
    public boolean wanted() {
        return ordinal() >= SHORT.ordinal();
    }
}
