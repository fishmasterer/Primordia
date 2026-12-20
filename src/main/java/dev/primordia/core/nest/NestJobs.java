package dev.primordia.core.nest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Residents' jobs (Nest levels design, step 3). Each Nest level unlocks one job. Jobs are worked out once each dawn
 * from the Nest's saved resident list, so no Nest has to stay loaded: Forage and Hunt add food to the Nest's store,
 * Hunt also pays a little DNA, a Brood pair raises a young every few days and one Elder raises the others' output.
 * Guards count toward raid defence by their numbers. Output grows with the Nest's level and the resident's health.
 */
public final class NestJobs {
    private NestJobs() {}

    public enum Job {
        GUARD("guard", 1), FORAGE("forage", 2), BROOD("brood", 3), HUNT("hunt", 4), ELDER("elder", 5);

        public final String id;
        /** The Nest level that unlocks it. */
        public final int level;

        Job(String id, int level) {
            this.id = id;
            this.level = level;
        }

        public static Job parse(String s) {
            for (Job j : values()) if (j.id.equals(s)) return j;
            return GUARD;
        }
    }

    /** Days a Brood pair takes to raise a young. */
    public static final int BROOD_DAYS = 3;
    /** Young waiting at one Nest at most; more wait until those are out. */
    public static final int MAX_YOUNG = 2;
    /** What one Elder adds to everyone else's output. */
    public static final double ELDER_BOOST = 1.25;
    /** DNA one Nest's hunters can bring in a day. */
    public static final int MAX_DNA = 5;

    /** One resident as the dawn sees it. {@code power} is its health against a starter's, held to 0.75..1.5. */
    public record Worker(Job job, boolean plants, boolean meat, String species, double power) {}

    /** What a Nest's residents bring in at one dawn. */
    public record Dawn(int food, int dna, int young) {
        public static final Dawn NONE = new Dawn(0, 0, 0);
    }

    /** Whether a resident with this diet may take {@code job} at a Nest of {@code nestLevel}. */
    public static boolean allowed(Job job, int nestLevel, boolean plants, boolean meat) {
        if (nestLevel < job.level) return false;
        return switch (job) {
            case FORAGE -> plants;
            case HUNT -> meat;
            default -> true;
        };
    }

    /** The next job after {@code job} that this resident may take (the Creatures tab's job button), wrapping round. */
    public static Job next(Job job, int nestLevel, boolean plants, boolean meat) {
        Job[] all = Job.values();
        for (int i = 1; i <= all.length; i++) {
            Job j = all[(job.ordinal() + i) % all.length];
            if (allowed(j, nestLevel, plants, meat)) return j;
        }
        return Job.GUARD;
    }

    public static double power(double maxHealth, double baseHealth) {
        return Math.max(0.75, Math.min(1.5, maxHealth / Math.max(1, baseHealth)));
    }

    /** A dawn at a Nest of {@code nestLevel}. A job the Nest's level or the worker's diet doesn't allow does nothing. */
    public static Dawn dawn(int nestLevel, List<Worker> workers, long day) {
        int level = NestLevels.clamp(nestLevel);
        boolean elder = workers.stream().anyMatch(w -> w.job() == Job.ELDER && allowed(Job.ELDER, level, w.plants(), w.meat()));
        double boost = elder ? ELDER_BOOST : 1;
        double food = 0;
        int dna = 0;
        Map<String, Integer> brooders = new HashMap<>();
        for (Worker w : workers) {
            if (!allowed(w.job(), level, w.plants(), w.meat())) continue;
            switch (w.job()) {
                case FORAGE -> food += (3 + level) * w.power() * boost;
                case HUNT -> {
                    food += (2 + level) * w.power() * boost;
                    dna += 1;
                }
                case BROOD -> brooders.merge(w.species(), 1, Integer::sum);
                default -> { }
            }
        }
        int pairs = 0;
        for (var e : brooders.entrySet()) if (!e.getKey().isEmpty()) pairs += e.getValue() / 2;
        int young = day % BROOD_DAYS == 0 ? pairs : 0;
        return new Dawn((int) Math.round(food), Math.min(MAX_DNA, (int) Math.round(dna * boost)), young);
    }

    /** Raiders that come after guards are counted: one fewer for every two guards, never fewer than one. */
    public static int raidersAfterGuards(int raiders, int guards) {
        return Math.max(1, raiders - Math.max(0, guards) / 2);
    }
}
