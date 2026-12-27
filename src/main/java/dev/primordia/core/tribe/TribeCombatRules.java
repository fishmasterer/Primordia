package dev.primordia.core.tribe;

import dev.primordia.core.job.JobCatalogue;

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
 *   <li>Hunters and guards fight with their role skill: each 0.1 of skill above or below 1.0 is 5% attack. A member
 *       holding a weapon ({@link Weapon}) hits that much harder; a guard with the shield (Watch Post) takes
 *       the armour of {@link #SHIELD_ARMOUR}.</li>
 *   <li>Members in the Healer job (unlocked by the Mender's Hut) carry the healer staff and heal hurt members near
 *       them.</li>
 * </ul>
 * Invented numbers, test at checkpoint.
 */
public final class TribeCombatRules {
    private TribeCombatRules() {}

    /** Kin health and attack as a share of their body's (spec: 75%). */
    public static final double KIN_SHARE = 0.75;
    /** Attack per point of fighting skill away from 1.0: skill 1.5 is +25%, skill 0.5 is -25%. */
    public static final double ATTACK_PER_SKILL = 0.5;
    /** Armour a guard's shield gives. */
    public static final double SHIELD_ARMOUR = 4;
    /** Blows of 1 a rival's Totem takes before it falls to members' weapons in a raid (an axe's blow is 2). */
    public static final int CHOP_HP = 24;
    /** Ticks between a member's blows on a rival's Totem, and between two spear throws (slower than a bite). */
    public static final int CHOP_TICKS = 30, THROW_TICKS = 50;
    /** A spear is thrown at targets at least this far off; closer, it is used like any weapon. */
    public static final double THROW_MIN = 3.5;
    /** What a thrown spear does, as a share of the thrower's attack. */
    public static final double THROW_DAMAGE = 0.8;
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

    /**
     * Attack multiplier change for a member in {@code role} with this skill and weapon. Fighting jobs add their skill;
     * the weapon adds its own attack whoever holds it (under the alarm every member may hold one).
     */
    public static double attackDelta(String role, double skill, Optional<Weapon> weapon) {
        double d = fighter(role) ? (skill - 1.0) * ATTACK_PER_SKILL : 0;
        return d + weapon.map(w -> w.attack).orElse(0.0);
    }

    /** The same with the design hung for that weapon ({@link KinBlows#designAttack}). */
    public static double attackDelta(String role, double skill, Optional<Weapon> weapon, Optional<dev.primordia.core.weapon.Design> design) {
        return attackDelta(role, skill, weapon) + (weapon.isPresent() ? KinBlows.designAttack(design) : 0);
    }

    /** One blow of this weapon on a rival's Totem in a raid; bare hands and body parts do none. */
    public static int chop(Optional<Weapon> weapon) {
        return weapon.map(w -> w.chop).orElse(0);
    }

    /** Blows of this weapon a rival's Totem takes to fall, or 0 when it can't be felled with it. */
    public static int blowsToFell(Optional<Weapon> weapon) {
        int c = chop(weapon);
        return c == 0 ? 0 : (CHOP_HP + c - 1) / c;
    }

    /** Ticks after the chief strikes one of a rival's members during which the tribe counts as attacking it. */
    public static final int STRUCK_TICKS = 600;

    /**
     * Whether members may hack at a rival's Totem: only when the tribe means to attack it. The rival is hostile, a raid
     * on it is under way (one of its guards already fell), or the chief struck one of its members lately. A friendly
     * or wary camp visited with a gift is never touched.
     */
    public static boolean meansToAttack(boolean hostile, boolean guardsDown, boolean chiefStruckLately) {
        return hostile || guardsDown || chiefStruckLately;
    }

    /** Whether a member with this weapon throws it at a target this far off. */
    public static boolean throwsAt(Optional<Weapon> weapon, double distance) {
        return weapon.filter(w -> w.reach > 0).map(w -> distance >= THROW_MIN && distance <= w.reach).orElse(false);
    }

    /** Armour a member in {@code role} gets from its tool. */
    public static double armour(String role, boolean tool) {
        return tool && Roles.GUARD.equals(role) ? SHIELD_ARMOUR : 0;
    }

    /** The tribe's healers: the members in the Healer job (job system step 6; was the oldest kin, given by a Den). */
    public static List<UUID> healers(Tribe t) {
        return t.members().stream().filter(m -> JobCatalogue.HEALER.equals(m.role())).map(TribeMember::id).toList();
    }
}
