package dev.primordia.neoforge.save;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import dev.primordia.core.save.Migrations;
import net.minecraft.nbt.CompoundTag;
import org.slf4j.Logger;

import java.util.function.UnaryOperator;

/**
 * Save versioning for Primordia's data. Every saved object carries {@value #FIELD} (a map field for codec
 * data, {@value #TAG} in hand-written {@code SavedData}); loading runs the {@link Migrations} from the saved
 * version up to the current one before the normal codec reads it. Data without the field is version 0, which is
 * everything saved before 0.12.0.
 */
public final class Versioned {
    private Versioned() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String FIELD = "data_version";
    public static final String TAG = "DataVersion";

    /** Migrations over codec data. Steps edit the map with {@link Dynamic#set}, {@link Dynamic#remove} etc. */
    public static Migrations.Builder<Dynamic<?>> dynamic(String name) {
        return Migrations.of(name);
    }

    /** Migrations over a {@code SavedData} root tag. Steps may change the tag in place and return it. */
    public static Migrations.Builder<CompoundTag> nbt(String name) {
        return Migrations.of(name);
    }

    /** No-op step for "this is the version that introduced the version field". */
    public static <T> UnaryOperator<T> introduced() {
        return t -> t;
    }

    /**
     * Wraps a map codec (a record codec) so it writes {@value #FIELD} and upgrades old data before reading.
     * Network payloads that use the same codec carry the field too; it's a few bytes.
     */
    public static <A> Codec<A> codec(Codec<A> base, Migrations<Dynamic<?>> migrations) {
        return new Codec<>() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> DataResult<Pair<A, T>> decode(DynamicOps<T> ops, T input) {
                Dynamic<T> in = new Dynamic<>(ops, input);
                int version = in.get(FIELD).asInt(0);
                if (migrations.outcome(version) == Migrations.Outcome.NEWER) {
                    LOG.warn("Primordia {} data is from a newer version (v{} > v{}); reading what this version understands",
                            migrations.name(), version, migrations.current());
                }
                if (migrations.outcome(version) == Migrations.Outcome.UPGRADED) SaveBackups.beforeUpgrade(migrations.name());
                Dynamic<T> upgraded = (Dynamic<T>) migrations.upgrade(version, in);
                return base.decode(ops, upgraded.remove(FIELD).getValue());
            }

            @Override
            public <T> DataResult<T> encode(A input, DynamicOps<T> ops, T prefix) {
                return base.encode(input, ops, prefix)
                        .flatMap(t -> ops.mergeToMap(t, ops.createString(FIELD), ops.createInt(migrations.current())));
            }

            @Override
            public String toString() {
                return "Versioned[" + migrations.name() + " v" + migrations.current() + "]";
            }
        };
    }

    /** Upgrades a loaded {@code SavedData} tag; call first thing in its load method. */
    public static CompoundTag upgrade(CompoundTag tag, Migrations<CompoundTag> migrations) {
        int version = tag.getInt(TAG);
        if (migrations.outcome(version) == Migrations.Outcome.NEWER) {
            LOG.warn("Primordia {} data is from a newer version (v{} > v{}); reading what this version understands",
                    migrations.name(), version, migrations.current());
        }
        if (migrations.outcome(version) == Migrations.Outcome.UPGRADED) SaveBackups.beforeUpgrade(migrations.name());
        return migrations.upgrade(version, tag);
    }

    /** Stamps the current version on a {@code SavedData} tag; call last in its save method. */
    public static CompoundTag stamp(CompoundTag tag, Migrations<CompoundTag> migrations) {
        tag.putInt(TAG, migrations.current());
        return tag;
    }
}
