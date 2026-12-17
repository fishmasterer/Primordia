package dev.primordia.neoforge.network;

import dev.primordia.core.journal.HomePage;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the journal's Tribe or Town tab, sent with the journal's pages. */
public record SyncHomePayload(HomePage page) implements CustomPacketPayload {
    public static final Type<SyncHomePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_home"));
    public static final StreamCodec<FriendlyByteBuf, SyncHomePayload> STREAM_CODEC = StreamCodec.of(SyncHomePayload::write, SyncHomePayload::read);

    static void write(FriendlyByteBuf b, SyncHomePayload m) {
        HomePage p = m.page;
        b.writeUtf(p.kind());
        b.writeUtf(p.name());
        b.writeUtf(p.sub());
        b.writeCollection(p.facts(), (bb, f) -> { bb.writeUtf(f.label()); bb.writeUtf(f.value()); });
        b.writeCollection(p.rivals(), (bb, r) -> { bb.writeUtf(r.name()); bb.writeInt(r.relation()); bb.writeUtf(r.state()); bb.writeUtf(r.note()); });
    }

    static SyncHomePayload read(FriendlyByteBuf b) {
        String kind = b.readUtf(), name = b.readUtf(), sub = b.readUtf();
        var facts = b.readList(bb -> new HomePage.Fact(bb.readUtf(), bb.readUtf()));
        var rivals = b.readList(bb -> new HomePage.Rival(bb.readUtf(), bb.readInt(), bb.readUtf(), bb.readUtf()));
        return new SyncHomePayload(new HomePage(kind, name, sub, facts, rivals));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
