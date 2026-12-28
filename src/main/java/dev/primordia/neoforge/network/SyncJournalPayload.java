package dev.primordia.neoforge.network;

import dev.primordia.core.journal.DnaSource;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.lineage.YourPast;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the player's journal pages (species, parts, DNA sources, stage progress), to show now. */
public record SyncJournalPayload(JournalPages.Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<SyncJournalPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sync_journal"));

    public static final StreamCodec<FriendlyByteBuf, SyncJournalPayload> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> write(buf, msg.snapshot()), buf -> new SyncJournalPayload(read(buf)));

    static void write(FriendlyByteBuf buf, JournalPages.Snapshot s) {
        buf.writeCollection(s.species(), (b, r) -> {
            b.writeUtf(r.id());
            b.writeUtf(r.name());
            b.writeVarInt(r.reputation());
            b.writeVarInt(r.befriended());
            b.writeVarInt(r.hunted());
            b.writeVarLong(r.firstMetDay() + 1); // -1 (unknown) becomes 0
            b.writeUtf(r.bond());
            b.writeVarInt(r.study());
            b.writeMap(r.pieces(), (bb, k) -> bb.writeUtf(k), (bb, v) -> bb.writeUtf(v));
            b.writeVarLong(r.seen().day() + 1); // -1 (never) becomes 0
            b.writeInt(r.seen().x());
            b.writeInt(r.seen().z());
            b.writeUtf(r.seen().dimension());
            b.writeVarInt(r.seen().days());
        });
        buf.writeCollection(s.parts(), (b, r) -> {
            b.writeUtf(r.id());
            b.writeUtf(r.slot());
            b.writeBoolean(r.found());
            b.writeUtf(r.note());
        });
        buf.writeCollection(s.dna(), (b, r) -> {
            b.writeEnum(r.source());
            b.writeVarInt(r.dna());
            b.writeDouble(r.share());
        });
        JournalPages.StageProgress p = s.progress();
        buf.writeUtf(p.stage());
        int[] ints = {p.level(), p.maxLevel(), p.lifetimeDna(), p.levelStartDna(), p.nextLevelDna() + 1, p.packSlots(),
                p.speciesMet(), p.befriended(), p.hunted(), p.partsFound(), p.partsTotal()};
        for (int i : ints) buf.writeVarInt(i);
        buf.writeDouble(p.progress());
        var body = net.minecraft.network.codec.ByteBufCodecs.optional(net.minecraft.network.codec.ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME));
        buf.writeCollection(s.lineage(), (b, r) -> {
            b.writeUtf(r.id());
            b.writeUtf(r.stage());
            b.writeUtf(r.mark());
            b.writeUtf(r.effect());
            b.writeUtf(r.detail());
            b.writeVarLong(r.day());
            b.writeVarInt(r.generation());
            body.encode(b, r.body());
            b.writeCollection(r.gifts(), (bb, x) -> {
                bb.writeEnum(x.kind());
                bb.writeUtf(x.id());
                bb.writeUtf(x.focus());
                bb.writeEnum(x.when());
            });
        });
        buf.writeUtf(s.lean());
        JournalPages.GoalPlace g = s.goal();
        buf.writeBoolean(g.known());
        buf.writeVarInt(g.x());
        buf.writeVarInt(g.y());
        buf.writeVarInt(g.z());
        buf.writeUtf(g.what());
        buf.writeUtf(g.lesson());
        buf.writeUtf(g.tracking());
        JournalPages.StageRoad r = s.road();
        buf.writeUtf(r.stage());
        buf.writeUtf(r.next());
        buf.writeUtf(r.tribe());
        buf.writeVarInt(r.members());
        buf.writeCollection(r.steps(), (b, st) -> {
            b.writeUtf(st.key());
            b.writeVarInt(st.have());
            b.writeVarInt(st.need());
        });
        buf.writeCollection(s.nests(), (b, nr) -> {
            b.writeUtf(nr.dimension());
            for (int i : new int[]{nr.x(), nr.y(), nr.z()}) b.writeInt(i);
            b.writeBoolean(nr.home());
            for (int i : new int[]{nr.food(), nr.foodCapacity(), nr.level(), nr.radius(), nr.residentCapacity()}) b.writeVarInt(i);
            b.writeCollection(nr.residents(), (bb, n) -> bb.writeUtf(n));
        });
        buf.writeCollection(s.catalogue(), (b, e) -> {
            b.writeUtf(e.id());
            b.writeUtf(e.name());
            b.writeUtf(e.biome());
            b.writeEnum(e.known());
            body.encode(b, e.body());
            b.writeUtf(e.habit());
        });
        buf.writeCollection(s.companions(), (b, c) -> {
            for (String t : new String[]{c.id(), c.name()}) b.writeUtf(t);
            body.encode(b, c.body());
            for (String t : new String[]{c.order(), c.job()}) b.writeUtf(t);
            b.writeFloat(c.health());
            b.writeFloat(c.maxHealth());
            b.writeBoolean(c.downed());
            b.writeVarInt(c.bond());
            b.writeUtf(c.want());
            b.writeVarInt(c.wantSecs());
            for (String t : new String[]{c.favourite(), c.dimension()}) b.writeUtf(t);
            for (int i : new int[]{c.x(), c.y(), c.z()}) b.writeInt(i);
            b.writeBoolean(c.loaded());
        });
        // Journal redesign: road rivals, the stage, the You card, the DNA ledger and the lessons done.
        buf.writeCollection(r.rivals(), (b, rv) -> {
            for (String t : new String[]{rv.name(), rv.state(), rv.route()}) b.writeUtf(t);
            b.writeVarInt(rv.have());
            b.writeVarInt(rv.need());
        });
        buf.writeUtf(s.stage());
        JournalPages.YouCard you = s.you();
        buf.writeUtf(you.name());
        buf.writeUtf(you.sub());
        buf.writeCollection(you.chips(), (b, c) -> {
            for (String t : new String[]{c.icon(), c.label(), c.value()}) b.writeUtf(t);
        });
        buf.writeUtf(you.today());
        buf.writeBoolean(you.alarm());
        JournalPages.Ledger l = s.ledger();
        buf.writeVarInt(l.spendable());
        buf.writeVarInt(l.cheapest());
        buf.writeCollection(l.affordable(), (b, buy) -> writeBuy(b, buy));
        buf.writeBoolean(l.next() != null);
        if (l.next() != null) writeBuy(buf, l.next());
        buf.writeCollection(s.lessonsDone(), (b, id) -> b.writeUtf(id));
        buf.writeCollection(s.chronicle(), (b, e) -> {
            b.writeEnum(e.kind());
            b.writeUtf(e.subject());
            b.writeUtf(e.detail());
            b.writeVarLong(e.day());
        });
        var worn = net.minecraft.network.codec.ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME);
        buf.writeCollection(s.bodies(), (b, e) -> {
            worn.encode(b, e.body());
            b.writeVarLong(e.day());
        });
        var x = s.extras();
        buf.writeCollection(x.unread(), (b, k) -> b.writeUtf(k));
        buf.writeMap(x.notes(), (b, k) -> b.writeUtf(k), (b, v) -> b.writeUtf(v));
        buf.writeCollection(x.pins(), (b, k) -> b.writeUtf(k));
        buf.writeMap(x.tallies(), (b, k) -> b.writeUtf(k), (b, v) -> b.writeVarInt(v));
    }

    private static void writeBuy(FriendlyByteBuf b, JournalPages.Buy buy) {
        b.writeUtf(buy.what());
        b.writeVarInt(buy.cost());
        b.writeBoolean(buy.open());
    }

    private static JournalPages.Buy readBuy(FriendlyByteBuf b) {
        return new JournalPages.Buy(b.readUtf(), b.readVarInt(), b.readBoolean());
    }

    static JournalPages.Snapshot read(FriendlyByteBuf buf) {
        var species = buf.readList(b -> {
            String id = b.readUtf(), name = b.readUtf();
            int rep = b.readVarInt();
            return new JournalPages.SpeciesRow(id, name, rep, Reputation.band(rep), b.readVarInt(), b.readVarInt(), b.readVarLong() - 1, b.readUtf(), b.readVarInt(),
                    b.readMap(bb -> bb.readUtf(), bb -> bb.readUtf()),
                    new dev.primordia.core.journal.SpeciesRecord.Sighting(b.readVarLong() - 1, b.readInt(), b.readInt(), b.readUtf(), b.readVarInt()));
        });
        var parts = buf.readList(b -> new JournalPages.PartRow(b.readUtf(), b.readUtf(), b.readBoolean(), b.readUtf()));
        var dna = buf.readList(b -> new JournalPages.DnaRow(b.readEnum(DnaSource.class), b.readVarInt(), b.readDouble()));
        String stage = buf.readUtf();
        int[] i = new int[11];
        for (int k = 0; k < i.length; k++) i[k] = buf.readVarInt();
        double progress = buf.readDouble();
        var p = new JournalPages.StageProgress(stage, i[0], i[1], i[2], i[3], i[4] - 1, progress, i[5], i[6], i[7], i[8], i[9], i[10]);
        var body = net.minecraft.network.codec.ByteBufCodecs.optional(net.minecraft.network.codec.ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME));
        var lineage = buf.readList(b -> new JournalPages.LineageRow(b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(), b.readVarLong(), b.readVarInt(), body.decode(b),
                b.readList(bb -> new YourPast.Gift(bb.readEnum(YourPast.Kind.class), bb.readUtf(), bb.readUtf(), bb.readEnum(YourPast.When.class)))));
        String lean = buf.readUtf();
        var goal = new JournalPages.GoalPlace(buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf());
        String stageId = buf.readUtf(), next = buf.readUtf(), tribe = buf.readUtf();
        int members = buf.readVarInt();
        var steps = buf.readList(b -> new JournalPages.RoadStep(b.readUtf(), b.readVarInt(), b.readVarInt()));

        var nests = buf.readList(b -> {
            String dim = b.readUtf();
            int x = b.readInt(), y = b.readInt(), z = b.readInt();
            boolean home = b.readBoolean();
            int food = b.readVarInt(), foodCap = b.readVarInt(), level = b.readVarInt(), radius = b.readVarInt(), resCap = b.readVarInt();
            return new JournalPages.NestRow(dim, x, y, z, home, food, foodCap, level, radius, b.readList(bb -> bb.readUtf()), resCap);
        });
        var catalogue = buf.readList(b -> new JournalPages.CatalogueEntry(b.readUtf(), b.readUtf(), b.readUtf(),
                b.readEnum(JournalPages.Known.class), body.decode(b), b.readUtf()));
        var companions = buf.readList(b -> new JournalPages.CompanionRow(b.readUtf(), b.readUtf(), body.decode(b), b.readUtf(), b.readUtf(),
                b.readFloat(), b.readFloat(), b.readBoolean(), b.readVarInt(), b.readUtf(), b.readVarInt(), b.readUtf(), b.readUtf(),
                b.readInt(), b.readInt(), b.readInt(), b.readBoolean()));
        var rivals = buf.readList(b -> new JournalPages.Rival(b.readUtf(), b.readUtf(), b.readUtf(), b.readVarInt(), b.readVarInt()));
        String current = buf.readUtf();
        String youName = buf.readUtf(), youSub = buf.readUtf();
        var chips = buf.readList(b -> new JournalPages.Chip(b.readUtf(), b.readUtf(), b.readUtf()));
        var you = new JournalPages.YouCard(youName, youSub, chips, buf.readUtf(), buf.readBoolean());
        int spendable = buf.readVarInt(), cheapest = buf.readVarInt();
        var affordable = buf.readList(b -> readBuy(b));
        JournalPages.Buy nextBuy = buf.readBoolean() ? readBuy(buf) : null;
        var done = new java.util.HashSet<>(buf.readList(b -> b.readUtf()));
        var chronicle = buf.readList(b -> new dev.primordia.core.journal.Chronicle.Entry(
                b.readEnum(dev.primordia.core.journal.Chronicle.Kind.class), b.readUtf(), b.readUtf(), b.readVarLong()));
        var worn = net.minecraft.network.codec.ByteBufCodecs.fromCodec(dev.primordia.neoforge.data.GenomeCodecs.GENOME);
        var bodies = buf.readList(b -> new dev.primordia.core.journal.BodyHistory.Entry(worn.decode(b), b.readVarLong()));
        var extras = new dev.primordia.core.journal.JournalExtras(new java.util.HashSet<>(buf.readList(b -> b.readUtf())),
                buf.readMap(b -> b.readUtf(), b -> b.readUtf()), buf.readList(b -> b.readUtf()), buf.readMap(b -> b.readUtf(), b -> b.readVarInt()));
        return new JournalPages.Snapshot(species, parts, dna, p, lineage, lean, goal,
                new JournalPages.StageRoad(stageId, next, tribe, members, steps, rivals), nests, catalogue, companions, current, you,
                new JournalPages.Ledger(spendable, cheapest, affordable, nextBuy), done, chronicle, bodies, extras);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
