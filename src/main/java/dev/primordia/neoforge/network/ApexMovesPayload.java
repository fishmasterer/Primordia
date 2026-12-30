package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: the apexes this player has dealt with, and the move of theirs that is ready ({@link dev.primordia.core.tribe.ApexMove}).
 *
 * @param won      by land, and which way
 * @param ready    the move's place in the list, or -1 with none
 * @param unlocked whether they may use them yet
 * @param rests    ticks until one may be used
 * @param busy     whether one is under way, or their anchor lies somewhere
 */
public record ApexMovesPayload(List<Won> won, int ready, boolean unlocked, int rests, boolean busy) implements CustomPacketPayload {
    /** How it ended with an apex: an old save may not know. */
    public static final int UNKNOWN = 0, FRIEND = 1, BEATEN = 2;
    /** The Nether's apex, which has no land of the twelve. */
    public static final String NETHER = "NETHER";

    public record Won(String land, int way) {}

    public static final ApexMovesPayload NONE = new ApexMovesPayload(List.of(), -1, false, 0, false);
    public static final Type<ApexMovesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_moves"));
    public static final StreamCodec<FriendlyByteBuf, ApexMovesPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeCollection(m.won, (bb, w) -> {
            bb.writeUtf(w.land);
            bb.writeVarInt(w.way);
        });
        b.writeVarInt(m.ready + 1);
        b.writeBoolean(m.unlocked);
        b.writeVarInt(m.rests);
        b.writeBoolean(m.busy);
    }, b -> new ApexMovesPayload(b.readList(bb -> new Won(bb.readUtf(), bb.readVarInt())), b.readVarInt() - 1, b.readBoolean(), b.readVarInt(), b.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
