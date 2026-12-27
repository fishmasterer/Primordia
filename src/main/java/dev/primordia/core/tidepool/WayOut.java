package dev.primordia.core.tidepool;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.List;

/**
 * The ways out of the Tide Pool (docs/tide-pool.md, "Leaving the pool"): where a full-grown Spawnling holds sneak for two
 * seconds decides the element its species is born to, and what its swim body becomes.
 */
public enum WayOut {
    /** Dry ground under the sky: fins become legs. */
    SHORE(Dwelling.LAND, List.of()),
    /** The seabed past the drop-off: it stays the swimmer it is. */
    SEA(Dwelling.WATER, List.of()),
    /** The floor of a cave: legs, and what finds a way in the dark. */
    SINK(Dwelling.UNDERGROUND, List.of("primordia:antennae", "primordia:lure_light"));

    /** The floor of the open sea lies at least this far under the surface, blocks. */
    public static final int DROP_OFF = 14;
    public static final String FIN = "primordia:fin_tail";

    public final Dwelling born;
    /** Parts everyone who goes this way has from then on. */
    public final List<String> gains;

    WayOut(Dwelling born, List<String> gains) {
        this.born = born;
        this.gains = gains;
    }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    public static WayOut of(Dwelling born) {
        for (WayOut w : values()) if (w.born == born) return w;
        return SHORE;
    }

    /** The first body of a species that leaves this way. */
    public Genome body(Genome swim, FoodLog food, PartLookup parts) {
        Genome land = SwimToLand.convert(swim, food, parts);
        if (this != SEA) return fit(land, food, parts);
        // It stays as it is. Only a swimmer with no mouth of its own takes the one its food would give it on land.
        var all = new java.util.ArrayList<>(swim.parts());
        if (!has(swim, PartSlot.MOUTH, parts)) land.parts().stream().filter(p -> p.partId().startsWith("primordia:mouth_")).findFirst().ifPresent(all::add);
        return fit(land.withParts(all), food, parts);
    }

    /** What a body needs to live where this way leads: legs or a fin if it has none, and this way's own parts. A new generation's old body goes through here too. */
    public Genome fit(Genome g, FoodLog food, PartLookup parts) {
        if (this == SEA) {
            if (!has(g, PartSlot.FIN, parts)) g = add(g, FIN, parts);
        } else if (!has(g, PartSlot.LEG, parts)) g = g.withParts(SwimToLand.convert(g, food, parts).parts());
        for (String id : gains) if (g.parts().stream().noneMatch(p -> p.partId().equals(id))) g = add(g, id, parts);
        return g;
    }

    private static Genome add(Genome g, String id, PartLookup parts) {
        return parts.get(id).map(d -> GenomeEdits.addPart(g, d)).orElse(g);
    }

    private static boolean has(Genome g, PartSlot slot, PartLookup parts) {
        return g.parts().stream().anyMatch(p -> parts.get(p.partId()).map(d -> d.slot().is(slot)).orElse(false));
    }
}
