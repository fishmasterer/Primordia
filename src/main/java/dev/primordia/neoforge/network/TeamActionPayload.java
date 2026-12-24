package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.team.Teams;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/**
 * Client → server from the team menu: ask for the current team, leave it, or (leader only) rename the team, pass
 * the lead to {@code target}, remove {@code target} or end {@code target}'s guest time. The server checks who leads;
 * the client only hides buttons.
 */
public record TeamActionPayload(Action action, String text, UUID target) implements CustomPacketPayload {
    public enum Action { REFRESH, LEAVE, RENAME, PROMOTE, KICK, TRUST, LIVE }

    public static final Type<TeamActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "team_action"));
    private static final UUID NOBODY = new UUID(0, 0);
    public static final StreamCodec<ByteBuf, TeamActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), TeamActionPayload::action,
            ByteBufCodecs.stringUtf8(64), TeamActionPayload::text,
            UUIDUtil.STREAM_CODEC, TeamActionPayload::target,
            TeamActionPayload::new);

    public static TeamActionPayload refresh() { return new TeamActionPayload(Action.REFRESH, "", NOBODY); }

    public static TeamActionPayload leave() { return new TeamActionPayload(Action.LEAVE, "", NOBODY); }

    public static TeamActionPayload rename(String name) { return new TeamActionPayload(Action.RENAME, name, NOBODY); }

    public static TeamActionPayload promote(UUID who) { return new TeamActionPayload(Action.PROMOTE, "", who); }

    public static TeamActionPayload kick(UUID who) { return new TeamActionPayload(Action.KICK, "", who); }

    public static TeamActionPayload trust(UUID who) { return new TeamActionPayload(Action.TRUST, "", who); }

    /** The sender makes the town this teammate leads their home. */
    public static TeamActionPayload live(UUID leader) { return new TeamActionPayload(Action.LIVE, "", leader); }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(TeamActionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            switch (msg.action()) {
                case REFRESH -> Teams.sendInfo(p);
                case LEAVE -> Teams.leave(p);
                case RENAME -> Teams.rename(p, msg.text());
                case PROMOTE -> Teams.promote(p, msg.target());
                case KICK -> Teams.kick(p, msg.target());
                case TRUST -> Teams.trust(p, msg.target());
                case LIVE -> dev.primordia.neoforge.civ.Residents.moveTo(p, msg.target());
            }
        });
    }
}
