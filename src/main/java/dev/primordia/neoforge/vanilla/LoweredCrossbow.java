package dev.primordia.neoforge.vanilla;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** A pillager, which may let its crossbow hang instead of holding it up ({@code PillagerMixin}). It lasts as long as the entity is loaded, on either side. */
public interface LoweredCrossbow {
    boolean primordia$isLowered();

    void primordia$lower(boolean lowered);

    /** Server to clients: a pillager lowered its crossbow, or took it up again. */
    record Shown(int entity, boolean lowered) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "crossbow_lowered"));
        public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shown::entity, ByteBufCodecs.BOOL, Shown::lowered, Shown::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof LoweredCrossbow c && c.primordia$isLowered() && e.getEntity() instanceof ServerPlayer to) Net.send(to, new Shown(e.getTarget().getId(), true));
        });
    }

    /** On the server. Anything but a pillager has no crossbow to lower. */
    static void lower(Entity e, boolean lowered) {
        if (!(e instanceof LoweredCrossbow c) || c.primordia$isLowered() == lowered) return;
        c.primordia$lower(lowered);
        Net.watching(e, new Shown(e.getId(), lowered));
    }

    static void told(Level level, Shown msg) {
        if (level.getEntity(msg.entity()) instanceof LoweredCrossbow c) c.primordia$lower(msg.lowered());
    }
}
