package dev.primordia.core.civ.sheet;

/**
 * The four steps of the stage, as in Spore: spice makes income, income pays for vehicles, vehicles win cities, and cities hold more spice.
 * They stand along the bottom of the town's screen, which opens on the one that needs the player most.
 */
public enum LoopStep {
    SPICE, INCOME, BUILD, CITIES;

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** No way into a city is open. */
    public static final String NO_WAY = "";

    /**
     * What the steps go by.
     *
     * @param springs  wellsprings the town holds
     * @param known    whether its Atlas shows one it could go to
     * @param works    finished Works
     * @param day      what the next dawn does to the fund
     * @param yard     whether a Workshop stands
     * @param vehicles how many it has, of {@code room}; a room below 0 is no limit
     * @param held     cities it holds, of {@code cities} there are to win
     * @param target   whether there is a city to work on, {@code met} whether a member has been there, and {@code way} the id of its most
     *                 open way in, or {@link #NO_WAY} when all are shut
     */
    public record Facts(int springs, boolean known, int works, double day, boolean yard, int vehicles, int room, int held, int cities,
                        boolean target, boolean met, String way) {
        boolean full() { return room >= 0 && vehicles >= room; }
    }

    /** The step that needs the player most: the first of the loop that is still missing, and winning cities once it runs. */
    public static LoopStep next(Facts f) {
        if (f.works == 0) return INCOME; // affordable from the first day, and paid at the first dawn
        if (f.springs == 0 && f.known) return SPICE;
        if (f.day <= 0) return INCOME;
        if (!f.yard || !f.full() && f.vehicles <= f.held) return BUILD; // one to begin with, and one more for each city won
        return CITIES;
    }

    /** What to do next about this step, as the end of a lang key. */
    public String advice(Facts f) {
        return id() + "." + switch (this) {
            case SPICE -> f.springs > 0 ? "carry" : f.known ? "claim" : "none";
            case INCOME -> f.works == 0 ? "works" : f.day <= 0 ? "loss" : "more";
            case BUILD -> !f.yard ? "yard" : f.full() ? "full" : "vehicle";
            case CITIES -> f.cities > 0 && f.held >= f.cities ? "all" : !f.target ? "none" : !f.met ? "meet" : f.way.equals(NO_WAY) ? "shut" : f.way;
        };
    }
}
