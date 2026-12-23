package dev.primordia.neoforge.network;

import dev.primordia.core.companion.Strain;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: how hot your Space weapon part is ({@link Strain}). The client works out the cooling itself. */
public record StrainPayload(Strain strain) implements CustomPacketPayload {
    public static final Type<StrainPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "strain"));
    public static final StreamCodec<ByteBuf, StrainPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Strain::heat, ByteBufCodecs.VAR_LONG, Strain::coolsFrom, ByteBufCodecs.VAR_INT, Strain::coolTicks,
            ByteBufCodecs.BOOL, Strain::overheated, Strain::new).map(StrainPayload::new, StrainPayload::strain);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
