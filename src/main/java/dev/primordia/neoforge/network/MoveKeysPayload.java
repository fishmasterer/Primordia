package dev.primordia.neoforge.network;

import dev.primordia.core.companion.MoveKeys;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: which move is on which of this player's keys ({@link MoveKeys}). */
public record MoveKeysPayload(List<String> fight, List<String> explore) implements CustomPacketPayload {
    public static final Type<MoveKeysPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "move_keys"));
    private static final StreamCodec<ByteBuf, List<String>> SIX = ByteBufCodecs.stringUtf8(48).apply(ByteBufCodecs.list(MoveKeys.KEYS));
    public static final StreamCodec<ByteBuf, MoveKeysPayload> STREAM_CODEC = StreamCodec.composite(SIX, MoveKeysPayload::fight, SIX, MoveKeysPayload::explore, MoveKeysPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
