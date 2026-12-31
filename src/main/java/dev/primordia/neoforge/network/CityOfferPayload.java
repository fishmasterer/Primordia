package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: the table where a town offers to buy a whole city ({@code docs/city-bars.md}, "Buying a city"). An offer goes back as
 * the talk's action {@code offer:} and its place in {@code offers}. The city's price is never in here.
 *
 * @param entity  who speaks for the city
 * @param speaker their name
 * @param fund    what is in the town's fund, and {@code purse} in the player's own purse
 * @param reach   the highest price this player can meet for the town
 * @param offers  the sums that can be offered, lowest first
 * @param refused which of them was refused since the last delivery, or -1
 * @param hint    which of them the market keeper says would do, or -1 where it doesn't say
 * @param after   what a refusal leaves of the Trade bar
 * @param said    what the city says
 * @param mood    what it thinks of the last offer: {@link #ASKS}, {@link #REFUSED}, {@link #SOLD} or {@link #GLAD}
 * @param no      why no offer can be made now, or empty
 */
public record CityOfferPayload(int entity, String speaker, String city, int fund, int purse, int reach, List<Integer> offers, int refused, int hint, int after,
                               String said, int mood, String no) implements CustomPacketPayload {
    public static final int ASKS = 0, REFUSED = 1, SOLD = 2, GLAD = 3;
    private static final int MOST = 8;

    public static final Type<CityOfferPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "city_offer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CityOfferPayload> STREAM_CODEC = StreamCodec.of(CityOfferPayload::write, CityOfferPayload::read);

    /** Whether the city was sold, so that there is nothing left to offer. */
    public boolean sold() { return mood >= SOLD; }

    private static void write(RegistryFriendlyByteBuf b, CityOfferPayload m) {
        b.writeVarInt(m.entity);
        b.writeUtf(m.speaker, 128);
        b.writeUtf(m.city, 64);
        b.writeVarInt(m.fund);
        b.writeVarInt(m.purse);
        b.writeVarInt(m.reach);
        int n = Math.min(MOST, m.offers.size());
        b.writeVarInt(n);
        for (int o : m.offers.subList(0, n)) b.writeVarInt(o);
        b.writeVarInt(m.refused + 1);
        b.writeVarInt(m.hint + 1);
        b.writeVarInt(m.after);
        b.writeUtf(m.said, 512);
        b.writeVarInt(m.mood);
        b.writeUtf(m.no, 512);
    }

    private static CityOfferPayload read(RegistryFriendlyByteBuf b) {
        int entity = b.readVarInt();
        String speaker = b.readUtf(128), city = b.readUtf(64);
        int fund = b.readVarInt(), purse = b.readVarInt(), reach = b.readVarInt(), n = Math.clamp(b.readVarInt(), 0, MOST);
        List<Integer> offers = new ArrayList<>();
        for (int i = 0; i < n; i++) offers.add(b.readVarInt());
        return new CityOfferPayload(entity, speaker, city, fund, purse, reach, List.copyOf(offers), b.readVarInt() - 1, b.readVarInt() - 1, b.readVarInt(), b.readUtf(512), b.readVarInt(), b.readUtf(512));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
