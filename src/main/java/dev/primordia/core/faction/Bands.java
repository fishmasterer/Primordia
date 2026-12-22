package dev.primordia.core.faction;

import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.social.Reputation;

import java.util.List;

/**
 * The five bands an empire's standing with a town is read in, as Spore reads its opinion: four thresholds held in
 * data ({@code data/<ns>/empire_bands/standing.json}). The bands carry the glossary's own five names (Hostile to
 * Allied, {@link Reputation.Band}), and only label the standing bar; stances and their rules read the meter itself.
 *
 * @param thresholds the first meter of Wary, Neutral, Friendly and Allied, lowest first
 */
public record Bands(List<Integer> thresholds) {
    public static final ContentRegistry<Bands> REGISTRY = new ContentRegistry<>("empire_bands");
    /** The file's id. Without it the bands are those of every other meter in the game. */
    public static final String ID = "primordia:standing";
    public static final Bands DEFAULT = new Bands(List.of(Reputation.Band.WARY.floor(), Reputation.Band.NEUTRAL.floor(),
            Reputation.Band.FRIENDLY.floor(), Reputation.Band.ALLIED.floor()));

    public Bands {
        thresholds = List.copyOf(thresholds);
    }

    public static Bands current() {
        Bands b = REGISTRY.all().get(ID);
        return b == null || b.thresholds.size() != 4 ? DEFAULT : b;
    }

    /** The band a meter is in: at or past a threshold is the band above it. */
    public Reputation.Band band(int meter) {
        int i = 0;
        while (i < 4 && i < thresholds.size() && meter >= thresholds.get(i)) i++;
        return Reputation.Band.values()[i];
    }

    /** Problems with the file, for the loader. */
    public void problems(java.util.function.Consumer<String> problem) {
        if (thresholds.size() != 4) problem.accept("needs four thresholds, has " + thresholds.size());
        for (int i = 1; i < thresholds.size(); i++)
            if (thresholds.get(i) <= thresholds.get(i - 1)) problem.accept("thresholds must rise: " + thresholds);
    }
}
