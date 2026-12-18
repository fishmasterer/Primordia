package dev.primordia.neoforge.clock;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.clock.Schedule;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;

import java.util.List;

/** The world clock's saved jobs ({@code data/primordia_clock.dat} in the overworld). */
public final class ClockData extends WorldStore<Schedule<CompoundTag>> {
    public static final String NAME = "primordia_clock";

    private record SavedJob(long seq, String kind, String key, long due, CompoundTag data) {
        static final Codec<SavedJob> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Seq", 0L).forGetter(SavedJob::seq),
                WorldCodecs.field(Codec.STRING, "Kind", "").forGetter(SavedJob::kind),
                WorldCodecs.field(Codec.STRING, "Key", "").forGetter(SavedJob::key),
                WorldCodecs.field(Codec.LONG, "Due", 0L).forGetter(SavedJob::due),
                WorldCodecs.field(CompoundTag.CODEC, "Data", new CompoundTag()).forGetter(SavedJob::data)
        ).apply(i, SavedJob::new));
    }

    /** {@code Jobs}: every job, earliest first. */
    static final Codec<Schedule<CompoundTag>> CODEC = RecordCodecBuilder.<List<SavedJob>>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(SavedJob.CODEC), "Jobs", List.of()).forGetter(l -> l)
    ).apply(i, l -> l)).xmap(ClockData::restore, ClockData::jobs);

    public static final Kind<Schedule<CompoundTag>, ClockData> KIND =
            WorldStore.kind(NAME, SaveFormats.CLOCK, CODEC, Schedule::new, ClockData::new).copyOnWrite(Schedule::copy);
    public static final Factory<ClockData> FACTORY = KIND.factory();

    private ClockData(Schedule<CompoundTag> schedule) {
        super(KIND, schedule);
    }

    public static ClockData get(MinecraftServer server) {
        return KIND.get(server);
    }

    private static Schedule<CompoundTag> restore(List<SavedJob> jobs) {
        Schedule<CompoundTag> s = new Schedule<>();
        for (SavedJob j : jobs) s.restore(j.seq(), j.kind(), j.key(), j.due(), j.data());
        return s;
    }

    private static List<SavedJob> jobs(Schedule<CompoundTag> s) {
        return s.all().stream().map(j -> new SavedJob(j.seq(), j.kind(), j.key(), j.due(), j.payload().copy())).toList();
    }
}
