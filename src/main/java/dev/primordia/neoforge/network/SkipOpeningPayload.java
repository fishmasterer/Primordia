package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the player held the skip key while the ship had them. */
public record SkipOpeningPayload() implements CustomPacketPayload {
    public static final Type<SkipOpeningPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "skip_opening"));
    public static final StreamCodec<ByteBuf, SkipOpeningPayload> STREAM_CODEC = StreamCodec.unit(new SkipOpeningPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(SkipOpeningPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.moment.Openings.skip(p);
        });
    }
}
