package dev.primordia.neoforge.network;

import dev.primordia.core.crown.Crown;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.progress.Crowns;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the journal's crown page: the map to a land's lair ({@link Crown.Land} by number), {@link #PART}, {@link #JOIN} or {@link #CREST}. The server checks each. */
public record CrownAskPayload(int what) implements CustomPacketPayload {
    /** The part the Nest offers. */
    public static final int PART = -1;
    /** To the Tribe stage with the team's tribe, which closes the crown. */
    public static final int JOIN = -2;
    /** A king puts the crest on, or takes it off. */
    public static final int CREST = -3;
    public static final Type<CrownAskPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "crown_ask"));
    public static final StreamCodec<ByteBuf, CrownAskPayload> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.INT, CrownAskPayload::what, CrownAskPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(CrownAskPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            var lands = Crown.Land.values();
            if (msg.what() == PART) Crowns.askPart(p);
            else if (msg.what() == JOIN) Crowns.join(p);
            else if (msg.what() == CREST) Crowns.crest(p);
            else if (msg.what() >= 0 && msg.what() < lands.length) Crowns.askMap(p, lands[msg.what()]);
        });
    }
}
