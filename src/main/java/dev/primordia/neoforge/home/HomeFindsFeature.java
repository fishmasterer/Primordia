package dev.primordia.neoforge.home;

import com.mojang.serialization.Codec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The feature {@code primordia:home_finds}: the part of any grid find on the home world that falls in this chunk
 * ({@link HomeFindsWorld}). Each chunk draws only its own blocks, from the find's middle and ground height as the world
 * seed makes them, so a find comes out whole across the chunks it spans. Only new land gets them.
 */
public class HomeFindsFeature extends Feature<NoneFeatureConfiguration> {
    public HomeFindsFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        ServerLevel level = context.level().getLevel();
        if (!HomeFindsWorld.gridded(level)) return false;
        ChunkPos chunk = new ChunkPos(context.origin());
        boolean any = false;
        for (HomeFindsWorld.Placed f : HomeFindsWorld.near(level, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), 8)) {
            if (f.key().contains(":")) continue; // only the grid's
            HomeFindsWorld.draw(context.level(), f, chunk);
            any = true;
        }
        return any;
    }
}
