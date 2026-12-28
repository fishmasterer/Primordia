package dev.primordia.neoforge.network;

import dev.primordia.core.battle.Side;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/** What is told of blows and braces by sides: see {@code neoforge.form.OwnHands}. */
public final class HandsPayloads {
    private HandsPayloads() {}

    /** A side, or none, as a small number. */
    private static final StreamCodec<ByteBuf, Byte> SIDE = ByteBufCodecs.BYTE;

    private static byte of(@Nullable Side s) {
        return (byte) (s == null ? -1 : s.ordinal());
    }

    @Nullable
    private static Side side(byte b) {
        return b < 0 || b >= Side.values().length ? null : Side.values()[b];
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id));
    }

    /** Client → server: the player draws a blow back to a side, lets it go, puts it away, or turns their brace to a side (or to none). */
    public record Does(byte what, byte to) implements CustomPacketPayload {
        public static final byte DRAW = 0, LOOSE = 1, AWAY = 2, BRACE = 3;
        public static final Type<Does> TYPE = HandsPayloads.type("hands_do");
        public static final StreamCodec<ByteBuf, Does> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BYTE, Does::what, SIDE, Does::to, Does::new);

        public Does(byte what, @Nullable Side side) {
            this(what, of(side));
        }

        @Nullable
        public Side side() { return HandsPayloads.side(to); }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: whether this player fights by sides now. */
    public record On(boolean on) implements CustomPacketPayload {
        public static final Type<On> TYPE = HandsPayloads.type("hands_on");
        public static final StreamCodec<ByteBuf, On> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, On::on, On::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: what a player near is seen to do with their hands, themselves included.
     *
     * @param ticks how long a blow is drawn for at least
     */
    public record Shown(int player, byte what, byte to, int ticks) implements CustomPacketPayload {
        public static final byte NOTHING = 0, DRAWS = 1, STRIKES = 2, BRACES = 3;
        public static final Type<Shown> TYPE = HandsPayloads.type("hands_shown");
        public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Shown::player, ByteBufCodecs.BYTE, Shown::what, SIDE, Shown::to, ByteBufCodecs.VAR_INT, Shown::ticks, Shown::new);

        public Shown(int player, byte what, @Nullable Side side, int ticks) {
            this(player, what, of(side), ticks);
        }

        @Nullable
        public Side side() { return HandsPayloads.side(to); }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Server → client: somebody draws a blow at this player.
     *
     * @param from their entity id
     * @param in   ticks until it lands
     * @param to   the side to brace on, as the player has it, or none if any will do
     * @param step whether to step away from it, and not brace
     */
    public record Comes(int from, int in, byte to, boolean step) implements CustomPacketPayload {
        public static final Type<Comes> TYPE = HandsPayloads.type("hands_comes");
        public static final StreamCodec<ByteBuf, Comes> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Comes::from, ByteBufCodecs.VAR_INT, Comes::in, SIDE, Comes::to, ByteBufCodecs.BOOL, Comes::step, Comes::new);

        public Comes(int from, int in, @Nullable Side side, boolean step) {
            this(from, in, of(side), step);
        }

        @Nullable
        public Side side() { return HandsPayloads.side(to); }

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
