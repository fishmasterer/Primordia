package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.weapon.Piece;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Server → client: a rival city's market, opened from its keeper ({@code docs/city-prices.md}). The screen works a trade out
 * from these numbers with the same rule the server uses ({@code CityGoods.Good}), and sends it as a {@link MarketTradePayload}.
 *
 * @param entity     the keeper, whose face is drawn
 * @param town       the player's town
 * @param markUp     what the keeper adds when it sells, as a share
 * @param keeper     what the keeper has left to spend today
 * @param purse      the player's money
 * @param free       crates more the player and the town's vehicles near by have room for
 * @param deliveries crates that still count for the town's route today, or -1 with no route
 * @param trading    how far the player has come in Trading, which sets their trade rank
 * @param fear       how much of {@code markUp} is there because the city's people fear the player's kind
 * @param orders     the weapons the city has ordered, the oldest first
 */
public record MarketPayload(int entity, String city, String town, double markUp, int keeper, int purse, int free, int deliveries, int trading, double fear,
                            List<Row> rows, List<WeaponOrders.Order> orders) implements CustomPacketPayload {
    /**
     * One good. {@code mine} is crates the player has at hand; {@code place} is where it sold best of the other cities whose
     * prices the player has seen, "" for none, {@code pays} what it paid, {@code blocks} away, {@code daysAgo} seen.
     * {@code supply} is what the city is used to having.
     * {@code tomorrow} is the stock it will have, and {@code tomorrowSupply} what it will be used to, or -1 for a trader who can't tell yet.
     * {@code why} is what of its people's bodies makes it dear or cheap ({@code market.why.*}), or "".
     */
    public record Row(String item, double stock, double supply, double need, int usual, int mine, String place, int pays, int blocks, int daysAgo, double tomorrow, double tomorrowSupply, String why) {}

    private static final int MOST = 64;

    public static final Type<MarketPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "market"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MarketPayload> STREAM_CODEC = StreamCodec.of(MarketPayload::write, MarketPayload::read);

    private static void write(RegistryFriendlyByteBuf b, MarketPayload m) {
        b.writeVarInt(m.entity);
        b.writeUtf(m.city, 64);
        b.writeUtf(m.town, 64);
        b.writeDouble(m.markUp);
        b.writeVarInt(m.keeper);
        b.writeVarInt(m.purse);
        b.writeVarInt(m.free);
        b.writeVarInt(m.deliveries + 1);
        b.writeVarInt(m.trading);
        b.writeDouble(m.fear);
        int n = Math.min(MOST, m.rows.size());
        b.writeVarInt(n);
        for (Row r : m.rows.subList(0, n)) {
            b.writeUtf(r.item, 128);
            b.writeDouble(r.stock);
            b.writeDouble(r.supply);
            b.writeDouble(r.need);
            b.writeVarInt(r.usual);
            b.writeVarInt(r.mine);
            b.writeUtf(r.place, 64);
            b.writeVarInt(r.pays);
            b.writeVarInt(r.blocks);
            b.writeVarInt(r.daysAgo);
            b.writeDouble(r.tomorrow);
            b.writeDouble(r.tomorrowSupply);
            b.writeUtf(r.why, 32);
        }
        b.writeVarInt(m.orders.size());
        for (WeaponOrders.Order o : m.orders) {
            b.writeInt(o.round());
            b.writeUtf(o.blade().id(), 64);
            b.writeVarInt(o.days());
        }
    }

    private static MarketPayload read(RegistryFriendlyByteBuf b) {
        int entity = b.readVarInt();
        String city = b.readUtf(64), town = b.readUtf(64);
        double markUp = b.readDouble();
        int keeper = b.readVarInt(), purse = b.readVarInt(), free = b.readVarInt(), deliveries = b.readVarInt() - 1, trading = b.readVarInt();
        double fear = b.readDouble();
        int n = Math.min(MOST, b.readVarInt());
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < n; i++)
            rows.add(new Row(b.readUtf(128), b.readDouble(), b.readDouble(), b.readDouble(), b.readVarInt(), b.readVarInt(), b.readUtf(64), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readUtf(32)));
        List<WeaponOrders.Order> orders = new ArrayList<>();
        for (int i = Math.min(WeaponOrders.OPEN, b.readVarInt()); i > 0; i--) {
            int round = b.readInt();
            Optional<Piece> blade = Piece.byId(b.readUtf(64));
            int days = b.readVarInt();
            blade.ifPresent(x -> orders.add(new WeaponOrders.Order(round, x, days)));
        }
        return new MarketPayload(entity, city, town, markUp, keeper, purse, free, deliveries, trading, fear, List.copyOf(rows), List.copyOf(orders));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
