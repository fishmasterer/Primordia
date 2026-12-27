package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Server → client: the land closes over a player who begins on land ({@code neoforge.moment.Sleeps}). Everyone near enough
 * gets it and draws the same shell from it; the player it names also gets the views. Sent again when they push or skip.
 *
 * @param player  the entity id of the sleeper
 * @param yaw     the way they look when they wake, in the game's degrees
 * @param elapsed ticks it has already played; negative: it is over
 * @param pushes  how often they have pushed at the shell
 * @param world   the world's name, shown at the end
 * @param giant   what passes in the winter
 */
public record SleepPayload(int player, BlockPos nest, float yaw, boolean shortened, boolean open, int elapsed, int pushes, String world,
                           Optional<Genome> giant) implements CustomPacketPayload {
    public static final Type<SleepPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sleep"));
    private static final int LONGEST_NAME = 128;
    private static final StreamCodec<ByteBuf, Optional<Genome>> BODY = ByteBufCodecs.optional(ByteBufCodecs.fromCodec(GenomeCodecs.GENOME));
    public static final StreamCodec<FriendlyByteBuf, SleepPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.player);
        b.writeBlockPos(m.nest);
        b.writeFloat(m.yaw);
        b.writeBoolean(m.shortened);
        b.writeBoolean(m.open);
        b.writeVarInt(m.elapsed);
        b.writeVarInt(m.pushes);
        b.writeUtf(m.world.length() > LONGEST_NAME ? m.world.substring(0, LONGEST_NAME) : m.world, LONGEST_NAME);
        BODY.encode(b, m.giant);
    }, b -> new SleepPayload(b.readVarInt(), b.readBlockPos(), b.readFloat(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readUtf(LONGEST_NAME), BODY.decode(b)));

    /** The scene stopped before its end. */
    public static SleepPayload over(int player) {
        return new SleepPayload(player, BlockPos.ZERO, 0, false, false, -1, 0, "", Optional.empty());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
