package dev.primordia.core.civ.war;

import java.util.Locale;

/** The kinds of food troops tell apart on the road (docs/party-goods.md, "A varied table"). What they packed at home is plain and none of these. */
public enum Fare {
    BREAD, MEAT, FISH, GREENS, SWEETS;

    /** What each kind a party has with it adds to its morale. Not playtested. */
    public static final int MORALE = 2;
    /** From so many kinds on, looking after the table teaches Providing each dawn, and what each from there on teaches. */
    public static final int TEACHES = 3, LESSON = 150;
    /** Troops who share one item, and the fewest it teaches anybody anything to feed. */
    public static final int SQUAD = 8;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What so many kinds add to morale. Nobody cheers for what isn't enough to fill them. */
    public static int morale(int kinds, int hungry) {
        return hungry > 0 ? 0 : MORALE * kinds;
    }

    /** What a dawn with so many kinds teaches whoever leads so many troops: nothing at home, where the town's store does it. */
    public static int lesson(int kinds, int troops, boolean away) {
        return !away || troops < SQUAD ? 0 : LESSON * Math.max(0, kinds - TEACHES + 1);
    }

    /** How many items of a kind so many troops need for it to count, and eat of it at a dawn: one for each squad, or part of one. */
    public static int helping(int troops) {
        return Math.max(1, Math.ceilDiv(troops, SQUAD));
    }
}
