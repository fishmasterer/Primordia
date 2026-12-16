package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a Spawnling asks to open the Swim Editor (its status key). The server checks it may. */
public record OpenSwimEditorPayload() implements CustomPacketPayload {
    public static final OpenSwimEditorPayload INSTANCE = new OpenSwimEditorPayload();
    public static final Type<OpenSwimEditorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_swim_editor"));
    public static final StreamCodec<ByteBuf, OpenSwimEditorPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(OpenSwimEditorPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.tidepool.TidePool.openSwimEditorByKey(p);
        });
    }
}
