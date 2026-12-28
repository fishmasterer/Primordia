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
 * Server → client: open the Totem at {@code pos}. Before founding it carries what the Found a tribe screen shows; after,
 * the tribe summary the Totem screen shows. {@code refusal} is why the main action (found, or hatch kin) can't happen
 * now, as one line, or "" if it can.
 *
 * @param style     the trait from the play style ("Kindred"), and {@code ability} the carried-over ability
 * @param joining   pack and herd creatures that would join (before founding)
 * @param nestFood  food that would move from the Nest (before founding)
 * @param powers    the chief's two powers and whether each is ready ({@link TribeHudPayload.Powers#NONE} for anyone else)
 * @param show      the tribe's Show in tenths (brief T6), worked out on the server
 * @param troops    what a town's garrison eats a day from the same store
 * @param levels    whether the chief may let the kin level the camp, and hasn't yet
 */
public record OpenTotemPayload(BlockPos pos, boolean founded, String name, String refusal, String style, String ability,
                               int dna, int cost, int joining, int nestFood,
                               int population, int cap, int food, int foodCap, boolean starving, int freeLeft, long foundedDay,
                               boolean chief, int hatchFood, int hatchDna, List<Member> members, Card card, int show, int troops, boolean levels,
                               TribeHudPayload.Powers powers) implements CustomPacketPayload {
    public static final Type<OpenTotemPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_totem"));

    /** One member row: kin or companion, and its health. */
    public record Member(String name, boolean kin, float health, float maxHealth) {}

    /** The chief's consequence card: its name, ability and effect, and whether the ability may be used today. */
    public record Card(String name, String ability, String effect, boolean ready) {
        public static final Card NONE = new Card("", "", "", false);
        public boolean held() { return !name.isEmpty(); }
    }

    public static final StreamCodec<FriendlyByteBuf, OpenTotemPayload> STREAM_CODEC = StreamCodec.of(OpenTotemPayload::write, OpenTotemPayload::read);

    static void write(FriendlyByteBuf b, OpenTotemPayload m) {
        b.writeBlockPos(m.pos);
        b.writeBoolean(m.founded);
        b.writeUtf(m.name);
        b.writeUtf(m.refusal);
        b.writeUtf(m.style);
        b.writeUtf(m.ability);
        b.writeVarInt(m.dna);
        b.writeVarInt(m.cost);
        b.writeVarInt(m.joining);
        b.writeVarInt(m.nestFood);
        b.writeVarInt(m.population);
        b.writeVarInt(m.cap);
        b.writeVarInt(m.food);
        b.writeVarInt(m.foodCap);
        b.writeBoolean(m.starving);
        b.writeVarInt(m.freeLeft);
        b.writeVarLong(m.foundedDay);
        b.writeBoolean(m.chief);
        b.writeVarInt(m.hatchFood);
        b.writeVarInt(m.hatchDna);
        b.writeVarInt(m.members.size());
        for (Member x : m.members) {
            b.writeUtf(x.name);
            b.writeBoolean(x.kin);
            b.writeFloat(x.health);
            b.writeFloat(x.maxHealth);
        }
        b.writeUtf(m.card.name);
        b.writeUtf(m.card.ability);
        b.writeUtf(m.card.effect);
        b.writeBoolean(m.card.ready);
        b.writeVarInt(m.show);
        b.writeVarInt(m.troops);
        b.writeBoolean(m.levels);
        m.powers.write(b);
    }

    static OpenTotemPayload read(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        boolean founded = b.readBoolean();
        String name = b.readUtf(), refusal = b.readUtf(), style = b.readUtf(), ability = b.readUtf();
        int dna = b.readVarInt(), cost = b.readVarInt(), joining = b.readVarInt(), nestFood = b.readVarInt();
        int population = b.readVarInt(), cap = b.readVarInt(), food = b.readVarInt(), foodCap = b.readVarInt();
        boolean starving = b.readBoolean();
        int freeLeft = b.readVarInt();
        long day = b.readVarLong();
        boolean chief = b.readBoolean();
        int hatchFood = b.readVarInt(), hatchDna = b.readVarInt();
        int n = Math.min(b.readVarInt(), 64);
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < n; i++) members.add(new Member(b.readUtf(), b.readBoolean(), b.readFloat(), b.readFloat()));
        Card card = new Card(b.readUtf(), b.readUtf(), b.readUtf(), b.readBoolean());
        int show = b.readVarInt(), troops = b.readVarInt();
        return new OpenTotemPayload(pos, founded, name, refusal, style, ability, dna, cost, joining, nestFood, population, cap, food,
                foodCap, starving, freeLeft, day, chief, hatchFood, hatchDna, members, card, show, troops, b.readBoolean(), TribeHudPayload.Powers.read(b));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
