package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.start.StartWorld;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * No tree is made with new land where it would hide a new world's first view, or on its Nest spot and path
 * (docs/start-valley.md). Only while land is made: a sapling grows anywhere. NeoForge has no event for a tree made
 * with the land.
 */
@Mixin(TreeFeature.class)
public abstract class StartTreesMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void primordia$openView(FeaturePlaceContext<TreeConfiguration> c, CallbackInfoReturnable<Boolean> cir) {
        if (c.level() instanceof WorldGenRegion region && StartWorld.treeless(region.getLevel(), c.origin())) cir.setReturnValue(false);
    }
}
