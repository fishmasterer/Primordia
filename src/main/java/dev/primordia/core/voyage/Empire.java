package dev.primordia.core.voyage;

import dev.primordia.core.faction.Side;

import java.util.List;
import java.util.Optional;

/**
 * A rival spacefaring empire (voyage.md, "Empires and spice", layer 2), read from
 * {@code data/<ns>/empires/<id>.json}. Datapacks add or rename empires the same way. Names are placeholders.
 *
 * @param name   shown everywhere ("the Vashti Exchange")
 * @param trait  how it behaves (a {@link Temperament} id)
 * @param colour its colour on the chart and at its posts, as RRGGBB
 * @param body   the design file its people are built from ("primordia:empire/vashti.json")
 * @param craves the spice it pays most for (a {@link Spice} id), or ""
 * @param posts  the planets whose Trade Post it runs when a world begins (wars move them)
 * @param angle  where its home star sits beyond the last ring of the chart, degrees clockwise from the top
 * @param blurb  one line for the chart
 * @param favours the jobs written for it, offered one at a time before any others
 * @param names  names it may go by instead, one drawn from the world seed ({@link dev.primordia.core.galaxy.EmpireGen#cast}).
 *               An empire with any also has a people drawn from the seed; none keeps its name and design in every world
 */
public record Empire(String name, String trait, int colour, String body, String craves, List<String> posts, int angle, String blurb,
                     List<EmpireJob> favours, List<String> names) {
    /** The kind of an empire's {@link Side} in the relations ledger. */
    public static final String SIDE = "empire";

    public Empire {
        posts = List.copyOf(posts);
        favours = List.copyOf(favours);
        names = List.copyOf(names);
    }

    /** An empire that has one name in every world. */
    public Empire(String name, String trait, int colour, String body, String craves, List<String> posts, int angle, String blurb, List<EmpireJob> favours) {
        this(name, trait, colour, body, craves, posts, angle, blurb, favours, List.of());
    }

    /** An empire with no favours written for it. */
    public Empire(String name, String trait, int colour, String body, String craves, List<String> posts, int angle, String blurb) {
        this(name, trait, colour, body, craves, posts, angle, blurb, List.of());
    }

    /** The temperament of the power round the Kiln: at war with everyone from the start, and the gate to the centre. */
    public static final String HOARDER = "hoarder";

    public Temperament temperament() {
        return Temperament.of(trait);
    }

    /** Whether this is the hostile power at the centre. */
    public boolean core() {
        return HOARDER.equals(trait);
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
