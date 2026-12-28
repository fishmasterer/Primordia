package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.war.PartyGoodsMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client → server: opens the party's goods, or does something in them (docs/party-goods.md). The server asks again whether it can be.
 *
 * @param menu the open menu's number
 * @param row  the number of a row, {@code amount} how many of it, and {@code what} the kind of animal
 */
public record PartyGoodsActionPayload(Action action, int menu, int row, int amount, String what) implements CustomPacketPayload {
    public enum Action { OPEN, TAKE, KEEP, STORE, STORE_ALL, LEAD, GIVE_BACK }

    public static final PartyGoodsActionPayload OPEN = new PartyGoodsActionPayload(Action.OPEN, 0, 0, 0, "");
    public static final Type<PartyGoodsActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "party_goods_action"));
    public static final StreamCodec<FriendlyByteBuf, PartyGoodsActionPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeEnum(m.action);
        b.writeVarInt(m.menu);
        b.writeVarInt(m.row);
        b.writeVarInt(m.amount);
        b.writeUtf(m.what, 128);
    }, b -> new PartyGoodsActionPayload(b.readEnum(Action.class), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readUtf(128)));

    public static void handle(PartyGoodsActionPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator()) return;
            if (m.action == Action.OPEN) PartyGoods.open(p);
            else if (p.containerMenu instanceof PartyGoodsMenu menu && menu.containerId == m.menu) menu.act(p, m);
        });
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
