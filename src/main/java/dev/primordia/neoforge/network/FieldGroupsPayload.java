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

/**
 * Server → client: how the groups a player leads in a battle are doing, twice a second. None once it is over.
 *
 * @param foes the enemy's groups that theirs see, or saw a moment ago
 * @param plan which of {@code FieldCommand.PLANS} the player picked, or -1 while the captains choose
 */
public record FieldGroupsPayload(List<Row> groups, List<Foe> foes, int plan) implements CustomPacketPayload {
    public static final Type<FieldGroupsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_groups"));

    /**
     * One group.
     *
     * @param nerve 0 to 100
     * @param body  how wide its members are
     * @param deep  how long they are
     * @param told  the player's order it follows; empty while its captain decides
     * @param x     where its middle is, in blocks from the field's middle, as {@code z}
     */
    public record Row(Troop.Group sort, int count, int came, int nerve, float body, float deep, Shape shape, boolean broken, boolean holdsShots, Optional<Order.Kind> told, float x, float z) {
        public Row shaped(Shape to) {
            return new Row(sort, count, came, nerve, body, deep, to, broken, holdsShots, told, x, z);
        }
    }

    /**
     * A group of the enemy's, where it is or was last seen.
     *
     * @param id  its number, for {@code ATTACK_GROUP}
     * @param now whether it is seen now
     */
    public record Foe(int id, Troop.Group sort, int count, float x, float z, boolean broken, boolean now) {}

    public static final StreamCodec<FriendlyByteBuf, FieldGroupsPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeCollection(p.groups, (o, r) -> {
        o.writeEnum(r.sort);
        o.writeVarInt(r.count).writeVarInt(r.came).writeVarInt(r.nerve).writeFloat(r.body).writeFloat(r.deep);
        o.writeEnum(r.shape);
        o.writeBoolean(r.broken).writeBoolean(r.holdsShots);
        o.writeOptional(r.told, FriendlyByteBuf::writeEnum);
        o.writeFloat(r.x).writeFloat(r.z);
        });
        b.writeCollection(p.foes, (o, f) -> {
            o.writeVarInt(f.id);
            o.writeEnum(f.sort);
            o.writeVarInt(f.count).writeFloat(f.x).writeFloat(f.z).writeBoolean(f.broken).writeBoolean(f.now);
        });
        b.writeVarInt(p.plan + 1);
    }, b -> new FieldGroupsPayload(b.readList(i -> new Row(i.readEnum(Troop.Group.class), i.readVarInt(), i.readVarInt(), i.readVarInt(), i.readFloat(), i.readFloat(), i.readEnum(Shape.class),
            i.readBoolean(), i.readBoolean(), i.readOptional(o -> o.readEnum(Order.Kind.class)), i.readFloat(), i.readFloat())),
            b.readList(i -> new Foe(i.readVarInt(), i.readEnum(Troop.Group.class), i.readVarInt(), i.readFloat(), i.readFloat(), i.readBoolean(), i.readBoolean())), b.readVarInt() - 1));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
