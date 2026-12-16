package dev.primordia.core;

import dev.primordia.core.progress.DnaRewards;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A rough model of DNA per hour for typical survival play as an evolved creature, used to check the balance
 * targets in ROADMAP.md (400 to 700 DNA in the first hour, an 8 to 10 hour creature stage).
 *
 * <p>The play pattern is an assumption, not measured: per hour about 40 kills of a vanilla mix, 20 meals,
 * a falling number of new biomes, some caving, a few wild creatures and chests. Fossils found per hour scale
 * with worldgen density (veins per chunk times vein size). Run {@code main} to print the table.
 */
public final class DnaPerHourSim {
    private DnaPerHourSim() {}

    /** The tunable rules being compared. */
    public interface Rules {
        int kill(double maxHealth, boolean hostile, int recentSameKind);
        int food(int nutrition, int recentMeals);
        int duplicateSample();
        /** Fossil veins per chunk times vein size, from the worldgen JSON. */
        int fossilDensity();
        /** DNA for impressing a wild creature, by its max health and how many of its species you impressed today. */
        default int impress(double maxHealth, int todayBefore) { return 0; }
        /** DNA the first time you meet a new species. */
        default int newSpecies() { return 0; }
        /** DNA for completing the migration started at this level (0 if none). */
        default int migration(int level) { return 0; }
        /** Average raid DNA per hour once raids can happen (from this level). */
        default double raidsPerHour(int level) { return 0; }
    }

    /** The rules before this balance pass (0.7.0). */
    public static final Rules BEFORE = new Rules() {
        public int kill(double hp, boolean hostile, int recent) { return DnaRewards.kill(hp, hostile, true); }
        public int food(int n, int recent) { return n <= 0 ? 0 : (int) Math.floor(n / (1.0 + Math.max(0, recent))); }
        public int duplicateSample() { return 25; }
        public int fossilDensity() { return 6 * 5; }
    };

    /** The current rules. Keep fossilDensity in step with worldgen/*_feature/fossil.json. */
    public static final Rules NOW = new Rules() {
        public int kill(double hp, boolean hostile, int recent) { return DnaRewards.kill(hp, hostile, true, recent); }
        public int food(int n, int recent) { return DnaRewards.food(n, recent); }
        public int duplicateSample() { return DnaRewards.DUPLICATE_SAMPLE; }
        public int fossilDensity() { return 3 * 4; }
        public int impress(double hp, int today) { return dev.primordia.core.social.SocialRules.impressDna(hp, today); }
        public int newSpecies() { return dev.primordia.core.social.SocialRules.NEW_SPECIES_DNA; }
        public int migration(int level) {
            for (int l : dev.primordia.core.nest.MigrationRules.SCENT_LEVELS) if (l == level) return dev.primordia.core.nest.MigrationRules.rewardDna(level);
            return 0;
        }
        public double raidsPerHour(int level) {
            // Three in-game nights an hour, a raid on 10% of them, each defended or calmed for 50 DNA.
            return level < dev.primordia.core.nest.RaidRules.MIN_LEVEL ? 0
                    : 3 * dev.primordia.core.nest.RaidRules.NIGHTLY_CHANCE * dev.primordia.core.nest.RaidRules.DEFENDED_DNA;
        }
    };

    /** Fossils a caving-and-exploring player breaks per hour at the 0.7.0 density (estimate). */
    static final double FOSSILS_PER_HOUR_AT_BEFORE = 25;
    static final int[] NEW_BIOMES_BY_HOUR = {10, 8, 6, 5, 4, 3, 3, 2, 2, 2, 1, 1};
    /** Parts found in fossils (by biome) and in chests, from data/primordia/parts. */
    static final int FOSSIL_PARTS = 23, LOOT_PARTS = 7;
    /** Loot-part samples found per hour in structure chests (unchanged by this pass). */
    static final double LOOT_SAMPLES_PER_HOUR = 1.0;
    static final int WILD_KILLS_PER_HOUR = 6;
    /** Wild creatures impressed per hour by a player who mixes both routes (0.8.0 social path). */
    static final int IMPRESSES_PER_HOUR = 3;
    /** New species met per new biome: each biome has three, and you meet about half of them. */
    static final double SPECIES_MET_PER_NEW_BIOME = 1.5;

    /** Vanilla mobs a creature typically kills: name, max health, hostile, weight. */
    record Mob(String id, double hp, boolean hostile, int weight) {}
    static final List<Mob> MOBS = List.of(
            new Mob("zombie", 20, true, 8), new Mob("skeleton", 20, true, 6), new Mob("spider", 16, true, 5),
            new Mob("creeper", 20, true, 3), new Mob("cow", 10, false, 5), new Mob("pig", 10, false, 4),
            new Mob("sheep", 8, false, 4), new Mob("chicken", 4, false, 3), new Mob("wild_creature", 20, false, 0));
    /** Typical meals by nutrition: steak/porkchop 8, bread 5, cooked chicken 6, carrot 3, apple 4, baked potato 5. */
    static final int[] MEALS = {8, 8, 5, 6, 3, 4, 5};

