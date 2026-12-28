package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.Scenes;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server: a player held the key to leave an apex's arena to the end. */
public record LeaveArenaPayload() implements CustomPacketPayload {
    public static final Type<LeaveArenaPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "leave_arena"));
    public static final StreamCodec<ByteBuf, LeaveArenaPayload> STREAM_CODEC = StreamCodec.unit(new LeaveArenaPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LeaveArenaPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (ArenaLevel.colosseum(p.level())) Scenes.leaves(p);
            else Arenas.leaves(p);
        });
    }
}
