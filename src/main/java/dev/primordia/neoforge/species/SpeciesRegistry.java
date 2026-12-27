package dev.primordia.neoforge.species;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.species.Species;
import dev.primordia.core.species.SpeciesBook;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Every species in the world, players' and wild ({@code data/primordia_species.dat} in the overworld). Usable
 * with the players offline. Replaces 0.11's {@code primordia_raid_species}, which is imported on first load.
 *
 * <p>Server only. Sending species to clients (and entities referring to a species instead of carrying a whole
 * genome) is built on top of this, keyed by {@link Species#id()} and {@link Species#revision()}.
 */
public final class SpeciesRegistry extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String NAME = "primordia_species";
    /** The 0.11 file that only held raid species; read once, then left alone. */
    static final String LEGACY_RAID_NAME = "primordia_raid_species";

    public static final Factory<SpeciesRegistry> FACTORY = new Factory<>(SpeciesRegistry::new, SpeciesRegistry::load, null);

    public static final Codec<Species> SPECIES_CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Species::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(Species::name),
            UUIDUtil.STRING_CODEC.optionalFieldOf("founder").forGetter(Species::founder),
            GenomeCodecs.GENOME.fieldOf("founder_body").forGetter(Species::founderBody),
            GenomeCodecs.GENOME.fieldOf("body").forGetter(Species::body),
            Codec.INT.optionalFieldOf("revision", 0).forGetter(Species::revision),
            UUIDUtil.STRING_CODEC.listOf().<Set<UUID>>xmap(Set::copyOf, List::copyOf).optionalFieldOf("owners", Set.of()).forGetter(Species::owners),
            Codec.STRING.optionalFieldOf("stage", dev.primordia.core.stage.Stage.CREATURE).forGetter(Species::stage)
    ).apply(i, Species::new));

    private final SpeciesBook book = new SpeciesBook();

    public static SpeciesRegistry get(MinecraftServer server) {
        var storage = server.overworld().getDataStorage();
        SpeciesRegistry r = storage.computeIfAbsent(FACTORY, NAME);
        if (!r.legacyChecked) {
            r.legacyChecked = true;
            LegacyRaidSpecies legacy = storage.get(LegacyRaidSpecies.FACTORY, LEGACY_RAID_NAME);
            if (legacy != null && r.importLegacy(legacy.tag) > 0) r.setDirty();
        }
        return r;
    }

    private boolean legacyChecked;

    public Optional<Species> find(UUID id) {
        return book.find(id);
    }

    /** Looks a species up by the string id that reputation and the journal use. */
    public Optional<Species> find(String id) {
        try {
            return book.find(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public Collection<Species> all() {
        return book.all();
    }

    /** Records a wild species the first time it's seen. */
    public void ensureWild(Genome body, String name) {
        if (book.ensureWild(body, name)) setDirty();
    }

    /** Founds or updates a player's species. Returns the species' revision afterwards. */
    public int player(UUID player, UUID speciesId, Genome founderBody, Genome body, String name, String stage) {
        if (book.player(player, speciesId, founderBody, body, name, stage)) setDirty();
        return book.find(speciesId).map(Species::revision).orElse(0);
    }

    /** Changes a species, if it exists. */
    public boolean update(UUID id, UnaryOperator<Species> change) {
        boolean changed = book.update(id, change);
        if (changed) setDirty();
        return changed;
    }

    /** Sets a species' current body. Returns its revision afterwards, or -1 if there's no such species. */
    public int updateBody(UUID id, Genome body) {
        update(id, s -> s.withBody(body));
        return book.find(id).map(Species::revision).orElse(-1);
    }

    // ---- saving --------------------------------------------------------------------------------------------

    static SpeciesRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag t = Versioned.upgrade(tag, SaveFormats.SPECIES);
        SpeciesRegistry r = new SpeciesRegistry();
        for (Tag e : t.getList("Species", Tag.TAG_COMPOUND)) {
            SPECIES_CODEC.parse(NbtOps.INSTANCE, e).resultOrPartial(err -> LOG.warn("Skipping a saved species: {}", err))
                    .ifPresent(s -> r.book.restore(plainName(s)));
        }
        return r;
    }

    /** Worlds up to 0.40.1 could write a wild species down under its alpha's name ("Alpha Hobkin"): it gets its own. */
    public static Species plainName(Species s) {
        return s.wild() && dev.primordia.core.progress.StageGoals.Rank.titled(s.name(), s.body().name()) ? s.withName(s.body().name()) : s;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Species s : book.all()) SPECIES_CODEC.encodeStart(NbtOps.INSTANCE, s).result().ifPresent(list::add);
        tag.put("Species", list);
        return Versioned.stamp(tag, SaveFormats.SPECIES);
    }

    /** Imports 0.11's raid species ({@code Species: {<id>: {Name, Genome}}}) as wild species. Returns how many. */
    public int importLegacy(CompoundTag legacy) {
        CompoundTag all = legacy.getCompound("Species");
        int added = 0;
        for (String id : all.getAllKeys()) {
            CompoundTag e = all.getCompound(id);
            var genome = GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, e.get("Genome")).result();
            if (genome.isEmpty()) continue;
            UUID key;
            try {
                key = UUID.fromString(id);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            Genome g = genome.get();
            Species s = Species.wild(g, e.getString("Name"));
            if (!key.equals(g.id())) s = new Species(key, s.name(), s.founder(), g, g, 0, Set.of(), s.stage());
            if (book.find(key).isEmpty()) {
                book.restore(s);
                added++;
            }
        }
        if (added > 0) LOG.info("Imported {} raid species into the species registry", added);
        return added;
    }

    /** Read-only view of the 0.11 raid species file. Never saved, so the old file stays as it was. */
    static final class LegacyRaidSpecies extends SavedData {
        static final Factory<LegacyRaidSpecies> FACTORY = new Factory<>(LegacyRaidSpecies::new, (t, r) -> {
            LegacyRaidSpecies d = new LegacyRaidSpecies();
            d.tag = t;
            return d;
        }, null);
        CompoundTag tag = new CompoundTag();

        @Override
        public CompoundTag save(CompoundTag t, HolderLookup.Provider registries) {
            return tag;
        }
    }
}
