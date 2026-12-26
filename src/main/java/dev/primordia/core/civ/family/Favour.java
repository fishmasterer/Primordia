package dev.primordia.core.civ.family;

import dev.primordia.core.job.DayRoutine;

import java.util.Optional;
import java.util.stream.Stream;

/** Something a settled family asks of the players once. A player does it, or sends a crew that has a leader. */
public enum Favour {
    /** Two more lamps by its door. */
    LAMPS,
    /** Its young one wandered off and has to be led home. */
    YOUNG,
    /** A cooked meal, brought between dusk and midnight. */
    MEAL,
    /** A player close to the House after dark. */
    WATCH,
    /** Its crate, fetched from the city it came from. */
    CRATE;

    /** Families that wait for a favour at once in a town. */
    public static final int MOST = 3;
    /** Days a family waits before it lets the matter rest. */
    public static final int DAYS = 3;
    /** Lamps asked for. */
    public static final int LAMP_COUNT = 2;
    /** Ticks to stand watch, in one night. */
    public static final int WATCH_TICKS = 2 * 60 * 20;

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<Favour> byId(String id) {
        return Stream.of(values()).filter(f -> f.id().equals(id)).findFirst();
    }

    /** Whether it is the time of day for a meal or a watch. */
    public static boolean evening(int time) {
        return time >= DayRoutine.DUSK_FROM && time < DayRoutine.MIDNIGHT;
    }

    /** Whether a crew sent now has some of its working day left to do it in. */
    public static boolean crewTime(int time) {
        return time < DayRoutine.DUSK_FROM;
    }

    /**
     * A favour a family waits for.
     *
     * @param days     days it has waited
     * @param progress how far along it is: the lamps that stood there already, the ticks watched, or 1 once the young one or the crate was found
     * @param crew     the job of the crew that is at it, or ""
     */
    public record Ask(Favour kind, int days, int progress, String crew) {
        public static Ask of(Favour kind, int progress) {
            return new Ask(kind, 0, progress, "");
        }

        public Ask at(int progress) {
            return new Ask(kind, days, progress, crew);
        }

        public Ask sent(String job) {
            return new Ask(kind, days, progress, job);
        }

        /** The same after one more day; empty once the family lets it rest. A watch starts over each night. */
        public Optional<Ask> dawn() {
            return days + 1 >= DAYS ? Optional.empty() : Optional.of(new Ask(kind, days + 1, kind == WATCH ? 0 : progress, ""));
        }
    }
}
