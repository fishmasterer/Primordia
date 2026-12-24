package dev.primordia.core.tribe;

import java.util.Locale;
import java.util.Optional;

/**
 * The tribe's three weapons (Spore's attack-class tools: Club, Axe and Spear; brief T1). Each is stocked by its own
 * small rack built beside the Watch Post, one of each per tribe. A hunter or guard takes the weapon of a rack set for
 * its job, else the nearest rack set for anyone ({@link TribeGear#weaponFor}). Under the alarm drum's "to arms" every
 * grown member takes one. Pure numbers, invented, to be moved after a playtest.
 *
 * @param attack attack multiplier change while holding it (ADD_MULTIPLIED_BASE)
 * @param chop   what one blow does to a rival's Totem in a raid ({@link TribeCombatRules#CHOP_HP}); bare hands do none
 * @param reach  how far it can be thrown, blocks; 0 for a weapon that only works up close
 */
public enum Weapon {
    /** Breaking things (Spore's club is the one for buildings): twice the blow on a rival's Totem in a raid. */
    CLUB(0.10, 2, 0),
    /** Close fights with creatures and members (Spore's axe): the hardest hitter, no reach. */
    AXE(0.20, 1, 0),
    /**
     * Range: thrown from up to 10 blocks, slower. Its attack is the old Watch Post spear's, so a tribe from before the
     * racks, which is given a spear rack free on load, hits exactly as hard as it did.
     */
    SPEAR(0.15, 1, 10);

    public final double attack;
    public final int chop;
    public final double reach;

    Weapon(double attack, int chop, double reach) {
        this.attack = attack;
        this.chop = chop;
        this.reach = reach;
    }

    /** The rack that stocks it. */
    public HutKind rack() {
        return switch (this) {
            case CLUB -> HutKind.RACK_CLUB;
            case AXE -> HutKind.RACK_AXE;
            case SPEAR -> HutKind.RACK_SPEAR;
        };
    }

    /**
     * The item a member holding it shows ({@code primordia:<tool>}). The spear rack's is the War Spear, apart from the
     * Hunter's Spear a hunter shows as its job's tool, so a hunter with no rack never counts as armed.
     */
    public String tool() {
        return this == SPEAR ? "tribe_war_spear" : "tribe_" + id();
    }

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
        for (Weapon w : values()) if (w.tool().equals(tool)) return Optional.of(w);
        return Optional.empty();
    }

    public static Optional<Weapon> parse(String s) {
        if (s != null) for (Weapon w : values()) if (w.id().equalsIgnoreCase(s)) return Optional.of(w);
        return Optional.empty();
    }
}
