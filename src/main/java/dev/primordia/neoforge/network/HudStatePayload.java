package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Server → client: what the HUD shows that the client can't see for itself. The pack (including members outside
 * render range), the pack limit, and the Impress encounter this player is in. Sent when it changes, checked twice
 * a second.
 *
 * @param impressId entity id of the creature you are impressing, or -1
 */
public record HudStatePayload(List<Member> pack, int packLimit, int impressId, int rapport, int misses, List<Goal> goals,
                              List<Goal> today, Goal stage)
        implements CustomPacketPayload {
    public static final Type<HudStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hud_state"));

    public static final HudStatePayload EMPTY = new HudStatePayload(List.of(), 0, -1, 0, 0, List.of(), List.of(), Goal.NONE);

    /**
     * One pack member. {@code order} is an Order ordinal; {@code downedSeconds} is the revive time left;
     * {@code near} is false beyond 48 blocks (the roster greys the row). {@code bond} is 0 to 100 and {@code want}
     * a Bond.Want ordinal, or -1 when it wants nothing. {@code skill} is its field skill's
     * {@code FieldSkills.Skill} code.
     */
    public record Member(int entityId, String name, float health, float maxHealth, int order, boolean downed, int downedSeconds,
                         boolean near, int bond, int want, boolean moveReady, int skill) {
        public static final StreamCodec<ByteBuf, Member> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public Member decode(ByteBuf b) {
                return new Member(ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.STRING_UTF8.decode(b), b.readFloat(), b.readFloat(),
                        ByteBufCodecs.VAR_INT.decode(b), b.readBoolean(), ByteBufCodecs.VAR_INT.decode(b), b.readBoolean(),
                        ByteBufCodecs.VAR_INT.decode(b), b.readByte(), b.readBoolean(), b.readByte());
            }

            @Override
            public void encode(ByteBuf b, Member m) {
                ByteBufCodecs.VAR_INT.encode(b, m.entityId);
                ByteBufCodecs.STRING_UTF8.encode(b, m.name);
                b.writeFloat(m.health);
                b.writeFloat(m.maxHealth);
                ByteBufCodecs.VAR_INT.encode(b, m.order);
                b.writeBoolean(m.downed);
                ByteBufCodecs.VAR_INT.encode(b, m.downedSeconds);
                b.writeBoolean(m.near);
                ByteBufCodecs.VAR_INT.encode(b, m.bond);
                b.writeByte(m.want);
                b.writeBoolean(m.moveReady);
                b.writeByte(m.skill);
            }
        };
    }

    /** One line of the goal tracker; {@code need} 0 means no progress bar. */
    public record Goal(String text, int have, int need) {
        /** No goal: the stage line is hidden. */
        public static final Goal NONE = new Goal("", 0, 0);

        public static final StreamCodec<ByteBuf, Goal> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Goal::text, ByteBufCodecs.VAR_INT, Goal::have, ByteBufCodecs.VAR_INT, Goal::need, Goal::new);
    }

    private static final StreamCodec<ByteBuf, List<Member>> PACK = Member.STREAM_CODEC.apply(ByteBufCodecs.list(16));
    private static final StreamCodec<ByteBuf, List<Goal>> GOALS = Goal.STREAM_CODEC.apply(ByteBufCodecs.list(8));

    public static final StreamCodec<ByteBuf, HudStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public HudStatePayload decode(ByteBuf b) {
            return new HudStatePayload(PACK.decode(b), ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.INT.decode(b),
                    ByteBufCodecs.VAR_INT.decode(b), ByteBufCodecs.VAR_INT.decode(b), GOALS.decode(b), GOALS.decode(b), Goal.STREAM_CODEC.decode(b));
        }

        @Override
        public void encode(ByteBuf b, HudStatePayload p) {
            PACK.encode(b, p.pack);
            ByteBufCodecs.VAR_INT.encode(b, p.packLimit);
            ByteBufCodecs.INT.encode(b, p.impressId);
            ByteBufCodecs.VAR_INT.encode(b, p.rapport);
            ByteBufCodecs.VAR_INT.encode(b, p.misses);
            GOALS.encode(b, p.goals);
            GOALS.encode(b, p.today);
            Goal.STREAM_CODEC.encode(b, p.stage);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
