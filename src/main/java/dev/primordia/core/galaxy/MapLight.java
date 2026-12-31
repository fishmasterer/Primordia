package dev.primordia.core.galaxy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What the galaxy map lights up, and the squares that count a town's stars toward an empire of its own. Pure. */
public enum MapLight {
    ALL, YOURS, TRADE, WAR;

    /** The words in the language file, after {@code voyage.map.show.}. */
    public final String id = name().toLowerCase(java.util.Locale.ROOT);

    /**
     * How a star matters to a town.
     *
     * @param yours   the town holds it
     * @param counts  it counts as the town's, as an ally's home star does once an embassy stands
     * @param met     whoever holds it has met the town
     * @param war     they fight; {@code gloam} it is the Gloam's, and they haven't let the town pass
     * @param alarmed a colony there is under threat
     */
    public record Star(boolean yours, boolean counts, boolean met, boolean war, boolean gloam, boolean alarmed) {}

    public boolean lit(Star s) {
        return switch (this) {
            case ALL -> true;
            case YOURS -> s.yours || s.counts;
            case TRADE -> s.yours || s.met && !s.war && !s.gloam;
            case WAR -> s.yours || s.war || s.gloam || s.alarmed;
        };
    }

    /**
     * The colours of the squares: the town's own stars first, then those it has through allies, then the empty ones.
     *
     * @param mine   how many it holds itself, in {@code colour}
     * @param allies the colours of the allies whose star counts
     * @param need   how many squares there are at least
     */
    public static List<Integer> squares(int mine, int colour, List<Integer> allies, int need, int empty) {
        List<Integer> out = new ArrayList<>(Collections.nCopies(mine, colour));
        out.addAll(allies);
        while (out.size() < need) out.add(empty);
        return out;
    }
}
