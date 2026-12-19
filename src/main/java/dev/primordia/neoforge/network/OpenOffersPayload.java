package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: the offers waiting at the Town Hall at {@code pos} ({@code tribe.TribeOffers}): what saved tribes
 * have sent, each to accept or decline. {@code refusal} is why this player can't answer them ("" if they can), and an
 * offer's own {@code blocked} why that one can't be accepted now.
 */
public record OpenOffersPayload(BlockPos pos, String refusal, List<Offer> offers) implements CustomPacketPayload {
    public static final Type<OpenOffersPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_offers"));

    public record Offer(String id, String title, String detail, String kind, int daysLeft, String blocked) {}

    public static final StreamCodec<FriendlyByteBuf, OpenOffersPayload> STREAM_CODEC = StreamCodec.of(OpenOffersPayload::write, OpenOffersPayload::read);

    static void write(FriendlyByteBuf b, OpenOffersPayload m) {
        b.writeBlockPos(m.pos);
        b.writeUtf(m.refusal);
        b.writeVarInt(m.offers.size());
        for (Offer o : m.offers) {
            b.writeUtf(o.id);
            b.writeUtf(o.title);
            b.writeUtf(o.detail, 512);
            b.writeUtf(o.kind);
            b.writeVarInt(o.daysLeft);
            b.writeUtf(o.blocked);
        }
    }

    static OpenOffersPayload read(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        String refusal = b.readUtf();
        int n = b.readVarInt();
        List<Offer> offers = new ArrayList<>(n);
        for (int i = 0; i < n; i++) offers.add(new Offer(b.readUtf(), b.readUtf(), b.readUtf(512), b.readUtf(), b.readVarInt(), b.readUtf()));
        return new OpenOffersPayload(pos, refusal, offers);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
