package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player with entity id {@code player} does this with their body for {@code ticks} ({@link dev.primordia.core.anim.BodyTalk}). */
public record BodyTalkPayload(int player, int talk, int ticks) implements CustomPacketPayload {
    public static final Type<BodyTalkPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "body_talk"));
    public static final StreamCodec<ByteBuf, BodyTalkPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BodyTalkPayload::player, ByteBufCodecs.VAR_INT, BodyTalkPayload::talk, ByteBufCodecs.VAR_INT, BodyTalkPayload::ticks,
            BodyTalkPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
