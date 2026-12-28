package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.Bars;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Server → client: the "Other towns" menu ({@code civ.TownsMenu}). Every rival city and player town yours has met, as
 * cards with a face for the relation and one bar, and for the selected one what can be done about it as buttons. A button the player can't
 * use now is sent disabled with the reason as its hint, since a refusal on the action bar would sit behind the screen.
 *
 * @param town    your town's name; {@code mode} Peaceful or Open, {@code pending} the mode it turns to soon or ""
 * @param header  buttons about your own town (its mode)
 * @param focus   the entry to select, or "" for the first
 * @param guests  one line on the guests of honour at your next festival
 * @param bodies  the peoples of those places, each once
 * @param yard    your own Hall, which those they sent stand before
 */
public record OpenTownsPayload(String town, String mode, String pending, List<Action> header, List<Entry> entries, String focus,
                               String guests, List<Genome> bodies, Optional<PartyPayload.Yard> yard) implements CustomPacketPayload {
    public static final Type<OpenTownsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_towns"));

    /**
     * One met city or town.
     *
     * @param city     a rival city (true) or another team's town
     * @param sub      "Village · Hermit" or "Level 3 · Peaceful"
     * @param state    a short chip: "Yours (vassal)", "Guest of honour", "Alliance", or ""
     * @param relation -100 to 100
     * @param loyalty  a city's loyalty to your town, 0 to 100; -1 for a town, or a city your town doesn't hold
     * @param held     how your town holds the city ("partner", "kindred", ...), or ""
     * @param bars     what your town has won at a city it doesn't hold, drawn as one bar that stops at {@code cap}
     * @param feeling  how it feels about your town and why; {@code progress} what its bar stands for. Both are tooltips
     * @param body     which of the bodies its people have, or -1, and {@code colour} the colour it flies, 0xRRGGBB
     */
    public record Entry(String id, boolean city, String name, String sub, String state, int relation, int loyalty, String held, Bars bars, int cap,
                        List<String> feeling, List<String> progress, List<String> lines, List<Action> actions, int body, int colour) {}

    /** One button: what it does ({@code id}, sent back), its face, its hover text and whether it can be pressed now. */
    public record Action(String id, String label, String hint, boolean enabled) {}

    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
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
            b.writeUtf(e.held);
            b.writeVarInt(e.bars.trade());
            b.writeVarInt(e.bars.sway());
            b.writeVarInt(e.bars.force());
            b.writeVarInt(e.cap);
            writeLines(b, e.feeling);
            writeLines(b, e.progress);
            writeLines(b, e.lines);
            writeActions(b, e.actions);
            b.writeVarInt(e.body + 1);
            b.writeInt(e.colour);
        }
        b.writeUtf(m.focus);
        b.writeUtf(m.guests);
        b.writeCollection(m.bodies, BODY::encode);
        b.writeOptional(m.yard, (o, y) -> o.writeBlockPos(y.middle()).writeBlockPos(y.door()));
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
            int relation = b.readVarInt() - 1_000, loyalty = b.readVarInt() - 1;
            String held = b.readUtf();
            Bars bars = new Bars(b.readVarInt(), b.readVarInt(), b.readVarInt());
            int cap = b.readVarInt();
            entries.add(new Entry(id, city, name, sub, state, relation, loyalty, held, bars, cap, readLines(b), readLines(b), readLines(b), readActions(b), b.readVarInt() - 1, b.readInt()));
        }
        return new OpenTownsPayload(town, mode, pending, header, entries, b.readUtf(), b.readUtf(), b.readList(BODY::decode), b.readOptional(o -> new PartyPayload.Yard(o.readBlockPos(), o.readBlockPos())));
    }

    private static void writeLines(FriendlyByteBuf b, List<String> lines) {
        b.writeVarInt(lines.size());
        for (String l : lines) b.writeUtf(l);
    }

    private static List<String> readLines(FriendlyByteBuf b) {
        int n = b.readVarInt();
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(b.readUtf());
        return out;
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
