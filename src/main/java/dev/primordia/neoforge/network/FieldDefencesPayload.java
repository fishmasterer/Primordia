package dev.primordia.neoforge.network;

import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: how many defences a player's side has laid before a battle, and where they may lay them. Sent as it changes. */
public record FieldDefencesPayload(int middle, FieldSize size, FieldSide side, int laid) implements CustomPacketPayload {
    public static final Type<FieldDefencesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_defences"));
    public static final StreamCodec<FriendlyByteBuf, FieldDefencesPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.middle);
        b.writeEnum(p.size);
        b.writeEnum(p.side);
        b.writeVarInt(p.laid);
    }, b -> new FieldDefencesPayload(b.readVarInt(), b.readEnum(FieldSize.class), b.readEnum(FieldSide.class), b.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
