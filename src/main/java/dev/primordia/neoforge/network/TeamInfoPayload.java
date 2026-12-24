package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Server → client: the player's team for the team menu. Sent when asked and whenever the team changes.
 * {@code name} is empty when the team has none; {@code youLead} lets the menu offer the leader's buttons.
 */
public record TeamInfoPayload(String name, List<Member> members, int maxSize, boolean scoreboard, boolean youLead) implements CustomPacketPayload {
    public static final Type<TeamInfoPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "team_info"));
    public static final TeamInfoPayload NONE = new TeamInfoPayload("", List.of(), 8, false, false);

    /**
     * One row: who, evolution level, a short state ("Down!", "12 blocks NE", "Away"), whether downed, whether it is you,
     * whether they lead, whether they are still a guest on the team's land, and what leaving the team (or being
     * removed) would cost them, a line each, for the menu to show before it is done.
     */
    public record Member(UUID id, String name, int level, String state, boolean downed, boolean self, boolean leader, boolean guest, String loses,
                         String move) {
        public Member(UUID id, String name, int level, String state, boolean downed, boolean self, boolean leader) {
            this(id, name, level, state, downed, self, leader, false, "", "");
        }

        /** Without {@code move}: the name of the town this member leads, when the viewer may make it their home, else "". */
        public Member(UUID id, String name, int level, String state, boolean downed, boolean self, boolean leader, boolean guest, String loses) {
            this(id, name, level, state, downed, self, leader, guest, loses, "");
        }

        public static final StreamCodec<ByteBuf, Member> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Member decode(ByteBuf b) {
                return new Member(UUIDUtil.STREAM_CODEC.decode(b), ByteBufCodecs.STRING_UTF8.decode(b), ByteBufCodecs.VAR_INT.decode(b),
                        ByteBufCodecs.STRING_UTF8.decode(b), b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readBoolean(), ByteBufCodecs.STRING_UTF8.decode(b),
                        ByteBufCodecs.STRING_UTF8.decode(b));
            }

            @Override
            public void encode(ByteBuf b, Member m) {
                UUIDUtil.STREAM_CODEC.encode(b, m.id);
                ByteBufCodecs.STRING_UTF8.encode(b, m.name);
                ByteBufCodecs.VAR_INT.encode(b, m.level);
                ByteBufCodecs.STRING_UTF8.encode(b, m.state);
                b.writeBoolean(m.downed);
                b.writeBoolean(m.self);
                b.writeBoolean(m.leader);
                b.writeBoolean(m.guest);
                ByteBufCodecs.STRING_UTF8.encode(b, m.loses);
                ByteBufCodecs.STRING_UTF8.encode(b, m.move);
            }
        };
    }

    public static final StreamCodec<ByteBuf, TeamInfoPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, TeamInfoPayload::name,
            Member.STREAM_CODEC.apply(ByteBufCodecs.list(64)), TeamInfoPayload::members,
            ByteBufCodecs.VAR_INT, TeamInfoPayload::maxSize,
            ByteBufCodecs.BOOL, TeamInfoPayload::scoreboard,
            ByteBufCodecs.BOOL, TeamInfoPayload::youLead,
            TeamInfoPayload::new);

    public boolean inTeam() {
        return members.size() > 1;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
