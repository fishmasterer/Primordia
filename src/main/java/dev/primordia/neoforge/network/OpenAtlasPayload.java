package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.core.civ.rival.AtlasLand;
import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.atlas.Realm;
import net.minecraft.nbt.CompoundTag;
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
 * Everything is in world block coordinates; the screen scales it to {@code radius}. {@code reach} is how far the
 * town's own ground goes from its Hall, in blocks. {@code sheet} is the town's own city sheet, a
 * line each ({@code CitySheet}), for the Hall's tooltip. {@code tally} is who holds the cities that count. {@code war} is the War page; {@code onWar} opens the map on it.
 */
public record OpenAtlasPayload(String town, int hallX, int hallZ, int reach, int radius, int youX, int youZ, float youYaw,
                               List<City> cities, List<Post> posts, List<Node> nodes, List<OtherTown> towns,
                               List<Route> routes, List<Spring> springs, List<Road> roads, List<TribeMark> tribes, List<Wreck> wrecks,
                               List<Realm> realms, AtlasLand.Grid land, List<String> sheet,
                               AtlasRace.Tally tally, War war, boolean onWar)
        implements CustomPacketPayload {
    public static final Type<OpenAtlasPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_atlas"));

    /**
     * A city on the map. A rumoured one ({@code met} false) is drawn as a ring {@code ring} blocks wide round
     * (x, z) with its name only; a met one at its exact spot with its size, both bars and its card.
     *
     * @param ring    how wide it is in blocks: the ring of a rumoured one, the ground of a met one
     * @param size    "village", "town" or "city" ("" while rumoured)
     * @param loyalty its loyalty, if the town holds it, else its fullest bar; {@code loyaltyCap} is how far it can go now
     * @param bars    the three bars while the town doesn't hold it
     * @param feeling  how it feels about the town and why; {@code progress} what its one bar stands for. Both are tooltips
     * @param held    how it answers to the town ("partner", "kindred", ...), or ""
     * @param leads   who leads which way of winning it, also while the town holds it
     * @param mood    its people's mood in a word, as anyone can tell from outside, or "" while they are content
     * @param people  what its people are like, as {@code CityPeople.tag} writes it; empty while rumoured
     */
    public record City(String name, boolean met, int x, int z, int ring, String size, int relation, int loyalty, int loyaltyCap,
                       dev.primordia.core.civ.rival.Bars bars, String held, int colour,
                       List<String> card, List<String> feeling, List<String> progress, List<AtlasRace.Lead> leads, String mood, CompoundTag people) {}

    /** A Claim Post: its node kind's name, daily yield, and online days until it fades (0: faded). */
    public record Post(int x, int z, String kind, int yield, int daysLeft) {}

    /** A node surveyed with the Atlas. */
    public record Node(int x, int z, String kind) {}

    /** Another team's town a member has met, and the stance with it: "war", "allied" or "neutral". {@code reach}: how far its ground goes from its Hall, in blocks. */
    public record OtherTown(String name, int x, int z, int reach, String stance) {}

    /**
     * The town's trade with one met city, for the Atlas's Trade page: its lines as {@code TradeRoutes.book} writes
     * them (a line starting with two spaces is a detail of the one above).
     */
    public record Route(String city, boolean open, List<String> lines) {}

    /**
     * A wellspring: its name, who has it ("free", "eyed", "city", "town", or "yours"), one line on how it stands, and its cave
     * ("closed", "open", or nothing when it has none).
     */
    public record Spring(int x, int z, String name, String state, String line, String cave) {}

    /**
     * A road's line, a point every few blocks: the first {@code paved} points are paved, the rest surveyed. {@code red}
     * when robbers have made it a red road; {@code stopX}/{@code stopZ} where the crew waits ({@code stopped}).
     */
    public record Road(String to, List<Integer> xs, List<Integer> zs, int paved, boolean red, boolean stopped, int stopX, int stopZ) {}

    /**
     * A tribe's Totem: a town tribe, another chief's, or a rival camp near a town tribe. {@code kind} is one of
     * {@code AtlasView}'s TRIBE_ kinds or a rival's mood; {@code colour} the tribe's paint or species colour (0xRRGGBB).
     */
    public record TribeMark(String name, int x, int z, int colour, String kind, String line) {}

    /** What is left of one of the town's vehicles: its name and one line on it. */
    public record Wreck(int x, int z, String name, String line) {}

    /** The war map: rival civilizations, the sieges and raids that are due, the other members who are on, their plans, and whom the town sees on the roads. */
    public record War(List<Nation> nations, List<Due> due, List<Fellow> members, List<Pin> pins, List<Band> bands, WorldSight.Sight sight) {}

    /** A rival civilization: its colour, where its ruler sits (or a city of it you have met), and a line each on what it is and how it stands to you. */
    public record Nation(String name, int colour, int x, int z, List<String> lines) {}

    public record Due(int x, int z, String line) {}

    public record Fellow(String name, int x, int z) {}

    /**
     * A party of the town that is out.
     *
     * @param hero  the hero who leads it, or nobody's id for a player's own
     * @param task  what a captain does, a key under {@code hero.task}, or ""
     * @param yours whether this player may tell it what to do
     */
    public record Band(java.util.UUID hero, String name, int x, int z, int troops, String task, boolean yours) {}

    /** @param yours whether this player may take it down */
    public record Pin(int id, int x, int z, String text, String by, boolean yours) {}

    public OpenAtlasPayload onWar(boolean on) {
        return new OpenAtlasPayload(town, hallX, hallZ, reach, radius, youX, youZ, youYaw, cities, posts, nodes, towns, routes, springs, roads, tribes, wrecks, realms, land, sheet, tally, war, on);
    }

    public static final StreamCodec<FriendlyByteBuf, OpenAtlasPayload> STREAM_CODEC = StreamCodec.of(OpenAtlasPayload::write, OpenAtlasPayload::read);

    static void write(FriendlyByteBuf b, OpenAtlasPayload m) {
        b.writeUtf(m.town);
        b.writeInt(m.hallX);
        b.writeInt(m.hallZ);
        b.writeVarInt(m.reach);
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
            list(buf, c.feeling, (bb, s) -> bb.writeUtf(s, 512));
            list(buf, c.progress, (bb, s) -> bb.writeUtf(s, 512));
            list(buf, c.leads, (bb, l) -> {
                bb.writeEnum(l.bar());
                bb.writeVarInt(l.points());
                bb.writeUtf(l.who());
                bb.writeInt(l.colour());
                bb.writeBoolean(l.yours());
            });
            buf.writeUtf(c.mood);
            buf.writeNbt(c.people);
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
            buf.writeVarInt(t.reach);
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
            buf.writeUtf(s.cave);
        });
        list(b, m.roads, (buf, r) -> {
            buf.writeUtf(r.to);
            list(buf, r.xs, FriendlyByteBuf::writeInt);
            list(buf, r.zs, FriendlyByteBuf::writeInt);
            buf.writeVarInt(r.paved);
            buf.writeBoolean(r.red);
            buf.writeBoolean(r.stopped);
            buf.writeInt(r.stopX);
            buf.writeInt(r.stopZ);
        });
        list(b, m.tribes, (buf, t) -> {
            buf.writeUtf(t.name);
            buf.writeInt(t.x);
            buf.writeInt(t.z);
            buf.writeInt(t.colour);
            buf.writeUtf(t.kind);
            buf.writeUtf(t.line, 512);
        });
        list(b, m.wrecks, (buf, w) -> {
            buf.writeInt(w.x);
            buf.writeInt(w.z);
            buf.writeUtf(w.name);
            buf.writeUtf(w.line, 512);
        });
        list(b, m.realms, (buf, r) -> {
            buf.writeInt(r.x());
            buf.writeInt(r.z());
            buf.writeVarInt(r.reach());
            buf.writeVarInt(r.nation());
            buf.writeInt(r.colour());
        });
        b.writeInt(m.land.x0());
        b.writeInt(m.land.z0());
        b.writeVarInt(m.land.step());
        b.writeVarInt(m.land.side());
        b.writeByteArray(m.land.pack());
        list(b, m.sheet, (bb, s) -> bb.writeUtf(s, 512));
        b.writeVarInt(m.tally.total());
        list(b, m.tally.nations(), (buf, n) -> {
            buf.writeUtf(n.name());
            buf.writeInt(n.colour());
            buf.writeVarInt(n.cities());
            buf.writeInt(n.standing());
            buf.writeBoolean(n.yours());
        });
        list(b, m.war.nations, (buf, n) -> {
            buf.writeUtf(n.name);
            buf.writeInt(n.colour);
            buf.writeInt(n.x);
            buf.writeInt(n.z);
            list(buf, n.lines, (bb, s) -> bb.writeUtf(s, 512));
        });
        list(b, m.war.due, (buf, d) -> {
            buf.writeInt(d.x);
            buf.writeInt(d.z);
            buf.writeUtf(d.line, 512);
        });
        list(b, m.war.members, (buf, f) -> {
            buf.writeUtf(f.name);
            buf.writeInt(f.x);
            buf.writeInt(f.z);
        });
        list(b, m.war.pins, (buf, p) -> {
            buf.writeVarInt(p.id);
            buf.writeInt(p.x);
            buf.writeInt(p.z);
            buf.writeUtf(p.text);
            buf.writeUtf(p.by);
            buf.writeBoolean(p.yours);
        });
        list(b, m.war.bands, (buf, x) -> {
            buf.writeUUID(x.hero);
            buf.writeUtf(x.name);
            buf.writeInt(x.x);
            buf.writeInt(x.z);
            buf.writeVarInt(x.troops);
            buf.writeUtf(x.task);
            buf.writeBoolean(x.yours);
        });
        list(b, m.war.sight.parties(), (buf, x) -> {
            buf.writeEnum(x.kind());
            buf.writeUtf(x.name());
            buf.writeInt(x.colour());
            buf.writeInt(x.x());
            buf.writeInt(x.z());
            buf.writeInt(x.toX());
            buf.writeInt(x.toZ());
            buf.writeVarInt(x.troops());
            buf.writeUtf(x.line(), 512);
            buf.writeBoolean(x.way());
        });
        list(b, m.war.sight.sieges(), (buf, x) -> {
            buf.writeInt(x.x());
            buf.writeInt(x.z());
            buf.writeInt(x.colour());
            buf.writeUtf(x.line(), 512);
        });
        b.writeBoolean(m.onWar);
    }

    static OpenAtlasPayload read(FriendlyByteBuf b) {
        String town = b.readUtf();
        int hx = b.readInt(), hz = b.readInt(), reach = b.readVarInt(), radius = b.readVarInt(), yx = b.readInt(), yz = b.readInt();
        float yaw = b.readFloat();
        List<City> cities = list(b, buf -> new City(buf.readUtf(), buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readVarInt(),
                buf.readUtf(), buf.readInt(), buf.readVarInt(), buf.readVarInt(),
                new dev.primordia.core.civ.rival.Bars(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()), buf.readUtf(), buf.readInt(), list(buf, bb -> bb.readUtf(512)), list(buf, bb -> bb.readUtf(512)), list(buf, bb -> bb.readUtf(512)),
                list(buf, bb -> new AtlasRace.Lead(bb.readEnum(Bar.class), bb.readVarInt(), bb.readUtf(), bb.readInt(), bb.readBoolean())), buf.readUtf(), buf.readNbt()));
        List<Post> posts = list(b, buf -> new Post(buf.readInt(), buf.readInt(), buf.readUtf(), buf.readVarInt(), buf.readVarInt()));
        List<Node> nodes = list(b, buf -> new Node(buf.readInt(), buf.readInt(), buf.readUtf()));
        List<OtherTown> towns = list(b, buf -> new OtherTown(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readUtf()));
        List<Route> routes = list(b, buf -> new Route(buf.readUtf(), buf.readBoolean(), list(buf, bb -> bb.readUtf(512))));
        List<Spring> springs = list(b, buf -> new Spring(buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(512), buf.readUtf()));
        List<Road> roads = list(b, buf -> new Road(buf.readUtf(), list(buf, FriendlyByteBuf::readInt), list(buf, FriendlyByteBuf::readInt),
                buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readInt(), buf.readInt()));
        List<TribeMark> tribes = list(b, buf -> new TribeMark(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf(512)));
        List<Wreck> wrecks = list(b, buf -> new Wreck(buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf(512)));
        List<Realm> realms = list(b, buf -> new Realm(buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readVarInt(), buf.readInt()));
        AtlasLand.Grid land = AtlasLand.Grid.unpack(b.readInt(), b.readInt(), b.readVarInt(), b.readVarInt(), b.readByteArray());
        List<String> sheet = list(b, bb -> bb.readUtf(512));
        AtlasRace.Tally tally = new AtlasRace.Tally(b.readVarInt(), list(b, buf -> new AtlasRace.Nation(buf.readUtf(), buf.readInt(), buf.readVarInt(), buf.readInt(), buf.readBoolean())));
        War war = new War(list(b, buf -> new Nation(buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), list(buf, bb -> bb.readUtf(512)))),
                list(b, buf -> new Due(buf.readInt(), buf.readInt(), buf.readUtf(512))),
                list(b, buf -> new Fellow(buf.readUtf(), buf.readInt(), buf.readInt())),
                list(b, buf -> new Pin(buf.readVarInt(), buf.readInt(), buf.readInt(), buf.readUtf(), buf.readUtf(), buf.readBoolean())),
                list(b, buf -> new Band(buf.readUUID(), buf.readUtf(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readUtf(), buf.readBoolean())),
                new WorldSight.Sight(list(b, buf -> new WorldSight.Seen(buf.readEnum(WorldSight.Kind.class), buf.readUtf(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readVarInt(), buf.readUtf(512), buf.readBoolean())),
                        list(b, buf -> new WorldSight.Siege(buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf(512)))));
        return new OpenAtlasPayload(town, hx, hz, reach, radius, yx, yz, yaw, cities, posts, nodes, towns, routes, springs, roads, tribes, wrecks, realms, land, sheet, tally, war, b.readBoolean());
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
