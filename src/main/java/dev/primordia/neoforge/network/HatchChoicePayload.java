package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: the hatch choice at the Nest at {@code pos}. The server checks everything again. */
public record HatchChoicePayload(BlockPos pos, boolean sea) implements CustomPacketPayload {
    public static final Type<HatchChoicePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hatch_choice"));
    public static final StreamCodec<ByteBuf, HatchChoicePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, HatchChoicePayload::pos,
            ByteBufCodecs.BOOL, HatchChoicePayload::sea,
            HatchChoicePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(HatchChoicePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.entity.NestBlock.chooseHatch(p, msg.pos(), msg.sea());
        });
    }
}
