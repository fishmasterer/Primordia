package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player's stamina bar, and whether it shows (in a fight). */
public record EvadeStatePayload(int stamina, int max, boolean winded, boolean bracing, boolean shown) implements CustomPacketPayload {
    public static final EvadeStatePayload NONE = new EvadeStatePayload(100, 100, false, false, false);

    public static final Type<EvadeStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "evade_state"));
    public static final StreamCodec<ByteBuf, EvadeStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EvadeStatePayload::stamina,
            ByteBufCodecs.VAR_INT, EvadeStatePayload::max,
            ByteBufCodecs.BOOL, EvadeStatePayload::winded,
            ByteBufCodecs.BOOL, EvadeStatePayload::bracing,
            ByteBufCodecs.BOOL, EvadeStatePayload::shown,
            EvadeStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
