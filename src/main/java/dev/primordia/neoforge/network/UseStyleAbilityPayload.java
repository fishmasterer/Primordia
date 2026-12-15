package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: use the play-style ability (Lullaby Call, Rally Cry or Dread Roar). */
public record UseStyleAbilityPayload() implements CustomPacketPayload {
    public static final UseStyleAbilityPayload INSTANCE = new UseStyleAbilityPayload();
    public static final Type<UseStyleAbilityPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "use_style_ability"));
    public static final StreamCodec<ByteBuf, UseStyleAbilityPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(UseStyleAbilityPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) dev.primordia.neoforge.progress.Goals.useStyleAbility(p);
        });
    }
}
