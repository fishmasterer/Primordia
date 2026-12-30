package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: open the editor for this body (sent from the Nest, /primordia edit or a Species Card).
 * {@code draft}, when present, starts the editor with that design loaded instead of the current body; for a ship's id it is
 * the species a new one is made out of.
 */
public record OpenEditorPayload(int entityId, java.util.Optional<dev.primordia.core.genome.Genome> draft, boolean chief) implements CustomPacketPayload {
    public OpenEditorPayload(int entityId) {
        this(entityId, java.util.Optional.empty());
    }

    public OpenEditorPayload(int entityId, java.util.Optional<dev.primordia.core.genome.Genome> draft) {
        this(entityId, draft, false);
    }

    public static final Type<OpenEditorPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_editor"));

    public static final StreamCodec<ByteBuf, OpenEditorPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, OpenEditorPayload::entityId,
            ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), OpenEditorPayload::draft,
            ByteBufCodecs.BOOL, OpenEditorPayload::chief,
            OpenEditorPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
