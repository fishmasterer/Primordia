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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Client → server: what is taken from a won field ({@link AfterBattlePayload}), and that its leader goes home.
 *
 * @param captives how many of each caught stack
 * @param weapons  the weapons, by their place in the list
 * @param goods    loads of goods, and {@code food} loads of food
 * @param more     loads of each of the other piles of goods
 */
public record AfterBattleTakePayload(List<Integer> captives, Set<Integer> weapons, int goods, int food, List<Integer> more) implements CustomPacketPayload {
    private static final int MOST = 256;

    public AfterBattleTakePayload(List<Integer> captives, Set<Integer> weapons, int goods, int food) {
        this(captives, weapons, goods, food, List.of());
    }

    public static final Type<AfterBattleTakePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "after_battle_take"));
    public static final StreamCodec<FriendlyByteBuf, AfterBattleTakePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeCollection(m.captives, FriendlyByteBuf::writeVarInt);
        b.writeCollection(m.weapons, FriendlyByteBuf::writeVarInt);
        b.writeVarInt(m.goods);
        b.writeVarInt(m.food);
        b.writeCollection(m.more, FriendlyByteBuf::writeVarInt);
    }, b -> new AfterBattleTakePayload(b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MOST), FriendlyByteBuf::readVarInt),
            b.readCollection(FriendlyByteBuf.limitValue(HashSet::new, MOST), FriendlyByteBuf::readVarInt), b.readVarInt(), b.readVarInt(),
            b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, MOST), FriendlyByteBuf::readVarInt)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(AfterBattleTakePayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) AfterBattle.take(p, m);
        });
    }
}
