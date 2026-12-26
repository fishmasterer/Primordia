package dev.primordia.neoforge.job;

import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeRoles;
import net.minecraft.server.MinecraftServer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What each job brought a tribe or town today (Town Hall design: "Gatherer: picks and replants crops. +31 food today"):
 * food carried home, blocks built, stone mined, things hauled in, wounds mended. Counted from dawn, by the world
 * clock's day, and kept in memory only: after a restart the day starts again from nothing.
 */
public final class JobToday {
    private JobToday() {}

    private record Day(long day, Map<String, Integer> byJob, Map<String, Integer> before) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Day>> DAYS =
            dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: today's and yesterday's count per job, by tribe

    /** Adds {@code n} to what {@code job} brought the tribe today. */
    public static void add(MinecraftServer server, UUID tribe, String job, int n) {
        if (n <= 0 || job == null || job.isEmpty()) return;
        long today = WorldClock.day(server);
        Day d = DAYS.get().get(tribe);
        if (d == null || d.day() != today) DAYS.get().put(tribe, d = new Day(today, new HashMap<>(), d == null || d.day() != today - 1 ? Map.of() : d.byJob()));
        d.byJob().merge(job, n, Integer::sum);
        dev.primordia.neoforge.civ.Crews.counted(server, tribe, job, n);
    }

    /** Adds {@code n} for the job the tribe member {@code c} holds now, if it is in a tribe. */
    public static void add(CreatureEntity c, int n) {
        if (c.getServer() == null) return;
        TribeRoles.tribeOf(c).ifPresent(t -> add(c.getServer(), t.id(), TribeRoles.roleOf(t, c.getUUID()), n));
    }

    /** What {@code job} brought the tribe today. */
    public static int of(MinecraftServer server, UUID tribe, String job) {
        Day d = DAYS.get().get(tribe);
        return d == null || d.day() != WorldClock.day(server) ? 0 : d.byJob().getOrDefault(job, 0);
    }

    /** What {@code job} brought the tribe yesterday; 0 after a restart. */
    public static int yesterday(MinecraftServer server, UUID tribe, String job) {
        Day d = DAYS.get().get(tribe);
        long today = WorldClock.day(server);
        return d == null ? 0 : (d.day() == today ? d.before() : d.day() == today - 1 ? d.byJob() : Map.<String, Integer>of()).getOrDefault(job, 0);
    }
}
