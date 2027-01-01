package dev.primordia.core.civ.war;

/**
 * What the bodies of an army do for it in a siege (docs/sieges.md, "Climbers and rammers"): how many of its fit troops climb a wall, ram a gate,
 * do both, and how many there are. Pure.
 */
public record SiegeBodies(int climb, int ram, int both, int all) {
    public static final SiegeBodies NONE = new SiegeBodies(0, 0, 0, 0);
    /** So many who ram do what a ram did in a fight nobody sees, so many who climb make a party over the wall, and no more than so many of either count. */
    public static final int SQUAD = 4, PARTY = 8, MOST = 2;
    /** So many who climb are enough to begin without an engine. */
    private static final int ENOUGH = 4;

    /** So many more of one kind. */
    public SiegeBodies with(boolean climbs, boolean rams, int many) {
        return many <= 0 ? this : new SiegeBodies(climb + (climbs ? many : 0), ram + (rams ? many : 0), both + (climbs && rams ? many : 0), all + many);
    }

    public int neither() {
        return all - climb - ram + both;
    }

    public int squads() {
        return Math.min(MOST, ram / SQUAD);
    }

    public int parties() {
        return Math.min(MOST, climb / PARTY);
    }

    /** Whether they have their way in with them, and need wait for no engine. */
    public boolean ready() {
        return ram >= SiegeTuning.now().ramLeast() || climb >= ENOUGH;
    }

    /** Seconds their charges take to break a gate with nobody in their way, or 0 if too few ram. */
    public int breaks(boolean stone) {
        int at = Math.min(ram, SiegeTuning.now().ramAbreast());
        if (ram < SiegeTuning.now().ramLeast() || at <= 0 || AssaultRules.charge(1, false) <= 0) return 0;
        return (int) Math.ceil(AssaultRules.gateHealth(stone) / (at * AssaultRules.charge(1, false))) * SiegeTuning.now().ramCharge();
    }
}
