package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player's own Tide Pool progress, for the growth meter, and the step whose choice of a part is open (0: none). Sent when it changes and on login. */
public record SyncSpawnlingPayload(int growth, int plant, int meat, int moisture, int offer) implements CustomPacketPayload {
    public static final Type<SyncSpawnlingPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_spawnling"));
    public static final StreamCodec<ByteBuf, SyncSpawnlingPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncSpawnlingPayload::growth,
            ByteBufCodecs.VAR_INT, SyncSpawnlingPayload::plant,
            ByteBufCodecs.VAR_INT, SyncSpawnlingPayload::meat,
            ByteBufCodecs.VAR_INT, SyncSpawnlingPayload::moisture,
            ByteBufCodecs.VAR_INT, SyncSpawnlingPayload::offer,
            SyncSpawnlingPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
