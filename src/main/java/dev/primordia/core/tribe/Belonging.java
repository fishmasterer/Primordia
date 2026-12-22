package dev.primordia.core.tribe;

/**
 * Whose a creature is, as every client may know it before the server answers a look: a rival tribe's member or
 * fighter, a tribe's kin, or neither. Synced on the creature so the look card and name plate never call a rival
 * "Wild" or leave kin unlabelled while the answer is on its way (playtest, 22 Dec 2026).
 */
public enum Belonging {
    NONE, RIVAL, KIN;

    /** A rival's mark wins over the settlement that keeps it: a rival camp's members are kept by the rival itself. */
    public static Belonging of(boolean rivalMember, boolean keptBySettlement) {
        if (rivalMember) return RIVAL;
        return keptBySettlement ? KIN : NONE;
    }

    public static Belonging byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : NONE;
    }
}
