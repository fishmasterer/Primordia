package dev.primordia.core.voyage;

import dev.primordia.core.faction.Side;

import java.util.List;
import java.util.Optional;

/**
 * A rival spacefaring empire (voyage.md, "Empires and spice", layer 2), read from
 * {@code data/<ns>/empires/<id>.json}. Datapacks add or rename empires the same way. Names are placeholders.
 *
 * @param name   shown everywhere ("the Vashti Exchange")
 * @param trait  how it behaves ({@link Trait})
 * @param colour its colour on the chart and at its posts, as RRGGBB
 * @param body   the design file its people are built from ("primordia:empire/vashti.json")
 * @param craves the spice it pays most for (a {@link Spice} id), or ""
 * @param posts  the planets whose Trade Post it runs when a world begins (wars move them)
 * @param angle  where its home star sits beyond the last ring of the chart, degrees clockwise from the top
 * @param blurb  one line for the chart
 */
public record Empire(String name, String trait, int colour, String body, String craves, List<String> posts, int angle, String blurb) {
    /** The kind of an empire's {@link Side} in the relations ledger. */
    public static final String SIDE = "empire";

    public Empire {
        posts = List.copyOf(posts);
    }

    /** How an empire behaves toward towns and toward other empires. */
    public enum Trait {
        /** Befriended quickly, pays well, rarely fights. */
        TRADER("trader", 10, 1.0, 2),
        /** Starts wary, starts wars, and is cooled by nothing but strength. */
        WARLIKE("warlike", -10, 0.75, -2),
        /** Loves gifts and turns on anyone who makes war. */
        DEVOUT("devout", 0, 1.5, 1),
        /** Slow to warm and steady once warm. */
        BUILDER("builder", 0, 0.75, 1),
        /** The power round the Kiln: at war with everyone from the start, and the gate to the centre. */
        HOARDER("hoarder", -100, 0.5, 0);

        public final String id;
        /** Where its meter with a town starts when they first meet. */
        public final int start;
        /** How much a gift moves it. */
        public final double gifts;
        /** How its meter with every other empire moves each dawn before chance. */
        public final int drift;

        Trait(String id, int start, double gifts, int drift) {
            this.id = id;
            this.start = start;
            this.gifts = gifts;
            this.drift = drift;
        }

        public static Optional<Trait> byId(String id) {
            for (Trait t : values()) if (t.id.equals(id)) return Optional.of(t);
            return Optional.empty();
        }
    }

    public Trait traitOrTrader() {
        return Trait.byId(trait).orElse(Trait.TRADER);
    }

    /** Whether this is the hostile power at the centre. */
    public boolean core() {
        return traitOrTrader() == Trait.HOARDER;
    }

    public Optional<Spice> craved() {
        return Spice.byId(craves);
    }

    public static Side side(String empireId) {
        return new Side(SIDE, empireId.replace(':', '/'));
    }

    /** The empire id a ledger side stands for. */
    public static String idOf(Side s) {
        return s.id().replace('/', ':');
    }
}
