package dev.primordia.core.editor;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.part.Stats;
import dev.primordia.core.work.BodyWork;

import java.util.Map;

/**
 * What a body's stats come to in play, in things a player can picture: hits, blocks and seconds.
 *
 * @param survives zombie hits it lives through (a normal zombie, bare claws)
 * @param kills    hits it needs to kill a zombie
 * @param runs     blocks a second at a walk
 * @param sees     blocks away it notices things
 * @param jumps    blocks high
 * @param work     what it does to blocks with no tool, and the material it works like ({@link BodyWork#of}); only a player's own body
 */
public record BodyReading(int survives, int kills, double runs, double sees, double jumps, Map<BodyWork.Kind, Integer> work) {
    public static final double ZOMBIE_HEALTH = 20, ZOMBIE_ARMOUR = 2, ZOMBIE_DAMAGE = 3;
    /** A player's walk in blocks a second, and the body speed that walks as fast. */
    private static final double WALK = 4.317, WALK_SPEED = 0.22;

    /**
     * The player's own body, by the rules that put it on them ({@code Forms}).
     *
     * @param growth health from levels gained, on top of the body's
     */
    public static BodyReading player(Stats s, BodyFit fit, double growth) {
        double health = playerHealth(s, growth);
        double attack = 1 + CombatRules.playerBodyAttack(s.attack() - 1);
        double speed = WALK * clamp(s.speed() * fit.speedMultiplier() / WALK_SPEED, 0.6, 1.6);
        double jump = 0.42 + clamp(s.jump() + fit.jumpBonus() - 0.42, -0.1, 0.5);
        return of(health, s.defence(), attack, speed, s.perception(), jump);
    }

    /** A companion's body: its stats are its own, with nothing added for the way it is built, and its jump is held to a creature's limit. */
    public static BodyReading companion(Stats s) {
        return of(s.health(), s.defence(), s.attack(), WALK * s.speed() / WALK_SPEED, s.perception(), CompanionRules.creatureJump(s.jump()));
    }

    /** The same body when a blow of it does this much. */
    public BodyReading withBlow(double damage) { return new BodyReading(survives, CombatRules.hitsToKill(damage, ZOMBIE_HEALTH, ZOMBIE_ARMOUR), runs, sees, jumps, work); }

    /** The same body with the work its parts do. */
    public BodyReading withWork(Map<BodyWork.Kind, Integer> does) { return new BodyReading(survives, kills, runs, sees, jumps, does); }

    private static BodyReading of(double health, double armour, double attack, double runs, double sees, double jump) {
        return new BodyReading(Math.max(0, CombatRules.hitsToKill(ZOMBIE_DAMAGE, health, armour) - 1),
                CombatRules.hitsToKill(attack, ZOMBIE_HEALTH, ZOMBIE_ARMOUR), runs, sees, jumpHeight(jump), Map.of());
    }

    /** How high a jump of this strength goes, falling as the game does: 0.42 clears a block. */
    public static double jumpHeight(double strength) {
        return CompanionRules.jumpHeight(strength, CompanionRules.GRAVITY);
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    /** The health this body gives the player, as {@code Forms} sets it. */
    public static double playerHealth(Stats s, double growth) { return clamp(s.health() + growth, 8, 60); }
}
