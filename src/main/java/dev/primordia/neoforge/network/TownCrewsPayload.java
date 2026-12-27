package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client, just before {@link TotemTabsPayload}: a town's crews with their shares and leaders, and the bodies
 * of the befriended creatures who live there, its Houses with who lives in each, and how many families are on their way to it. {@code town} is false for a tribe without a town, which has none.
 */
public record TownCrewsPayload(boolean town, List<Crew> crews, List<Friend> friends, List<Home> homes, int coming, List<Kind> kinds) implements CustomPacketPayload {
    public static final TownCrewsPayload NONE = new TownCrewsPayload(false, List.of(), List.of(), List.of(), 0, List.of());

    /**
     * A crew's goal and specialty.
     *
     * @param state     "open" to set one, "set", "met", "missed", "other" (another crew has today's), "late", "nothing" to do, or "" for a crew without goals
     * @param target    how much today's goal asks, or would
     * @param building  the building to finish in its place, or ""
     * @param goals     how many it met under a leader
     * @param specialty the id of its specialty, or ""
     */
    public record Aim(String state, int target, String building, int got, int goals, String specialty) {
        static final StreamCodec<ByteBuf, Aim> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Aim::state,
                ByteBufCodecs.VAR_INT, Aim::target,
                ByteBufCodecs.STRING_UTF8, Aim::building,
                ByteBufCodecs.VAR_INT, Aim::got,
                ByteBufCodecs.VAR_INT, Aim::goals,
                ByteBufCodecs.STRING_UTF8, Aim::specialty,
                Aim::new);
    }

    /** One crew: its share in blocks, who leads it, what the leader adds to its work, in percent, whether it works better today for yesterday's goal, and today's. */
    public record Crew(String job, int share, Optional<UUID> leader, int bonus, boolean better, Aim aim) {
        static final StreamCodec<ByteBuf, Crew> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Crew::job,
                ByteBufCodecs.VAR_INT, Crew::share,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Crew::leader,
                ByteBufCodecs.VAR_INT, Crew::bonus,
                ByteBufCodecs.BOOL, Crew::better,
                Aim.CODEC, Crew::aim,
                Crew::new);
    }

    /** A befriended creature of the town: its body, and the jobs it could lead. */
    public record Friend(UUID id, Optional<Genome> genome, List<String> can) {
        static final StreamCodec<ByteBuf, Friend> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Friend::id,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), Friend::genome,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Friend::can,
                Friend::new);
    }

    /** Something a family would like, and whether its home has it. */
    public record Want(String id, boolean met) {
        static final StreamCodec<ByteBuf, Want> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Want::id, ByteBufCodecs.BOOL, Want::met, Want::new);
    }

    /**
     * How a family stands: its step, the days it already had what the next one takes, whether it gives its trade's help now, and
     * whether the players did it a favour. An unwilling one was taken by force and takes longer.
     */
    public record Stand(String step, int days, boolean helps, boolean owed, boolean unwilling) {
        static final StreamCodec<ByteBuf, Stand> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Stand::step, ByteBufCodecs.VAR_INT, Stand::days, ByteBufCodecs.BOOL, Stand::helps, ByteBufCodecs.BOOL, Stand::owed, ByteBufCodecs.BOOL, Stand::unwilling, Stand::new);
    }

    /** A favour a family waits for: what it is, how many days it still waits, and the job of the crew that is at it, or "". */
    public record Ask(String kind, int days, String crew) {
        static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Ask::kind, ByteBufCodecs.VAR_INT, Ask::days, ByteBufCodecs.STRING_UTF8, Ask::crew, Ask::new);
    }

    /** A family ({@code core.civ.family.Family}): its trade's job, how it stands, its wants, the id of the city it is from, or "", and what it asks. */
    public record Family(String trade, Stand stand, List<Want> wants, String city, Optional<Ask> ask) {
        static final StreamCodec<ByteBuf, Family> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Family::trade,
                Stand.CODEC, Family::stand,
                Want.CODEC.apply(ByteBufCodecs.list()), Family::wants,
                ByteBufCodecs.STRING_UTF8, Family::city,
                ByteBufCodecs.optional(Ask.CODEC), Family::ask,
                Family::new);

        public int met() {
            return (int) wants.stream().filter(Want::met).count();
        }
    }

    /** What the people of a city look like, by its id, with its name; the town's own kind is "". */
    public record Kind(String city, String name, Optional<Genome> body) {
        static final StreamCodec<ByteBuf, Kind> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Kind::city,
                ByteBufCodecs.STRING_UTF8, Kind::name,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), Kind::body,
                Kind::new);
    }

    /** A finished House: its plot, its name's word and number ({@code HouseNames}), its places, who lives there and their family. */
    public record Home(String plot, String word, int nth, int places, List<UUID> living, Optional<Family> family) {
        static final StreamCodec<ByteBuf, Home> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Home::plot,
                ByteBufCodecs.STRING_UTF8, Home::word,
                ByteBufCodecs.VAR_INT, Home::nth,
                ByteBufCodecs.VAR_INT, Home::places,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), Home::living,
                ByteBufCodecs.optional(Family.CODEC), Home::family,
                Home::new);

        public int free() {
            return Math.max(0, places - living.size());
        }
    }

    public static final Type<TownCrewsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_crews"));
    public static final StreamCodec<ByteBuf, TownCrewsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TownCrewsPayload::town,
            Crew.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::crews,
            Friend.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::friends,
            Home.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::homes,
            ByteBufCodecs.VAR_INT, TownCrewsPayload::coming,
            Kind.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::kinds,
            TownCrewsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
