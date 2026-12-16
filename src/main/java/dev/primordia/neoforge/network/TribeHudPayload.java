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
 * up to {@link #STRIP} nearest members for the HUD strip. {@link #NONE} hides the strip.
 */
public record TribeHudPayload(boolean shown, String name, int population, int cap, int food, int foodCap, boolean starving,
                              List<Member> members, String order, String raid) implements CustomPacketPayload {
    public static final int STRIP = 6;
    public static final TribeHudPayload NONE = new TribeHudPayload(false, "", 0, 0, 0, 0, false, List.of(), "work", "");
    public static final Type<TribeHudPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_hud"));

    public record Member(int entityId, boolean kin, float health, float maxHealth, boolean downed) {}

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
    }, b -> {
        boolean shown = b.readBoolean();
        String name = b.readUtf();
        int pop = b.readVarInt(), cap = b.readVarInt(), food = b.readVarInt(), foodCap = b.readVarInt();
        boolean starving = b.readBoolean();
        int n = Math.min(b.readVarInt(), STRIP);
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < n; i++) members.add(new Member(b.readVarInt(), b.readBoolean(), b.readFloat(), b.readFloat(), b.readBoolean()));
        return new TribeHudPayload(shown, name, pop, cap, food, foodCap, starving, members, b.readUtf(), b.readUtf());
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
