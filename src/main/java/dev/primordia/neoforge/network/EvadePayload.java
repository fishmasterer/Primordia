package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Evade;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: the Evade key went down, came up after a hold, or was tapped.
 *
 * @param dx   the way the player was moving when they tapped, in the world; both 0 when still
 * @param help the client's "Timing help" setting, ticks
 */
public record EvadePayload(int action, float dx, float dz, int help) implements CustomPacketPayload {
    public static final int HOLD = 0, RELEASE = 1, STEP = 2;

    public static final Type<EvadePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "evade"));
    public static final StreamCodec<ByteBuf, EvadePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EvadePayload::action,
            ByteBufCodecs.FLOAT, EvadePayload::dx,
            ByteBufCodecs.FLOAT, EvadePayload::dz,
            ByteBufCodecs.VAR_INT, EvadePayload::help,
            EvadePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(EvadePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) Evade.handle(p, msg); });
    }
}
