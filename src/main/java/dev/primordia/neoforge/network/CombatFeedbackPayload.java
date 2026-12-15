package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a screen shake (0 = none) and, when {@code slot >= 0}, the real cooldown left on that
 * ability key so the HUD matches the server (e.g. after a missed lunge refunds half of it).
 */
public record CombatFeedbackPayload(float shake, int slot, int cooldownLeft) implements CustomPacketPayload {
    public static final Type<CombatFeedbackPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "combat_feedback"));

    public static final StreamCodec<ByteBuf, CombatFeedbackPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, CombatFeedbackPayload::shake,
            ByteBufCodecs.VAR_INT, CombatFeedbackPayload::slot,
            ByteBufCodecs.VAR_INT, CombatFeedbackPayload::cooldownLeft,
            CombatFeedbackPayload::new);

    public static CombatFeedbackPayload shake(double strength) {
        return new CombatFeedbackPayload((float) strength, -1, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
