package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.SquadNbt;
import dev.primordia.neoforge.data.GenomeCodecs;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: a won field, for whoever led there (docs/loot.md). They choose from it and answer with an {@link AfterBattleTakePayload}.
 *
 * @param town    the town whose fund the money went to
 * @param lines   each stack that fought
 * @param numbers see {@link Numbers}
 * @param caught  the foes who didn't get away, a stack of each, and {@code held} how many of each go along so far
 * @param spoils  what lies on the field
 * @param bodies  the bodies of the species that are here
 * @param freed   how many of the last stacks of {@code caught} are no foes: the beaten held them, they are free now, and those who come along serve at once
 */
public record AfterBattlePayload(String town, List<Line> lines, Numbers numbers, List<Squad> caught, List<Integer> held, FieldSpoils spoils,
                                 List<Genome> bodies, int freed) implements CustomPacketPayload {
    public AfterBattlePayload(String town, List<Line> lines, Numbers numbers, List<Squad> caught, List<Integer> held, FieldSpoils spoils, List<Genome> bodies) {
        this(town, lines, numbers, caught, held, spoils, bodies, 0);
    }

    /** Whether a stack of {@code caught} is one the beaten held. */
    public boolean freed(int stack) {
        return stack >= caught.size() - freed;
    }

    /**
     * One stack of the party.
     *
     * @param stack who they are, as many as went into the fight
     * @param dead  how many of them are gone, {@code hurt} how many were hurt in it, and {@code ready} how many more can be upgraded now
     */
    public record Line(Squad stack, int dead, int hurt, int ready) {
        public int left() {
            return stack.size() - dead;
        }
    }

    /**
     * @param fallen   how many foes fell, and {@code money} what was found on them
     * @param room     how many of the caught can be guarded, {@code along} the captives the party had before, and {@code most} how many it can hold
     * @param carried  the loads its healthy troops carry
     * @param mouths   who eats of the party's food each day, before anything is taken, and {@code food} what it has
     * @param colour   the town's colour, and {@code theirs} the foes'
     */
    public record Numbers(int fallen, int money, int room, int along, int most, int carried, int mouths, int food, int colour, int theirs, int ransom) {}

    public static final Type<AfterBattlePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "after_battle"));
    public static final StreamCodec<FriendlyByteBuf, AfterBattlePayload> STREAM_CODEC = StreamCodec.of(AfterBattlePayload::write, AfterBattlePayload::read);
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);

    private static void write(FriendlyByteBuf b, AfterBattlePayload m) {
        b.writeUtf(m.town);
        CompoundTag t = new CompoundTag();
        t.put("Lines", SquadNbt.writeAll(m.lines.stream().map(Line::stack).toList()));
        t.put("Caught", SquadNbt.writeAll(m.caught));
        b.writeNbt(t);
        for (Line l : m.lines) for (int i : new int[] {l.dead, l.hurt, l.ready}) b.writeVarInt(i);
        Numbers n = m.numbers;
        for (int i : new int[] {n.fallen, n.money, n.room, n.along, n.most, n.carried, n.mouths, n.food, n.colour, n.theirs, n.ransom}) b.writeInt(i);
        b.writeCollection(m.held, FriendlyByteBuf::writeVarInt);
        b.writeCollection(m.spoils.weapons(), (o, w) -> {
            o.writeUtf(w.design().code());
            o.writeEnum(w.quality());
        });
        b.writeUtf(m.spoils.good());
        b.writeVarInt(m.spoils.goods());
        b.writeVarInt(m.spoils.food());
        b.writeCollection(m.spoils.more(), (o, p) -> {
            o.writeUtf(p.item());
            o.writeVarInt(p.count());
        });
        b.writeCollection(m.bodies, BODY);
        b.writeVarInt(m.freed);
    }

    private static AfterBattlePayload read(FriendlyByteBuf b) {
        String town = b.readUtf();
        CompoundTag t = b.readNbt();
        if (t == null) t = new CompoundTag();
        List<Line> lines = new ArrayList<>();
        for (Squad s : SquadNbt.readAll(t, "Lines")) lines.add(new Line(s, b.readVarInt(), b.readVarInt(), b.readVarInt()));
        Numbers n = new Numbers(b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt());
        List<Integer> held = b.readList(FriendlyByteBuf::readVarInt);
        List<Prize> weapons = b.readList(i -> new Prize(Design.parse(i.readUtf()).orElse(Design.FIRST), i.readEnum(Quality.class)));
        FieldSpoils spoils = new FieldSpoils(weapons, b.readUtf(), b.readVarInt(), b.readVarInt(), b.readList(i -> new FieldSpoils.Pile(i.readUtf(), i.readVarInt())));
        return new AfterBattlePayload(town, List.copyOf(lines), n, SquadNbt.readAll(t, "Caught"), held, spoils, b.readList(BODY), b.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
