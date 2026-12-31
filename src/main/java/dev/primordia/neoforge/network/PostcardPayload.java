package dev.primordia.neoforge.network;

import dev.primordia.core.editor.Postcard;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.goods.Postcards;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a picture taken in the editor, to be made a postcard. The server checks all of it ({@link Postcards}). */
public record PostcardPayload(byte[] picture, String name) implements CustomPacketPayload {
    public static final Type<PostcardPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "postcard"));
    public static final StreamCodec<ByteBuf, PostcardPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(Postcard.PIXELS), PostcardPayload::picture, ByteBufCodecs.stringUtf8(Postcard.LETTERS * 4), PostcardPayload::name, PostcardPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PostcardPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Postcards.ask(p, msg.picture, msg.name);
        });
    }
}
