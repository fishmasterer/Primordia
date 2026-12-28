package dev.primordia.neoforge.network;

import dev.primordia.core.crown.Crown;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the journal's crown page, sent with the journal's pages and again when something on it changed. */
public record SyncCrownPayload(Crown.Page page) implements CustomPacketPayload {
    public static final Type<SyncCrownPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_crown"));
    public static final StreamCodec<FriendlyByteBuf, SyncCrownPayload> STREAM_CODEC = StreamCodec.of(SyncCrownPayload::write, SyncCrownPayload::read);

    static void write(FriendlyByteBuf b, SyncCrownPayload m) {
        Crown.Page p = m.page;
        b.writeCollection(p.rows(), (bb, r) -> {
            bb.writeEnum(r.land());
            bb.writeEnum(r.state());
            bb.writeBoolean(r.fits());
            bb.writeBoolean(r.map());
            bb.writeBoolean(r.clawed());
        });
        b.writeBoolean(p.open());
        b.writeUtf(p.route());
        b.writeBoolean(p.nest());
        b.writeUtf(p.offer());
        b.writeVarInt(p.offerDna());
        b.writeUtf(p.tribe());
        b.writeCollection(p.roll(), (bb, k) -> {
            bb.writeUtf(k.name());
            bb.writeUtf(k.route());
            bb.writeVarLong(k.day());
        });
        b.writeBoolean(p.crest());
    }

    static SyncCrownPayload read(FriendlyByteBuf b) {
        var rows = b.readList(bb -> new Crown.Row(bb.readEnum(Crown.Land.class), bb.readEnum(Crown.State.class), bb.readBoolean(), bb.readBoolean(), bb.readBoolean()));
        return new SyncCrownPayload(new Crown.Page(rows, b.readBoolean(), b.readUtf(), b.readBoolean(), b.readUtf(), b.readVarInt(), b.readUtf(),
                b.readList(bb -> new Crown.King(bb.readUtf(), bb.readUtf(), bb.readVarLong())), b.readBoolean()));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
