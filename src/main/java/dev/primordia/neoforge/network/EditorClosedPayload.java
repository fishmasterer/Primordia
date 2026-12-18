package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the player closed the editor for their own body without saving, so its safety and status end. */
public record EditorClosedPayload() implements CustomPacketPayload {
    public static final Type<EditorClosedPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "editor_closed"));
    public static final StreamCodec<ByteBuf, EditorClosedPayload> STREAM_CODEC = StreamCodec.unit(new EditorClosedPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(EditorClosedPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.form.EditorSafety.closed(p); });
    }
}
