package dev.primordia.neoforge.network;

import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Atlas;
import dev.primordia.neoforge.civ.rival.WarMaps;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server, from the war map: look at it ({@link #LOOK}), pin a plan at (x, z) ({@link #PIN}), take down the plan {@code x}
 * ({@link #UNPIN}), see it as it is now ({@link #AGAIN}), or go up to the city at (x, z)
 * ({@link #CLOSER}), picks the way
 * to win it by ({@link #WAY}), or has seen the first walk round one to its end ({@link #WALKED}). The server checks who may, and sends the map back after a change.
 */
public record WarMapPayload(int action, int x, int z, String text) implements CustomPacketPayload {
    public static final int LOOK = 0, PIN = 1, UNPIN = 2, AGAIN = 3, CLOSER = 4, WAY = 5, WALKED = 6;
    public static final Type<WarMapPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "war_map"));
    public static final StreamCodec<ByteBuf, WarMapPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WarMapPayload::action,
            ByteBufCodecs.INT, WarMapPayload::x,
            ByteBufCodecs.INT, WarMapPayload::z,
            ByteBufCodecs.stringUtf8(WarMap.TEXT), WarMapPayload::text,
            WarMapPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(WarMapPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            switch (msg.action()) {
                case LOOK -> WarMaps.looked(p);
                case PIN -> { if (WarMaps.write(p, msg.x(), msg.z(), msg.text())) Atlas.open(p, true); }
                case UNPIN -> { if (WarMaps.unpin(p, msg.x())) Atlas.open(p, true); }
                case AGAIN -> Atlas.open(p, true);
                case CLOSER -> dev.primordia.neoforge.civ.rival.AtlasPlaces.look(p, msg.x(), msg.z());
                case WAY -> dev.primordia.neoforge.civ.rival.AtlasPlaces.pick(p, msg.x(), msg.z(), msg.text());
                case WALKED -> dev.primordia.neoforge.civ.rival.AtlasPlaces.walked(p);
                default -> {}
            }
        });
    }
}
