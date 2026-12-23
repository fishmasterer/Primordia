package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.PlayerShots;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the Spit key is held to aim a Space weapon part, or was let go to fire it. */
public record ShotAimPayload(boolean held) implements CustomPacketPayload {
    public static final Type<ShotAimPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shot_aim"));
    public static final StreamCodec<ByteBuf, ShotAimPayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(ShotAimPayload::new, ShotAimPayload::held);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ShotAimPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) PlayerShots.hold(p, msg.held());
        });
    }
}
