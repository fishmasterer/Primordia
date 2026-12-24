package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client, just before a town screen opens from somewhere other than the Hall (a Job Board): the screen
 * belongs to the town whose Hall is at {@code hall}, so it wears the town's tabs and starts on {@code page}.
 */
public record TownViewPayload(BlockPos hall, String page) implements CustomPacketPayload {
    public static final Type<TownViewPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_view"));
    public static final StreamCodec<ByteBuf, TownViewPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, TownViewPayload::hall,
            ByteBufCodecs.stringUtf8(32), TownViewPayload::page,
            TownViewPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
