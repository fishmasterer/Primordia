package dev.primordia.api.event;

import dev.primordia.core.clock.Schedule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;

/** The world clock: the overworld's day and night, and saved jobs coming due. */
public abstract class WorldClockEvent extends Event {
    private final MinecraftServer server;
    private final long day;

    protected WorldClockEvent(MinecraftServer server, long day) {
        this.server = server;
        this.day = day;
    }

    public MinecraftServer getServer() { return server; }

    /** The day number (overworld day time / 24000) when the event fired. */
    public long getDay() { return day; }

    /** Dusk: night as raids see it has begun. */
    public static final class NightFell extends WorldClockEvent {
        public NightFell(MinecraftServer server, long day) { super(server, day); }
    }

    /** Dawn, including players sleeping through the night. */
    public static final class DayBroke extends WorldClockEvent {
        public DayBroke(MinecraftServer server, long day) { super(server, day); }
    }

    /** The day count went up. Good for daily resets, festivals and anything "once a day". */
    public static final class NewDay extends WorldClockEvent {
        public NewDay(MinecraftServer server, long day) { super(server, day); }
    }

    /**
     * A saved job came due. Fires for every job, before its kind's handler runs, so add-ons can watch jobs they
     * didn't schedule. {@link #setHandled} stops the handler from running.
     */
    public static final class JobDue extends WorldClockEvent {
        private final Schedule.Job<CompoundTag> job;
        private boolean handled;

        public JobDue(MinecraftServer server, long day, Schedule.Job<CompoundTag> job) {
            super(server, day);
            this.job = job;
        }

        public ResourceLocation getKind() { return ResourceLocation.parse(job.kind()); }

        public String getKey() { return job.key(); }

        /** The job's data. A copy: changing it changes nothing. */
        public CompoundTag getPayload() { return job.payload().copy(); }

        public long getDue() { return job.due(); }

        public boolean isHandled() { return handled; }

        public void setHandled() { handled = true; }
    }
}
