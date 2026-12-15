package dev.primordia.core.part;

/**
 * The six creature stats. Part stats are additive modifiers; a creature's final stats are
 * {@link #BASE} plus the sum of its parts' modifiers.
 *
 * @param health     max health in half-hearts
 * @param speed      movement speed, Minecraft attribute units (a zombie is 0.23)
 * @param attack     attack damage in half-hearts
 * @param defence    armour points
 * @param perception target and loot pickup range in blocks
 * @param jump       jump strength, Minecraft attribute units
 */
public record Stats(double health, double speed, double attack, double defence, double perception, double jump) {
    public static final Stats ZERO = new Stats(0, 0, 0, 0, 0, 0);
    public static final Stats BASE = new Stats(10, 0.20, 1, 0, 8, 0.42);

    public Stats plus(Stats o) {
        return new Stats(health + o.health, speed + o.speed, attack + o.attack,
                defence + o.defence, perception + o.perception, jump + o.jump);
    }

    public Stats times(double f) {
        return new Stats(health * f, speed * f, attack * f, defence * f, perception * f, jump * f);
    }

    /** Clamp to sane gameplay bounds so no combination of parts breaks the game. */
    public Stats clamped() {
        return new Stats(clamp(health, 2, 200), clamp(speed, 0.05, 0.6), clamp(attack, 0, 40),
                clamp(defence, 0, 20), clamp(perception, 2, 32), clamp(jump, 0.2, 1.5));
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
