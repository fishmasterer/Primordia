package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.moment.MomentPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game paints the lower sky black while the player is below sea level. A staged moment's view can be high up while they are, so then it doesn't. */
@Mixin(ClientLevel.ClientLevelData.class)
public abstract class HorizonMixin {
    @Inject(method = "getHorizonHeight", at = @At("HEAD"), cancellable = true)
    private void primordia$staged(LevelHeightAccessor level, CallbackInfoReturnable<Double> cir) {
        if (MomentPlayer.away() || dev.primordia.neoforge.client.PlannerView.on() || dev.primordia.neoforge.client.CampView.on()) cir.setReturnValue(-1e6);
    }
}
