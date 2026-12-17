package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.BodyPlan;
import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.NativeSlots;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A biome's habitat with its four original species matched to its land niches ({@link NativeSlots}), so they keep
 * their designs and reputations and gain a rarity, time and rhythm. Cached per world seed and biome; cleared when
 * habitat files reload.
 */
public final class NicheSpecies {
    private NicheSpecies() {}

    private static final Map<String, Habitats.Resolved> CACHE = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Habitats.Resolved> e) {
            return size() > 300;
        }
    });

    static {
        Habitats.REGISTRY.onChange(r -> CACHE.clear());
    }

    /** The biome's habitat with slots filled in. */
    public static Habitats.Resolved resolve(ServerLevel level, Holder<Biome> biome) {
        String biomeId = SpawnProbe.biomeId(biome);
        return CACHE.computeIfAbsent(level.getSeed() + "/" + biomeId, k -> {
            var r = Habitats.resolve(biomeId, SpawnProbe.biomeTags(biome));
            return r.withNiches(NativeSlots.assign(r.niches(), r.baseIds(), traits(level, biomeId, biome)));
        });
    }

    /** Body plan and diet of each of the biome's original species, slot 0 first. */
    static List<NativeSlots.Traits> traits(ServerLevel level, String biomeId, Holder<Biome> biome) {
        var climate = WildSpawns.climate(biome);
        List<NativeSlots.Traits> out = new ArrayList<>();
        for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) {
            var g = WildSpawns.designFor(level, biomeId, biome, i);
            String plan = BodyPlan.ALL.get(BodyPlan.forSpecies(level.getSeed(), biomeId, i, climate) % BodyPlan.ALL.size()).name();
            out.add(new NativeSlots.Traits(plan, Diet.of(g, PartDataLoader.INSTANCE).name().toLowerCase(Locale.ROOT)));
        }
        return out;
    }
}
