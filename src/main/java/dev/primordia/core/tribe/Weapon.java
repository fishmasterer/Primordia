package dev.primordia.core.tribe;

import java.util.Locale;
import java.util.Optional;

/**
 * The tribe's three weapons (Spore's attack-class tools: Club, Axe and Spear). One {@link HutKind#ARMOURY} holds all three,
 * and the chief says which job takes which ({@link TribeGear#weaponFor}). Under the alarm drum's "to arms" every grown
 * member takes one. What only one of them does is in {@link KinBlows}. Numbers: Tribe plan, step 6.
 *
 * @param attack attack multiplier change while holding it (ADD_MULTIPLIED_BASE)
 * @param chop   what one blow does to a rival's Totem in a raid ({@link TribeCombatRules#CHOP_HP}); bare hands do none
 * @param reach  how far it can be thrown, blocks; 0 for a weapon that only works up close
 */
public enum Weapon {
    /** Breaking a camp and fighting a chief: it stuns, and does twice the blow on a rival's Totem. */
    CLUB(0.10, 2, 0),
    /** Crowds: the hardest hitter, and each swing hits a second foe. */
    AXE(0.20, 1, 0),
    /** Big beasts and holding ground: thrown from up to 10 blocks or set against a charge, and weakest in the hand. */
    SPEAR(0.05, 1, 10);

    public final double attack;
    public final int chop;
    public final double reach;

    Weapon(double attack, int chop, double reach) {
        this.attack = attack;
        this.chop = chop;
        this.reach = reach;
    }

    /** The rack that stocked it before the Armoury. One still standing keeps its weapon. */
    public HutKind rack() {
        return switch (this) {
            case CLUB -> HutKind.RACK_CLUB;
            case AXE -> HutKind.RACK_AXE;
            case SPEAR -> HutKind.RACK_SPEAR;
        };
    }

    /**
     * The item a member holding it shows ({@code primordia:<tool>}). The spear's is the War Spear, apart from the
     * Hunter's Spear a hunter shows as its job's tool, so a hunter with no weapon never counts as armed.
     */
    public String tool() {
        return this == SPEAR ? "tribe_war_spear" : "tribe_" + id();
    }

    /** The same with a giant's bone for its head, which only a tribe's champion shows. */
    public String giantTool() { return this == SPEAR ? "giant_war_spear" : "giant_" + id(); }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The weapon a rack stocks, if it is a rack. */
    public static Optional<Weapon> ofRack(HutKind k) {
        for (Weapon w : values()) if (w.rack() == k) return Optional.of(w);
        return Optional.empty();
    }

    /** The weapon a shown tool stands for, if any. */
    public static Optional<Weapon> ofTool(String tool) {
        for (Weapon w : values()) if (w.tool().equals(tool) || w.giantTool().equals(tool)) return Optional.of(w);
        return Optional.empty();
    }

    public static Optional<Weapon> parse(String s) {
        if (s != null) for (Weapon w : values()) if (w.id().equalsIgnoreCase(s)) return Optional.of(w);
        return Optional.empty();
    }
}
