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
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client, just before {@link TotemTabsPayload}: a town's crews with their shares and leaders, and the bodies
 * of the befriended creatures who live there, its Houses with who lives in each, and who comes next. {@code town} is false for a tribe without a town, which has none.
 */
public record TownCrewsPayload(boolean town, List<Crew> crews, List<Friend> friends, List<Home> homes, Next next, List<Kind> kinds) implements CustomPacketPayload {
    public static final TownCrewsPayload NONE = new TownCrewsPayload(false, List.of(), List.of(), List.of(), Next.NONE, List.of());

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

    /** One crew: how many the town's buildings ask for, or {@link #YOURS} where the player set its number, who leads it, what the leader adds to its work, in percent, whether it works better today for yesterday's goal, and today's. */
    public record Crew(String job, int asked, Optional<UUID> leader, int bonus, boolean better, Aim aim) {
        public static final int YOURS = -1;
        static final StreamCodec<ByteBuf, Crew> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Crew::job,
                ByteBufCodecs.VAR_INT, Crew::asked,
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

    /** What the people of a city look like, by its id, with its name; the town's own kind is "". */
    public record Kind(String city, String name, Optional<Genome> body) {
        static final StreamCodec<ByteBuf, Kind> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Kind::city,
                ByteBufCodecs.STRING_UTF8, Kind::name,
                ByteBufCodecs.optional(ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME)), Kind::body,
                Kind::new);
    }

    /** Who comes to live here next: how many are on their way, how many the next dawn brings, and why nobody comes, a {@code Newcomers.Stop}, or "". */
    public record Next(int waiting, int dawn, String stop) {
        public static final Next NONE = new Next(0, 0, "");
        static final StreamCodec<ByteBuf, Next> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Next::waiting, ByteBufCodecs.VAR_INT, Next::dawn, ByteBufCodecs.STRING_UTF8, Next::stop, Next::new);
    }

    /** Somebody who lives in a House: the id of the city whose kind they are, or "", and the job they are skilled at, or "". */
    public record Lodger(UUID id, String city, String skill) {
        static final StreamCodec<ByteBuf, Lodger> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Lodger::id, ByteBufCodecs.STRING_UTF8, Lodger::city, ByteBufCodecs.STRING_UTF8, Lodger::skill, Lodger::new);
    }

    /** How good a House is: its level, the citizens it would hold at the next one, or 0 at the last, and what makes it comfortable ({@code Comfort}), or "". */
    public record Quality(int level, int next, String comfort) {
        static final StreamCodec<ByteBuf, Quality> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Quality::level, ByteBufCodecs.VAR_INT, Quality::next, ByteBufCodecs.STRING_UTF8, Quality::comfort, Quality::new);
    }

    /** Where a House stands: the middle of its floor, and the ground before its front. */
    public record Place(BlockPos middle, BlockPos door) {
        static final StreamCodec<ByteBuf, Place> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Place::middle, BlockPos.STREAM_CODEC, Place::door, Place::new);
    }

    /** A finished House: its plot, its name's word and number ({@code HouseNames}), its places, who lives there, how good it is and where it stands. */
    public record Home(String plot, String word, int nth, int places, List<Lodger> living, Quality quality, Place place) {
        static final StreamCodec<ByteBuf, Home> CODEC = NeoForgeStreamCodecs.composite(
                ByteBufCodecs.STRING_UTF8, Home::plot,
                ByteBufCodecs.STRING_UTF8, Home::word,
                ByteBufCodecs.VAR_INT, Home::nth,
                ByteBufCodecs.VAR_INT, Home::places,
                Lodger.CODEC.apply(ByteBufCodecs.list()), Home::living,
                Quality.CODEC, Home::quality,
                Place.CODEC, Home::place,
                Home::new);

        public boolean comfortable() {
            return !quality.comfort().isEmpty();
        }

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
            Next.CODEC, TownCrewsPayload::next,
            Kind.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::kinds,
            TownCrewsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
