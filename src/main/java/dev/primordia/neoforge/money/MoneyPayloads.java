package dev.primordia.neoforge.money;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** The money's messages. A client only ever asks; every number is the server's. */
public final class MoneyPayloads {
    private MoneyPayloads() {}

    /** Server → client: what your purse holds. {@code moved} is what has just come in or gone out, for the HUD, or 0. */
    public record Balance(int balance, int moved) implements CustomPacketPayload {
        public static final Type<Balance> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "money_balance"));
        public static final StreamCodec<ByteBuf, Balance> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Balance::balance, ByteBufCodecs.INT, Balance::moved, Balance::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: the purse screen ({@link Money#screen}). {@code open} shows it; without it an open one is brought up to date. */
    public record Show(CompoundTag screen, boolean open) implements CustomPacketPayload {
        public static final Type<Show> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "money_show"));
        public static final StreamCodec<ByteBuf, Show> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.COMPOUND_TAG, Show::screen, ByteBufCodecs.BOOL, Show::open, Show::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client → server: {@code open} the purse screen, {@code pay} a player, pay into the town {@code fund}, {@code payout} from it to a member, or change {@code emeralds}. */
    public record Act(String act, UUID to, int n) implements CustomPacketPayload {
        public static final UUID NOBODY = new UUID(0, 0);
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "money_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), Act::act, UUIDUtil.STREAM_CODEC, Act::to, ByteBufCodecs.VAR_INT, Act::n, Act::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
