package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.contest.ColosseumFights;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Optional;
import java.util.UUID;

/** Client → server: what a player chose on a colosseum's screen. {@code bet} is what they put on themselves for the round, and {@code hero} who they send in their place when they enter, or look at sending. */
public record ColosseumActionPayload(UUID city, int action, int bet, Optional<UUID> hero) implements CustomPacketPayload {
    public static final int FIGHT = 0, PRACTICE = 1, GIVE_UP = 2, WATCH = 3, SEND = 4;
    public static final Type<ColosseumActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "colosseum_action"));
    public static final StreamCodec<ByteBuf, ColosseumActionPayload> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, ColosseumActionPayload::city,
            ByteBufCodecs.VAR_INT, ColosseumActionPayload::action, ByteBufCodecs.VAR_INT, ColosseumActionPayload::bet,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), ColosseumActionPayload::hero, ColosseumActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ColosseumActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) ColosseumFights.chosen(p, msg);
        });
    }
}
