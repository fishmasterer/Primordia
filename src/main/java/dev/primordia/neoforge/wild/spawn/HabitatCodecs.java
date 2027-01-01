package dev.primordia.neoforge.wild.spawn;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.wild.spawn.Habitat;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Reads habitat files. Field names follow Cobblemon's spawn conditions where one exists. Example:
 * <pre>{@code
 * { "biomes": ["#minecraft:is_forest"], "density": 1.0,
 *   "niches": [ { "id": "night_stalker", "context": "land", "bucket": "uncommon", "weight": 3, "herd": [1, 2],
 *                 "time": ["dusk", "night"], "where": { "sky": true, "max_light": 7 }, "rhythm": "nocturnal",
 *                 "body": { "diet": ["carnivore"] } } ] }
 * }</pre>
 */
public final class HabitatCodecs {
    private HabitatCodecs() {}

    public static <E extends Enum<E>> Codec<E> lowerEnum(Class<E> type) {
        return Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Enum.valueOf(type, s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown value " + s + " (use one of " + Arrays.stream(type.getEnumConstants())
                        .map(c -> c.name().toLowerCase(Locale.ROOT)).reduce((a, b) -> a + ", " + b).orElse("") + ")");
            }
        }, e -> e.name().toLowerCase(Locale.ROOT));
    }

    /** A list, or a single value standing for a list of one. */
    public static <T> Codec<List<T>> listOrOne(Codec<T> codec) {
        return Codec.withAlternative(codec.listOf(), codec.xmap(List::of, l -> l.get(0)));
    }

    public static <E extends Enum<E>> Codec<Set<E>> enumSet(Class<E> type) {
        return listOrOne(lowerEnum(type)).xmap(l -> l.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(l)), List::copyOf);
    }

    static final Codec<int[]> HERD = Codec.INT.listOf().comapFlatMap(l -> {
        if (l.size() == 1) return DataResult.success(new int[]{l.get(0), l.get(0)});
        if (l.size() == 2) return DataResult.success(new int[]{l.get(0), l.get(1)});
        return DataResult.error(() -> "herd must be [min, max]");
    }, a -> List.of(a[0], a[1]));

    public static final Codec<Niche.Where> WHERE = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("sky").forGetter(w -> Optional.ofNullable(w.sky())),
            Codec.INT.optionalFieldOf("min_y").forGetter(w -> Optional.ofNullable(w.minY())),
            Codec.INT.optionalFieldOf("max_y").forGetter(w -> Optional.ofNullable(w.maxY())),
            Codec.INT.optionalFieldOf("min_light").forGetter(w -> Optional.ofNullable(w.minLight())),
            Codec.INT.optionalFieldOf("max_light").forGetter(w -> Optional.ofNullable(w.maxLight())),
            listOrOne(Codec.STRING).optionalFieldOf("on", List.of()).forGetter(Niche.Where::on),
            listOrOne(Codec.STRING).optionalFieldOf("near_blocks", List.of()).forGetter(Niche.Where::nearBlocks),
            Codec.STRING.optionalFieldOf("near_fluid").forGetter(w -> Optional.ofNullable(w.nearFluid())),
            Codec.INT.optionalFieldOf("min_depth", 0).forGetter(Niche.Where::minDepth),
            Codec.BOOL.optionalFieldOf("perch", false).forGetter(Niche.Where::perch)
    ).apply(i, (sky, minY, maxY, minLight, maxLight, on, near, fluid, depth, perch) -> new Niche.Where(
            sky.orElse(null), minY.orElse(null), maxY.orElse(null), minLight.orElse(null), maxLight.orElse(null),
            on, near, fluid.orElse(null), depth, perch)));

    public static final Codec<Niche.Body> BODY = RecordCodecBuilder.create(i -> i.group(
            listOrOne(Codec.STRING).optionalFieldOf("diet", List.of()).forGetter(Niche.Body::diet),
            listOrOne(Codec.STRING).optionalFieldOf("plans", List.of()).forGetter(Niche.Body::plans),
            listOrOne(Codec.STRING).optionalFieldOf("abilities", List.of()).forGetter(Niche.Body::abilities),
            Codec.STRING.optionalFieldOf("move", "walker").forGetter(Niche.Body::move),
            Codec.DOUBLE.optionalFieldOf("scale", 0.0).forGetter(Niche.Body::maxScale),
            listOrOne(Codec.STRING).optionalFieldOf("parts", List.of()).forGetter(Niche.Body::parts)
    ).apply(i, Niche.Body::new));

    public static final Codec<Niche> NICHE = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(Niche::id),
            Codec.INT.optionalFieldOf("slot", -1).forGetter(Niche::slot),
            lowerEnum(Niche.Context.class).optionalFieldOf("context", Niche.Context.LAND).forGetter(Niche::context),
            lowerEnum(Niche.Bucket.class).optionalFieldOf("bucket", Niche.Bucket.COMMON).forGetter(Niche::bucket),
            Codec.INT.optionalFieldOf("weight", 1).forGetter(Niche::weight),
            HERD.optionalFieldOf("herd", new int[]{2, 4}).forGetter(n -> new int[]{n.herdMin(), n.herdMax()}),
            enumSet(TimeOfDay.class).optionalFieldOf("time", Set.of()).forGetter(Niche::times),
            enumSet(Weather.class).optionalFieldOf("weather", Set.of()).forGetter(Niche::weather),
            WHERE.optionalFieldOf("where", Niche.Where.ANY).forGetter(Niche::where),
            lowerEnum(Niche.Rhythm.class).optionalFieldOf("rhythm", Niche.Rhythm.DIURNAL).forGetter(Niche::rhythm),
            BODY.optionalFieldOf("body", Niche.Body.ANY).forGetter(Niche::body),
            Codec.INT.optionalFieldOf("since", 0).forGetter(Niche::since)
    ).apply(i, (id, slot, ctx, bucket, weight, herd, time, weather, where, rhythm, body, since) ->
            new Niche(id, slot, ctx, bucket, weight, herd[0], herd[1], time, weather, where, rhythm, body, since)));

    public static final Codec<Habitat> HABITAT = RecordCodecBuilder.create(i -> i.group(
            listOrOne(Codec.STRING).fieldOf("biomes").forGetter(Habitat::biomes),
            Codec.DOUBLE.optionalFieldOf("density", 1.0).forGetter(Habitat::density),
            Codec.BOOL.optionalFieldOf("merge", false).forGetter(Habitat::merge),
            Codec.BOOL.optionalFieldOf("fallback", false).forGetter(Habitat::fallback),
            NICHE.listOf().optionalFieldOf("niches", List.of()).forGetter(Habitat::niches),
            listOrOne(Codec.STRING).optionalFieldOf("ground", List.of()).forGetter(Habitat::ground),
            Codec.BOOL.optionalFieldOf("closed", false).forGetter(Habitat::closed)
    ).apply(i, Habitat::new));
}
