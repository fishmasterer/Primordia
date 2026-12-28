package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Shortcuts;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a button under the inventory that has no key of its own was pressed ({@code client.ShortcutRow}). */
public record ShortcutPayload(To to) implements CustomPacketPayload {
    public enum To { ATLAS, TOWN, HEROES }

    public static final Type<ShortcutPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shortcut"));
    public static final StreamCodec<FriendlyByteBuf, ShortcutPayload> STREAM_CODEC = StreamCodec.of((b, m) -> b.writeEnum(m.to), b -> new ShortcutPayload(b.readEnum(To.class)));

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(ShortcutPayload m, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Shortcuts.open(p, m.to);
        });
    }
}
