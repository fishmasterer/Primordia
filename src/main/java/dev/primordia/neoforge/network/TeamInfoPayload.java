package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server → client: the player's team for the team screen. Sent when asked and whenever the team changes. */
public record TeamInfoPayload(List<Member> members, int maxSize, boolean scoreboard) implements CustomPacketPayload {
    public static final Type<TeamInfoPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "team_info"));

    /** One row: name, evolution level, a short state ("Down!", "12 blocks away", "Away"), and whether it is you. */
    public record Member(String name, int level, String state, boolean downed, boolean self) {
        public static final StreamCodec<ByteBuf, Member> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Member::name,
                ByteBufCodecs.VAR_INT, Member::level,
                ByteBufCodecs.STRING_UTF8, Member::state,
                ByteBufCodecs.BOOL, Member::downed,
                ByteBufCodecs.BOOL, Member::self,
                Member::new);
    }

    public static final StreamCodec<ByteBuf, TeamInfoPayload> STREAM_CODEC = StreamCodec.composite(
            Member.STREAM_CODEC.apply(ByteBufCodecs.list(64)), TeamInfoPayload::members,
            ByteBufCodecs.VAR_INT, TeamInfoPayload::maxSize,
            ByteBufCodecs.BOOL, TeamInfoPayload::scoreboard,
            TeamInfoPayload::new);

    public boolean inTeam() {
        return members.size() > 1;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
