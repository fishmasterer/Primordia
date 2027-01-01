package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: an unhatched player used a Nest. Shows the choice between beginning in the sea (the Tide Pool)
 * and on land. {@code sea} says whether a sea start is possible here: the stage is enabled and there is water by
 * the Nest; {@code seaReason} is the lang key explaining why not, when it isn't.
 */
public record OpenHatchChoicePayload(BlockPos pos, boolean sea, String seaReason, String habit) implements CustomPacketPayload {
    public static final Type<OpenHatchChoicePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_hatch_choice"));
    public static final StreamCodec<ByteBuf, OpenHatchChoicePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenHatchChoicePayload::pos,
            ByteBufCodecs.BOOL, OpenHatchChoicePayload::sea,
            ByteBufCodecs.STRING_UTF8, OpenHatchChoicePayload::seaReason,
            ByteBufCodecs.STRING_UTF8, OpenHatchChoicePayload::habit,
            OpenHatchChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
