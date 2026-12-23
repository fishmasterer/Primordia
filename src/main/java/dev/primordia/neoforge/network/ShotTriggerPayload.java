package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.PlayerShots;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server, in ranged mode: whether the trigger and the aim are held now, and whether the trigger was pulled since
 * the last one (a quick click is down and up again before anyone looks). The server keeps the rate of fire and the heat.
 */
public record ShotTriggerPayload(boolean held, boolean pulled, boolean aiming) implements CustomPacketPayload {
    public static final Type<ShotTriggerPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shot_trigger"));
    public static final StreamCodec<ByteBuf, ShotTriggerPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, ShotTriggerPayload::held,
            ByteBufCodecs.BOOL, ShotTriggerPayload::pulled, ByteBufCodecs.BOOL, ShotTriggerPayload::aiming, ShotTriggerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ShotTriggerPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) PlayerShots.trigger(p, msg.held(), msg.pulled(), msg.aiming());
        });
    }
}
