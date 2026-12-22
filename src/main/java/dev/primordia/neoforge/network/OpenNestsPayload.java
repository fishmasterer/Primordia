package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Server → client: the Nest screen's Nests tab, opened at the Nest at {@code pos}: every Nest the player owns, home
 * first, as the {@link dev.primordia.neoforge.nest.NestLedger} last saw it (nothing is loaded to list them).
 * {@code maxNests} is how many the player may own at {@code evolutionLevel}.
 */
public record OpenNestsPayload(BlockPos pos, OpenCreaturesPayload.Shell shell, int maxNests, int evolutionLevel, List<Card> nests)
        implements CustomPacketPayload {
    /** One Nest. {@code food} as it was when the Nest was last loaded. {@code biome} is a biome id, or "" when it hasn't loaded since biomes were kept. {@code waiting}: items in its store, and {@code hauler}: whether a Hauler there carries them home. {@code bodies}: who lives there. */
    public record Card(GlobalPos at, boolean home, String biome, int level, int capacity, int food, int waiting, boolean hauler, List<Optional<Genome>> bodies) {
        static final StreamCodec<ByteBuf, Card> CODEC = new StreamCodec<>() {
            private static final StreamCodec<ByteBuf, List<Optional<Genome>>> BODIES =
                    ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME)).apply(ByteBufCodecs.list());

            @Override
            public Card decode(ByteBuf b) {
                return new Card(GlobalPos.STREAM_CODEC.decode(b), b.readBoolean(), ByteBufCodecs.STRING_UTF8.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                        ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), b.readBoolean(), BODIES.decode(b));
            }

            @Override
            public void encode(ByteBuf b, Card c) {
                GlobalPos.STREAM_CODEC.encode(b, c.at);
                b.writeBoolean(c.home);
                ByteBufCodecs.STRING_UTF8.encode(b, c.biome);
                for (int n : new int[]{c.level, c.capacity, c.food, c.waiting}) ByteBufCodecs.VAR_INT.encode(b, n);
                b.writeBoolean(c.hauler);
                BODIES.encode(b, c.bodies);
            }
        };
    }

    public static final Type<OpenNestsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_nests"));

    public static final StreamCodec<ByteBuf, OpenNestsPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenNestsPayload::pos,
            OpenCreaturesPayload.Shell.CODEC, OpenNestsPayload::shell,
            ByteBufCodecs.VAR_INT, OpenNestsPayload::maxNests,
            ByteBufCodecs.VAR_INT, OpenNestsPayload::evolutionLevel,
            Card.CODEC.apply(ByteBufCodecs.list()), OpenNestsPayload::nests,
            OpenNestsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
