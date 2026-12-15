package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.ActiveAbilities;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: "use ability slot N". The server checks the part, the cooldown and the downed state. */
public record UseAbilityPayload(int slot) implements CustomPacketPayload {
    public static final Type<UseAbilityPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "use_ability"));

    public static final StreamCodec<ByteBuf, UseAbilityPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(UseAbilityPayload::new, UseAbilityPayload::slot);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(UseAbilityPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) ActiveAbilities.use(p, msg.slot());
        });
    }
}
