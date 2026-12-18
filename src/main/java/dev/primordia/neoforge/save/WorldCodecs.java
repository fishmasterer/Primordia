package dev.primordia.neoforge.save;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import net.minecraft.core.UUIDUtil;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Codec pieces that read and write world data in the same shape the hand-written {@code SavedData} classes did, so a
 * store moved onto {@link WorldStore} keeps its file as it was.
 *
 * <p>They read as forgivingly as the hand-written loaders: a missing or mistyped field takes its default (as
 * {@code getInt} gave 0), and one bad entry in a list or map is skipped instead of failing the whole file. They write
 * every field every time, as the old {@code save} methods did, so a field at its default is still on disk.
 */
public final class WorldCodecs {
    private WorldCodecs() {}

    private static final Logger LOG = LogUtils.getLogger();

    /** A UUID saved as four ints, as {@code CompoundTag.putUUID} writes it. */
    public static final Codec<UUID> UUID = UUIDUtil.CODEC;
    /** A UUID saved as text, as a map key or a {@code putString(id.toString())}. */
    public static final Codec<UUID> UUID_TEXT = UUIDUtil.STRING_CODEC;
    /** Three ints in an int array, as {@code putIntArray("Pos", new int[]{x, y, z})} writes a position. */
    public static final Codec<int[]> XYZ = Codec.INT_STREAM.comapFlatMap(
            s -> {
                int[] a = s.toArray();
                return a.length == 3 ? DataResult.success(a) : DataResult.error(() -> "Expected 3 ints, got " + a.length);
            },
            IntStream::of);

    /** A field that is always written and reads as {@code fallback} when missing or of the wrong type. */
    public static <A> MapCodec<A> field(Codec<A> codec, String name, A fallback) {
        return codec.lenientOptionalFieldOf(name).xmap(o -> o.orElse(fallback), Optional::of);
    }

    /** A field written only when present (the old {@code if (x != null) tag.put(...)}); a bad value reads as absent. */
    public static <A> MapCodec<Optional<A>> optional(Codec<A> codec, String name) {
        return codec.lenientOptionalFieldOf(name);
    }

    /** A flag written only when true (the old {@code if (b) tag.putBoolean(name, true)}). */
    public static MapCodec<Boolean> flag(String name) {
        return Codec.BOOL.lenientOptionalFieldOf(name).xmap(o -> o.orElse(false), b -> b ? Optional.of(true) : Optional.empty());
    }

    /** An enum saved by its {@code name()}; an unknown name fails, so the entry holding it is skipped. */
    public static <E extends Enum<E>> Codec<E> byName(Class<E> type) {
        return Codec.STRING.comapFlatMap(s -> {
            try {
                return DataResult.success(Enum.valueOf(type, s));
            } catch (IllegalArgumentException e) {
                return DataResult.error(() -> "Unknown " + type.getSimpleName() + ": " + s);
            }
        }, Enum::name);
    }

    /** An enum saved by its {@code name()}; an unknown name reads as {@code fallback} (the old {@code catch} default). */
    public static <E extends Enum<E>> Codec<E> byNameOr(Class<E> type, E fallback) {
        return Codec.STRING.xmap(s -> {
            try {
                return Enum.valueOf(type, s);
            } catch (IllegalArgumentException e) {
                return fallback;
            }
        }, Enum::name);
    }

    /** A value that may be null, written only when it isn't. */
    public static <A> MapCodec<A> nullable(Codec<A> codec, String name) {
        return codec.lenientOptionalFieldOf(name).xmap(o -> o.orElse(null), Optional::ofNullable);
    }

    /** A value saved as text through a parser that returns empty for text it doesn't know. */
    public static <A> Codec<A> byId(Function<String, Optional<A>> parse, Function<A, String> id, String what) {
        return Codec.STRING.comapFlatMap(s -> parse.apply(s).map(DataResult::success)
                .orElseGet(() -> DataResult.error(() -> "Unknown " + what + ": " + s)), id);
    }

    /** A list that skips entries it can't read (an unknown kind, a missing id), as the hand-written loops did. */
    public static <A> Codec<List<A>> list(Codec<A> element) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<List<A>, T>> decode(DynamicOps<T> ops, T input) {
                Optional<Stream<T>> stream = ops.getStream(input).result();
                List<A> out = new ArrayList<>();
                int skipped = 0;
                if (stream.isPresent()) {
                    for (T t : (Iterable<T>) stream.get()::iterator) {
                        Optional<A> a = element.parse(ops, t).result();
                        if (a.isPresent()) out.add(a.get());
                        else skipped++;
                    }
                }
                if (skipped > 0) LOG.warn("Primordia skipped {} unreadable saved entries ({})", skipped, element);
                return DataResult.success(Pair.of(Collections.unmodifiableList(out), input));
            }

