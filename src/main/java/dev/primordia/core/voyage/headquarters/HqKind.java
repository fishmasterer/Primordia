package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.voyage.Empire;

import java.util.Optional;

/**
 * What kind of headquarters an empire has, by its temperament: a city on its home world, or a station beside it in the
 * Deep. There is one model of each kind ({@link HqModels}), dressed in the empire's colour.
 */
public enum HqKind {
    TRADER("trader", Form.STATION),
    BUILDER("builder", Form.STATION),
    SCHOLAR("scholar", Form.STATION),
    ENVOY("envoy", Form.STATION),
    WARLIKE("warlike", Form.CITY),
    DEVOUT("devout", Form.CITY),
    WARDEN("warden", Form.CITY),
    MINSTREL("minstrel", Form.CITY);

    public enum Form { CITY, STATION }

    /** The temperament's id, and the form its headquarters takes. */
    public final String trait;
    public final Form form;

    HqKind(String trait, Form form) {
        this.trait = trait;
        this.form = form;
    }

    /**
     * The kind an empire of this temperament has. The power round the Kiln has none. A temperament a data pack adds gets
     * one of the eight, always the same one.
     */
    public static Optional<HqKind> of(String trait) {
        if (Empire.HOARDER.equals(trait)) return Optional.empty();
        for (HqKind k : values()) if (k.trait.equals(trait)) return Optional.of(k);
        return Optional.of(values()[Math.floorMod(trait.hashCode(), values().length)]);
    }
}
