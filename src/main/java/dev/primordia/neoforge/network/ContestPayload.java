package dev.primordia.neoforge.network;

import dev.primordia.core.contest.Contest;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.contest.ContestsData;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: a chief's own championship, when they log in and whenever it changes.
 *
 * @param round  the round they are fighting, or -1 before they enter
 * @param bodies the bodies of those who have come, by species
 */
public record ContestPayload(Optional<Contest> contest, int round, Map<UUID, Genome> bodies) implements CustomPacketPayload {
    public static final Type<ContestPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "contest"));
    public static final StreamCodec<ByteBuf, ContestPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ByteBufCodecs.fromCodec(ContestsData.CONTEST)), ContestPayload::contest,
            ByteBufCodecs.VAR_INT, ContestPayload::round,
            ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.fromCodec(GenomeCodecs.GENOME)), ContestPayload::bodies,
            ContestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
