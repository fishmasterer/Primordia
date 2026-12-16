package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownBuildings;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the blueprint card: set the held Town Blueprint to this building. */
public record TownBlueprintPickPayload(String kind) implements CustomPacketPayload {
    public static final Type<TownBlueprintPickPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "town_blueprint_pick"));
    public static final StreamCodec<ByteBuf, TownBlueprintPickPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), TownBlueprintPickPayload::kind, TownBlueprintPickPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TownBlueprintPickPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p) || dev.primordia.core.civ.TownBuilding.byId(msg.kind()).isEmpty()) return;
            for (var hand : net.minecraft.world.InteractionHand.values()) {
                var stack = p.getItemInHand(hand);
                if (stack.is(TownBuildings.TOWN_BLUEPRINT.get())) {
                    stack.set(TownBuildings.KIND.get(), msg.kind());
                    return;
                }
            }
        });
    }
}
