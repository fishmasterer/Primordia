package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The game puts a vehicle back that moves over ten blocks between two of the server's ticks. A ship does that whenever the line
 * or the server hesitates for a moment and its messages come together, and its pilot was thrown back. A ship is held to what it
 * can fly instead ({@link ShipEntity#reach}), and each message is charged against it ({@link ShipEntity#spend}): one that takes the
 * ship further than that is refused and the pilot's game set back, as the game does for any vehicle.

 * <p>A vehicle of the air is held to the skies it may fly in the same way ({@link VehicleEntity#mayFly}).
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class VehicleSpeedMixin {
    @Shadow
    public ServerPlayer player;

    @ModifyConstant(method = "handleMoveVehicle", constant = @Constant(doubleValue = 100.0))
    private double primordia$reach(double most) {
        return player.getRootVehicle() instanceof ShipEntity s ? Math.max(most, s.reach() * s.reach()) : most;
    }

    @Inject(method = "handleMoveVehicle", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
    private void primordia$spend(net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        if (player.getRootVehicle() instanceof VehicleEntity v && v.getControllingPassenger() == player && !v.mayFly(packet.getX(), packet.getY(), packet.getZ())) {
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket(v));
            ci.cancel();
            return;
        }
        if (!(player.getRootVehicle() instanceof ShipEntity s) || s.getControllingPassenger() != player) return;
        if (s.spend(Math.sqrt(s.distanceToSqr(packet.getX(), packet.getY(), packet.getZ())))) return;
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket(s));
        ci.cancel();
    }
}
