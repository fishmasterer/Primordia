package dev.primordia.core.nest;

/**
 * What a Healer living at a Nest gives (Nest system design, "Healing numbers"): slower under fire, paid for in the
 * Nest's food, and never a rescue in the middle of a fight. Ticks are for a Healer of skill 1.
 */
public final class NestHealing {
    private NestHealing() {}

    /** Ticks of care one mending takes, and what it mends at rest and for one hurt in the last {@link #HURT_TICKS}. */
    public static final int CARE = 60, HURT_TICKS = 100;
    public static final float MENDS = 2, MENDS_HURT = 1;
    /** Health one food point of the Nest pays for. */
    public static final float HEALTH_PER_FOOD = 4;
    /** Ticks that get a downed creature up, its share of health then, and how far off every enemy must be. */
    public static final int RAISE = 300;
    public static final float UP_AT = 0.3f;
    public static final double SAFE = 8;

    public static float mends(long sinceHurt) { return sinceHurt < HURT_TICKS ? MENDS_HURT : MENDS; }

    /** Food to take now so that {@code paid} health of care covers {@code mend}; 0 while what was paid still lasts. */
    public static int food(float paid, float mend) {
        return paid >= mend ? 0 : (int) Math.ceil((mend - paid) / HEALTH_PER_FOOD);
    }
}
