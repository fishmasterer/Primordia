package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.team.Teams;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client → server from the team screen: ask for the current team, or leave it. */
public record TeamActionPayload(boolean leave) implements CustomPacketPayload {
    public static final Type<TeamActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "team_action"));
    public static final StreamCodec<ByteBuf, TeamActionPayload> STREAM_CODEC = ByteBufCodecs.BOOL.map(TeamActionPayload::new, TeamActionPayload::leave);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TeamActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.leave()) Teams.leave(p);
            else Teams.sendInfo(p);
        });
    }
}