            @Override
            public <T> DataResult<T> encode(List<A> input, DynamicOps<T> ops, T prefix) {
                return element.listOf().encode(input, ops, prefix);
            }

            @Override
            public String toString() {
                return "LenientList[" + element + "]";
            }
        };
    }

    /**
     * A compound whose keys are the map's keys (a UUID as text, say), in insertion order. Entries whose key or value
     * can't be read are skipped.
     */
    public static <K, V> Codec<Map<K, V>> map(Codec<K> key, Codec<V> value) {
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<Map<K, V>, T>> decode(DynamicOps<T> ops, T input) {
                Optional<MapLike<T>> map = ops.getMap(input).result();
                Map<K, V> out = new LinkedHashMap<>();
                if (map.isPresent()) {
                    map.get().entries().forEach(e -> {
                        Optional<K> k = key.parse(ops, e.getFirst()).result();
                        Optional<V> v = value.parse(ops, e.getSecond()).result();
                        if (k.isPresent() && v.isPresent()) out.put(k.get(), v.get());
                    });
                }
                return DataResult.success(Pair.of(Collections.unmodifiableMap(out), input));
            }

            @Override
            public <T> DataResult<T> encode(Map<K, V> input, DynamicOps<T> ops, T prefix) {
                return Codec.unboundedMap(key, value).encode(input, ops, prefix);
            }

            @Override
            public String toString() {
                return "LenientMap[" + key + " -> " + value + "]";
            }
        };
    }

    /**
     * A map saved as a list of compounds, each holding its key's field beside the value's fields (the old
     * {@code c.putUUID("Town", id); ...; list.add(c)}). Entries that can't be read are skipped; order is kept.
     */
    public static <K, V> Codec<Map<K, V>> keyed(MapCodec<K> key, MapCodec<V> value) {
        Codec<Pair<K, V>> entry = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                key.forGetter(Pair::getFirst), value.forGetter(Pair::getSecond)).apply(i, Pair::of));
        return list(entry).xmap(l -> {
            Map<K, V> out = new LinkedHashMap<>();
            for (Pair<K, V> p : l) out.put(p.getFirst(), p.getSecond());
            return Collections.unmodifiableMap(out);
        }, m -> m.entrySet().stream().map(e -> Pair.of(e.getKey(), e.getValue())).toList());
    }

    /**
     * An entry read and written field by field (a record past the 16 fields a codec builder takes, or one with an
     * old field to fall back on). {@code read} returns null for an entry it can't use, which is then skipped.
     */
    public static <A> Codec<A> compound(Function<net.minecraft.nbt.CompoundTag, A> read, Function<A, net.minecraft.nbt.CompoundTag> write, String what) {
        return net.minecraft.nbt.CompoundTag.CODEC.comapFlatMap(c -> {
            A a = read.apply(c);
            return a != null ? DataResult.success(a) : DataResult.error(() -> "Unreadable " + what + ": " + c);
        }, write);
    }

    /** A file whose whole content is one field: {@code {Name: ...}}. */
    public static <A> Codec<A> root(String name, Codec<A> codec, A fallback) {
        return field(codec, name, fallback).codec();
    }

    // ---- immutable edits -----------------------------------------------------------------------------------

    /** A copy of {@code m} with {@code k} set to {@code v}, keeping insertion order. */
    public static <K, V> Map<K, V> with(Map<K, V> m, K k, V v) {
        Map<K, V> out = new LinkedHashMap<>(m);
        out.put(k, v);
        return Collections.unmodifiableMap(out);
    }

    /** A copy of {@code m} without {@code k} (or {@code m} itself if it had no such key). */
    public static <K, V> Map<K, V> without(Map<K, V> m, K k) {
        if (!m.containsKey(k)) return m;
        Map<K, V> out = new LinkedHashMap<>(m);
        out.remove(k);
        return Collections.unmodifiableMap(out);
    }

    /** A copy of {@code l} with {@code a} added at the end. */
    public static <A> List<A> plus(List<A> l, A a) {
        List<A> out = new ArrayList<>(l);
        out.add(a);
        return Collections.unmodifiableList(out);
    }
}
