package dev.primordia.core.journal;

import java.util.List;

/**
 * The journal's Planets tab (Voyage): one entry for each planet the reader has landed on, listing its firsts. Filled
 * by landing, by the Survey Lens, by the planet's apex and by its Waymark; sent just before the pages, like
 * {@link HomePage}. The tab is hidden until there is an entry.
 *
 * @param waymarks how many Waymarks the reader's team holds, and how many the last jump needs
 */
public record PlanetPage(List<Entry> planets, int waymarks, int waymarksNeeded) {
    public static final PlanetPage NONE = new PlanetPage(List.of(), 0, 0);

    public PlanetPage {
        planets = planets == null ? List.of() : List.copyOf(planets);
    }

    public boolean isEmpty() { return planets.isEmpty(); }

    /**
     * @param family the planet's part family ("Lithic"), or "" where nothing lives
     * @param cover  how well the reader's body covers the planet's hazards, 0 to 100
     * @param traits what it is like ({@code dev.primordia.core.galaxy.PlanetTraits}): who lives there, its day, sky and weather
     */
    public record Entry(String id, String name, String blurb, String family, int cover, List<Line> lines, List<String> traits) {
        public Entry {
            lines = List.copyOf(lines);
            traits = List.copyOf(traits);
        }

        public Entry(String id, String name, String blurb, String family, int cover, List<Line> lines) {
            this(id, name, blurb, family, cover, lines, List.of());
        }

        public Entry withTraits(List<String> t) {
            return new Entry(id, name, blurb, family, cover, lines, t);
        }

        /** With these after its own. */
        public Entry withLines(List<Line> more) {
            List<Line> all = new java.util.ArrayList<>(lines);
            all.addAll(more);
            return new Entry(id, name, blurb, family, cover, all, traits);
        }

        public int done() {
            int n = 0;
            for (Line l : lines) if (l.done()) n++;
            return n;
        }
    }

    /**
     * One first. {@code key} is a lang key suffix under {@code primordia.ui.journal.planets.line.}; {@code arg} fills
     * its one slot (a species' name, the part family).
     */
    public record Line(String key, String arg, boolean done, int dna) {}
}
