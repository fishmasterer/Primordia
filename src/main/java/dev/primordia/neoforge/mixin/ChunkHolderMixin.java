package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.voyage.Doorways;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.BitSet;

/**
 * A chunk tells the players who have it what changed in it this tick, and then forgets. Whoever sees it through a ship's open
 * doorway ({@link Doorways}) has it in no such list, so they are told here, just before: nothing is taken from the chunk.
 */
@Mixin(ChunkHolder.class)
public abstract class ChunkHolderMixin {
    @Shadow private boolean hasChangedSections;
    @Shadow @Final private ShortSet[] changedBlocksPerSection;
    @Shadow @Final private BitSet blockChangedLightSectionFilter;
    @Shadow @Final private BitSet skyChangedLightSectionFilter;
    @Shadow @Final private LevelLightEngine lightEngine;

    @Inject(method = "broadcastChanges", at = @At("HEAD"))
    private void primordia$doorways(LevelChunk chunk, CallbackInfo ci) {
        if (!hasChangedSections && skyChangedLightSectionFilter.isEmpty() && blockChangedLightSectionFilter.isEmpty()) return;
        if (chunk.getLevel() instanceof ServerLevel level && Doorways.watched(level))
            Doorways.changed(level, chunk, changedBlocksPerSection, skyChangedLightSectionFilter, blockChangedLightSectionFilter, lightEngine);
    }
}
