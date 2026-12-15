package dev.primordia.neoforge.species;

import com.mojang.serialization.Dynamic;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

/**
 * The client's copy of every creature design it has been sent, by content key (see {@link GenomeSync}). Each
 * design is decoded once and shared: every creature of a species points at the same {@link Genome} and the same
 * {@link CreatureRig}, so caches downstream (looks, keyframes) hit on identity.
 *
 * <p>Plain Java with no client imports, so the entity can call it from common code; only the client fills it.
 * Kept until logout: the server remembers what it sent and won't send it again.
 */
public final class ClientGenomes {
    private ClientGenomes() {}

    private static final Long2ObjectOpenHashMap<Genome> GENOMES = new Long2ObjectOpenHashMap<>();
    private static final Long2ObjectOpenHashMap<CreatureRig> RIGS = new Long2ObjectOpenHashMap<>();

    public static void put(long key, CompoundTag tag) {
        if (GENOMES.containsKey(key)) return;
        GenomeCodecs.GENOME.parse(new Dynamic<>(NbtOps.INSTANCE, tag)).result().ifPresent(g -> GENOMES.put(key, g));
    }

    /** The design for a key, or null if it hasn't arrived yet. */
    public static Genome get(long key) {
        return GENOMES.get(key);
    }

    /** The shared rig for a design (rebuilt after parts reload). */
    public static CreatureRig rig(long key, Genome genome) {
        CreatureRig r = RIGS.get(key);
        if (r == null) RIGS.put(key, r = new CreatureRig(genome, PartDataLoader.INSTANCE));
        return r;
    }

    public static int size() { return GENOMES.size(); }

    /** Part data changed: rigs depend on it, designs don't. */
    public static void dropDerived() { RIGS.clear(); }

    public static void clear() {
        GENOMES.clear();
        RIGS.clear();
    }
}
