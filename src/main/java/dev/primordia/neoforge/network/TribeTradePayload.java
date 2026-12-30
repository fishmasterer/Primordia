package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: what a rival tribe has to swap, opened from its chief (docs/tribe-market.md). The screen works the chief's answer out
 * from these numbers with the rule the server uses ({@code TribeMarket}), and sends a swap as a {@link TribeSwapPayload}.
 *
 * @param entity the chief
 * @param trader the player's Trader beside them, or -1
 * @param room   crates more the player, their Traders and their companions can carry
 * @param has    what the tribe has to give
 */
public record TribeTradePayload(int entity, int trader, String tribe, int room, List<String> has, List<Row> rows) implements CustomPacketPayload {
    /** One good: what the tribe holds and is used to holding, and the crates of it the player has at hand. */
    public record Row(String item, double stock, double supply, int mine) {}

    private static final int MOST = 64;

    public static final Type<TribeTradePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_trade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TribeTradePayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.entity);
        b.writeInt(m.trader);
        b.writeUtf(m.tribe, 128);
        b.writeVarInt(m.room);
        b.writeVarInt(m.has.size());
        for (String g : m.has) b.writeUtf(g, 128);
        b.writeVarInt(m.rows.size());
        for (Row r : m.rows) {
            b.writeUtf(r.item, 128);
            b.writeDouble(r.stock);
            b.writeDouble(r.supply);
            b.writeVarInt(r.mine);
        }
    }, b -> {
        int entity = b.readVarInt(), trader = b.readInt();
        String tribe = b.readUtf(128);
        int room = b.readVarInt();
        List<String> has = new ArrayList<>();
        for (int i = Math.min(MOST, b.readVarInt()); i > 0; i--) has.add(b.readUtf(128));
        List<Row> rows = new ArrayList<>();
        for (int i = Math.min(MOST, b.readVarInt()); i > 0; i--) rows.add(new Row(b.readUtf(128), b.readDouble(), b.readDouble(), b.readVarInt()));
        return new TribeTradePayload(entity, trader, tribe, room, List.copyOf(has), List.copyOf(rows));
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
