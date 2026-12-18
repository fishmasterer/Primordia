package dev.primordia.neoforge.save;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.primordia.core.save.Migrations;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The base for Primordia's world data ({@code data/primordia_*.dat}). A store holds one value with a codec; the base
 * reads it through the format's {@link Migrations} chain in {@link SaveFormats}, stamps the version on save, and marks
 * itself dirty whenever the value changes, so no caller ever calls {@code setDirty()}.
 *
 * <p>The value is replaced, never changed in place: {@link #update} takes the old value and returns the new one. A
 * value built from immutable records and maps needs nothing more. A value that is a mutable class (a schedule, a
 * roster) gives its {@link Kind} a copy function, and {@link #edit} changes a fresh copy and swaps it in, so a reader
 * holding the old value never sees a half-made change.
 *
 * <pre>
 *   public static final Kind&lt;Bank, CheerData&gt; KIND = WorldStore.kind("primordia_cheer", SaveFormats.CHEER, Bank.CODEC, Bank::empty, CheerData::new);
 *   ...
 *   CheerData.KIND.get(server).update(b -&gt; b.add(town, n));
 * </pre>
 *
 * A build check ({@code FoundationTests.everyWorldFileIsAStore}) fails on a {@code SavedData} subclass outside this
 * one, and on a {@code setDirty()} call outside this package.
 */
public abstract class WorldStore<T> extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();

    private final Kind<T, ?> kind;
    private T value;
    /** The copy an {@link #edit} is changing, while it runs; an edit inside it changes the same copy. */
    private T editing;

    protected WorldStore(Kind<T, ?> kind, T value) {
        this.kind = kind;
        this.value = Objects.requireNonNull(value);
    }

    /**
     * The current value. Treat it as read-only: change it with {@link #update} or {@link #edit}. Inside an edit (code
     * an edit runs, such as a siege's step) it is the copy being changed, so that code sees its own changes.
     */
    public final T get() {
        return editing != null ? editing : value;
    }

    /** Replaces the value with {@code change(old)}. Marks the store dirty unless the same value came back. */
    public final void update(UnaryOperator<T> change) {
        if (editing != null) throw new IllegalStateException(kind.name + ": update inside an edit");
        T next = Objects.requireNonNull(change.apply(value), "a world store's value can't be null");
        if (next != value) {
            value = next;
            setDirty();
        }
    }

    /**
     * For a mutable value: copies it, runs {@code change} on the copy, swaps the copy in and marks the store dirty.
     * Returns what {@code change} returned. Only for a {@link Kind} made with {@link Kind#copyOnWrite}.
     */
    public final <R> R edit(Function<T, R> change) {
        if (kind.copy == null) throw new IllegalStateException(kind.name + " holds an immutable value; use update");
        if (editing != null) return change.apply(editing);
        T copy = kind.copy.apply(value);
        editing = copy;
        try {
            R out = change.apply(copy);
            value = copy;
            setDirty();
            return out;
        } finally {
            editing = null;
        }
    }

    /**
     * Like {@link #edit}, for a change that may turn out to change nothing: {@code change} returns whether it did, and
     * only then is the copy swapped in and the store marked dirty.
     */
    public final boolean editIf(java.util.function.Predicate<T> change) {
        if (kind.copy == null) throw new IllegalStateException(kind.name + " holds an immutable value; use update");
        if (editing != null) return change.test(editing);
        T copy = kind.copy.apply(value);
        editing = copy;
        try {
            if (!change.test(copy)) return false;
            value = copy;
            setDirty();
            return true;
        } finally {
            editing = null;
        }
    }

    public final Kind<T, ?> kind() {
        return kind;
    }

    @Override
    public final CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        Tag out = kind.codec.encodeStart(ops, value)
                .resultOrPartial(e -> LOG.error("Primordia could not save part of {}: {}", kind.name, e))
                .orElseGet(CompoundTag::new);
        if (out instanceof CompoundTag c) tag.merge(c);
        else LOG.error("Primordia {} saved as {} instead of a compound; not written", kind.name, out.getType().getName());
        return Versioned.stamp(tag, kind.migrations);
    }

    /** Makes a {@link Kind}. {@code empty} is the value of a world that has no file yet. */
    public static <T, S extends WorldStore<T>> Kind<T, S> kind(String name, Migrations<CompoundTag> migrations, Codec<T> codec,
                                                              Supplier<T> empty, Function<T, S> make) {
        return new Kind<>(name, migrations, codec, empty, make, null);
    }

    /** One kind of world file: its name, its upgrade chain, the codec of its value, and how to make the store. */
    public static final class Kind<T, S extends WorldStore<T>> {
        final String name;
        final Migrations<CompoundTag> migrations;
        final Codec<T> codec;
        final Supplier<T> empty;
        final Function<T, S> make;
        final UnaryOperator<T> copy;
        private final SavedData.Factory<S> factory;

        private Kind(String name, Migrations<CompoundTag> migrations, Codec<T> codec, Supplier<T> empty, Function<T, S> make, UnaryOperator<T> copy) {
            this.name = name;
            this.migrations = migrations;
            this.codec = codec;
            this.empty = empty;
            this.make = make;
            this.copy = copy;
            this.factory = new SavedData.Factory<>(() -> make.apply(empty.get()), this::load, null);
        }

        /** The same kind, for a mutable value: {@link WorldStore#edit} changes a copy made by {@code copy}. */
        public Kind<T, S> copyOnWrite(UnaryOperator<T> copy) {
            return new Kind<>(name, migrations, codec, empty, make, copy);
        }

        public String name() {
            return name;
        }

        public Migrations<CompoundTag> migrations() {
            return migrations;
        }

        public SavedData.Factory<S> factory() {
            return factory;
        }

        /** The world's store, kept with the overworld's data so it is there whoever is online. */
        public S get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(factory, name);
        }

        /**
         * Reads a saved tag: upgrade, then decode. Entries that can't be read are skipped (see {@link WorldCodecs}).
         * If the whole value can't be read, a backup is taken before the empty value that replaces it is ever saved.
         */
        S load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, migrations).copy();
            tag.remove(Versioned.TAG);
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            var read = codec.parse(ops, tag);
            T value = read.resultOrPartial(e -> LOG.error("Primordia could not read all of {}: {}", name, e)).orElse(null);
            if (value == null) {
                SaveBackups.unreadable(name);
                value = empty.get();
            }
            return make.apply(value);
        }
    }
}
