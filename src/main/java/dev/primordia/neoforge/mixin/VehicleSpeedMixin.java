package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * The game puts a vehicle back that moves over ten blocks between two of the server's ticks. A ship does that whenever the line
 * or the server hesitates for a moment and its messages come together, and its pilot was thrown back. A ship is held to what it
 * can fly instead ({@link ShipEntity#reach}).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class VehicleSpeedMixin {
    @Shadow
    public ServerPlayer player;

    @ModifyConstant(method = "handleMoveVehicle", constant = @Constant(doubleValue = 100.0))
    private double primordia$reach(double most) {
        return player.getRootVehicle() instanceof ShipEntity s ? Math.max(most, s.reach() * s.reach()) : most;
    }
}
