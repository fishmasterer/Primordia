package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client, when it changes: the troops the player leads, for the corner of the screen ({@code hud.PartyHud}).
 *
 * @param troops how many there are, 0 for no party, and {@code fit} how many of them can fight
 * @param most   how many it has room for
 * @param days   how long its food lasts
 * @param morale 0 to 100
 * @param near   whether it is near enough to fight beside the player
 */
public record PartyHudPayload(int troops, int fit, int most, int days, int morale, boolean near) implements CustomPacketPayload {
    public static final PartyHudPayload NONE = new PartyHudPayload(0, 0, 0, 0, 0, false);
    public static final Type<PartyHudPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "party_hud"));
    public static final StreamCodec<FriendlyByteBuf, PartyHudPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        for (int i : new int[]{m.troops, m.fit, m.most, m.days, m.morale}) b.writeVarInt(i);
        b.writeBoolean(m.near);
    }, b -> new PartyHudPayload(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean()));

    public boolean shown() { return troops > 0; }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
