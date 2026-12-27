package dev.primordia.neoforge.start;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The start valley's features and hooks (docs/start-valley.md). {@code Primordia} calls {@link #register} once. */
public final class StartSetup {
    private StartSetup() {}

    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, Primordia.MODID);

    /** The bones and the path, before anything grows. */
    public static final DeferredHolder<Feature<?>, StartFeature> GROUND =
            FEATURES.register("start_ground", () -> new StartFeature(NoneFeatureConfiguration.CODEC, false));
    /** The grass and the tree by the ledge, after everything else has grown. */
    public static final DeferredHolder<Feature<?>, StartFeature> GROWTH =
            FEATURES.register("start_growth", () -> new StartFeature(NoneFeatureConfiguration.CODEC, true));

    public static void register(IEventBus modBus) {
        FEATURES.register(modBus);
        StartWorld.register();
    }
}
