package dev.primordia.neoforge.network;

import dev.primordia.core.battle.Order;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/** Server → client: how the groups a player leads in a battle are doing, twice a second. None once it is over. */
public record FieldGroupsPayload(List<Row> groups) implements CustomPacketPayload {
    public static final Type<FieldGroupsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_groups"));

    /**
     * One group.
     *
     * @param nerve 0 to 100
     * @param body  how wide its members are
     * @param told  the player's order it follows; empty while its captain decides
     */
    public record Row(Troop.Group sort, int count, int came, int nerve, float body, Shape shape, boolean broken, boolean holdsShots, Optional<Order.Kind> told) {}

    public static final StreamCodec<FriendlyByteBuf, FieldGroupsPayload> STREAM_CODEC = StreamCodec.of((b, p) -> b.writeCollection(p.groups, (o, r) -> {
        o.writeEnum(r.sort);
        o.writeVarInt(r.count).writeVarInt(r.came).writeVarInt(r.nerve).writeFloat(r.body);
        o.writeEnum(r.shape);
        o.writeBoolean(r.broken).writeBoolean(r.holdsShots);
        o.writeOptional(r.told, FriendlyByteBuf::writeEnum);
    }), b -> new FieldGroupsPayload(b.readList(i -> new Row(i.readEnum(Troop.Group.class), i.readVarInt(), i.readVarInt(), i.readVarInt(), i.readFloat(), i.readEnum(Shape.class),
            i.readBoolean(), i.readBoolean(), i.readOptional(o -> o.readEnum(Order.Kind.class))))));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
