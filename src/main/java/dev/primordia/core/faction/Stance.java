package dev.primordia.core.faction;

/**
 * The formal state between two sides, on top of the meter. Neutral is the default; allied and war are declared
 * (by a player, a tribe's AI or a town) and stay until changed, whatever the meter does, except that an alliance
 * breaks on its own if the meter falls to {@link RelationRules#ALLIANCE_BREAKS}.
 */
public enum Stance {
    NEUTRAL("Neutral"), ALLIED("Alliance"), WAR("At war");

    public final String displayName;

    Stance(String displayName) { this.displayName = displayName; }

    public static Stance parse(String s) {
        for (Stance v : values()) if (v.name().equalsIgnoreCase(s)) return v;
        return NEUTRAL;
    }
}
