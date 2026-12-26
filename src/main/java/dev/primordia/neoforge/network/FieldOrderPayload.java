package dev.primordia.neoforge.network;

import dev.primordia.core.battle.Shape;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.Fields;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: an order to a player's own groups in a battle.
 *
 * @param groups which sorts of troop it is for, a bit each, by {@code Troop.Group}
 * @param faceX  for {@code GO}, which way they are to face
 * @param width  for {@code GO}, how wide a line was drawn; 0 for none
 * @param target for {@code ATTACK}, the entity id of one of those to attack; for {@code ATTACK_GROUP}, the group's number on the map;
 *               for {@code PLAN}, which of {@code FieldCommand.PLANS}, or -1 to leave it to the captains; else -1
 */
public record FieldOrderPayload(FieldCommand.Say say, int groups, double x, double z, float faceX, float faceZ, float width, Shape shape, int target) implements CustomPacketPayload {
    public static final Type<FieldOrderPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_order"));
    public static final StreamCodec<FriendlyByteBuf, FieldOrderPayload> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeEnum(p.say);
        b.writeVarInt(p.groups);
        b.writeDouble(p.x).writeDouble(p.z).writeFloat(p.faceX).writeFloat(p.faceZ).writeFloat(p.width);
        b.writeEnum(p.shape);
        b.writeInt(p.target);
    }, b -> new FieldOrderPayload(b.readEnum(FieldCommand.Say.class), b.readVarInt(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(), b.readEnum(Shape.class), b.readInt()));

    /** One that needs no place, shape or foe. */
    public static FieldOrderPayload of(FieldCommand.Say say, int groups) {
        return new FieldOrderPayload(say, groups, 0, 0, 0, 0, 0, Shape.LINE, -1);
    }

    /** Whether its numbers are numbers: a client may send anything. */
    public boolean sound() {
        return Double.isFinite(x) && Double.isFinite(z) && Float.isFinite(faceX) && Float.isFinite(faceZ) && Float.isFinite(width);
    }

    public static void handle(FieldOrderPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Fields.order(p, msg);
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
