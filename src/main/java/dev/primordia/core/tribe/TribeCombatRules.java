package dev.primordia.core.tribe;

import dev.primordia.core.sim.Roles;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * How strong tribe members are in a fight (Tribe spec, "Kin combat"; Spore's weapon and healer huts). Pure numbers,
 * so the core tests can check them.
 *
 * <ul>
 *   <li>Kin have {@link #KIN_SHARE} of their body's health and attack, so the chief stays the strongest in the
 *       village until it trains them. Kin training raises the share ({@link TribeUpgrades#KIN_TRAINING_BONUS}).</li>
 *   <li>Hunters and guards fight with their role skill: each 0.1 of skill above or below 1.0 is 5% attack. A hunter
 *       with the spear (Watch Post) hits {@link #SPEAR_ATTACK} harder; a guard with the shield takes the armour of
 *       {@link #SHIELD_ARMOUR}.</li>
 *   <li>A tribe with a finished Den has a healer: the oldest kin not hunting or guarding carries the healer staff and
 *       heals hurt members near it.</li>
 * </ul>
 * Invented numbers, test at checkpoint.
 */
public final class TribeCombatRules {
    private TribeCombatRules() {}

    /** Kin health and attack as a share of their body's (spec: 75%). */
    public static final double KIN_SHARE = 0.75;
    /** Attack per point of fighting skill away from 1.0: skill 1.5 is +25%, skill 0.5 is -25%. */
    public static final double ATTACK_PER_SKILL = 0.5;
    /** Extra attack a hunter's spear gives, and armour a guard's shield gives. */
    public static final double SPEAR_ATTACK = 0.15, SHIELD_ARMOUR = 4;
    /** The healer heals members within this range by {@link #HEAL_AMOUNT} every {@link #HEAL_TICKS}. */
    public static final double HEAL_RANGE = 8;
    public static final float HEAL_AMOUNT = 2;
    public static final int HEAL_TICKS = 100;
    /** Heal multiplier with a finished Mender's Hut. */
    public static final float MENDER_HEAL = 2;

    /** What the healer heals each time, with or without a Mender's Hut. */
    public static float healAmount(boolean mender) {
        return mender ? HEAL_AMOUNT * MENDER_HEAL : HEAL_AMOUNT;
    }
    /** The tool the healer carries. */
    public static final String HEALER_TOOL = "tribe_healer_staff";

    /**
     * Kin health and attack as an attribute multiplier change from their body's (ADD_MULTIPLIED_BASE): -0.25 untrained,
     * then -0.10, +0.05 and +0.20 with the three Tribe training tiers: fully trained kin outgrow a 75% share.
     */
    public static double kinShareDelta(TribeUpgrades.State training) {
        return KIN_SHARE - 1 + training.kinBonus();
    }

    /** Whether a role fights with its skill. */
    public static boolean fighter(String role) {
        return Roles.HUNTER.equals(role) || Roles.GUARD.equals(role);
    }

    /** Attack multiplier change for a member in {@code role} with this skill, holding its role's tool or not. */
    public static double attackDelta(String role, double skill, boolean tool) {
        if (!fighter(role)) return 0;
        double d = (skill - 1.0) * ATTACK_PER_SKILL;
        if (tool && Roles.HUNTER.equals(role)) d += SPEAR_ATTACK;
        return d;
    }

    /** Armour a member in {@code role} gets from its tool. */
    public static double armour(String role, boolean tool) {
        return tool && Roles.GUARD.equals(role) ? SHIELD_ARMOUR : 0;
    }

    /**
     * The healer: with a finished Den, the kin that joined first among those not hunting or guarding (fighters keep
     * their spear or shield). Empty without a Den or such a kin.
     */
    public static Optional<UUID> healer(Tribe t) {
        if (t.dens() <= 0) return Optional.empty();
        return healerOf(t.members());
    }

    static Optional<UUID> healerOf(List<TribeMember> members) {
        return members.stream().filter(TribeMember::kin).filter(m -> !fighter(m.role()))
                .min(Comparator.comparingLong(TribeMember::joined)).map(TribeMember::id);
    }
}
