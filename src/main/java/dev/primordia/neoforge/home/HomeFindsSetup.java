package dev.primordia.neoforge.home;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The finds on the home world (docs/home-finds.md): their block, the feature that draws them, and the game's hooks.
 * {@code Primordia} calls {@link #register} once.
 */
public final class HomeFindsSetup {
    private HomeFindsSetup() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, Primordia.MODID);

    /** The working block of a find: dug in about three seconds when it is a rib or skull, otherwise never broken in survival. */
    public static final DeferredBlock<HomeFindBlock> HOME_FIND = BLOCKS.register("home_find",
            () -> new HomeFindBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(2.0f, 3600000f)
                    .sound(SoundType.BONE_BLOCK).noOcclusion().noLootTable().lightLevel(s -> s.getValue(HomeFindBlock.OPEN) ? 3 : 0)));
    public static final DeferredHolder<Feature<?>, HomeFindsFeature> FEATURE =
            FEATURES.register("home_finds", () -> new HomeFindsFeature(NoneFeatureConfiguration.CODEC));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        FEATURES.register(modBus);
        HomeFindsWorld.register();
        HomeFindWork.register();
        HomeCamps.register();
        SpiceVents.register();
        SpiceRoots.register();
        HomeGreatBone.register();
        HomeFindCommands.register();
    }
}
