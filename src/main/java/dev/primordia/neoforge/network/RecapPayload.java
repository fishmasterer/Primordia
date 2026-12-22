package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client at a stage change (cohesion step 9): the Lineage mark just earned, shown as a recap card for a few
 * seconds. {@code mark} is a {@link dev.primordia.core.lineage.LineageRules.Mark} name, or on entering Voyage
 * {@link #PHILOSOPHY} and a philosophy's id; {@code detail} how it was earned.
 */
public record RecapPayload(String mark, String detail) implements CustomPacketPayload {
    public static final String PHILOSOPHY = "philosophy:";
    public static final Type<RecapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "recap"));
    public static final StreamCodec<ByteBuf, RecapPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), RecapPayload::mark, ByteBufCodecs.stringUtf8(256), RecapPayload::detail, RecapPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
