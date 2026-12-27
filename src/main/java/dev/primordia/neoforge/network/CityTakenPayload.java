package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server to client: a player's town has just taken a city, and they say what becomes of it.
 *
 * @param purse what its market keeper has, and {@code stock} what is in its stores, in the order of the resources
 */
public record CityTakenPayload(UUID city, String name, int level, int purse, List<Integer> stock) implements CustomPacketPayload {
    public static final Type<CityTakenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_taken"));
    public static final StreamCodec<FriendlyByteBuf, CityTakenPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeUUID(m.city);
        b.writeUtf(m.name);
        b.writeVarInt(m.level);
        b.writeVarInt(m.purse);
        b.writeCollection(m.stock, FriendlyByteBuf::writeVarInt);
    }, b -> new CityTakenPayload(b.readUUID(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readList(FriendlyByteBuf::readVarInt)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
