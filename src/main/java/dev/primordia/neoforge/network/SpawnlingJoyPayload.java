package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: something a Spawnling did paid off ({@link dev.primordia.core.tidepool.PoolJoy.Moment}), where, and what it did it to (an entity's id, or -1). Only shown; nothing is decided by it. */
public record SpawnlingJoyPayload(int moment, int value, float x, float y, float z, int entity) implements CustomPacketPayload {
    public static final Type<SpawnlingJoyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "spawnling_joy"));
    public static final StreamCodec<ByteBuf, SpawnlingJoyPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpawnlingJoyPayload::moment,
            ByteBufCodecs.VAR_INT, SpawnlingJoyPayload::value,
            ByteBufCodecs.FLOAT, SpawnlingJoyPayload::x,
            ByteBufCodecs.FLOAT, SpawnlingJoyPayload::y,
            ByteBufCodecs.FLOAT, SpawnlingJoyPayload::z,
            ByteBufCodecs.INT, SpawnlingJoyPayload::entity,
            SpawnlingJoyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
