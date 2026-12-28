package dev.primordia.neoforge.network;

import dev.primordia.core.battle.Order;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.GroupMood;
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
 * @param ours how many of their side's troops still stand, and {@code theirs} of the enemy's
 * @param waits how many of {@code ours} wait off the field for a place on it
 * @param horn seconds until the horn, or 0 once it has sounded
 * @param friends the groups of friends who fight on the same side
 * @param says whether the player has the say on their side: over the horn and the plan
 */
public record FieldGroupsPayload(List<Row> groups, List<Foe> foes, int plan, int ours, int theirs, int waits, int horn, List<Foe> friends, boolean says) implements CustomPacketPayload {
    public static final Type<FieldGroupsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_groups"));

    /**
     * One group.
     *
     * @param nerve 0 to 100
     * @param body  how wide its members are
     * @param deep  how long they are
     * @param told  the player's order it follows; empty while its captain decides
     * @param x     where its middle is, in blocks from the field's middle, as {@code z}; {@code y} is the ground there
     */
    public record Row(Troop.Group sort, int count, int came, int nerve, float body, float deep, Shape shape, boolean broken, boolean holdsShots, Optional<Order.Kind> told, float x, float y, float z, GroupMood mood) {
        public Row shaped(Shape to) {
            return new Row(sort, count, came, nerve, body, deep, to, broken, holdsShots, told, x, y, z, mood);
        }
    }

    /**
     * A group of the enemy's, where it is or was last seen, or of a friend's.
     *
     * @param id  its number, for {@code ATTACK_GROUP}
     * @param now whether it is seen now
     * @param mood how it held when it was last seen
     */
    public record Foe(int id, Troop.Group sort, int count, int came, float x, float y, float z, boolean broken, boolean now, GroupMood mood) {}

    public static final StreamCodec<FriendlyByteBuf, FieldGroupsPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeCollection(p.groups, (o, r) -> {
        o.writeEnum(r.sort);
        o.writeVarInt(r.count).writeVarInt(r.came).writeVarInt(r.nerve).writeFloat(r.body).writeFloat(r.deep);
        o.writeEnum(r.shape);
        o.writeBoolean(r.broken).writeBoolean(r.holdsShots);
        o.writeOptional(r.told, FriendlyByteBuf::writeEnum);
        o.writeFloat(r.x).writeFloat(r.y).writeFloat(r.z);
        o.writeEnum(r.mood);
        });
        b.writeCollection(p.foes, FieldGroupsPayload::write);
        b.writeVarInt(p.plan + 1).writeVarInt(p.ours).writeVarInt(p.theirs).writeVarInt(p.waits).writeVarInt(p.horn);
        b.writeCollection(p.friends, FieldGroupsPayload::write);
        b.writeBoolean(p.says);
    }, b -> new FieldGroupsPayload(b.readList(i -> new Row(i.readEnum(Troop.Group.class), i.readVarInt(), i.readVarInt(), i.readVarInt(), i.readFloat(), i.readFloat(), i.readEnum(Shape.class),
            i.readBoolean(), i.readBoolean(), i.readOptional(o -> o.readEnum(Order.Kind.class)), i.readFloat(), i.readFloat(), i.readFloat(), i.readEnum(GroupMood.class))),
            b.readList(FieldGroupsPayload::foe),
            b.readVarInt() - 1, b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readList(FieldGroupsPayload::foe), b.readBoolean()));

    private static void write(FriendlyByteBuf o, Foe f) {
        o.writeVarInt(f.id);
        o.writeEnum(f.sort);
        o.writeVarInt(f.count).writeVarInt(f.came).writeFloat(f.x).writeFloat(f.y).writeFloat(f.z).writeBoolean(f.broken).writeBoolean(f.now);
        o.writeEnum(f.mood);
    }

    private static Foe foe(FriendlyByteBuf i) {
        return new Foe(i.readVarInt(), i.readEnum(Troop.Group.class), i.readVarInt(), i.readVarInt(), i.readFloat(), i.readFloat(), i.readFloat(), i.readBoolean(), i.readBoolean(), i.readEnum(GroupMood.class));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
