package dev.primordia.core.team;

/**
 * How hostile a server is between players, as one setting (multiplayer audit, problem 8). Fighting between players
 * used to need three separate switches; this one sets the mod's two. The third is the server's own PvP
 * ({@code pvp} in {@code server.properties}), which the mod never changes: with it off, Rivals and War still let
 * packs and towns fight, but no player, ship, colony or monolith can be hurt by another player.
 */
public enum Hostility {
    /** Players can't hurt each other's packs, Nests or eggs, and towns can't go to war. */
    CO_OP("Co-op", false, false),
    /** Packs may fight other players and their creatures. Towns compete without war. */
    RIVALS("Rivals", true, false),
    /** As Rivals, and Open towns may declare war and besiege each other. */
    WAR("War", true, true);

    public final String displayName;
    /** Whether pack creatures may attack other players and their creatures (the old {@code creaturePvp}). */
    public final boolean creaturePvp;
    /** Whether player towns may declare war on each other (the old {@code townWar}). */
    public final boolean townWar;

    Hostility(String displayName, boolean creaturePvp, boolean townWar) {
        this.displayName = displayName;
        this.creaturePvp = creaturePvp;
        this.townWar = townWar;
    }

    /** The old switch still turns pack fights on by itself, so a config from before the preset keeps working. */
    public boolean creaturePvp(boolean oldSwitch) { return creaturePvp || oldSwitch; }

    /** The old switch still turns town wars on by itself. */
    public boolean townWar(boolean oldSwitch) { return townWar || oldSwitch; }

    /**
     * What a server owner should read at start-up when the preset and the server's own PvP disagree, or null. Only the
     * case where something was asked for and won't happen is worth a line.
     */
    public static String mismatch(boolean creaturePvp, boolean townWar, boolean serverPvp) {
        if (serverPvp || !creaturePvp && !townWar) return null;
        return "Primordia: players are set to fight (" + (townWar ? "town wars" : "pack fights")
                + " on), but pvp is false in server.properties. Packs" + (townWar ? " and sieges" : "")
                + " work, but players, ships, colonies and monoliths can't be hurt by other players until pvp is true.";
    }
}
