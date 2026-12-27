package dev.primordia.neoforge.network;

import dev.primordia.core.wild.FarHerds;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: the herds a player may see far off ({@link FarHerds}), all of them each time. About 20 bytes a herd, and only when they change. */
public record FarHerdsPayload(List<Herd> herds) implements CustomPacketPayload {
    public static final Type<FarHerdsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "far_herds"));

    /** @param key the design's content key, sent before by {@code GenomeSync} */
    public record Herd(long key, FarHerds.Spot spot) {}

    public static final StreamCodec<FriendlyByteBuf, FarHerdsPayload> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeCollection(p.herds, (o, h) -> {
        o.writeLong(h.key);
        o.writeVarInt(h.spot.x()).writeVarInt(h.spot.z()).writeByte(h.spot.slot()).writeByte(h.spot.count()).writeInt(h.spot.seed());
    }), b -> new FarHerdsPayload(b.readCollection(n -> new java.util.ArrayList<>(Math.min(n, FarHerds.MOST)), i -> new Herd(i.readLong(),
            new FarHerds.Spot(i.readVarInt(), i.readVarInt(), i.readByte(), i.readByte(), i.readInt())))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
