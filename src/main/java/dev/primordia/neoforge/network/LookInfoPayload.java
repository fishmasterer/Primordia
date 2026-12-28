package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the answer to a {@link LookQueryPayload}. Empty strings mean "none": no tribe, no owner, no job.
 * {@code role} is a tribe role id (gatherer, builder, guard, idle); {@code task} what it is doing and {@code reason}
 * why it can't work, if it is stuck (job system redesign, look card). For a rival tribe's member {@code tribe} is the
 * rival's name, {@code rival} its mood toward the asker's tribe (friendly, wary, hostile, or won) and {@code wants}
 * the instruments it listens to, as words (playtest 0.25.8: rival members read as "Wild"). For a tribe's own member
 * {@code talent} is "gift|flaw|rank": the jobs it is born good and poor at, and how practised it is in its job
 * ("", practised or veteran; see {@code KinTalent}). {@code seasoned}: the Nest roles it is Seasoned in, with commas ({@code NestService}).
 * Who is on the roads with no city's folk is told by {@code rival} too: troops, troops_yours, lord, ruler or robber.
 * {@code might} is its Might as it stands, 0 when not told; {@code odds} is for a boss: "outmatched|even|strong" for you and your
 * pack against it, then the one of yours most likely to go down, as "even|Pip".
 */
public record LookInfoPayload(int entityId, String tribe, String owner, String role, String task, String reason,
                              String rival, String wants, String talent, String seasoned, int might, String odds) implements CustomPacketPayload {
    public static final Type<LookInfoPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "look_info"));
    public static final StreamCodec<ByteBuf, LookInfoPayload> STREAM_CODEC = StreamCodec.of((buf, m) -> {
        ByteBufCodecs.VAR_INT.encode(buf, m.entityId());
        for (String v : new String[] {m.tribe(), m.owner(), m.role(), m.task(), m.reason(), m.rival(), m.wants(), m.talent(), m.seasoned(), m.odds()}) ByteBufCodecs.STRING_UTF8.encode(buf, v);
        ByteBufCodecs.VAR_INT.encode(buf, m.might());
    }, buf -> read(buf, new LookInfoPayload(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
            ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
            ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
            ByteBufCodecs.STRING_UTF8.decode(buf))));

    /** The two fields that follow the older ones. */
    private static LookInfoPayload read(ByteBuf buf, LookInfoPayload m) {
        String odds = ByteBufCodecs.STRING_UTF8.decode(buf);
        return m.might(ByteBufCodecs.VAR_INT.decode(buf), odds);
    }

    public LookInfoPayload might(int might, String odds) {
        return new LookInfoPayload(entityId, tribe, owner, role, task, reason, rival, wants, talent, seasoned, might, odds);
    }

    public LookInfoPayload(int entityId, String tribe, String owner, String role, String task, String reason, String rival, String wants, String talent, String seasoned) {
        this(entityId, tribe, owner, role, task, reason, rival, wants, talent, seasoned, 0, "");
    }

    public LookInfoPayload(int entityId, String tribe, String owner, String role, String task, String reason, String rival, String wants, String talent) {
        this(entityId, tribe, owner, role, task, reason, rival, wants, talent, "");
    }

    public LookInfoPayload(int entityId, String tribe, String owner, String role, String task, String reason) {
        this(entityId, tribe, owner, role, task, reason, "", "", "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
