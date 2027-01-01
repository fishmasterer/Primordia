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
 * @param promises what it could promise, and the cities that could change hands
 */
public record BargainPayload(int entity, String chief, String city, String town, int relation, int fund, int purse, int demands, boolean asks, boolean gift, boolean treaty,
                             double markUp, List<Row> rows, List<Promise> promises) implements CustomPacketPayload {
    /**
     * One good: what the city has and needs, its usual price, and the crates the player has at hand.
     *
     * @param gift  what it counts for as a gift, of what it is worth: 0 for food they can't eat, and more for their favourite if the town knows it
     * @param given whether it is no good of the market's and can only be given: then a crate is worth the usual price, however many there are
     */
    public record Row(String item, double stock, double supply, double need, int usual, int mine, double gift, boolean given) {
        public Row(String item, double stock, double supply, double need, int usual, int mine) {
            this(item, stock, supply, need, usual, mine, 1, false);
        }
    }

    /** A war beside the town on another city, an end to trade with one, one of the ruler's own cities, or one the town holds and could give. */
    public enum Kind { WAR, END, CITY, OURS }

    /** Something other than goods to put on the table. {@code price} is what the city counts it as: below 0 for a war it would pay for. */
    public record Promise(String id, Kind kind, String with, int price) {}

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
            b.writeDouble(r.gift);
            b.writeBoolean(r.given);
        }
        n = Math.min(MOST, m.promises.size());
        b.writeVarInt(n);
        for (Promise x : m.promises.subList(0, n)) {
            b.writeUtf(x.id, 64);
            b.writeEnum(x.kind);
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
        for (int n = Math.min(MOST, b.readVarInt()); n > 0; n--) rows.add(new Row(b.readUtf(128), b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readBoolean()));
        List<Promise> promises = new ArrayList<>();
        for (int n = Math.min(MOST, b.readVarInt()); n > 0; n--) promises.add(new Promise(b.readUtf(64), b.readEnum(Kind.class), b.readUtf(64), b.readInt()));
        return new BargainPayload(entity, chief, city, town, relation, fund, purse, demands, asks, gift, treaty, markUp, List.copyOf(rows), List.copyOf(promises));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
