package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.progress.DailyInstincts;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server from the journal's You page: swap today's instinct {@code index} (from 0) for another, as
 * {@code /instinct reroll} does (cohesion step 8: no feature needs a command). The server checks the daily limit.
 */
public record RerollInstinctPayload(int index) implements CustomPacketPayload {
    public static final Type<RerollInstinctPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "reroll_instinct"));
    public static final StreamCodec<ByteBuf, RerollInstinctPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RerollInstinctPayload::index, RerollInstinctPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(RerollInstinctPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p)
                DailyInstincts.reroll(p, msg.index()).ifPresent(why -> p.displayClientMessage(Component.literal(why), true));
        });
    }
}
