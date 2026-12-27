package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: the bargaining table with a rival city's chief ({@code docs/city-dealings.md}, "The bargaining table").
 *
 * @param entity   the chief
 * @param relation what the city thinks of the town
 * @param fund     what the town can pay
 * @param purse    the most credits the city gives, before its promises
 * @param demands  what it demands as tribute, or 0
 * @param asks     whether the town may ask for anything now; if not, only a gift or the tribute is on
 * @param gift     whether it takes a gift today
 * @param treaty   whether a gift counts for a third
 * @param markUp   the share the city adds to its own goods
 * @param rows     every good either side has
 * @param promises what it could promise
 */
public record BargainPayload(int entity, String chief, String city, String town, int relation, int fund, int purse, int demands, boolean asks, boolean gift, boolean treaty,
                             double markUp, List<Row> rows, List<Promise> promises) implements CustomPacketPayload {
    /** One good: what the city has and needs, its usual price, and the crates the player has at hand. */
    public record Row(String item, double stock, double supply, double need, int usual, int mine) {}

    /** Something the city could promise: a war beside the town, or an end to its trade, with another city. {@code price} is below 0 for one it would pay for. */
    public record Promise(String id, boolean war, String with, int price) {}

    private static final int MOST = 64;

    public static final Type<BargainPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "bargain"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BargainPayload> STREAM_CODEC = StreamCodec.of(BargainPayload::write, BargainPayload::read);

    private static void write(RegistryFriendlyByteBuf b, BargainPayload m) {
        b.writeVarInt(m.entity);
        b.writeUtf(m.chief, 128);
        b.writeUtf(m.city, 64);
        b.writeUtf(m.town, 64);
        b.writeInt(m.relation);
        b.writeVarInt(m.fund);
        b.writeVarInt(m.purse);
        b.writeVarInt(m.demands);
        b.writeBoolean(m.asks);
        b.writeBoolean(m.gift);
        b.writeBoolean(m.treaty);
        b.writeDouble(m.markUp);
        int n = Math.min(MOST, m.rows.size());
        b.writeVarInt(n);
        for (Row r : m.rows.subList(0, n)) {
            b.writeUtf(r.item, 128);
            b.writeDouble(r.stock);
            b.writeDouble(r.supply);
            b.writeDouble(r.need);
            b.writeVarInt(r.usual);
            b.writeVarInt(r.mine);
        }
        n = Math.min(MOST, m.promises.size());
        b.writeVarInt(n);
        for (Promise x : m.promises.subList(0, n)) {
            b.writeUtf(x.id, 64);
            b.writeBoolean(x.war);
            b.writeUtf(x.with, 64);
            b.writeInt(x.price);
        }
    }

    private static BargainPayload read(RegistryFriendlyByteBuf b) {
        int entity = b.readVarInt();
        String chief = b.readUtf(128), city = b.readUtf(64), town = b.readUtf(64);
        int relation = b.readInt(), fund = b.readVarInt(), purse = b.readVarInt(), demands = b.readVarInt();
        boolean asks = b.readBoolean(), gift = b.readBoolean(), treaty = b.readBoolean();
        double markUp = b.readDouble();
        List<Row> rows = new ArrayList<>();
        for (int n = Math.min(MOST, b.readVarInt()); n > 0; n--) rows.add(new Row(b.readUtf(128), b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt()));
        List<Promise> promises = new ArrayList<>();
        for (int n = Math.min(MOST, b.readVarInt()); n > 0; n--) promises.add(new Promise(b.readUtf(64), b.readBoolean(), b.readUtf(64), b.readInt()));
        return new BargainPayload(entity, chief, city, town, relation, fund, purse, demands, asks, gift, treaty, markUp, List.copyOf(rows), List.copyOf(promises));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
