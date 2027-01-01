package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: the ring of a stand or the gates of a race, for whoever is there ({@code client.TrialClient}). Sent when it begins, when the player
 * passes a gate, and with nothing in it when it is over.
 *
 * @param gates the blocks in the middles of the gates, in order; the one block in the middle of the ring for a stand
 * @param next  the gate the player makes for, or -1 for one who only watches
 * @param ring  blocks from the middle of a stand's ring to its edge, or 0 for a race
 * @param air   whether wings work, and warm air rises under the next gate
 */
public record RacePayload(List<BlockPos> gates, int next, float ring, boolean air) implements CustomPacketPayload {
    public static final RacePayload OVER = new RacePayload(List.of(), -1, 0, false);
    public static final Type<RacePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "race"));
    public static final StreamCodec<ByteBuf, RacePayload> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(16)), RacePayload::gates, ByteBufCodecs.VAR_INT, RacePayload::next,
            ByteBufCodecs.FLOAT, RacePayload::ring, ByteBufCodecs.BOOL, RacePayload::air, RacePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
