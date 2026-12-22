package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: open the Bone Whistle's job wheel for one creature (job system redesign, "Whistle"): the jobs it
 * may take, its skill in each, and the job it has now.
 */
public record JobWheelPayload(int entityId, String name, String current, boolean pinned, List<Option> options) implements CustomPacketPayload {
    public static final Type<JobWheelPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "job_wheel"));

    /** One wedge: a job id ("idle" for no job) the creature's skill at it, and its work pips (0 for a tribe's job, which shows the skill). */
    public record Option(String job, float skill, int pips) {
        public Option(String job, float skill) { this(job, skill, 0); }
    }

    public static final StreamCodec<FriendlyByteBuf, JobWheelPayload> STREAM_CODEC = StreamCodec.of((b, m) -> {
        b.writeVarInt(m.entityId);
        b.writeUtf(m.name);
        b.writeUtf(m.current);
        b.writeBoolean(m.pinned);
        b.writeVarInt(m.options.size());
        for (Option o : m.options) {
            b.writeUtf(o.job);
            b.writeFloat(o.skill);
            b.writeVarInt(o.pips);
        }
    }, b -> {
        int id = b.readVarInt();
        String name = b.readUtf(), current = b.readUtf();
        boolean pinned = b.readBoolean();
        int n = Math.min(b.readVarInt(), 16);
        List<Option> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new Option(b.readUtf(), b.readFloat(), b.readVarInt()));
        return new JobWheelPayload(id, name, current, pinned, out);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
