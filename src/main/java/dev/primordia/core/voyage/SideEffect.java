package dev.primordia.core.voyage;

/**
 * What a ship's tool does to a planet's climate by what it hits, besides what it is for: twelve numbers, as every tool
 * in Spore has (its tool strategies add three of them to the planet on every hit). They are in points of a gauge and
 * most are thousandths, so one shot does nothing anybody sees and a war does ({@link Marks}). Pure.
 *
 * @param ground    a hit on the ground
 * @param sea       a hit on water, ice that floats, or lava
 * @param combatant a hit on a creature or a ship
 * @param sky       a hit in the air
 */
public record SideEffect(Change ground, Change sea, Change combatant, Change sky) {
    /** A change to air, heat and water, in points. */
    public record Change(double air, double heat, double water) {
        public static final Change NONE = new Change(0, 0, 0);

        public boolean isNone() {
            return equals(NONE);
        }

        double of(Climate.Gauge g) {
            return switch (g) {
                case AIR -> air;
                case HEAT -> heat;
                case WATER -> water;
            };
        }
    }

    public enum Hit { GROUND, SEA, COMBATANT, SKY }

    public static final SideEffect NONE = new SideEffect(Change.NONE, Change.NONE, Change.NONE, Change.NONE);
    /** A ship shot down over a planet. */
    public static final SideEffect WRECK = new SideEffect(new Change(-0.05, 0.1, 0), new Change(0, 0, -0.1), Change.NONE, new Change(-0.05, 0, 0));

    /** A weapon that burns: it warms whatever it hits, smokes away a little air over land and boils a little sea. */
    static SideEffect burns(double heat) {
        return new SideEffect(new Change(-heat / 2, heat, 0), new Change(0, heat, -heat), new Change(0, heat / 2, 0), new Change(0, heat / 2, 0));
    }

    public Change on(Hit hit) {
        return switch (hit) {
            case GROUND -> ground;
            case SEA -> sea;
            case COMBATANT -> combatant;
            case SKY -> sky;
        };
    }
}
