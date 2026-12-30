package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the phone somebody plays on has dropped out, or is back (docs/phone.md). */
public record PhoneAwayPayload(boolean on) implements CustomPacketPayload {
    public static final Type<PhoneAwayPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "phone_away"));
    public static final StreamCodec<ByteBuf, PhoneAwayPayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(PhoneAwayPayload::new, PhoneAwayPayload::on);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PhoneAwayPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.phone.Resting.away(p, msg.on());
        });
    }
}
