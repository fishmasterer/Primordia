package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: the Nest's Creatures tab, three columns of creatures: the player's pack nearby, the Nest's
 * residents and the player's storage. {@code PACK}, {@code NEST} and {@code STORAGE} are also the places a
 * {@link CreatureMovePayload} moves between. A resident that isn't loaded shows with {@code here} false and can't be
 * moved until the player is near it. {@code health} is 0 to 1, or -1 when not shown (a stored creature).
 */
public record OpenCreaturesPayload(BlockPos pos, Shell shell, int packLimit, int nestCapacity, int storageCapacity,
                                   List<Row> rows) implements CustomPacketPayload {
    public static final int PACK = 0, NEST = 1, STORAGE = 2;
    /** Not a place: a {@link CreatureMovePayload} "to" this lets the creature go back to the wild. */
    public static final int WILD = 3;
    /** Nor are these: its star put on or taken off, and its owner has seen that it is there. */
    public static final int STAR = 4, SEEN = 5;

    /** What the frame around both tabs shows: whose Nest, whether it is the player's home, and its level. */
    public record Shell(boolean owner, String ownerName, boolean home, int level, int flags, List<UUID> kin) {
        /** The Nest is the player's tribe camp; the player leads a tribe (stats show on hover); the player has a town, so they can have heroes. */
        public static final int CAMP = 1, TRIBE = 2, TOWN = 4;
        /** It is no Nest but a ship ({@code ShipBox}), which the owner's name is then the name of; and the player is inside it. Who lives there is aboard, and their role is a job's id. */
        public static final int SHIP = 8, INSIDE = 16;
        public static final StreamCodec<ByteBuf, Shell> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Shell::owner,
                ByteBufCodecs.STRING_UTF8, Shell::ownerName,
                ByteBufCodecs.BOOL, Shell::home,
                ByteBufCodecs.VAR_INT, Shell::level,
                ByteBufCodecs.VAR_INT, Shell::flags,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), Shell::kin,
                Shell::new);

        public boolean camp() { return (flags & CAMP) != 0; }

        public boolean town() { return (flags & TOWN) != 0; }

        public boolean ship() { return (flags & SHIP) != 0; }

        public boolean inside() { return (flags & INSIDE) != 0; }

        public boolean tribe() { return (flags & TRIBE) != 0; }
    }

    /** Whether the player owns this Nest. */
    public boolean owner() {
        return shell.owner();
    }

    /**
     * What is marked on one: whether it is a hero, starred, new since its owner last looked, an alpha, or has a part to choose ({@code BondGrowth}); its bond, 0 to 100; the days it
     * has been with its owner, -1 where nobody noted when it came; and the kind of land it came from ({@code Box.land}), or "".
     */
    public record Marks(int flags, int bond, int days, String land) {
        public static final int HERO = 1, STAR = 2, NEW = 4, ALPHA = 8, GROWS = 16;
        public static final Marks NONE = new Marks(0, 0, -1, "");
        public static final StreamCodec<ByteBuf, Marks> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Marks::flags, ByteBufCodecs.VAR_INT, Marks::bond,
                ByteBufCodecs.VAR_INT, Marks::days, ByteBufCodecs.STRING_UTF8, Marks::land, Marks::new);

        public boolean has(int flag) { return (flags & flag) != 0; }

        public Marks with(int flag) { return new Marks(flags | flag, bond, days, land); }
    }

    /**
     * One creature. {@code role} is the Nest role a resident works at, "" for none. {@code clock} is for one that is
     * recovering from fainting: seconds left, negative while it waits for food, 0 for every other.
     * {@code might} is its Might, 0 when its body isn't known.
     */
    public record Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here, String role, List<String> seasoned, int clock, int might, Marks marks) {
        /** Its work pips, long service counted: the way every card and list rates it. */
        public java.util.Map<String, dev.primordia.core.nest.NestRoles.Rating> ratings() {
            return genome.map(g -> dev.primordia.core.nest.NestService.with(dev.primordia.neoforge.job.Jobs.rate(g), seasoned)).orElse(java.util.Map.of());
        }

        public Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here, String role) {
            this(place, id, name, genome, health, here, role, List.of(), 0, 0, Marks.NONE);
        }

        public Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here) {
            this(place, id, name, genome, health, here, "");
        }

        public Row role(String to) {
            return new Row(place, id, name, genome, health, here, to, seasoned, clock, might, marks);
        }

        public boolean recovers() { return clock != 0; }

        public Row recovering(int clock) {
            return new Row(place, id, name, genome, health, false, role, seasoned, clock, might, marks);
        }

        public Row might(double might) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, genome.isEmpty() ? 0 : dev.primordia.core.companion.Might.shown(might), marks);
        }

        public Row health(float health) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, might, marks);
        }

        public Row marks(Marks marks) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, might, marks);
        }

        public Row hero(boolean hero) { return hero ? marks(marks.with(Marks.HERO)) : this; }

        public boolean hero() { return marks.has(Marks.HERO); }

        public boolean star() { return marks.has(Marks.STAR); }

        public boolean fresh() { return marks.has(Marks.NEW); }

        public boolean grows() { return marks.has(Marks.GROWS); }

        public boolean alpha() { return marks.has(Marks.ALPHA); }

        /** With the roles it is Seasoned in, from its days of service. */
        public Row service(java.util.Map<String, Integer> days) {
            return new Row(place, id, name, genome, health, here, role, dev.primordia.core.nest.NestService.seasoned(days), clock, might, marks);
        }

        private static final StreamCodec<ByteBuf, Row> BODY = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Row::place,
                UUIDUtil.STREAM_CODEC, Row::id,
                ByteBufCodecs.STRING_UTF8, Row::name,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), Row::genome,
                ByteBufCodecs.FLOAT, Row::health,
                ByteBufCodecs.BOOL, Row::here,
                Row::new);
        public static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(
                BODY, r -> r, ByteBufCodecs.STRING_UTF8, Row::role, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Row::seasoned, ByteBufCodecs.VAR_INT, Row::clock, ByteBufCodecs.VAR_INT, Row::might, Marks.CODEC, Row::marks,
                (r, role, seasoned, clock, might, marks) -> new Row(r.place, r.id, r.name, r.genome, r.health, r.here, role, seasoned, clock, might, marks));
    }

    public long count(int place) {
        return rows.stream().filter(r -> r.place() == place).count();
    }

    public static final Type<OpenCreaturesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_creatures"));

    public static final StreamCodec<ByteBuf, OpenCreaturesPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenCreaturesPayload::pos,
            Shell.CODEC, OpenCreaturesPayload::shell,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::packLimit,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::nestCapacity,
            ByteBufCodecs.VAR_INT, OpenCreaturesPayload::storageCapacity,
            Row.CODEC.apply(ByteBufCodecs.list()), OpenCreaturesPayload::rows,
            OpenCreaturesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
