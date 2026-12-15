package dev.primordia.neoforge.nest;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The body of each wild species a player has hurt, so raiders of that species can be sent later. Reputation only
 * keeps species ids, and a species is only Wary or Hostile after being hit, so this sees every possible raider.
 */
public final class RaidSpeciesData extends SavedData {
    public static final String NAME = "primordia_raid_species";
    public static final Factory<RaidSpeciesData> FACTORY = new Factory<>(RaidSpeciesData::new, RaidSpeciesData::load, null);

    public record Entry(String name, Genome genome) {}

    private final Map<String, Entry> species = new HashMap<>();

    public static RaidSpeciesData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Set<String> known() {
        return species.keySet();
    }

    public Optional<Entry> get(String id) {
        return Optional.ofNullable(species.get(id));
    }

    public void remember(String id, String name, Genome genome) {
        if (id.isEmpty() || species.containsKey(id)) return;
        species.put(id, new Entry(name, genome));
        setDirty();
    }

    static RaidSpeciesData load(CompoundTag tag, HolderLookup.Provider registries) {
        RaidSpeciesData d = new RaidSpeciesData();
        CompoundTag all = tag.getCompound("Species");
        for (String id : all.getAllKeys()) {
            CompoundTag e = all.getCompound(id);
            GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, e.get("Genome")).result()
                    .ifPresent(g -> d.species.put(id, new Entry(e.getString("Name"), g)));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        species.forEach((id, e) -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, e.genome()).result().ifPresent(g -> {
            CompoundTag t = new CompoundTag();
            t.putString("Name", e.name());
            t.put("Genome", g);
            all.put(id, t);
        }));
        tag.put("Species", all);
        return tag;
    }
}
