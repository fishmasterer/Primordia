package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.DoorView;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server's place for the player, once the game has taken and answered it: after a step through a ship's open doorway
 * ({@link DoorView}) they go on from where they have walked to since, so that the step does not pull them back.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void primordia$throughDoorway(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        DoorView.placed();
    }
}