    public record Hour(int biome, int kills, int food, int fossil, int samples, int social, int nest, int partsUnlocked, int total) {}

    static final int RUNS = 200;

    /** Simulates {@code hours} hours of play, averaged over {@link #RUNS} seeded runs so the numbers are stable. */
    public static List<Hour> run(Rules r, int hours) {
        double[][] acc = new double[hours][9];
        for (int seed = 0; seed < RUNS; seed++) {
            List<Hour> one = runOnce(r, hours, new Random(seed));
            for (int h = 0; h < hours; h++) {
                Hour x = one.get(h);
                int[] v = {x.biome(), x.kills(), x.food(), x.fossil(), x.samples(), x.social(), x.nest(), x.partsUnlocked(), x.total()};
                for (int i = 0; i < 9; i++) acc[h][i] += v[i];
            }
        }
        List<Hour> out = new ArrayList<>();
        for (double[] a : acc) {
            int[] v = new int[9];
            for (int i = 0; i < 9; i++) v[i] = (int) Math.round(a[i] / RUNS);
            out.add(new Hour(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8]));
        }
        return out;
    }

    /** Players follow the unlock hints: this share of the time they dig or loot where a missing part is. */
    static final double FOLLOWS_HINTS = 0.5;

    static double findsMissing(int left, int all) {
        return left <= 0 ? 0 : FOLLOWS_HINTS + (1 - FOLLOWS_HINTS) * left / (double) all;
    }

    static List<Hour> runOnce(Rules r, int hours, Random rng) {
        double fossilsPerHour = FOSSILS_PER_HOUR_AT_BEFORE * r.fossilDensity() / BEFORE.fossilDensity();
        int fossilLeft = FOSSIL_PARTS, lootLeft = LOOT_PARTS, unlocked = 0;
        double fossilCarry = 0, lootCarry = 0, speciesCarry = 0, raidCarry = 0;
        int lifetime = 0, level = 1, pendingMigration = 0;
        List<Hour> out = new ArrayList<>();
        int totalWeight = MOBS.stream().mapToInt(Mob::weight).sum();
        for (int h = 0; h < hours; h++) {
            int biome = NEW_BIOMES_BY_HOUR[Math.min(h, NEW_BIOMES_BY_HOUR.length - 1)] * DnaRewards.NEW_BIOME;

            // Kills spread over the hour (one every 90 s), plus wild creatures; memory forgets one per 30 s.
            int kills = 0;
            Map<String, Integer> recent = new HashMap<>();
            int perHour = 40;
            for (int i = 0; i < perHour; i++) {
                if (i % 3 == 0) { // 90 s pass: three 30 s memory steps
                    recent.replaceAll((k, v) -> Math.max(0, v - 3));
                }
                Mob m = pick(rng, totalWeight);
                if (i < WILD_KILLS_PER_HOUR) m = MOBS.get(MOBS.size() - 1);
                int before = recent.getOrDefault(m.id, 0);
                kills += r.kill(m.hp, m.hostile, before);
                recent.put(m.id, before + 1);
            }

            // One meal every 3 minutes; the repeat-meal count forgets one a minute.
            int food = 0, meals = 0;
            for (int i = 0; i < 20; i++) {
                meals = Math.max(0, meals - 3);
                food += r.food(MEALS[rng.nextInt(MEALS.length)], meals);
                meals++;
            }

            // Fossils: a part only while the biome you're digging in still has some (approximated by the share left).
            fossilCarry += fossilsPerHour;
            int fossil = 0;
            while (fossilCarry >= 1) {
                fossilCarry--;
                if (rng.nextDouble() < findsMissing(fossilLeft, FOSSIL_PARTS) && rng.nextDouble() < DnaRewards.FOSSIL_PART_CHANCE) {
                    fossilLeft--; unlocked++;
                } else fossil += DnaRewards.FOSSIL_MIN + rng.nextInt(DnaRewards.FOSSIL_MAX - DnaRewards.FOSSIL_MIN + 1);
            }

            // Samples: wild creature drops (30%) are mostly parts you already have; chests hold loot parts.
            int samples = 0;
            for (int i = 0; i < WILD_KILLS_PER_HOUR; i++) {
                if (rng.nextDouble() < 0.3) samples += r.duplicateSample();
            }
            lootCarry += LOOT_SAMPLES_PER_HOUR;
            while (lootCarry >= 1) {
                lootCarry--;
                if (rng.nextDouble() < findsMissing(lootLeft, LOOT_PARTS)) { lootLeft--; unlocked++; }
                else samples += r.duplicateSample();
            }
            // Social path: a few impresses an hour (different species, so no daily halving) and new species met.
            int social = 0;
            for (int i = 0; i < IMPRESSES_PER_HOUR; i++) social += r.impress(20, 0);
            speciesCarry += NEW_BIOMES_BY_HOUR[Math.min(h, NEW_BIOMES_BY_HOUR.length - 1)] * SPECIES_MET_PER_NEW_BIOME;
            while (speciesCarry >= 1) { speciesCarry--; social += r.newSpecies(); }
            // Nest (0.11.0): raids, and a migration for each scent level reached, finished the hour after the
            // scent comes (a 300 to 600 block trip within three in-game days).
            int nest = pendingMigration;
            pendingMigration = 0;
            raidCarry += r.raidsPerHour(level);
            int whole = (int) raidCarry;
            nest += whole;
            raidCarry -= whole;
            int earned = biome + kills + food + fossil + samples + social;
            int newLevel = DnaRewards.level(lifetime + earned);
            for (int l = level + 1; l <= newLevel; l++) pendingMigration += r.migration(l);
            lifetime += earned + nest;
            level = DnaRewards.level(lifetime);
            out.add(new Hour(biome, kills, food, fossil, samples, social, nest, unlocked, earned + nest));
        }
        return out;
    }

    /**
     * Rewards (levels and growth steps, 0.17) reached in each hour of an average run, so a check can confirm
     * that no long stretch between levels 4 and 5 goes without one.
     */
    public static int[] rewardsByHour(Rules r, int hours) {
        List<Hour> run = run(r, hours);
        int[] out = new int[hours];
        int lifetime = 0;
        for (int h = 0; h < hours; h++) {
            int before = lifetime;
            lifetime += run.get(h).total();
            out[h] = DnaRewards.level(lifetime) - DnaRewards.level(before)
                    + DnaRewards.growthSteps(lifetime) - DnaRewards.growthSteps(before);
        }
        return out;
    }

    /** DNA per hour from a zombie farm killing one zombie every 6 seconds. */
    public static int farmPerHour(Rules r) {
        int dna = 0, recent = 0;
        for (int i = 0; i < 600; i++) {
            if (i % 5 == 0) recent = Math.max(0, recent - 1); // 30 s memory step
            dna += r.kill(20, true, recent);
            recent++;
        }
        return dna;
    }

    /** Hours until {@code parts} parts are unlocked on average, or -1 if not within {@code max}. */
    public static int hoursToUnlock(Rules r, int parts, int max) {
        List<Hour> hours = run(r, max);
        for (int i = 0; i < hours.size(); i++) if (hours.get(i).partsUnlocked >= parts) return i + 1;
        return -1;
    }

    public static int hoursToUnlockAll(Rules r, int max) {
        return hoursToUnlock(r, FOSSIL_PARTS + LOOT_PARTS, max);
    }

    private static Mob pick(Random rng, int totalWeight) {
        int x = rng.nextInt(totalWeight);
        for (Mob m : MOBS) { x -= m.weight; if (x < 0) return m; }
        return MOBS.get(0);
    }

    public static String table() {
        StringBuilder sb = new StringBuilder("| | Before | After |\n| --- | --- | --- |\n");
        List<Hour> b = run(BEFORE, 12), a = run(NOW, 12);
        java.util.function.BiConsumer<String, java.util.function.ToIntFunction<Hour>> row = (name, f) ->
                sb.append("| ").append(name).append(" | ").append(f.applyAsInt(b.get(0))).append(" | ")
                        .append(f.applyAsInt(a.get(0))).append(" |\n");
        row.accept("Hour 1: biomes", Hour::biome);
        row.accept("Hour 1: kills", Hour::kills);
        row.accept("Hour 1: meals", Hour::food);
        row.accept("Hour 1: fossils (DNA)", Hour::fossil);
        row.accept("Hour 1: samples", Hour::samples);
        row.accept("Hour 1: impressing and new species", Hour::social);
        row.accept("Hour 1: total DNA", Hour::total);
        row.accept("Parts unlocked after hour 1", Hour::partsUnlocked);
        sb.append("| Migrations and raids, first 10 hours | 0 | ").append(a.stream().limit(10).mapToInt(Hour::nest).sum()).append(" |\n");
        sb.append("| Hour 5 total DNA | ").append(b.get(4).total()).append(" | ").append(a.get(4).total()).append(" |\n");
        sb.append("| DNA over 10 hours | ").append(sum(b, 10)).append(" | ").append(sum(a, 10)).append(" |\n");
        sb.append("| Parts unlocked after 5 hours | ").append(b.get(4).partsUnlocked()).append(" | ").append(a.get(4).partsUnlocked()).append(" |\n");
        sb.append("| Hours to unlock 20 of 30 parts | ").append(hoursToUnlock(BEFORE, 20, 30)).append(" | ").append(hoursToUnlock(NOW, 20, 30)).append(" |\n");
        sb.append("| Hours to unlock every part | ").append(hoursToUnlockAll(BEFORE, 30)).append(" | ").append(hoursToUnlockAll(NOW, 30)).append(" |\n");
        sb.append("| Levels and growth steps in hours 1 to 10 | | ").append(java.util.Arrays.toString(rewardsByHour(NOW, 10))).append(" |\n");
        sb.append("| Zombie farm, DNA per hour | ").append(farmPerHour(BEFORE)).append(" | ").append(farmPerHour(NOW)).append(" |\n");
        return sb.toString();
    }

    static int sum(List<Hour> hours, int n) {
        return hours.stream().limit(n).mapToInt(Hour::total).sum();
    }

    public static void main(String[] args) {
        System.out.print(table());
    }
}
