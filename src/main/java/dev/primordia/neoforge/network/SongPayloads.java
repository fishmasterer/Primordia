package dev.primordia.neoforge.network;

import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Beat;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.SongMatches;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The song match over the network ({@link SongMatches}). The calls themselves are {@link RhythmCallPayload}s. */
public final class SongPayloads {
    private SongPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, name));
    }

    /** Somebody near who can be challenged. {@code song}: to a song now. {@code tribe}: the tribe whose chief they are, for a bout, or "". */
    public record Near(UUID id, String name, boolean song, String tribe) {}

    /** Server → client: opens the choice of what to play and with whom. {@code practice}: practising alone is a choice too. */
    public record Ask(BlockPos at, List<Near> near, boolean practice) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = SongPayloads.type("song_ask");
        public static final StreamCodec<FriendlyByteBuf, Ask> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeBlockPos(m.at);
            b.writeCollection(m.near, (o, n) -> { o.writeUUID(n.id); o.writeUtf(n.name); o.writeBoolean(n.song); o.writeUtf(n.tribe); });
            b.writeBoolean(m.practice);
        }, b -> new Ask(b.readBlockPos(), b.readList(i -> new Near(i.readUUID(), i.readUtf(), i.readBoolean(), i.readUtf())), b.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** What one side puts in, and whether they have accepted. */
    public record Side(String name, int dna, List<ItemStack> items, boolean yes) {}

    /**
     * Server → client: the match being agreed on, as it stands. {@code revision} goes up with every change, and an acceptance
     * names the one it is for, so nobody accepts something they haven't seen.
     */
    public record Table(BlockPos at, UUID other, int revision, boolean joined, int tune, boolean mayStake, Side you, Side them) implements CustomPacketPayload {
        public static final Type<Table> TYPE = SongPayloads.type("song_table");
        public static final StreamCodec<RegistryFriendlyByteBuf, Table> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeBlockPos(m.at);
            b.writeUUID(m.other);
            b.writeVarInt(m.revision);
            b.writeBoolean(m.joined);
            b.writeVarInt(m.tune);
            b.writeBoolean(m.mayStake);
            side(b, m.you);
            side(b, m.them);
        }, b -> new Table(b.readBlockPos(), b.readUUID(), b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readBoolean(), side(b), side(b)));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static void side(RegistryFriendlyByteBuf b, Side s) {
        b.writeUtf(s.name);
        b.writeVarInt(s.dna);
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(b, s.items);
        b.writeBoolean(s.yes);
    }

    private static Side side(RegistryFriendlyByteBuf b) {
        return new Side(b.readUtf(), b.readVarInt(), ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(b), b.readBoolean());
    }

    /** Server → client: the match being agreed on is off, or has begun. */
    public record Shut() implements CustomPacketPayload {
        public static final Type<Shut> TYPE = SongPayloads.type("song_shut");
        public static final StreamCodec<FriendlyByteBuf, Shut> STREAM_CODEC = StreamCodec.unit(new Shut());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: something done at the table. {@code a} and {@code b} are what each kind says. */
    public record Act(int what, int a, int b) implements CustomPacketPayload {
        /** The DNA put in is {@code a}; {@code b} of what is in pack slot {@code a} go in; {@code b} of the stack at {@code a} come out; the song is {@code a}; accepting revision {@code a}. */
        public static final int DNA = 0, PUT = 1, BACK = 2, TUNE = 3, YES = 4, LEAVE = 5;
        public static final Type<Act> TYPE = SongPayloads.type("song_act");
        public static final StreamCodec<FriendlyByteBuf, Act> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeVarInt(m.what);
            b.writeVarInt(m.a);
            b.writeVarInt(m.b);
        }, b -> new Act(b.readVarInt(), b.readVarInt(), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: asks {@code who} for a song match, or joins theirs if they asked first. */
    public record Invite(UUID who) implements CustomPacketPayload {
        public static final Type<Invite> TYPE = SongPayloads.type("song_invite");
        public static final StreamCodec<FriendlyByteBuf, Invite> STREAM_CODEC = StreamCodec.ofMember((m, b) -> b.writeUUID(m.who), b -> new Invite(b.readUUID()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: practise alone at the Totem the player stands at. */
    public record Practise() implements CustomPacketPayload {
        public static final Type<Practise> TYPE = SongPayloads.type("song_practise");
        public static final StreamCodec<FriendlyByteBuf, Practise> STREAM_CODEC = StreamCodec.unit(new Practise());

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: how the call that began at {@code start} went, in the order it happened, judged on the player's own clock. */
    public record Played(long start, List<Beat> beats) implements CustomPacketPayload {
        /** More than any call can hold ({@link SongMatchRules#mostBeats}). */
        private static final int MOST = 512;
        public static final Type<Played> TYPE = SongPayloads.type("song_played");
        public static final StreamCodec<FriendlyByteBuf, Played> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeVarLong(m.start);
            int n = Math.min(MOST, m.beats.size());
            b.writeVarInt(n);
            for (Beat x : m.beats.subList(0, n)) { b.writeByte(x.note()); b.writeShort(x.offsetMs()); }
        }, b -> {
            long start = b.readVarLong();
            int n = b.readVarInt();
            if (n < 0 || n > MOST) throw new io.netty.handler.codec.DecoderException("Too many beats: " + n);
            List<Beat> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) out.add(new Beat(b.readByte(), b.readShort()));
            return new Played(start, out);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static void score(FriendlyByteBuf b, Score s) {
        for (int n : new int[]{s.points(), s.perfect(), s.good(), s.missed(), s.strays(), s.run(), s.best()}) b.writeVarInt(n);
    }

    private static Score score(FriendlyByteBuf b) {
        return new Score(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    /**
     * Server → client: the scores so far, to both players and whoever watches. {@code you}: the first is the one it is sent to.
     * {@code call} is 0 when the match is over, which takes the scores away.
     */
    public record Scores(boolean you, String a, String b, Score as, Score bs, int call, int calls, int tune) implements CustomPacketPayload {
        public static final Type<Scores> TYPE = SongPayloads.type("song_scores");
        public static final StreamCodec<FriendlyByteBuf, Scores> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeBoolean(m.you);
            b.writeUtf(m.a);
            b.writeUtf(m.b);
            score(b, m.as);
            score(b, m.bs);
            b.writeVarInt(m.call);
            b.writeVarInt(m.calls);
            b.writeVarInt(m.tune);
        }, b -> new Scores(b.readBoolean(), b.readUtf(), b.readUtf(), score(b), score(b), b.readVarInt(), b.readVarInt(), b.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: a player's match is over.
     *
     * @param at      the Totem it was played at
     * @param outcome 1 won, 0 a tie, -1 lost
     * @param dna     and {@code items}: what is theirs now, of what was put in
     */
    public record Over(BlockPos at, int outcome, UUID other, String name, Score you, Score them, int dna, List<ItemStack> items, boolean staked) implements CustomPacketPayload {
        public static final Type<Over> TYPE = SongPayloads.type("song_over");
        public static final StreamCodec<RegistryFriendlyByteBuf, Over> STREAM_CODEC = StreamCodec.ofMember((m, b) -> {
            b.writeBlockPos(m.at);
            b.writeByte(m.outcome);
            b.writeUUID(m.other);
            b.writeUtf(m.name);
            score(b, m.you);
            score(b, m.them);
            b.writeVarInt(m.dna);
            ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(b, m.items);
            b.writeBoolean(m.staked);
        }, b -> new Over(b.readBlockPos(), b.readByte(), b.readUUID(), b.readUtf(), score(b), score(b), b.readVarInt(), ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(b), b.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private interface Told<T> { void by(ServerPlayer p, T msg); }

    private static <T extends CustomPacketPayload> void server(PayloadRegistrar r, CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Told<T> told) {
        r.playToServer(type, codec, (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) told.by(p, msg); }));
    }

    public static void register(PayloadRegistrar r) {
        r.playToClient(Ask.TYPE, Ask.STREAM_CODEC, (m, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SongClient.ask(m)));
        r.playToClient(Table.TYPE, Table.STREAM_CODEC, (m, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SongClient.table(m)));
        r.playToClient(Shut.TYPE, Shut.STREAM_CODEC, (m, ctx) -> ctx.enqueueWork(dev.primordia.neoforge.client.SongClient::shut));
        r.playToClient(Scores.TYPE, Scores.STREAM_CODEC, (m, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SongClient.scores(m)));
        r.playToClient(Over.TYPE, Over.STREAM_CODEC, (m, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SongClient.over(m)));
        server(r, Act.TYPE, Act.STREAM_CODEC, (p, m) -> SongMatches.act(p, m.what, m.a, m.b));
        server(r, Invite.TYPE, Invite.STREAM_CODEC, (p, m) -> SongMatches.invite(p, m.who));
        server(r, Practise.TYPE, Practise.STREAM_CODEC, (p, m) -> SongMatches.practise(p));
        server(r, Played.TYPE, Played.STREAM_CODEC, (p, m) -> SongMatches.played(p, m.start, m.beats));
    }
}
