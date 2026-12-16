package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.progress.GoalScent;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: the journal's Track button. The Goal Scent (and the You page's compass) lead to the nearest herd
 * of this species until tracking stops; an empty id stops it. The server answers with fresh journal pages.
 */
public record TrackSpeciesPayload(String speciesId) implements CustomPacketPayload {
    public static final Type<TrackSpeciesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "track_species"));
    public static final StreamCodec<ByteBuf, TrackSpeciesPayload> STREAM_CODEC =
            ByteBufCodecs.stringUtf8(64).map(TrackSpeciesPayload::new, TrackSpeciesPayload::speciesId);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TrackSpeciesPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            GoalScent.track(p, msg.speciesId());
            Journals.open(p);
        });
    }
}
