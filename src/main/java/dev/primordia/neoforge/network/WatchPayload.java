package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the spot the ship watches a player who is still human from ({@code neoforge.moment.Watching}). Where it is over that spot the
 * client works out from the clock ({@link dev.primordia.core.moment.Watch}).
 *
 * @param there   whether it watches over a spot at all
 * @param spot    the block a Nest stands in, or could
 * @param turn    how the ship is turned, in radians, as {@link dev.primordia.core.moment.Place#turn}
 * @param ahead   the way it comes from on the first morning, as a yaw in degrees
 * @param answers how often it has answered something the player did
 * @param wake    the player's first moment in this world
 */
public record WatchPayload(boolean there, BlockPos spot, float turn, float ahead, int answers, boolean wake) implements CustomPacketPayload {
    public static final Type<WatchPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "watch"));
    public static final StreamCodec<FriendlyByteBuf, WatchPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBoolean(m.there);
        b.writeBlockPos(m.spot);
        b.writeFloat(m.turn);
        b.writeFloat(m.ahead);
        b.writeVarInt(m.answers);
        b.writeBoolean(m.wake);
    }, b -> new WatchPayload(b.readBoolean(), b.readBlockPos(), b.readFloat(), b.readFloat(), b.readVarInt(), b.readBoolean()));

    public static final WatchPayload NONE = new WatchPayload(false, BlockPos.ZERO, 0, 0, 0, false);

    public WatchPayload waking() { return new WatchPayload(there, spot, turn, ahead, answers, true); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
