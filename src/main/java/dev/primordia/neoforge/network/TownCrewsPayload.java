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
 * of the befriended creatures who live there, its Houses with who lives in each, and the families that wait at its gate. {@code town} is false for a tribe without a town, which has none.
 */
public record TownCrewsPayload(boolean town, List<Crew> crews, List<Friend> friends, List<Home> homes, Optional<Gate> gate, List<Kind> kinds) implements CustomPacketPayload {
    public static final TownCrewsPayload NONE = new TownCrewsPayload(false, List.of(), List.of(), List.of(), Optional.empty(), List.of());

    /** One crew: its share in blocks, who leads it, and what the leader adds to its work, in percent. */
    public record Crew(String job, int share, Optional<UUID> leader, int bonus) {
        static final StreamCodec<ByteBuf, Crew> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Crew::job,
                ByteBufCodecs.VAR_INT, Crew::share,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), Crew::leader,
                ByteBufCodecs.VAR_INT, Crew::bonus,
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
     * A family ({@code core.civ.family.Family}): its trade's job, its step, the days it already had what the next one takes, its
     * wants, the id of the city it is from, or "", and whether it gives its trade's help now.
     */
    public record Family(String trade, String step, int days, List<Want> wants, String city, boolean helps) {
        static final StreamCodec<ByteBuf, Family> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Family::trade,
                ByteBufCodecs.STRING_UTF8, Family::step,
                ByteBufCodecs.VAR_INT, Family::days,
                Want.CODEC.apply(ByteBufCodecs.list()), Family::wants,
                ByteBufCodecs.STRING_UTF8, Family::city,
                ByteBufCodecs.BOOL, Family::helps,
                Family::new);

        public int met() {
            return (int) wants.stream().filter(Want::met).count();
        }
    }

    /** One of the families at the gate, by its name. */
    public record Waiting(String word, int nth, Family family) {
        static final StreamCodec<ByteBuf, Waiting> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Waiting::word, ByteBufCodecs.VAR_INT, Waiting::nth, Family.CODEC, Waiting::family, Waiting::new);
    }

    /** The families at the gate: how many come, the ticks until one moves in by itself, which was welcomed, or -1, and what keeps them away for now, or "". */
    public record Gate(List<Waiting> families, int people, int left, int picked, String held) {
        static final StreamCodec<ByteBuf, Gate> CODEC = StreamCodec.composite(
                Waiting.CODEC.apply(ByteBufCodecs.list()), Gate::families,
                ByteBufCodecs.VAR_INT, Gate::people,
                ByteBufCodecs.VAR_INT, Gate::left,
                ByteBufCodecs.INT, Gate::picked,
                ByteBufCodecs.STRING_UTF8, Gate::held,
                Gate::new);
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
            ByteBufCodecs.optional(Gate.CODEC), TownCrewsPayload::gate,
            Kind.CODEC.apply(ByteBufCodecs.list()), TownCrewsPayload::kinds,
            TownCrewsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
