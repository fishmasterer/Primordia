package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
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
 * Server → client: what a won fight came to, once whoever led it is back in the world (docs/loot.md).
 *
 * @param town    the town whose fund the money went to
 * @param lines   each stack that fought
 * @param captives those who were taken
 * @param fallen  how many foes fell, and {@code got} what was found on them: money, then food
 * @param morale  the party's morale after it
 * @param bodies  the bodies of the species that are here
 */
public record AfterBattlePayload(String town, List<Line> lines, Captives captives, int fallen, int money, int food, int morale, int colour, List<Genome> bodies) implements CustomPacketPayload {
    /**
     * One stack of the party.
     *
     * @param stack who they are, as many as went into the fight
     * @param dead  how many of them are gone, {@code hurt} how many were hurt in it, and {@code ready} how many more can be upgraded now
     */
    public record Line(Squad stack, int dead, int hurt, int ready, int xp) {
        public int left() {
            return stack.size() - dead;
        }
    }

    public static final Type<AfterBattlePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "after_battle"));
    public static final StreamCodec<FriendlyByteBuf, AfterBattlePayload> STREAM_CODEC = StreamCodec.of(AfterBattlePayload::write, AfterBattlePayload::read);
    private static final StreamCodec<ByteBuf, Genome> BODY = ByteBufCodecs.fromCodec(GenomeCodecs.GENOME);

    private static void write(FriendlyByteBuf b, AfterBattlePayload m) {
        b.writeUtf(m.town);
        CompoundTag t = new CompoundTag();
        t.put("Lines", SquadNbt.writeAll(m.lines.stream().map(Line::stack).toList()));
        SquadNbt.writeCaptives(t, m.captives);
        b.writeNbt(t);
        for (Line l : m.lines) for (int i : new int[] {l.dead, l.hurt, l.ready, l.xp}) b.writeVarInt(i);
        for (int i : new int[] {m.fallen, m.money, m.food, m.morale, m.colour}) b.writeInt(i);
        b.writeCollection(m.bodies, BODY);
    }

    private static AfterBattlePayload read(FriendlyByteBuf b) {
        String town = b.readUtf();
        CompoundTag t = b.readNbt();
        if (t == null) t = new CompoundTag();
        List<Line> lines = new ArrayList<>();
        for (Squad s : SquadNbt.readAll(t, "Lines")) lines.add(new Line(s, b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
        return new AfterBattlePayload(town, List.copyOf(lines), SquadNbt.readCaptives(t), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readList(BODY));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
