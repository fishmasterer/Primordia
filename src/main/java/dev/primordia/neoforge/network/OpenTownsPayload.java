package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: the "Other towns" menu ({@code civ.TownsMenu}). Every rival city and player town yours has met, as
 * cards with a relation bar, and for the selected one what can be done about it as buttons. A button the player can't
 * use now is sent disabled with the reason as its hint, since a refusal on the action bar would sit behind the screen.
 *
 * @param town    your town's name; {@code mode} Peaceful or Open, {@code pending} the mode it turns to soon or ""
 * @param header  buttons about your own town (its mode)
 * @param focus   the entry to select, or "" for the first
 * @param guests  one line on the guests of honour at your next festival
 */
public record OpenTownsPayload(String town, String mode, String pending, List<Action> header, List<Entry> entries, String focus,
                               String guests) implements CustomPacketPayload {
    public static final Type<OpenTownsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_towns"));

    /**
     * One met city or town.
     *
     * @param city     a rival city (true) or another team's town
     * @param sub      "Village · Hermit" or "Level 3 · Peaceful"
     * @param state    a short chip: "Yours (vassal)", "Guest of honour", "Alliance", or ""
     * @param relation -100 to 100
     * @param loyalty  a city's loyalty to your town, out of {@code loyaltyMax}; -1 for a town, or a city your town doesn't hold
     */
    public record Entry(String id, boolean city, String name, String sub, String state, int relation, int loyalty, int loyaltyMax,
                        List<String> lines, List<Action> actions) {}

    /** One button: what it does ({@code id}, sent back), its face, its hover text and whether it can be pressed now. */
    public record Action(String id, String label, String hint, boolean enabled) {}

    public static final StreamCodec<FriendlyByteBuf, OpenTownsPayload> STREAM_CODEC = StreamCodec.of(OpenTownsPayload::write, OpenTownsPayload::read);

    static void write(FriendlyByteBuf b, OpenTownsPayload m) {
        b.writeUtf(m.town);
        b.writeUtf(m.mode);
        b.writeUtf(m.pending);
        writeActions(b, m.header);
        b.writeVarInt(m.entries.size());
        for (Entry e : m.entries) {
            b.writeUtf(e.id);
            b.writeBoolean(e.city);
            b.writeUtf(e.name);
            b.writeUtf(e.sub);
            b.writeUtf(e.state);
            b.writeVarInt(e.relation + 1_000);
            b.writeVarInt(e.loyalty + 1);
            b.writeVarInt(e.loyaltyMax);
            b.writeVarInt(e.lines.size());
            for (String l : e.lines) b.writeUtf(l);
            writeActions(b, e.actions);
        }
        b.writeUtf(m.focus);
        b.writeUtf(m.guests);
    }

    static OpenTownsPayload read(FriendlyByteBuf b) {
        String town = b.readUtf(), mode = b.readUtf(), pending = b.readUtf();
        List<Action> header = readActions(b);
        int n = b.readVarInt();
        List<Entry> entries = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            String id = b.readUtf();
            boolean city = b.readBoolean();
            String name = b.readUtf(), sub = b.readUtf(), state = b.readUtf();
            int relation = b.readVarInt() - 1_000, loyalty = b.readVarInt() - 1, max = b.readVarInt();
            int ln = b.readVarInt();
            List<String> lines = new ArrayList<>(ln);
            for (int j = 0; j < ln; j++) lines.add(b.readUtf());
            entries.add(new Entry(id, city, name, sub, state, relation, loyalty, max, lines, readActions(b)));
        }
        return new OpenTownsPayload(town, mode, pending, header, entries, b.readUtf(), b.readUtf());
    }

    private static void writeActions(FriendlyByteBuf b, List<Action> list) {
        b.writeVarInt(list.size());
        for (Action a : list) {
            b.writeUtf(a.id);
            b.writeUtf(a.label);
            b.writeUtf(a.hint);
            b.writeBoolean(a.enabled);
        }
    }

    private static List<Action> readActions(FriendlyByteBuf b) {
        int n = b.readVarInt();
        List<Action> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new Action(b.readUtf(), b.readUtf(), b.readUtf(), b.readBoolean()));
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
