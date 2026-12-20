package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: the Nest's Creatures tab, three columns of creatures: the player's pack nearby, the Nest's
 * residents and the player's storage. {@code PACK}, {@code NEST} and {@code STORAGE} are also the places a
 * {@link CreatureMovePayload} moves between. A resident that isn't loaded shows with {@code here} false and can't be
 * moved until the player is near it. {@code job} is a resident's job id ("" for the pack and storage). {@code health} is 0 to 1, or -1 when not shown (a stored creature).
 */
public record OpenCreaturesPayload(BlockPos pos, boolean owner, int packLimit, int nestCapacity, int storageCapacity,
                                   List<Row> rows) implements CustomPacketPayload {
    public static final int PACK = 0, NEST = 1, STORAGE = 2;

    public record Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here, String job) {
        private static final StreamCodec<ByteBuf, Optional<Genome>> GENOME =
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME));

        static final StreamCodec<ByteBuf, Row> CODEC = new StreamCodec<>() {
            @Override
            public Row decode(ByteBuf b) {
                return new Row(ByteBufCodecs.VAR_INT.decode(b), UUIDUtil.STREAM_CODEC.decode(b), ByteBufCodecs.STRING_UTF8.decode(b),
                        GENOME.decode(b), ByteBufCodecs.FLOAT.decode(b), ByteBufCodecs.BOOL.decode(b), ByteBufCodecs.STRING_UTF8.decode(b));
            }

            @Override
            public void encode(ByteBuf b, Row r) {
                ByteBufCodecs.VAR_INT.encode(b, r.place());
                UUIDUtil.STREAM_CODEC.encode(b, r.id());
                ByteBufCodecs.STRING_UTF8.encode(b, r.name());
                GENOME.encode(b, r.genome());
                ByteBufCodecs.FLOAT.encode(b, r.health());
                ByteBufCodecs.BOOL.encode(b, r.here());
                ByteBufCodecs.STRING_UTF8.encode(b, r.job());
            }
        };
    }

    public long count(int place) {
        return rows.stream().filter(r -> r.place() == place).count();
    }

    public static final Type<OpenCreaturesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_creatures"));

    public static final StreamCodec<ByteBuf, OpenCreaturesPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenCreaturesPayload::pos,
            ByteBufCodecs.BOOL, OpenCreaturesPayload::owner,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::packLimit,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::nestCapacity,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::storageCapacity,
            Row.CODEC.apply(ByteBufCodecs.list()), OpenCreaturesPayload::rows,
            OpenCreaturesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
