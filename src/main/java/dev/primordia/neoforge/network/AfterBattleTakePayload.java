package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.AfterBattle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Client → server: what is taken from a won field ({@link AfterBattlePayload}), and that its leader goes home.
 *
 * @param captives how many of each caught stack
 * @param weapons  the weapons, by their place in the list, each with who puts it on
 * @param goods    loads of goods, and {@code food} loads of food
 */
public record AfterBattleTakePayload(List<Integer> captives, Map<Integer, Optional<UUID>> weapons, int goods, int food) implements CustomPacketPayload {
    private static final int MOST = 256;

    public static final Type<AfterBattleTakePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "after_battle_take"));
    public static final StreamCodec<FriendlyByteBuf, AfterBattleTakePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeCollection(m.captives, FriendlyByteBuf::writeVarInt);
        b.writeMap(m.weapons, FriendlyByteBuf::writeVarInt, (o, who) -> o.writeOptional(who, (x, id) -> x.writeUUID(id)));
        b.writeVarInt(m.goods);
        b.writeVarInt(m.food);
    }, b -> new AfterBattleTakePayload(b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MOST), FriendlyByteBuf::readVarInt),
            b.readMap(FriendlyByteBuf.limitValue(HashMap::new, MOST), FriendlyByteBuf::readVarInt, i -> i.readOptional(x -> x.readUUID())), b.readVarInt(), b.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(AfterBattleTakePayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) AfterBattle.take(p, m);
        });
    }
}
