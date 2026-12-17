package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.BuildingPlansItem;
import dev.primordia.neoforge.work.Work;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the Building Plans card: set the held plans to this blueprint (cohesion step 8). */
public record PlansPickPayload(String blueprint) implements CustomPacketPayload {
    public static final Type<PlansPickPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "plans_pick"));
    public static final StreamCodec<ByteBuf, PlansPickPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(128), PlansPickPayload::blueprint, PlansPickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(PlansPickPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) pick(p, msg.blueprint());
        });
    }

    /** Sets the plans in either hand to a blueprint. Returns whether it did. */
    public static boolean pick(ServerPlayer p, String blueprint) {
        if (Blueprints.get(blueprint).isEmpty()) return false;
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            var stack = p.getItemInHand(hand);
            if (stack.getItem() instanceof BuildingPlansItem) {
                stack.set(Work.PLANS_BLUEPRINT.get(), blueprint);
                return true;
            }
        }
        return false;
    }
}
