package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.EvolutionData;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: the player's DNA balance and unlocked parts, for the editor, and the complexity cap (which Tribe,
 * Civilization and Space wins raise past what lifetime DNA alone gives, {@link dev.primordia.core.progress.BodyGrowth}).
 */
public record SyncEvolutionPayload(int dna, List<String> unlocked, int lifetimeDna, String style, List<Integer> stage,
                                   int complexityCap) implements CustomPacketPayload {
    public static final Type<SyncEvolutionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_evolution"));

    public static final StreamCodec<ByteBuf, SyncEvolutionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncEvolutionPayload::dna,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SyncEvolutionPayload::unlocked,
            ByteBufCodecs.VAR_INT, SyncEvolutionPayload::lifetimeDna,
            ByteBufCodecs.STRING_UTF8, SyncEvolutionPayload::style,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), SyncEvolutionPayload::stage,
            ByteBufCodecs.VAR_INT, SyncEvolutionPayload::complexityCap,
            SyncEvolutionPayload::new);

    /** {@code stage} is {social acts, predator acts, apex dealt (0 or 1), rivals won, town levels, kinds of planet landed on}. */
    public static SyncEvolutionPayload of(EvolutionData d) {
        var grown = dev.primordia.core.progress.BodyGrowth.Ladder.of(d.growth());
        return new SyncEvolutionPayload(d.dna(), List.copyOf(d.unlockedParts()), d.lifetimeDna(), d.goals().style(),
                List.of(d.socialActs(), d.predatorActs(), d.goals().apexDealt() ? 1 : 0, grown.rivals(), grown.towns(), grown.planets()), d.complexityCap());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
