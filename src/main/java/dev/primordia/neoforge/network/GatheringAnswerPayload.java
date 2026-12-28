package dev.primordia.neoforge.network;

import dev.primordia.core.arena.Gathering;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Gates;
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

/** Client → server from the screen at an apex's gate: a {@link Gathering.Act} by number, and whom it is about. The server checks all of it. */
public record GatheringAnswerPayload(int act, Optional<UUID> who) implements CustomPacketPayload {
    public static final Type<GatheringAnswerPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "gathering_answer"));
    public static final StreamCodec<ByteBuf, GatheringAnswerPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, GatheringAnswerPayload::act,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), GatheringAnswerPayload::who, GatheringAnswerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(GatheringAnswerPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var acts = Gathering.Act.values();
            if (ctx.player() instanceof ServerPlayer p && msg.act() >= 0 && msg.act() < acts.length) Gates.answer(p, new Gathering.Answer(acts[msg.act()], msg.who().orElse(null)));
        });
    }
}
