package dev.primordia.neoforge.dwell;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;

/**
 * What the elements have done to a player, saved on them.
 *
 * @param dry     how dried out a body with no lungs is, 0 (wet through) to 1
 * @param greeted whether they have been seen since gills came in: a body with a swim part then was given Gill slits
 */
public record ElementsData(double dry, boolean greeted) {
    public static final ElementsData FRESH = new ElementsData(0, false);

    private static final Codec<ElementsData> CURRENT = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("dry", 0.0).forGetter(ElementsData::dry),
            Codec.BOOL.optionalFieldOf("greeted", false).forGetter(ElementsData::greeted)
    ).apply(i, ElementsData::new));

    /** Saved form, with its save version (see {@link SaveFormats#ELEMENTS}). */
    public static final Codec<ElementsData> CODEC = Versioned.codec(CURRENT, SaveFormats.ELEMENTS);

    public ElementsData {
        dry = Math.max(0, Math.min(1, dry));
    }

    ElementsData dry(double now) { return new ElementsData(now, greeted); }

    ElementsData greet() { return new ElementsData(dry, true); }
}
