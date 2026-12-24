package dev.primordia.neoforge.network;

import dev.primordia.core.tribe.RivalRules;
import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: how the rivals whose Totems stand near this player feel about the player's tribe, for the mark over each
 * Totem ({@code client.RivalMoodMarks}). Sent when it changes, checked once a second.
 */
public record RivalMoodsPayload(List<Mark> marks) implements CustomPacketPayload {
    public static final Type<RivalMoodsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rival_moods"));
    public static final RivalMoodsPayload EMPTY = new RivalMoodsPayload(List.of());
    /** More camps than ever stand this close together. */
    public static final int MAX = 8;

    /** One rival's Totem and its mood; {@code won} rivals show as the tribe's own. */
    public record Mark(BlockPos totem, RivalRules.Mood mood, boolean won) {
        static final StreamCodec<ByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Mark::totem,
                ByteBufCodecs.VAR_INT.map(i -> RivalRules.Mood.values()[Math.floorMod(i, RivalRules.Mood.values().length)], RivalRules.Mood::ordinal), Mark::mood,
                ByteBufCodecs.BOOL, Mark::won, Mark::new);
    }

    public static final StreamCodec<ByteBuf, RivalMoodsPayload> STREAM_CODEC =
            Mark.STREAM_CODEC.apply(ByteBufCodecs.list(MAX)).map(RivalMoodsPayload::new, RivalMoodsPayload::marks);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
