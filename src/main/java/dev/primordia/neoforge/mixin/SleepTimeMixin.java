package dev.primordia.neoforge.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.neoforge.client.WonField;
import dev.primordia.neoforge.client.moment.SleepSky;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The hour a sleeping player's screen shows, and one who looks over a won field. Only what is drawn: the world's clock, and a server in the same game, keep their own. */
@Mixin(DimensionType.class)
public abstract class SleepTimeMixin {
    @ModifyVariable(method = "timeOfDay", at = @At("HEAD"), argsOnly = true)
    private long primordia$asleep(long time) { return RenderSystem.isOnRenderThread() ? WonField.hour(SleepSky.hour(time)) : time; }
}
