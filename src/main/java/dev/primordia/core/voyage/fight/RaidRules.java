package dev.primordia.core.voyage.fight;

import java.util.ArrayList;
import java.util.List;

/**
 * Spore's raids, brief W1: raids are made of ships with jobs. Fighters go for ships and turrets, bombers for buildings,
 * raiders for the spice store, and a raider shot down drops what it took. Pure.
 *
 * <p>A raid's size follows the colony's worth, never who or how many came to answer it. An unanswered raid is still
 * settled by the colony's turrets under {@code Threats.loss}'s cap, so nothing gets worse for an absent team.
 */
public final class RaidRules {
    private RaidRules() {}

    /** Watchtowers and other buildings at which a colony's raid adds its first bomber, its second, and another fighter. */
    public static final int FIRST_BOMBER = 4, SECOND_BOMBER = 8, THIRD_FIGHTER = 6;
    /** Charges a watchtower takes before it is knocked out for the rest of a raid. It is mended when the raid ends. */
    public static final int CHARGES_TO_DOWN = 3;
    /** A raider's case of stolen spice opens only to the robbed team for this long, then to anyone (seconds). */
    public static final int CASE_TEAM_SECONDS = 300;
    /** And lies this long before it is gone (seconds). */
    public static final int CASE_LASTS = 600;
    /** A raider that has its share gets away once it is this far from the store, or after this long fleeing. */
    public static final double ESCAPE = 96;
    public static final int FLEE_SECONDS = 25;

    /** A colony's worth, for the size of a raid: its finished buildings. */
    public static int worth(int finishedBuildings) {
        return Math.max(0, finishedBuildings);
    }

    /** The ships that raid a colony of this worth: two fighters and a raider, then bombers and a third fighter. */
    public static List<ShipKind> colonyRaid(int worth) {
        List<ShipKind> out = new ArrayList<>(List.of(ShipKind.FIGHTER, ShipKind.FIGHTER, ShipKind.RAIDER));
        if (worth >= FIRST_BOMBER) out.add(ShipKind.BOMBER);
        if (worth >= THIRD_FIGHTER) out.add(ShipKind.FIGHTER);
        if (worth >= SECOND_BOMBER) out.add(ShipKind.BOMBER);
        return out;
    }

    /**
     * Corsairs that find a pilot flying: all fighters, with a raider among them when the pilot carries spice (it shadows
     * the cargo; a player's ship is never robbed, so it takes nothing in flight).
     */
    public static List<ShipKind> flyingPack(int pack, boolean carriesSpice) {
        List<ShipKind> out = new ArrayList<>();
        for (int i = 0; i < pack; i++) out.add(ShipKind.FIGHTER);
        if (carriesSpice && !out.isEmpty()) out.set(out.size() - 1, ShipKind.RAIDER);
        return out;
    }

    /**
     * What a kind weighs in a pack's threat budget, by how hard it hits a pilot (its damage a second, from its data):
     * a fighter is 2, a raider (which shadows more than it fights) 1, the heavier kinds more.
     */
    public static int threat(ShipKind k) {
        return switch (k) {
            case RAIDER -> 1;
            case FIGHTER -> 2;
            case BOMBER, INTERCEPTOR -> 3;
            case MERCHANT -> 0;
            case GUNSHIP -> 6;
            case FLAGSHIP -> 12;
        };
    }

    /** A lone pilot's threat budget: two fighters. */
    public static final int PILOT_BUDGET = 4;
    /** Each more piloted ship flying with them adds this... */
    public static final int MORE_SHIP_BUDGET = 2;
    /** ...up to this. */
    public static final int MOST_BUDGET = 8;

    /** The threat budget of a pack that finds this many piloted ships flying together. */
    public static int budget(int ships) {
        return Math.min(MOST_BUDGET, PILOT_BUDGET + MORE_SHIP_BUDGET * Math.max(0, ships - 1));
    }

    /** The kinds wanted, in order, leaving out any that would take the pack over its budget. */
    public static List<ShipKind> withinBudget(List<ShipKind> wanted, int budget) {
        List<ShipKind> out = new ArrayList<>();
        int spent = 0;
        for (ShipKind k : wanted)
            if (spent + threat(k) <= budget) {
                out.add(k);
                spent += threat(k);
            }
        return out;
    }

    /** Whether a watchtower that has taken this many charges still shoots. */
    public static boolean towerStands(int charges) {
        return charges < CHARGES_TO_DOWN;
    }

    /** Whether a player may open a raider's dropped case: the robbed team at once, anyone after {@link #CASE_TEAM_SECONDS}. */
    public static boolean mayOpen(boolean robbedTeam, long ageSeconds) {
        return robbedTeam || ageSeconds >= CASE_TEAM_SECONDS;
    }
}
