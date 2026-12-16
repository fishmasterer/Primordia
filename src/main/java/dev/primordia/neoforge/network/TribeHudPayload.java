package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client, every second while the player is near their tribe (or a tribe they live in): its header line and
 * up to {@link #STRIP} nearest members for the HUD strip. {@link #NONE} hides the strip. Once the tribe is a town,
 * {@code goods} carries its materials and wealth with today's Town Chest intake; it is empty for a tribe.
 */
public record TribeHudPayload(boolean shown, String name, int population, int cap, int food, int foodCap, boolean starving,
                              List<Member> members, String order, String raid,
                              List<Good> goods) implements CustomPacketPayload {
    public static final int STRIP = 6;
    public static final TribeHudPayload NONE = new TribeHudPayload(false, "", 0, 0, 0, 0, false, List.of(), "work", "", List.of());
    public static final Type<TribeHudPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_hud"));

    public record Member(int entityId, boolean kin, float health, float maxHealth, boolean downed) {}

    /** A town good: what the stockpile holds, and today's Town Chest intake against its cap. */
    public record Good(String id, long amount, int today, int cap) {}

    public static final StreamCodec<FriendlyByteBuf, TribeHudPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeBoolean(m.shown);
        b.writeUtf(m.name);
        b.writeVarInt(m.population);
        b.writeVarInt(m.cap);
        b.writeVarInt(m.food);
        b.writeVarInt(m.foodCap);
        b.writeBoolean(m.starving);
        b.writeVarInt(m.members.size());
        for (Member x : m.members) {
            b.writeVarInt(x.entityId);
            b.writeBoolean(x.kin);
            b.writeFloat(x.health);
            b.writeFloat(x.maxHealth);
            b.writeBoolean(x.downed);
        }
        b.writeUtf(m.order);
        b.writeUtf(m.raid);
        b.writeVarInt(m.goods.size());
        for (Good g : m.goods) {
            b.writeUtf(g.id);
            b.writeVarLong(g.amount);
            b.writeVarInt(g.today);
            b.writeVarInt(g.cap);
        }
    }, b -> {
        boolean shown = b.readBoolean();
        String name = b.readUtf();
        int pop = b.readVarInt(), cap = b.readVarInt(), food = b.readVarInt(), foodCap = b.readVarInt();
        boolean starving = b.readBoolean();
        int n = Math.min(b.readVarInt(), STRIP);
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < n; i++) members.add(new Member(b.readVarInt(), b.readBoolean(), b.readFloat(), b.readFloat(), b.readBoolean()));
        String order = b.readUtf(), raid = b.readUtf();
        int g = Math.min(b.readVarInt(), 4);
        List<Good> goods = new ArrayList<>();
        for (int i = 0; i < g; i++) goods.add(new Good(b.readUtf(), b.readVarLong(), b.readVarInt(), b.readVarInt()));
        return new TribeHudPayload(shown, name, pop, cap, food, foodCap, starving, members, order, raid, goods);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
