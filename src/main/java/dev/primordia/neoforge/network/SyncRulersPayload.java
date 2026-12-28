package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.journal.RulersPage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Server → client: the journal's Rulers tab, sent with the journal's pages. Each body is sent once, however many leaders are of its people. */
public record SyncRulersPayload(RulersPage page) implements CustomPacketPayload {
    public static final Type<SyncRulersPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_rulers"));
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    public static final StreamCodec<FriendlyByteBuf, SyncRulersPayload> STREAM_CODEC = StreamCodec.of(SyncRulersPayload::write, SyncRulersPayload::read);

    private static void write(FriendlyByteBuf b, SyncRulersPayload m) {
        List<Genome> bodies = m.page.leaders().stream().flatMap(l -> l.body().stream()).distinct().toList();
        b.writeCollection(bodies, (bb, g) -> BODY.encode(bb, g));
        b.writeCollection(m.page.realms(), (bb, r) -> {
            bb.writeUtf(r.id());
            bb.writeUtf(r.name());
            bb.writeInt(r.colour());
            bb.writeBoolean(r.fallen());
            bb.writeUtf(r.ruler());
            places(bb, r.places());
            bb.writeVarInt(r.unmet());
            bb.writeCollection(r.lost(), FriendlyByteBuf::writeUtf);
            wars(bb, r.wars());
            bb.writeCollection(r.friends(), FriendlyByteBuf::writeUtf);
            bb.writeCollection(r.allies(), FriendlyByteBuf::writeUtf);
            bb.writeUtf(r.agreed());
        });
        b.writeCollection(m.page.leaders(), (bb, l) -> {
            bb.writeUtf(l.id());
            bb.writeUtf(l.name());
            bb.writeUtf(l.rules());
            bb.writeUtf(l.city());
            bb.writeUtf(l.realm());
            bb.writeUtf(l.temper());
            bb.writeUtf(l.likes());
            bb.writeUtf(l.species());
            bb.writeVarInt(l.body().map(bodies::indexOf).orElse(-1) + 1);
            bb.writeInt(l.dress());
            bb.writeInt(l.relation());
            bb.writeCollection(l.why(), FriendlyByteBuf::writeUtf);
            bb.writeCollection(l.agreed(), FriendlyByteBuf::writeUtf);
            places(bb, l.places());
            wars(bb, l.wars());
            bb.writeEnum(l.at());
            bb.writeLong(l.since());
            bb.writeBoolean(l.family());
            bb.writeBoolean(l.house().landless());
            bb.writeInt(l.house().sway());
        });
    }

    private static SyncRulersPayload read(FriendlyByteBuf b) {
        List<Genome> bodies = b.readCollection(ArrayList::new, bb -> BODY.decode(bb));
        var realms = b.readList(bb -> new RulersPage.Realm(bb.readUtf(), bb.readUtf(), bb.readInt(), bb.readBoolean(), bb.readUtf(), places(bb), bb.readVarInt(),
                bb.readList(FriendlyByteBuf::readUtf), wars(bb), bb.readList(FriendlyByteBuf::readUtf), bb.readList(FriendlyByteBuf::readUtf), bb.readUtf()));
        var leaders = b.readList(bb -> new RulersPage.Leader(bb.readUtf(), bb.readUtf(), bb.readUtf(), bb.readUtf(), bb.readUtf(), bb.readUtf(), bb.readUtf(), bb.readUtf(),
                body(bodies, bb.readVarInt()), bb.readInt(), bb.readInt(), bb.readList(FriendlyByteBuf::readUtf), bb.readList(FriendlyByteBuf::readUtf), places(bb), wars(bb),
                bb.readEnum(RulersPage.Whereabouts.class), bb.readLong(), bb.readBoolean(),
                new RulersPage.House(bb.readBoolean(), bb.readInt())));
        return new SyncRulersPayload(new RulersPage(realms, leaders));
    }

    private static Optional<Genome> body(List<Genome> bodies, int at) {
        return at == 0 ? Optional.empty() : Optional.of(bodies.get(at - 1));
    }

    private static void places(FriendlyByteBuf b, List<RulersPage.Place> all) {
        b.writeCollection(all, (bb, p) -> {
            bb.writeUtf(p.name());
            bb.writeEnum(p.kind());
            bb.writeUtf(p.leader());
        });
    }

    private static List<RulersPage.Place> places(FriendlyByteBuf b) {
        return b.readList(bb -> new RulersPage.Place(bb.readUtf(), bb.readEnum(RulersPage.Kind.class), bb.readUtf()));
    }

    private static void wars(FriendlyByteBuf b, RulersPage.Wars w) {
        b.writeCollection(w.foes(), (bb, f) -> {
            bb.writeUtf(f.name());
            bb.writeUtf(f.id());
            bb.writeBoolean(f.you());
        });
        b.writeVarInt(w.unmet());
    }

    private static RulersPage.Wars wars(FriendlyByteBuf b) {
        return new RulersPage.Wars(b.readList(bb -> new RulersPage.Foe(bb.readUtf(), bb.readUtf(), bb.readBoolean())), b.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
