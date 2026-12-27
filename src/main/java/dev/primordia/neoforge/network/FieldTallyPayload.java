package dev.primordia.neoforge.network;

import dev.primordia.core.field.FieldTally;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: how the battle a player leads ended, once. */
public record FieldTallyPayload(FieldTally tally) implements CustomPacketPayload {
    public static final Type<FieldTallyPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_tally"));
    public static final StreamCodec<FriendlyByteBuf, FieldTallyPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeEnum(p.tally.end());
        b.writeVarInt(p.tally.felled());
        b.writeCollection(p.tally.rows(), (o, r) -> {
            o.writeEnum(r.sort());
            o.writeVarInt(r.stand()).writeVarInt(r.hurt()).writeVarInt(r.dead()).writeVarInt(r.ran()).writeVarInt(r.learnt());
        });
    }, b -> {
        FieldTally.End end = b.readEnum(FieldTally.End.class);
        int felled = b.readVarInt();
        return new FieldTallyPayload(new FieldTally(end, felled, b.readList(i -> new FieldTally.Row(i.readEnum(dev.primordia.core.civ.war.Troop.Group.class), i.readVarInt(), i.readVarInt(), i.readVarInt(), i.readVarInt(), i.readVarInt()))));
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
