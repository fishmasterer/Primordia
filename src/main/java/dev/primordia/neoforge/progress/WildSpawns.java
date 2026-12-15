package dev.primordia.neoforge.progress;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Builds a wild creature's design from the biome it spawns in: starter parts plus that biome's native parts. */
public final class WildSpawns {
    private WildSpawns() {}

    public static Genome designFor(ServerLevel level, BlockPos pos, long seed) {
        var biome = level.getBiome(pos);
        List<PartDefinition> common = new ArrayList<>(), nativeParts = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule r = def.unlock();
            if (r.type() == UnlockRule.Type.STARTER) common.add(def);
            else if (r.type() == UnlockRule.Type.FOSSIL) {
                ResourceLocation tag = ResourceLocation.tryParse(r.where());
                if (tag != null && biome.is(TagKey.<Biome>create(Registries.BIOME, tag))) nativeParts.add(def);
            }
        }
        return WildDesigns.generate(new Random(seed), common, nativeParts, PartDataLoader.INSTANCE);
    }
}
