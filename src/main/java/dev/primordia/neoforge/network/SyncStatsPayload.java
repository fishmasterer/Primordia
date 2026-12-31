package dev.primordia.neoforge.network;

import dev.primordia.core.journal.LifeStats;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the numbers on the journal's Records page, sent with the journal's pages. */
public record SyncStatsPayload(LifeStats stats) implements CustomPacketPayload {
    public static final Type<SyncStatsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_stats"));
    public static final StreamCodec<FriendlyByteBuf, SyncStatsPayload> STREAM_CODEC = StreamCodec.of(SyncStatsPayload::write, SyncStatsPayload::read);

    static void write(FriendlyByteBuf b, SyncStatsPayload m) {
        b.writeLong(m.stats.since());
        b.writeCollection(m.stats.rows(), (bb, r) -> {
            bb.writeEnum(r.stat());
            bb.writeVarLong(r.n());
            bb.writeBoolean(r.atLeast());
            bb.writeUtf(r.text());
        });
    }

    static SyncStatsPayload read(FriendlyByteBuf b) {
        long since = b.readLong();
        return new SyncStatsPayload(new LifeStats(b.readList(bb -> new LifeStats.Row(bb.readEnum(LifeStats.Stat.class), bb.readVarLong(), bb.readBoolean(), bb.readUtf())), since));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
