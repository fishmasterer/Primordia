package dev.primordia.neoforge.content;

import com.mojang.serialization.Codec;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.content.LoadReport;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * One kind of data-driven content: the folder its JSON lives in ({@code data/<namespace>/<directory>/}), the
 * codec that reads a file, and where decoded entries go. Register new kinds (outfits, huts, buildings,
 * vehicles) with {@link ContentPipeline#register}; loading, validation, /reload, client sync and the
 * {@code /primordia content} report then come for free.
 */
public record ContentType<T>(String directory, Codec<T> codec,
                             BiFunction<Map<String, T>, List<String>, LoadReport> accept) {

    /** The common case: entries go straight into a core {@link ContentRegistry}. */
    public static <T> ContentType<T> of(String directory, Codec<T> codec, ContentRegistry<T> registry) {
        return new ContentType<>(directory, codec, registry::load);
    }
}
