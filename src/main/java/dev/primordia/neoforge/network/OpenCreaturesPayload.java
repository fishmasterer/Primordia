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

    /** What the frame around both tabs shows: whose Nest, whether it is the player's home, and its level. */
    public record Shell(boolean owner, String ownerName, boolean home, int level, int flags, List<UUID> kin) {
        /** The Nest is the player's tribe camp; the player leads a tribe (stats show on hover); the player has a town, so they can have heroes. */
        public static final int CAMP = 1, TRIBE = 2, TOWN = 4;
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

        public boolean tribe() { return (flags & TRIBE) != 0; }
    }

    /** Whether the player owns this Nest. */
    public boolean owner() {
        return shell.owner();
    }

    /**
     * One creature. {@code role} is the Nest role a resident works at, "" for none. {@code clock} is for one that is
     * recovering from fainting: seconds left, negative while it waits for food, 0 for every other.
     * {@code might} is its Might, 0 when its body isn't known. {@code hero}: it is one of the player's heroes.
     */
    public record Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here, String role, List<String> seasoned, int clock, int might, boolean hero) {
        /** Its work pips, long service counted: the way every card and list rates it. */
        public java.util.Map<String, dev.primordia.core.nest.NestRoles.Rating> ratings() {
            return genome.map(g -> dev.primordia.core.nest.NestService.with(dev.primordia.neoforge.job.Jobs.rate(g), seasoned)).orElse(java.util.Map.of());
        }

        public Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here, String role) {
            this(place, id, name, genome, health, here, role, List.of(), 0, 0, false);
        }

        public Row(int place, UUID id, String name, Optional<Genome> genome, float health, boolean here) {
            this(place, id, name, genome, health, here, "");
        }

        public Row role(String to) {
            return new Row(place, id, name, genome, health, here, to, seasoned, clock, might, hero);
        }

        public boolean recovers() { return clock != 0; }

        public Row recovering(int clock) {
            return new Row(place, id, name, genome, health, false, role, seasoned, clock, might, hero);
        }

        public Row might(double might) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, genome.isEmpty() ? 0 : dev.primordia.core.companion.Might.shown(might), hero);
        }

        public Row health(float health) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, might, hero);
        }

        public Row hero(boolean hero) {
            return new Row(place, id, name, genome, health, here, role, seasoned, clock, might, hero);
        }

        /** With the roles it is Seasoned in, from its days of service. */
        public Row service(java.util.Map<String, Integer> days) {
            return new Row(place, id, name, genome, health, here, role, dev.primordia.core.nest.NestService.seasoned(days), clock, might, hero);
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
                BODY, r -> r, ByteBufCodecs.STRING_UTF8, Row::role, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Row::seasoned, ByteBufCodecs.VAR_INT, Row::clock, ByteBufCodecs.VAR_INT, Row::might, ByteBufCodecs.BOOL, Row::hero,
                (r, role, seasoned, clock, might, hero) -> new Row(r.place, r.id, r.name, r.genome, r.health, r.here, role, seasoned, clock, might, hero));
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
