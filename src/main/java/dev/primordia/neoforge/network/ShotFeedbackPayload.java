package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: what became of your Space weapon part's shot. {@code shot} is the {@code Shot}'s place in its list. */
public record ShotFeedbackPayload(int event, int shot) implements CustomPacketPayload {
    /** Wound up; left; lost before it left; and, weakest first, what the bolt did. The last: pressed while overheated. */
    public static final int CHARGE = 0, FIRED = 1, LOST = 2, HIT = 3, KNOCKED_OUT = 4, KILLED = 5, TOO_HOT = 6;

    public static final Type<ShotFeedbackPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shot_feedback"));
    public static final StreamCodec<ByteBuf, ShotFeedbackPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShotFeedbackPayload::event, ByteBufCodecs.VAR_INT, ShotFeedbackPayload::shot, ShotFeedbackPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
