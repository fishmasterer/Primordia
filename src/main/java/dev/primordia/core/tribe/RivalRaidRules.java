package dev.primordia.core.tribe;

import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;

/**
 * Night raids on a tribe by its hostile rivals (Tribe stage spec, "Tribe raids"), on the pattern of the 0.11.0 Nest
 * raids ({@code core.nest.RaidRules}): a 35% chance a night, never two nights running, only with the chief online and
 * near the Totem. Raiders that reach the Totem take 15% of the food and leave (invented, test at checkpoint).
 */
public final class RivalRaidRules {
    private RivalRaidRules() {}

    /** With one hostile rival and no raid two nights running, about one raid every four nights. */
    public static final double NIGHTLY_CHANCE = 0.35;
    /** A raid brings one more raider for each teammate at home with the chief, up to this many. */
    public static final int TEAM_RAIDERS_MAX = 3;

    /** Extra raiders for a team of {@code playersHome} at the Totem, the chief counted. */
    public static int teamRaiders(int playersHome) {
        return Math.max(0, Math.min(TEAM_RAIDERS_MAX, playersHome - 1));
    }

    /** How hard a server lets rivals raid: its nightly chance on the built-in file, and the raiders it adds. */
    public enum Level {
        GENTLE(0.20, -1), NORMAL(NIGHTLY_CHANCE, 0), FIERCE(0.50, 2);

        private final double nightly;
        private final int raiders;

        Level(double nightly, int raiders) {
            this.nightly = nightly;
            this.raiders = raiders;
        }

        /** The night's chance from the {@code tribe_raid} file's own, so a pack's number keeps its say. */
        public double chance(double file) { return file * nightly / NIGHTLY_CHANCE; }

        public int size(int normal) { return Math.max(1, normal + raiders); }
    }

    /** The chief must be this close to the Totem for a raid to roll, and to keep it going. */
    public static final double CHIEF_RANGE = 128;
    /** Warning before raiders arrive (60 s once a Watch Post exists). */
    public static final int WARNING_TICKS = 30 * 20, WARNING_TICKS_WATCH_POST = 60 * 20;
    /** Raiders give up after this long. */
    public static final int GIVE_UP_TICKS = 3 * 60 * 20;
    /** Raiders appear this far from the Totem, on the side their camp lies. */
    public static final int SPAWN_MIN = 24, SPAWN_MAX = 32;
    /** Reaching this close to the Totem takes the food. */
    public static final double REACH = 2.5;
    public static final int FOOD_TAKEN_PERCENT = 15;
    /** Defeating the raiders (or impressing their leader) pays this. */
    public static final int DEFENDED_DNA = 50;
    /** Raiders and camp guards go for the chief and tribe members within this range of their goal. */
    public static final double AGGRO_RANGE = 12;

    /** Whether tonight may roll: chief online and near, and no raid last night. */
    public static boolean eligible(boolean enabled, boolean chiefOnline, double chiefDistance, long today, long lastRaidDay) {
        return enabled && chiefOnline && chiefDistance <= CHIEF_RANGE && today - lastRaidDay >= 2;
    }

    public static boolean rolls(double random) {
        return rolls(random, 1.0);
    }

    /** With a rival's personality scale (a Warlike rival raids twice as often). */
    public static boolean rolls(double random, double scale) {
        return rolls(random, scale, NIGHTLY_CHANCE);
    }

    /** As above, from a nightly chance the wild events director's {@code tribe_raid} file sets. */
    public static boolean rolls(double random, double scale, double nightly) {
        return random < nightly * scale;
    }

    public static int foodTaken(int food) {
        return Math.max(0, food * FOOD_TAKEN_PERCENT / 100);
    }

    /** Which rival raids: the hostile, unwon rival with members, with the lowest meter. */
    public static Optional<RivalTribe> raider(List<RivalTribe> rivals, ToIntFunction<RivalTribe> meter) {
        RivalTribe best = null;
        int low = Integer.MAX_VALUE;
        for (RivalTribe r : rivals) {
            if (r.won() || r.members() <= 0 || !r.placed()) continue;
            int m = meter.applyAsInt(r);
            if (!RivalRules.raids(m)) continue;
            if (m < low) { low = m; best = r; }
        }
        return Optional.ofNullable(best);
    }
}
