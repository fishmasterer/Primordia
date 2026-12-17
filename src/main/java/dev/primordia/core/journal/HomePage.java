package dev.primordia.core.journal;

import java.util.List;

/**
 * The journal's Tribe or Town tab (cohesion design, proposal D): a read-only view of what the Totem or Town Hall
 * shows, so the journal stays the one book in every stage. Actions stay at the block.
 *
 * @param kind   "tribe" or "town", or "" when the player leads neither (the tab is hidden)
 * @param name   the tribe's or town's name
 * @param sub    a short line beside the name ("chief", "Village")
 * @param facts  label keys under {@code primordia.ui.journal.home.fact.} with their values, in order
 * @param rivals rival tribes or cities, each with its -100..100 relation for the one relationship bar
 */
public record HomePage(String kind, String name, String sub, List<Fact> facts, List<Rival> rivals) {
    public static final HomePage NONE = new HomePage("", "", "", List.of(), List.of());

    public HomePage {
        if (kind == null) kind = "";
        if (name == null) name = "";
        if (sub == null) sub = "";
        facts = facts == null ? List.of() : List.copyOf(facts);
        rivals = rivals == null ? List.of() : List.copyOf(rivals);
    }

    public boolean isEmpty() { return kind.isEmpty(); }

    /** One line of the home page: a lang key suffix and its value. */
    public record Fact(String label, String value) {}

    /**
     * One rival. {@code state} is "won", a held-city kind id ("partner", "kindred", ...), "met" or "" for not met;
     * {@code note} is a short plain line (route progress, size).
     */
    public record Rival(String name, int relation, String state, String note) {
        public boolean won() {
            return !state.isEmpty() && !state.equals("met");
        }
    }
}
