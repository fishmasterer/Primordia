package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a downed player held the give up key to the end. The server checks that they are downed. */
public record GiveUpPayload() implements CustomPacketPayload {
    public static final Type<GiveUpPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "give_up"));
    public static final StreamCodec<ByteBuf, GiveUpPayload> STREAM_CODEC = StreamCodec.unit(new GiveUpPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(GiveUpPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Forms.giveUp(p);
        });
    }
}
