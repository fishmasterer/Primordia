package dev.primordia.neoforge.clock;

import com.mojang.logging.LogUtils;
import dev.primordia.api.event.WorldClockEvent;
import dev.primordia.core.clock.Cooldowns;
import dev.primordia.core.clock.Schedule;
import dev.primordia.core.clock.WorldCalendar;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * The one clock for Primordia's server-side timing. Everything that waits, repeats or happens "once a night"
 * goes through here instead of keeping its own counter:
 * <ul>
 *   <li>{@link #now} and {@link #day}: the overworld's game tick and day number, the same for every dimension;</li>
 *   <li>{@link #every} and {@link #everyPlayer}: repeating work (raid checks, migration scents);</li>
 *   <li>{@link #schedule}: saved jobs that survive restarts (grace periods, alliance countdowns, festivals), run by
 *       the handler registered for their kind with {@link #handle};</li>
 *   <li>{@link #later}: one-off waits that don't need saving;</li>
 *   <li>{@link #cooldowns}: per-player and per-thing cooldowns.</li>
 * </ul>
 * It also posts {@link WorldClockEvent}s for nightfall, daybreak and each new day.
 */
public final class WorldClock {
    private WorldClock() {}

    private static final Logger LOG = LogUtils.getLogger();

    private record Repeating(int period, Consumer<MinecraftServer> job) {}

    private record PlayerRepeating(int period, Consumer<ServerPlayer> job) {}

    private record Later(long due, long seq, Runnable job) {}

    private static final List<Repeating> repeating = new CopyOnWriteArrayList<>();
    private static final List<PlayerRepeating> perPlayer = new CopyOnWriteArrayList<>();
    private static final Map<String, BiConsumer<MinecraftServer, Schedule.Job<CompoundTag>>> handlers = new ConcurrentHashMap<>();
    private static final dev.primordia.neoforge.util.ServerScoped<PriorityQueue<Later>> later = dev.primordia.neoforge.util.ServerScoped.of(() -> new PriorityQueue<>((a, b) -> a.due != b.due ? Long.compare(a.due, b.due) : Long.compare(a.seq, b.seq))); // memory-only: one-off waits, by design not saved
    private static final Cooldowns cooldowns = new Cooldowns();
    private static final dev.primordia.neoforge.util.ServerScoped<Set<String>> warnedKinds = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashSet<>()); // memory-only: log each unknown job kind once
    private static long laterSeq;
    private static long lastDayTime = Long.MIN_VALUE;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> cooldowns.clearWho(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> finishSpread()); // before the world is saved for the last time
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            later.get().clear();
            spread.get().clear();
            cooldowns.clearAll();
            warnedKinds.get().clear();
            lastDayTime = Long.MIN_VALUE;
        });
    }

    // ---- reading the time --------------------------------------------------------------------------------

    /** The game tick: only counts up, the same in every dimension. Use it for every timer and cooldown. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** The overworld's day time (jumps when players sleep). */
    public static long dayTime(MinecraftServer server) {
        return server.overworld().getDayTime();
    }

    public static long day(MinecraftServer server) {
        return WorldCalendar.day(dayTime(server));
    }

    /**
     * Which day of time played it is: 20 minutes of the world running, whether or not anyone sleeps. Every limit
     * against grinding counts these (what a day teaches, Town Chests, emeralds changed, village trades), so sleeping
     * is no way round one. Pay, wages and dawns follow {@link #day}. Never compare the two: a world's played day is
     * usually behind its slept one.
     */
    public static long playedDay(MinecraftServer server) {
        return WorldCalendar.day(now(server));
    }

    public static boolean isNight(MinecraftServer server) {
        return WorldCalendar.isNight(dayTime(server));
    }

    // ---- repeating work (register during mod setup) ------------------------------------------------------

    /** Runs {@code job} every {@code period} server ticks. */
    public static void every(int period, Consumer<MinecraftServer> job) {
        repeating.add(new Repeating(Math.max(1, period), job));
    }

    /** Runs {@code job} for each online player every {@code period} of that player's ticks (staggered by player). */
    public static void everyPlayer(int period, Consumer<ServerPlayer> job) {
        perPlayer.add(new PlayerRepeating(Math.max(1, period), job));
    }

    // ---- much work at once, spread out -------------------------------------------------------------------

    /** The work of a dawn that is not done yet, in order. */
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.ArrayDeque<Runnable>> spread = dev.primordia.neoforge.util.ServerScoped.of(java.util.ArrayDeque::new); // memory-only: done within seconds, and before the server stops
    /** How long the server works on it each tick. A job that was begun is finished. */
    private static final long SPREAD_NANOS = 2_000_000;

    /**
     * Does these jobs one after another, a few each tick, so that a new day in a world of a hundred cities is no hitch. What is left of
     * the day before is done first. Nothing is skipped when the server stops.
     */
    public static void spread(java.util.List<Runnable> jobs) {
        finishSpread();
        spread.get().addAll(jobs);
    }

    private static int evenly; // 0 in every game

    /** So many of those jobs each tick, however long they take, so that a bench plays the same each time (RealmBench). */
    public static void forTestsSpreadEvenly(int jobs) {
        evenly = jobs;
    }

    private static void finishSpread() {
        while (!spread.get().isEmpty()) run(spread.get().poll(), "a job of the new day");
    }

    private static void runSpread() {
        for (int i = 0; i < evenly && !spread.get().isEmpty(); i++) run(spread.get().poll(), "a job of the new day");
        if (evenly > 0) return;
        long until = System.nanoTime() + SPREAD_NANOS;
        while (!spread.get().isEmpty() && System.nanoTime() < until) run(spread.get().poll(), "a job of the new day");
    }

    // ---- one-off waits -----------------------------------------------------------------------------------

    /** Runs {@code job} on the server thread after {@code ticks}. Lost on restart: use {@link #schedule} for that. */
    public static void later(MinecraftServer server, long ticks, Runnable job) {
        later.get().add(new Later(now(server) + Math.max(0, ticks), laterSeq++, job));
    }

    // ---- saved jobs --------------------------------------------------------------------------------------

    /** Sets the code that runs saved jobs of {@code kind}. Register during mod setup, before any world loads. */
    public static void handle(ResourceLocation kind, BiConsumer<MinecraftServer, Schedule.Job<CompoundTag>> handler) {
        handlers.put(kind.toString(), handler);
    }

    /**
     * Saves a job to run {@code delay} ticks from now. A job is named by kind and key: scheduling the same pair
     * again moves it. {@code data} is copied.
     */
    public static Schedule.Job<CompoundTag> schedule(MinecraftServer server, ResourceLocation kind, String key, long delay, CompoundTag data) {
        return scheduleAt(server, kind, key, now(server) + Math.max(0, delay), data);
    }

    public static Schedule.Job<CompoundTag> scheduleAt(MinecraftServer server, ResourceLocation kind, String key, long due, CompoundTag data) {
        CompoundTag payload = data.copy();
        return ClockData.get(server).edit(s -> s.schedule(kind.toString(), key, due, payload));
    }

    public static boolean cancel(MinecraftServer server, ResourceLocation kind, String key) {
        ClockData d = ClockData.get(server);
        if (d.get().find(kind.toString(), key).isEmpty()) return false;
        return d.edit(s -> s.cancel(kind.toString(), key));
    }

    public static Optional<Schedule.Job<CompoundTag>> find(MinecraftServer server, ResourceLocation kind, String key) {
        return ClockData.get(server).get().find(kind.toString(), key);
    }

    /** Ticks until a saved job runs (0 if due now), or -1 if there is none. For countdowns on screen. */
    public static long remaining(MinecraftServer server, ResourceLocation kind, String key) {
        return ClockData.get(server).get().remaining(kind.toString(), key, now(server));
    }

    public static List<Schedule.Job<CompoundTag>> pending(MinecraftServer server) {
        return List.copyOf(ClockData.get(server).get().all());
    }

    // ---- cooldowns ---------------------------------------------------------------------------------------

    /** Shared cooldowns, against {@link #now}. Keys are {@code kind:who}; a player's are cleared when they leave. */
    public static Cooldowns cooldowns() {
        return cooldowns;
    }

    /** If {@code who}'s {@code kind} is ready, starts its cooldown and returns true. */
    public static boolean tryCooldown(MinecraftServer server, String kind, Object who, long ticks) {
        return cooldowns.tryUse(Cooldowns.key(kind, who), now(server), ticks);
    }

    public static long cooldownLeft(MinecraftServer server, String kind, Object who) {
        return cooldowns.left(Cooldowns.key(kind, who), now(server));
    }

    // ---- the tick ----------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        long now = now(server);
        runSavedJobs(server, now);
        while (!later.get().isEmpty() && later.get().peek().due <= now) run(later.get().poll().job, "a delayed task");
        runSpread();
        int t = server.getTickCount();
        for (Repeating r : repeating) if (t % r.period == 0) run(() -> r.job.accept(server), "a repeating task");
        if (!perPlayer.isEmpty()) {
            for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
                for (PlayerRepeating r : perPlayer) if (p.tickCount % r.period == 0) run(() -> r.job.accept(p), "a player task");
            }
        }
        dayAndNight(server);
        if (t % 1200 == 0) cooldowns.prune(now);
    }

    /**
     * Runs so many ticks of the world clock at once, with nothing else of the world (RealmBench).
     *
     * @param spent told, for each job and each new day, whose it was and how many nanoseconds it took
     */
    public static void forTestsRun(MinecraftServer server, long ticks, java.util.function.ObjLongConsumer<String> spent, Runnable afterTick) {
        var data = server.getWorldData().overworldData();
        for (long i = 0; i < ticks; i++) {
            data.setGameTime(data.getGameTime() + 1);
            for (ServerLevel level : server.getAllLevels()) level.setDayTime(level.getDayTime() + 1);
            long now = now(server);
            runSavedJobs(server, now);
            while (!later.get().isEmpty() && later.get().peek().due <= now) run(later.get().poll().job, "a delayed task");
            for (Repeating r : repeating) {
                if (now % r.period != 0) continue;
                long t = System.nanoTime();
                run(() -> r.job.accept(server), "a repeating task");
                String of = r.job.getClass().getName();
                spent.accept(of.substring(of.lastIndexOf('.') + 1).replaceAll("\\$\\$Lambda.*", ""), System.nanoTime() - t);
            }
            long day = day(server), t = System.nanoTime();
            if (!spread.get().isEmpty()) {
                runSpread();
                spent.accept("the day's jobs", System.nanoTime() - t);
                t = System.nanoTime();
            }
            dayAndNight(server);
            if (day(server) != day || WorldCalendar.newDay(dayTime(server) - 1, dayTime(server))) spent.accept("DAWN", System.nanoTime() - t);
            afterTick.run();
        }
    }

    static void runSavedJobs(MinecraftServer server, long now) {
        ClockData d = ClockData.get(server);
        if (!d.get().hasDue(now)) return;
        List<Schedule.Job<CompoundTag>> due = d.edit(s -> s.takeDue(now));
        long day = day(server);
        for (Schedule.Job<CompoundTag> job : due) {
            var event = NeoForge.EVENT_BUS.post(new WorldClockEvent.JobDue(server, day, job));
            if (event.isHandled()) continue;
            var handler = handlers.get(job.kind());
            if (handler != null) run(() -> handler.accept(server, job), "job " + job.name());
            else if (warnedKinds.get().add(job.kind())) LOG.warn("No handler for world clock jobs of kind {} (was the mod that added it removed?); dropping them", job.kind());
        }
    }

    private static void dayAndNight(MinecraftServer server) {
        long dt = dayTime(server);
        long before = lastDayTime;
        lastDayTime = dt;
        if (before == Long.MIN_VALUE || before == dt) return;
        long day = WorldCalendar.day(dt);
        if (WorldCalendar.newDay(before, dt)) NeoForge.EVENT_BUS.post(new WorldClockEvent.NewDay(server, day));
        switch (WorldCalendar.between(before, dt)) {
            case NIGHT_FELL -> NeoForge.EVENT_BUS.post(new WorldClockEvent.NightFell(server, day));
            case DAY_BROKE -> NeoForge.EVENT_BUS.post(new WorldClockEvent.DayBroke(server, day));
            case NONE -> { }
        }
    }

    private static void run(Runnable job, String what) {
        try {
            job.run();
        } catch (RuntimeException ex) {
            LOG.error("Primordia world clock: {} failed", what, ex);
        }
    }

    /**
     * Debug: moves the world on {@code days} whole days, stopping at nightfall, daybreak and each new morning so the
     * night, day and new-day events fire and saved jobs fall due as if the time had passed. Game time moves with the
     * day time, so cooldowns and timers run out too. Ends at early morning. Returns the day reached.
     */
    public static long skipDays(MinecraftServer server, int days) {
        var data = server.getWorldData().overworldData();
        for (int d = 0; d < Math.max(0, days); d++) {
            long dt = dayTime(server), base = Math.floorDiv(dt, WorldCalendar.DAY_TICKS) * WorldCalendar.DAY_TICKS;
            long[] stops = {base + WorldCalendar.NIGHT_START, base + WorldCalendar.NIGHT_END, base + WorldCalendar.DAY_TICKS + 1000};
            for (long stop : stops) {
                long now = dayTime(server);
                if (stop <= now) continue;
                long step = stop - now;
                data.setGameTime(data.getGameTime() + step);
                for (ServerLevel level : server.getAllLevels()) level.setDayTime(level.getDayTime() + step);
                dayAndNight(server);
                runSavedJobs(server, now(server));
            }
        }
        return day(server);
    }

    /** Debug: moves the world on to the start of this day's night, as {@link #skipDays} does. False if it is night already. */
    public static boolean skipToNight(MinecraftServer server) {
        if (isNight(server)) return false;
        long dt = dayTime(server), step = Math.floorMod(WorldCalendar.NIGHT_START - dt, (long) WorldCalendar.DAY_TICKS);
        var data = server.getWorldData().overworldData();
        data.setGameTime(data.getGameTime() + step);
        for (ServerLevel level : server.getAllLevels()) level.setDayTime(level.getDayTime() + step);
        dayAndNight(server);
        runSavedJobs(server, now(server));
        return true;
    }

    /** Test hook: runs saved jobs that are due now, without waiting for the next tick. */
    public static void runDueJobsForTest(MinecraftServer server) {
        runSavedJobs(server, now(server));
    }

    /** Snapshot of registered saved-job kinds, for /primordia clock. */
    public static List<String> handledKinds() {
        return new ArrayList<>(handlers.keySet());
    }
}
