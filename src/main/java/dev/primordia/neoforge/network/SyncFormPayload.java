package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Server → client: what a player looks like. Sent to the player and everyone tracking them whenever their
 * creature body changes, when they log in, respawn or change dimension, and when someone starts tracking them.
 */
public record SyncFormPayload(int entityId, Optional<Genome> genome, boolean downed, String stage, int tideStep, String born, String weapon) implements CustomPacketPayload {
    /**
     * {@code stage} is the player's stage id; {@code tideStep} their Tide Pool growth step (0 outside it); {@code born} the element they were born to;
     * {@code weapon} the designs they wear ({@code Design.codes}), or "".
     */
    public static final Type<SyncFormPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_form"));

    public static final StreamCodec<ByteBuf, SyncFormPayload> STREAM_CODEC = net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs.composite(
            ByteBufCodecs.VAR_INT, SyncFormPayload::entityId,
            ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME)), SyncFormPayload::genome,
            ByteBufCodecs.BOOL, SyncFormPayload::downed,
            ByteBufCodecs.STRING_UTF8, SyncFormPayload::stage,
            ByteBufCodecs.VAR_INT, SyncFormPayload::tideStep,
            ByteBufCodecs.STRING_UTF8, SyncFormPayload::born,
            ByteBufCodecs.stringUtf8(512), SyncFormPayload::weapon,
            SyncFormPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
