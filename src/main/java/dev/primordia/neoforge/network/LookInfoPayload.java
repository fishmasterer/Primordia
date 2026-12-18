package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the answer to a {@link LookQueryPayload}. Empty strings mean "none": no tribe, no owner, no job.
 * {@code role} is a tribe role id (gatherer, builder, guard, idle).
 */
public record LookInfoPayload(int entityId, String tribe, String owner, String role) implements CustomPacketPayload {
    public static final Type<LookInfoPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "look_info"));
    public static final StreamCodec<ByteBuf, LookInfoPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LookInfoPayload::entityId,
            ByteBufCodecs.STRING_UTF8, LookInfoPayload::tribe,
            ByteBufCodecs.STRING_UTF8, LookInfoPayload::owner,
            ByteBufCodecs.STRING_UTF8, LookInfoPayload::role,
            LookInfoPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
