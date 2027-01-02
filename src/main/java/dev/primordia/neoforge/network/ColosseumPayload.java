package dev.primordia.neoforge.network;

import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.contest.ChampionshipsData;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server → client: opens a colosseum's screen, at its colosseum keeper and between the rounds of a championship.
 *
 * @param name     the city's
 * @param contest  the championship that is open, with the player's heroes in it
 * @param standing how far the player is in it
 * @param heroes   which of the fighters are the player's heroes, by their number
 * @param bodies   the fighters' bodies, by species
 * @param places   other cities that hold one, a line for each
 * @param enters   who can enter, and who does
 * @param watch    whether somebody else fights here now, for the player to watch
 */
public record ColosseumPayload(UUID city, String name, Optional<Championship> contest, Standing standing, List<Integer> heroes, Map<UUID, Genome> bodies, List<String> places, Enters enters, boolean watch) implements CustomPacketPayload {
    private static final StreamCodec<ByteBuf, Optional<UUID>> HERO = ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC);

    /**
     * @param round    the round that is next, from 0
     * @param in       who is still in, by number
     * @param entered  whether the player has fought in it already, and loses by leaving
     * @param won      championships the player has won
     * @param staked   what their bets so far pay if they win it all
     * @param money    what they have on them
     * @param paidDay  whether they were paid for a practice fight today
     * @param above    how many classes their body is above the one it is held for
     */
    public record Standing(int round, List<Integer> in, boolean entered, int won, int staked, int money, boolean paidDay, int above) {
        static final StreamCodec<ByteBuf, Standing> STREAM_CODEC = StreamCodec.of((b, s) -> {
            ByteBufCodecs.VAR_INT.encode(b, s.round);
            NUMBERS.encode(b, s.in);
            ByteBufCodecs.BOOL.encode(b, s.entered);
            ByteBufCodecs.VAR_INT.encode(b, s.won);
            ByteBufCodecs.VAR_INT.encode(b, s.staked);
            ByteBufCodecs.VAR_INT.encode(b, s.money);
            ByteBufCodecs.BOOL.encode(b, s.paidDay);
            ByteBufCodecs.VAR_INT.encode(b, s.above);
        }, b -> new Standing(ByteBufCodecs.VAR_INT.decode(b), NUMBERS.decode(b), ByteBufCodecs.BOOL.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.BOOL.decode(b), ByteBufCodecs.VAR_INT.decode(b)));
    }

    /**
     * One who can enter.
     *
     * @param hero  empty for the player themselves
     * @param fit   a line on how their body suits the contest
     * @param above how many classes it is above the one it is held for
     */
    public record Choice(Optional<UUID> hero, String name, Component fit, int above) {
        static final StreamCodec<ByteBuf, Choice> STREAM_CODEC = StreamCodec.composite(HERO, Choice::hero, ByteBufCodecs.STRING_UTF8, Choice::name, ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC, Choice::fit,
                ByteBufCodecs.VAR_INT, Choice::above, Choice::new);
    }

    /**
     * @param choices the player first and then their heroes, before they have entered. Empty once they have
     * @param hero    the hero who stands in for them, or would, and {@code name} what that one is called; empty if they fight themselves
     */
    public record Enters(List<Choice> choices, Optional<UUID> hero, String name) {
        public static final Enters NOBODY = new Enters(List.of(), Optional.empty(), "");
        static final StreamCodec<ByteBuf, Enters> STREAM_CODEC = StreamCodec.composite(Choice.STREAM_CODEC.apply(ByteBufCodecs.list(ColosseumRules.HEROES + 1)), Enters::choices, HERO, Enters::hero, ByteBufCodecs.STRING_UTF8, Enters::name, Enters::new);
    }

    private static final StreamCodec<ByteBuf, List<Integer>> NUMBERS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(Championship.FIGHTERS));
    public static final Type<ColosseumPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "colosseum"));
    private static final StreamCodec<ByteBuf, Optional<Championship>> CONTEST = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(ChampionshipsData.CHAMPIONSHIP));
    private static final StreamCodec<ByteBuf, Map<UUID, Genome>> BODIES = ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    private static final StreamCodec<ByteBuf, List<String>> LINES = ByteBufCodecs.stringUtf8(256).apply(ByteBufCodecs.list(8));
    public static final StreamCodec<ByteBuf, ColosseumPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        UUIDUtil.STREAM_CODEC.encode(b, m.city);
        ByteBufCodecs.STRING_UTF8.encode(b, m.name);
        CONTEST.encode(b, m.contest);
        Standing.STREAM_CODEC.encode(b, m.standing);
        NUMBERS.encode(b, m.heroes);
        BODIES.encode(b, new HashMap<>(m.bodies));
        LINES.encode(b, m.places);
        Enters.STREAM_CODEC.encode(b, m.enters);
        ByteBufCodecs.BOOL.encode(b, m.watch);
    }, b -> new ColosseumPayload(UUIDUtil.STREAM_CODEC.decode(b), ByteBufCodecs.STRING_UTF8.decode(b), CONTEST.decode(b), Standing.STREAM_CODEC.decode(b), NUMBERS.decode(b), BODIES.decode(b), LINES.decode(b), Enters.STREAM_CODEC.decode(b), ByteBufCodecs.BOOL.decode(b)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
