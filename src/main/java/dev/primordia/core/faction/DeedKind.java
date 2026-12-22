package dev.primordia.core.faction;

import dev.primordia.core.content.ContentRegistry;

import java.util.Map;

/**
 * One kind of deed's tuning, read from {@code data/<ns>/empire_deeds/<kind>.json}: a {@code default} row, and a full
 * row for each temperament that feels the kind its own way ({@code by_temperament}, by trait id). A temperament a
 * data pack adds feels every kind by the default row until a file gives it one of its own.
 */
public record DeedKind(DeedTuning fallback, Map<String, DeedTuning> byTemperament) {
    public static final ContentRegistry<DeedKind> REGISTRY = new ContentRegistry<>("empire_deeds");

    /** A kind with no file: it moves nothing. */
    public static final DeedKind NONE = new DeedKind(DeedTuning.NONE, Map.of());

    public DeedKind {
        byTemperament = Map.copyOf(byTemperament);
    }

    /** The kind's file: by its bare name, or the mod's own; {@link #NONE} if there is none. */
    public static DeedKind of(String kind) {
        var all = REGISTRY.all();
        DeedKind k = all.get(kind);
        if (k == null) k = all.get("primordia:" + kind);
        return k == null ? NONE : k;
    }

    /** The row of a kind for a temperament (an empire's trait). */
    public static DeedTuning row(String kind, String trait) {
        return of(kind).row(trait);
    }

    public DeedTuning row(String trait) {
        return byTemperament.getOrDefault(trait, fallback);
    }

    /** What one plain event of a kind is worth to a temperament, before the repeat and the caps. */
    public static double feels(String kind, String trait) {
        return row(kind, trait).base();
    }
}
