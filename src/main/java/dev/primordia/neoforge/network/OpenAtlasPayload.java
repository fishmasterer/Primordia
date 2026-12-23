package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Server → client: open the Atlas, a map of the town's world centred on its Hall (rival cities foundation design).
 * Everything is in world block coordinates; the screen scales it to {@code radius}.
 */
public record OpenAtlasPayload(String town, int hallX, int hallZ, int radius, int youX, int youZ, float youYaw,
                               List<City> cities, List<Post> posts, List<Node> nodes, List<OtherTown> towns,
                               List<Route> routes, List<Spring> springs)
        implements CustomPacketPayload {
    public static final Type<OpenAtlasPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_atlas"));

    /**
     * A city on the map. A rumoured one ({@code met} false) is drawn as a ring {@code ring} blocks wide round
     * (x, z) with its name only; a met one at its exact spot with its size, both bars and its card.
     *
     * @param size    "village", "town" or "city" ("" while rumoured)
     * @param loyalty its loyalty, if the town holds it, else its fullest bar; {@code loyaltyCap} is how far it can go now
     * @param bars    the three bars while the town doesn't hold it
     * @param held    how it answers to the town ("partner", "kindred", ...), or ""
     */
    public record City(String name, boolean met, int x, int z, int ring, String size, int relation, int loyalty, int loyaltyCap,
                       dev.primordia.core.civ.rival.Bars bars, String held, int colour, List<String> card) {}

    /** A Claim Post: its node kind's name, daily yield, and online days until it fades (0: faded). */
    public record Post(int x, int z, String kind, int yield, int daysLeft) {}

    /** A node surveyed with the Atlas. */
    public record Node(int x, int z, String kind) {}

    /** Another team's town a member has met, and the stance with it: "war", "allied" or "neutral". */
    public record OtherTown(String name, int x, int z, String stance) {}

    /**
     * The town's trade with one met city, for the Atlas's Trade page: its lines as {@code TradeRoutes.book} writes
     * them (a line starting with two spaces is a detail of the one above).
     */
    public record Route(String city, boolean open, List<String> lines) {}

    /**
     * A wellspring: its name, who has it ("free", "eyed", "city", "town", or "yours"), and one line on how it stands.
     */
    public record Spring(int x, int z, String name, String state, String line) {}

    public static final StreamCodec<FriendlyByteBuf, OpenAtlasPayload> STREAM_CODEC = StreamCodec.of(OpenAtlasPayload::write, OpenAtlasPayload::read);

    static void write(FriendlyByteBuf b, OpenAtlasPayload m) {
        b.writeUtf(m.town);
        b.writeInt(m.hallX);
        b.writeInt(m.hallZ);
        b.writeVarInt(m.radius);
        b.writeInt(m.youX);
        b.writeInt(m.youZ);
        b.writeFloat(m.youYaw);
        list(b, m.cities, (buf, c) -> {
            buf.writeUtf(c.name);
            buf.writeBoolean(c.met);
            buf.writeInt(c.x);
            buf.writeInt(c.z);
            buf.writeVarInt(c.ring);
            buf.writeUtf(c.size);
            buf.writeInt(c.relation);
            buf.writeVarInt(c.loyalty);
            buf.writeVarInt(c.loyaltyCap);
            buf.writeVarInt(c.bars.trade());
            buf.writeVarInt(c.bars.sway());
            buf.writeVarInt(c.bars.force());
            buf.writeUtf(c.held);
            buf.writeInt(c.colour);
            list(buf, c.card, (bb, s) -> bb.writeUtf(s, 512));
        });
        list(b, m.posts, (buf, p) -> {
            buf.writeInt(p.x);
            buf.writeInt(p.z);
            buf.writeUtf(p.kind);
            buf.writeVarInt(p.yield);
            buf.writeVarInt(p.daysLeft);
        });
        list(b, m.nodes, (buf, n) -> {
            buf.writeInt(n.x);
            buf.writeInt(n.z);
            buf.writeUtf(n.kind);
        });
        list(b, m.towns, (buf, t) -> {
            buf.writeUtf(t.name);
            buf.writeInt(t.x);
            buf.writeInt(t.z);
            buf.writeUtf(t.stance);
        });
        list(b, m.routes, (buf, r) -> {
            buf.writeUtf(r.city);
            buf.writeBoolean(r.open);
            list(buf, r.lines, (bb, s) -> bb.writeUtf(s, 512));
        });
        list(b, m.springs, (buf, s) -> {
            buf.writeInt(s.x);
            buf.writeInt(s.z);
            buf.writeUtf(s.name);
            buf.writeUtf(s.state);
            buf.writeUtf(s.line, 512);
        });
    }

    static OpenAtlasPayload read(FriendlyByteBuf b) {
        String town = b.readUtf();
        int hx = b.readInt(), hz = b.readInt(), radius = b.readVarInt(), yx = b.readInt(), yz = b.readInt();
        float yaw = b.readFloat();
        List<City> cities = list(b, buf -> new City(buf.readUtf(), buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readVarInt(),
                buf.readUtf(), buf.readInt(), buf.readVarInt(), buf.readVarInt(),
                new dev.primordia.core.civ.rival.Bars(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()), buf.readUtf(), buf.readInt(), list(buf, bb -> bb.readUtf(512))));
        List<Post> posts = list(b, buf -> new Post(buf.readInt(), buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
        List<Node> nodes = list(b, buf -> new Node(buf.readInt(), buf.readInt(), buf.readUtf()));
        List<OtherTown> towns = list(b, buf -> new OtherTown(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readUtf()));
        List<Route> routes = list(b, buf -> new Route(buf.readUtf(), buf.readBoolean(), list(buf, bb -> bb.readUtf(512))));
        List<Spring> springs = list(b, buf -> new Spring(buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(512)));
        return new OpenAtlasPayload(town, hx, hz, radius, yx, yz, yaw, cities, posts, nodes, towns, routes, springs);
    }

    static <T> void list(FriendlyByteBuf b, List<T> items, BiConsumer<FriendlyByteBuf, T> w) {
        b.writeVarInt(items.size());
        for (T t : items) w.accept(b, t);
    }

    static <T> List<T> list(FriendlyByteBuf b, Function<FriendlyByteBuf, T> r) {
        int n = b.readVarInt();
        List<T> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(r.apply(b));
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
