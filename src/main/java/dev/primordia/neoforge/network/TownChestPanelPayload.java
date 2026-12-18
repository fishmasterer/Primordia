package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownChestPanel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: the open Town Chest's page changed (goods went in, the day turned), so the screen redraws it. */
public record TownChestPanelPayload(TownChestPanel panel) implements CustomPacketPayload {
    public static final Type<TownChestPanelPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_chest_panel"));
    public static final StreamCodec<FriendlyByteBuf, TownChestPanelPayload> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> msg.panel().write(buf), buf -> new TownChestPanelPayload(TownChestPanel.read(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
