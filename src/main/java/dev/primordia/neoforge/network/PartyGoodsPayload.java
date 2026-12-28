package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.skill.Boon;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.GoodsStore;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.skill.PartySkills;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.List;

/**
 * Server → client, while a player looks at their party's goods (docs/party-goods.md): the rows that changed, and what is known of all of it.
 *
 * @param menu   the open menu's number
 * @param first  whether this is the first of it, and nothing told before counts
 * @param gone   the numbers of rows that are no more
 * @param bodies some of the troops, for the picture, with the first one only
 */
public record PartyGoodsPayload(int menu, boolean first, List<Row> rows, List<Integer> gone, Head head, List<Genome> bodies) implements CustomPacketPayload {
    /** @param one what it is, without what is in it; {@code weighs} is what one weighs with all of that */
    public record Row(int id, ItemStack one, long count, boolean kept, long weighs, int bytes) {}

    /**
     * @param where    where it is
     * @param load     what it all weighs, {@code capacity} what the party carries, and {@code rations} the party's own food
     * @param pace     what is left of the party's pace in a thousand, for the load and the animals
     * @param lines    who carries
     * @param near     the player's own animals beside them that could be led along
     */
    public record Head(PartyGoods.Where where, long load, long capacity, int rations, int pace, List<PartyGoods.Line> lines, int near) {}

    public static Row row(GoodsStore.Row r) {
        ItemStack one = r.one();
        if (one.has(DataComponents.CONTAINER) || one.has(DataComponents.BUNDLE_CONTENTS)) {
            one = one.copy();
            one.remove(DataComponents.CONTAINER);
            one.remove(DataComponents.BUNDLE_CONTENTS);
        }
        return new Row(r.id, one, r.count(), r.kept(), r.weighs(), one == r.one() ? r.bytes() : 1024);
    }

    public static Head head(ServerPlayer p) {
        PartyGoods.Where where = PartyGoods.where(p);
        Party x = PartyGoods.party(p).orElse(null);
        List<PartyGoods.Line> lines = x == null ? List.of() : PartyGoods.lines(p, x);
        long load = PartyGoods.load(p), capacity = lines.stream().mapToLong(PartyGoods.Line::carries).sum();
        double pace = x == null ? 1 : CarryRules.pace(load, capacity, PartySkills.gift(p.server, x, Boon.LIGHT)) * CarryRules.herd(PartyGoods.of(p).beasts().size(), Armies.number(p.server, x));
        return new Head(where, load, capacity, x == null ? 0 : x.food(), (int) Math.round(1000 * pace), lines, where.puts() ? PartyGoods.near(p).size() : 0);
    }

    /** One of each of the largest stacks. */
    public static List<Genome> bodies(ServerPlayer p) {
        return PartyGoods.party(p).stream().flatMap(x -> x.roster().stacks().stream()).sorted(Comparator.comparingInt((Squad s) -> -s.size())).limit(5)
                .flatMap(s -> Garrisons.look(p.server, s).stream()).toList();
    }

    public static final Type<PartyGoodsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "party_goods"));
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);
    public static final StreamCodec<RegistryFriendlyByteBuf, PartyGoodsPayload> STREAM_CODEC = StreamCodec.of(PartyGoodsPayload::write, PartyGoodsPayload::read);

    private static void write(RegistryFriendlyByteBuf b, PartyGoodsPayload m) {
        b.writeVarInt(m.menu);
        b.writeBoolean(m.first);
        b.writeVarInt(m.rows.size());
        for (Row r : m.rows) {
            b.writeVarInt(r.id);
            ItemStack.STREAM_CODEC.encode(b, r.one);
            b.writeVarLong(r.count);
            b.writeBoolean(r.kept);
            b.writeVarLong(r.weighs);
        }
        b.writeCollection(m.gone, net.minecraft.network.FriendlyByteBuf::writeVarInt);
        Head h = m.head;
        b.writeEnum(h.where);
        b.writeVarLong(h.load);
        b.writeVarLong(h.capacity);
        for (int i : new int[] {h.rations, h.pace, h.near}) b.writeVarInt(i);
        b.writeCollection(h.lines, (o, l) -> {
            o.writeUtf(l.kind());
            o.writeUtf(l.name());
            o.writeVarInt(l.n());
            o.writeBoolean(l.strong());
            o.writeVarLong(l.carries());
            o.writeVarInt(l.entity());
        });
        b.writeCollection(m.bodies, BODY);
    }

    private static PartyGoodsPayload read(RegistryFriendlyByteBuf b) {
        int menu = b.readVarInt();
        boolean first = b.readBoolean();
        List<Row> rows = new java.util.ArrayList<>();
        for (int i = b.readVarInt(); i > 0; i--) rows.add(new Row(b.readVarInt(), ItemStack.STREAM_CODEC.decode(b), b.readVarLong(), b.readBoolean(), b.readVarLong(), 0));
        List<Integer> gone = b.readList(net.minecraft.network.FriendlyByteBuf::readVarInt);
        PartyGoods.Where where = b.readEnum(PartyGoods.Where.class);
        long load = b.readVarLong(), capacity = b.readVarLong();
        int rations = b.readVarInt(), pace = b.readVarInt(), near = b.readVarInt();
        List<PartyGoods.Line> lines = b.readList(i -> new PartyGoods.Line(i.readUtf(), i.readUtf(), i.readVarInt(), i.readBoolean(), i.readVarLong(), i.readVarInt()));
        return new PartyGoodsPayload(menu, first, rows, gone, new Head(where, load, capacity, rations, pace, lines, near), b.readList(BODY));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
