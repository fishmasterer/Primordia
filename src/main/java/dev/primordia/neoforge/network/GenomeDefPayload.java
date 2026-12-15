package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: one creature design, by its content key. Creature entities sync only the 8-byte key
 * (see {@link dev.primordia.neoforge.species.GenomeSync}); each design is sent to a client once, however many
 * creatures share it.
 */
public record GenomeDefPayload(long key, CompoundTag genome) implements CustomPacketPayload {
    public static final Type<GenomeDefPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "genome_def"));

    public static final StreamCodec<ByteBuf, GenomeDefPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, GenomeDefPayload::key,
            ByteBufCodecs.COMPOUND_TAG, GenomeDefPayload::genome,
            GenomeDefPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
