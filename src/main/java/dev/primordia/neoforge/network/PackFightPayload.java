package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: whether your pack is in a fight, so the order wheel opens without a whistle, and the command standing. */
public record PackFightPayload(boolean fighting, int command) implements CustomPacketPayload {
    public static final PackFightPayload NONE = new PackFightPayload(false, 0);

    public static final Type<PackFightPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "pack_fight"));
    public static final StreamCodec<ByteBuf, PackFightPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, PackFightPayload::fighting,
            ByteBufCodecs.VAR_INT, PackFightPayload::command,
            PackFightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
