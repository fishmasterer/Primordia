package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client, just before {@link TotemTabsPayload}: a town's crews with their shares and leaders, and the bodies
 * of the befriended creatures who live there. {@code town} is false for a tribe without a town, which has none.
 */
public record TownCrewsPayload(boolean town, List<Crew> crews, List<Friend> friends) implements CustomPacketPayload {
    public static final TownCrewsPayload NONE = new TownCrewsPayload(false, List.of(), List.of());

    /** One crew: its share in blocks, who leads it, and what the leader adds to its work, in percent. */
    public record Crew(String job, int share, Optional<UUID> leader, int bonus) {
        static final StreamCodec<ByteBuf, Crew> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Crew::job,
                ByteBufCodecs.VAR_INT, Crew::share,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Crew::leader,
                ByteBufCodecs.VAR_INT, Crew::bonus,
                Crew::new);
    }

    /** A befriended creature of the town: its body, and the jobs it could lead. */
    public record Friend(UUID id, Optional<Genome> genome, List<String> can) {
        static final StreamCodec<ByteBuf, Friend> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Friend::id,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), Friend::genome,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Friend::can,
                Friend::new);
    }

    public static final Type<TownCrewsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_crews"));
    public static final StreamCodec<ByteBuf, TownCrewsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TownCrewsPayload::town,
            Crew.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::crews,
            Friend.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::friends,
            TownCrewsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
