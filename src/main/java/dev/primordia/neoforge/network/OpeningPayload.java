package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Server → client: the ship has come for a player ({@code neoforge.moment.Openings}). Everyone near enough gets it and draws
 * the same ship from it; the player it names also gets the views. Sent again when they skip.
 *
 * @param player  the entity id of the player it takes
 * @param pool    the middle of the pool's surface where the stone lands
 * @param bed     the height of the lowest water there
 * @param elapsed ticks it has already played; negative: it is over
 * @param world   the world's name, shown at the end
 */
public record OpeningPayload(int player, BlockPos nest, Vec3 pool, int bed, boolean shortened, boolean open, int elapsed, String world) implements CustomPacketPayload {
    public static final Type<OpeningPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "opening"));
    private static final int LONGEST_NAME = 128;
    public static final StreamCodec<FriendlyByteBuf, OpeningPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.player);
        b.writeBlockPos(m.nest);
        b.writeVec3(m.pool);
        b.writeVarInt(m.bed);
        b.writeBoolean(m.shortened);
        b.writeBoolean(m.open);
        b.writeVarInt(m.elapsed);
        b.writeUtf(m.world.length() > LONGEST_NAME ? m.world.substring(0, LONGEST_NAME) : m.world, LONGEST_NAME);
    }, b -> new OpeningPayload(b.readVarInt(), b.readBlockPos(), b.readVec3(), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readUtf(LONGEST_NAME)));

    /** The scene stopped before its end. */
    public static OpeningPayload over(int player) {
        return new OpeningPayload(player, BlockPos.ZERO, Vec3.ZERO, 0, false, false, -1, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
