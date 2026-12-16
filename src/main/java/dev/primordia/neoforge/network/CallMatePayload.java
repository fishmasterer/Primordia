package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a Spawnling calls a mate (its call key). The server checks it may. */
public record CallMatePayload() implements CustomPacketPayload {
    public static final CallMatePayload INSTANCE = new CallMatePayload();
    public static final Type<CallMatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "call_mate"));
    public static final StreamCodec<ByteBuf, CallMatePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CallMatePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.tidepool.Mates.call(p);
        });
    }
}
