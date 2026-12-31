package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: what stands before a rival city's great gate ({@link dev.primordia.neoforge.civ.rival.CityFronts}). Said again every few
 * seconds while a player is near, and forgotten when it no longer is.
 *
 * @param gate   the ground before it, {@link dev.primordia.core.civ.rival.CityFront#CLEAR} out from the middle of its wall
 * @param outX   the way out of it, one of the four
 * @param kind   which of {@link dev.primordia.core.civ.rival.CityFront.Kind}
 * @param extra  the same for what a Builder's leaning adds, or -1
 * @param open   a Hermit who has opened to this player's town
 * @param dye    of its banners
 * @param people what its people look like, and {@code dress} what they wear
 */
public record GatePayload(UUID city, BlockPos gate, int outX, int outZ, int kind, int extra, boolean open, String dye, Optional<Genome> people, int dress) implements CustomPacketPayload {
    public static final Type<GatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gate"));
    private static final StreamCodec<io.netty.buffer.ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));

    public static final StreamCodec<FriendlyByteBuf, GatePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.city);
        b.writeBlockPos(m.gate);
        b.writeByte(m.outX);
        b.writeByte(m.outZ);
        b.writeVarInt(m.kind);
        b.writeByte(m.extra);
        b.writeBoolean(m.open);
        b.writeUtf(m.dye);
        BODY.encode(b, m.people);
        b.writeInt(m.dress);
    }, b -> new GatePayload(b.readUUID(), b.readBlockPos(), b.readByte(), b.readByte(), b.readVarInt(), b.readByte(), b.readBoolean(), b.readUtf(), BODY.decode(b), b.readInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
