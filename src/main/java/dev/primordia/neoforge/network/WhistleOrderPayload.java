package dev.primordia.neoforge.network;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.OrderWheel;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.WhistleOrders;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import dev.primordia.neoforge.tribe.CrewOrders;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.util.Notify;

/**
 * Client → server: a wedge picked on the order wheel ({@link OrderWheel.Entry} index). The server checks the whistle,
 * that the wedge belongs to the player's stage (and to {@code crew}, for a town's), and then the pack, tribe or town and range.
 */
public record WhistleOrderPayload(int order, String crew) implements CustomPacketPayload {
    public static final Type<WhistleOrderPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "whistle_order"));
    public static final StreamCodec<ByteBuf, WhistleOrderPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WhistleOrderPayload::order,
            ByteBufCodecs.stringUtf8(32), WhistleOrderPayload::crew, WhistleOrderPayload::new);

    /** An order that isn't for one of a town's crews. */
    public WhistleOrderPayload(int order) {
        this(order, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(WhistleOrderPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) give(p, OrderWheel.Entry.byIndex(msg.order()), msg.crew());
        });
    }

    /** Carries out a wedge of the order wheel. */
    public static void give(ServerPlayer p, OrderWheel.Entry e) {
        give(p, e, "");
    }

    /** The same, to one of a town's crews ({@link OrderWheel.Crew#id}). */
    public static void give(ServerPlayer p, OrderWheel.Entry e, String crew) {
        if (e != null && e.group == OrderWheel.Group.FIGHT) {
            dev.primordia.neoforge.entity.PackPlan.give(p, e);
            return;
        }
        if (e == OrderWheel.Entry.FETCH) {
            dev.primordia.neoforge.remains.BoneFetch.send(p);
            return;
        }
        if (!OrderWheel.offered(dev.primordia.neoforge.form.Forms.get(p).stage(), e)) return;
        if (!(p.getMainHandItem().getItem() instanceof BoneWhistleItem) && !(p.getOffhandItem().getItem() instanceof BoneWhistleItem)) return;
        if (e.group == OrderWheel.Group.CREW) {
            OrderWheel.crew(crew).filter(c -> c.orders().contains(e)).ifPresent(c -> CrewOrders.give(p, c, e));
            return;
        }
        switch (e) {
            case FOLLOW -> BoneWhistleItem.orderPack(p, Order.FOLLOW);
            case STAY -> BoneWhistleItem.orderPack(p, Order.STAY);
            case HUNT -> BoneWhistleItem.orderPack(p, Order.HUNT);
            case CALL_BACK -> BoneWhistleItem.callBack(p);
            case CALL_TEAM -> BoneWhistleItem.callTeam(p);
            case WORK, TRIBE_FOLLOW, TRIBE_HOLD, TRIBE_CHARGE -> {
                TribeOrder order = e == OrderWheel.Entry.WORK ? TribeOrder.WORK : e == OrderWheel.Entry.TRIBE_HOLD ? TribeOrder.HOLD : TribeOrder.FOLLOW;
                boolean charge = e == OrderWheel.Entry.TRIBE_CHARGE;
                if (!charge) dev.primordia.neoforge.tribe.Tactics.pack(p, order);
                boolean given = charge ? dev.primordia.neoforge.tribe.Tactics.charge(p) : TribeRoles.giveOrder(p, order);
                if (!given) Notify.bar(p, Notify.Tone.NOTE, "network.whistle_order_payload.no_tribe_to_order");
            }
            case WORK_LATE -> {
                if (!TribeRoles.workLate(p)) Notify.bar(p, Notify.Tone.NOTE, "network.whistle_order_payload.no_tribe_to_order");
            }
            case DIET_POWER -> dev.primordia.neoforge.tribe.ChiefPowers.use(p, dev.primordia.core.tribe.ChiefPower.Kind.DIET);
            case PATH_POWER -> dev.primordia.neoforge.tribe.ChiefPowers.use(p, dev.primordia.core.tribe.ChiefPower.Kind.PATH);
            case MOVE -> WhistleOrders.give(p, WhistleRules.Order.MOVE, OrderWheel.troops(crew));
            case GUARD_FOLLOW -> WhistleOrders.give(p, WhistleRules.Order.FOLLOW, OrderWheel.troops(crew));
            case CHARGE -> WhistleOrders.give(p, WhistleRules.Order.CHARGE, OrderWheel.troops(crew));
            case HOLD -> WhistleOrders.give(p, WhistleRules.Order.HOLD, OrderWheel.troops(crew));
            case POSTS -> WhistleOrders.give(p, WhistleRules.Order.POSTS, OrderWheel.troops(crew));
            case CLOSE_UP -> WhistleOrders.give(p, WhistleRules.Order.CLOSE_UP, OrderWheel.troops(crew));
            case SPREAD_OUT -> WhistleOrders.give(p, WhistleRules.Order.SPREAD_OUT, OrderWheel.troops(crew));
            case FOCUS, ALL_IN, FALL_BACK, FETCH -> {} // given above: they need no whistle
        }
    }
}
