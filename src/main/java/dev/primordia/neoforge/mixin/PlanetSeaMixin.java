package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.worldgen.Seas;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** The sea of a planet's new land follows its water gauge ({@link Seas}). A generator nobody has given a sea is untouched. */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class PlanetSeaMixin implements Seas.Host, Seas.Asked {
    @Shadow @Final @Mutable
    private Supplier<Aquifer.FluidPicker> globalFluidPicker;

    @Override
    public void primordia$seas(Aquifer.FluidPicker picker) {
        globalFluidPicker = () -> picker;
    }

    @Override
    public Aquifer.FluidPicker primordia$picker() {
        return globalFluidPicker.get();
    }

    @Inject(method = "fillFromNoise", at = @At("HEAD"))
    private void primordia$lay(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk, CallbackInfoReturnable<CompletableFuture<ChunkAccess>> ci) {
        if (globalFluidPicker.get() instanceof Seas.Picker p) p.lay(chunk.getPos());
    }
}
