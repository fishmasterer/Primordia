package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.WallCatches;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the player's body caught a wall and hangs on it. */
public record CaughtWallPayload() implements CustomPacketPayload {
    public static final Type<CaughtWallPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "caught_wall"));
    public static final StreamCodec<ByteBuf, CaughtWallPayload> STREAM_CODEC = StreamCodec.unit(new CaughtWallPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CaughtWallPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) WallCatches.caught(p);
        });
    }
}
