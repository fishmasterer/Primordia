package dev.primordia.neoforge.network;

import dev.primordia.core.field.FieldMap;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the ground of the battlefield a player leads an army on, once.
 *
 * @param middle the world's x of the field's middle; its z is 0
 */
public record FieldMapPayload(int middle, FieldMap map) implements CustomPacketPayload {
    public static final Type<FieldMapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_map"));
    public static final StreamCodec<FriendlyByteBuf, FieldMapPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeInt(p.middle).writeVarInt(p.map.half());
        b.writeByteArray(p.map.cells());
    }, b -> new FieldMapPayload(b.readInt(), new FieldMap(b.readVarInt(), b.readByteArray(1 << 20))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
