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
        /** DNA for reaching a study-ladder rung of a species for the first time (0.18; 0 before). */
        default int studyRung(dev.primordia.core.progress.StudyLadder.Rung rung) { return 0; }
        /** DNA for one finished Daily Instinct (0.14). */
        default int instinctDna() { return 0; }
        /** DNA for bonding a species (Allied or Dominated). */
        default int bondDna() { return 0; }
        /** DNA for an Allied species' daily gift. */
        default int giftDna() { return 0; }
        /** DNA from a fossil that holds no part. */
        default int fossilDna(Random rng) { return DnaRewards.FOSSIL_MIN + rng.nextInt(DnaRewards.FOSSIL_MAX - DnaRewards.FOSSIL_MIN + 1); }
        /** Finds on the home world met per hour ({@link dev.primordia.core.home.HomeFinds}; none before them). */
        default double homeFindsPerHour() { return 0; }
    }

    /** The rules before the 0.18 study ladder (0.17.5): kills, meals and impresses carried the stage. */
    public static final Rules BEFORE = new Rules() {
        int oldKill(double hp, boolean hostile) { return DnaRewards.killBase(hp, hostile, true); }
        public int kill(double hp, boolean hostile, int recent) {
            int full = oldKill(hp, hostile);
            return recent < DnaRewards.KILL_FREE_REPEATS ? full : (int) Math.floor(full * DnaRewards.KILL_FREE_REPEATS / (recent + 1.0));
        }
        public int food(int n, int recent) { return n <= 0 ? 0 : (int) Math.floor(Math.ceil(n * 0.5) / (1.0 + Math.max(0, recent))); }
        public int duplicateSample() { return 10; }
        public int fossilDensity() { return 3 * 4; }
        public int impress(double hp, int today) { int d = 4 * oldKill(hp, false); return today >= 5 ? d / 2 : d; }
        public int newSpecies() { return 5; }
        public int migration(int level) { return NOW.migration(level); }
        public double raidsPerHour(int level) { return NOW.raidsPerHour(level); }
        public int instinctDna() { return 4; }
        public int bondDna() { return 150; }
        public int giftDna() { return 20; }
        public int fossilDna(Random rng) { return 8 + rng.nextInt(13); }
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
        public int studyRung(dev.primordia.core.progress.StudyLadder.Rung rung) { return rung.dna; }
        public int instinctDna() { return dev.primordia.core.progress.Instincts.INSTINCT_DNA; }
        public int bondDna() { return dev.primordia.core.progress.CreatureGoals.BOND_DNA; }
        public int giftDna() { return dev.primordia.core.progress.CreatureGoals.GIFT_DNA; }
        public double homeFindsPerHour() { return HOME_FINDS_PER_HOUR; }
        public double raidsPerHour(int level) {
            // Three in-game nights an hour, a raid on 10% of them, each defended or calmed for 50 DNA.
            return level < dev.primordia.core.nest.RaidRules.MIN_LEVEL ? 0
                    : 3 * dev.primordia.core.nest.RaidRules.NIGHTLY_CHANCE * dev.primordia.core.nest.RaidRules.DEFENDED_DNA;
        }
    };

    /** Fossils a caving-and-exploring player breaks per hour at the 0.7.0 density of 6 x 5 (estimate). */
    static final double FOSSILS_PER_HOUR_AT_BEFORE = 25;
    static final int DENSITY_0_7 = 6 * 5;
    /** Different wild species among the hour's wild kills (the rest are repeats). */
    static final int WILD_SPECIES_KILLED_PER_HOUR = 3;
    /** Alphas beaten per hour from the second hour on (0.18 study ladder's top rung). */
    static final double ALPHAS_PER_HOUR = 0.5;
    /** Daily Instincts a typical player finishes per in-game day (of three); three days an hour. */
    static final int INSTINCTS_PER_DAY = 2;
    static final int[] NEW_BIOMES_BY_HOUR = {10, 8, 6, 5, 4, 3, 3, 2, 2, 2, 1, 1};
    /** Parts found in fossils (by biome) and in chests, from data/primordia/parts. */
    static final int FOSSIL_PARTS = 23, LOOT_PARTS = 7;
    /** Fossil and chest parts in the game now (73 and 9), which the model's 30 stand in for. */
    static final int GAME_PARTS = 82;
    /** Loot-part samples found per hour in structure chests (unchanged by this pass). */
    static final double LOOT_SAMPLES_PER_HOUR = 1.0;
    static final int WILD_KILLS_PER_HOUR = 6;
    /** Wild creatures impressed per hour by a player who mixes both routes (0.8.0 social path). */
    static final int IMPRESSES_PER_HOUR = 3;
    /** New species met per new biome: each biome has three, and you meet about half of them. */
    static final double SPECIES_MET_PER_NEW_BIOME = 1.5;

    /** Home finds met per hour (brief: about 12 in the 8-hour stage), and the minutes one takes away from the rest of the hour. */
    static final double HOME_FINDS_PER_HOUR = 1.5, MINUTES_A_FIND = 5;

    /** Vanilla mobs a creature typically kills: name, max health, hostile, weight. */
    record Mob(String id, double hp, boolean hostile, int weight) {}
    static final List<Mob> MOBS = List.of(
            new Mob("zombie", 20, true, 8), new Mob("skeleton", 20, true, 6), new Mob("spider", 16, true, 5),
            new Mob("creeper", 20, true, 3), new Mob("cow", 10, false, 5), new Mob("pig", 10, false, 4),
            new Mob("sheep", 8, false, 4), new Mob("chicken", 4, false, 3), new Mob("wild_creature", 20, false, 0));
    /** Typical meals by nutrition: steak/porkchop 8, bread 5, cooked chicken 6, carrot 3, apple 4, baked potato 5. */
    static final int[] MEALS = {8, 8, 5, 6, 3, 4, 5};

    public record Hour(int biome, int kills, int food, int fossil, int samples, int social, int nest, int partsUnlocked, int total,
                       int study, int instincts, int finds) {
        public Hour(int biome, int kills, int food, int fossil, int samples, int social, int nest, int partsUnlocked, int total) {
            this(biome, kills, food, fossil, samples, social, nest, partsUnlocked, total, 0, 0, 0);
        }

        public Hour(int biome, int kills, int food, int fossil, int samples, int social, int nest, int partsUnlocked, int total, int study, int instincts) {
            this(biome, kills, food, fossil, samples, social, nest, partsUnlocked, total, study, instincts, 0);
        }
    }

    static final int RUNS = 200;

    /** Simulates {@code hours} hours of play, averaged over {@link #RUNS} seeded runs so the numbers are stable. */
    public static List<Hour> run(Rules r, int hours) {
        return run(r, TYPICAL, hours);
    }

    public static List<Hour> run(Rules r, Play play, int hours) {
        double[][] acc = new double[hours][12];
        for (int seed = 0; seed < RUNS; seed++) {
            List<Hour> one = runOnce(r, play, hours, new Random(seed));
            for (int h = 0; h < hours; h++) {
                Hour x = one.get(h);
                int[] v = {x.biome(), x.kills(), x.food(), x.fossil(), x.samples(), x.social(), x.nest(), x.partsUnlocked(), x.total(), x.study(), x.instincts(), x.finds()};
                for (int i = 0; i < v.length; i++) acc[h][i] += v[i];
            }
        }
        List<Hour> out = new ArrayList<>();
        for (double[] a : acc) {
            int[] v = new int[a.length];
            for (int i = 0; i < a.length; i++) v[i] = (int) Math.round(a[i] / RUNS);
            out.add(new Hour(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11]));
        }
        return out;
    }

    /** Players follow the unlock hints: this share of the time they dig or loot where a missing part is. */
    static final double FOLLOWS_HINTS = 0.5;

    static double findsMissing(int left, int all) {
        return left <= 0 ? 0 : FOLLOWS_HINTS + (1 - FOLLOWS_HINTS) * left / (double) all;
    }

    /**
     * How a player spends an hour. {@link #TYPICAL} mixes everything; {@link #PACIFIST} and {@link #HUNTER} are the
     * two focused routes (0.18: Sky's playtest showed the pacifist route reaching level 5 in about 3 hours on
     * 0.17.5, because each species allied with three quick impresses paid a 150 DNA bond that the model left out).
     *
     * @param impresses     wild creatures impressed (or grazed with) per hour
     * @param wildKills     wild creatures killed per hour
     * @param vanillaKills  vanilla mobs killed per hour
     * @param focus         true: work one species at a time until it is bonded; false: spread over new species
     */
    public record Play(String name, int impresses, int wildKills, int vanillaKills, boolean focus) {}

    public static final Play TYPICAL = new Play("typical", IMPRESSES_PER_HOUR, WILD_KILLS_PER_HOUR, 34, false);
    /** One impress (or a 20 s graze) every 3 minutes, working each species up to Allied; only self-defence kills. */
    public static final Play PACIFIST = new Play("pacifist", 20, 0, 10, true);
    /** A wild kill every 2 minutes (an impress takes about 3), working each species up to Dominated, plus vanilla mobs. */
    public static final Play HUNTER = new Play("hunter", 0, 30, 30, true);

    /** Bond progress on one met species. */
    static final class Known {
        int befriended, hunted;
        boolean bonded, alpha;
    }

    static List<Hour> runOnce(Rules r, int hours, Random rng) {
        return runOnce(r, TYPICAL, hours, rng);
    }

    static List<Hour> runOnce(Rules r, Play play, int hours, Random rng) {
        double fossilsPerHour = FOSSILS_PER_HOUR_AT_BEFORE * r.fossilDensity() / DENSITY_0_7;
        int fossilLeft = FOSSIL_PARTS, lootLeft = LOOT_PARTS, unlocked = 0;
        double fossilCarry = 0, lootCarry = 0, speciesCarry = 0, raidCarry = 0, alphaCarry = 0, findCarry = 0, findParts = 0;
        List<Known> known = new ArrayList<>();
        int lifetime = 0, level = 1, pendingMigration = 0;
        List<Hour> out = new ArrayList<>();
        int totalWeight = MOBS.stream().mapToInt(Mob::weight).sum();
        for (int h = 0; h < hours; h++) {
            int biome = NEW_BIOMES_BY_HOUR[Math.min(h, NEW_BIOMES_BY_HOUR.length - 1)] * DnaRewards.NEW_BIOME;
            int social = 0, study = 0;
            speciesCarry += NEW_BIOMES_BY_HOUR[Math.min(h, NEW_BIOMES_BY_HOUR.length - 1)] * SPECIES_MET_PER_NEW_BIOME;
            while (speciesCarry >= 1) { speciesCarry--; social += r.newSpecies(); known.add(new Known()); }

            // Vanilla kills spread over the hour; memory forgets one per 30 s. Wild kills are counted per species.
            int kills = 0;
            Map<String, Integer> recent = new HashMap<>();
            int total = play.vanillaKills() + play.wildKills();
            for (int i = 0; i < total; i++) {
                if (i % 3 == 0) recent.replaceAll((k, v) -> Math.max(0, v - 3));
                if (i < play.wildKills()) {
                    Known k = target(known, play.focus(), false);
                    if (k == null) continue;
                    String id = "wild" + known.indexOf(k);
                    int before = recent.getOrDefault(id, 0);
                    kills += r.kill(20, false, before);
                    recent.put(id, before + 1);
                    if (k.hunted++ == 0) study += r.studyRung(dev.primordia.core.progress.StudyLadder.Rung.DEFEAT);
                    if (!k.bonded && k.hunted >= dev.primordia.core.progress.CreatureGoals.DOMINATE_AT) { k.bonded = true; social += r.bondDna(); }
                    continue;
                }
                Mob m = pick(rng, totalWeight);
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
                } else fossil += r.fossilDna(rng);
            }

            // Samples: wild creature drops (30%) are mostly parts you already have; chests hold loot parts.
            int samples = 0;
            for (int i = 0; i < play.wildKills(); i++) {
                if (rng.nextDouble() < 0.3) samples += r.duplicateSample();
            }
            lootCarry += LOOT_SAMPLES_PER_HOUR;
            while (lootCarry >= 1) {
                lootCarry--;
                if (rng.nextDouble() < findsMissing(lootLeft, LOOT_PARTS)) { lootLeft--; unlocked++; }
                else samples += r.duplicateSample();
            }
            // Social path: impresses (no daily halving: under five a species a day), bonds at Allied.
            for (int i = 0; i < play.impresses(); i++) {
                Known k = target(known, play.focus(), true);
                if (k == null) break;
                social += r.impress(20, 0);
                if (k.befriended++ == 0) study += r.studyRung(dev.primordia.core.progress.StudyLadder.Rung.IMPRESS);
                if (!k.bonded && k.befriended >= dev.primordia.core.progress.CreatureGoals.ALLY_AT) { k.bonded = true; social += r.bondDna(); }
            }
            // An Allied species nearby leaves a gift once a day (three days an hour).
            if (play.impresses() > 0 && known.stream().anyMatch(k -> k.bonded)) social += 3 * r.giftDna();
            if (h > 0) alphaCarry += ALPHAS_PER_HOUR;
            while (alphaCarry >= 1) {
                Known k = known.stream().filter(x -> !x.alpha).findFirst().orElse(null);
                if (k == null) break;
                alphaCarry--;
                k.alpha = true;
                study += r.studyRung(dev.primordia.core.progress.StudyLadder.Rung.ALPHA);
            }
            int instincts = 3 * INSTINCTS_PER_DAY * r.instinctDna();
            // Nest (0.11.0): raids, and a migration for each scent level reached, finished the hour after the
            // scent comes (a 300 to 600 block trip within three in-game days).
            int nest = pendingMigration;
            pendingMigration = 0;
            raidCarry += r.raidsPerHour(level);
            int whole = (int) raidCarry;
            nest += whole;
            raidCarry -= whole;
            // Home finds: each pays about what its five minutes would have earned elsewhere, plus its part or creature.
            findCarry += r.homeFindsPerHour();
            int finds = 0;
            while (findCarry >= 1) {
                findCarry--;
                var kind = dev.primordia.core.home.HomeFinds.DECK.get(rng.nextInt(dev.primordia.core.home.HomeFinds.DECK.size()));
                finds += kind == dev.primordia.core.home.HomeFinds.Kind.BONE_HEAP && rng.nextBoolean()
                        ? dev.primordia.core.home.HomeFinds.dnaFought(kind) : dev.primordia.core.home.HomeFinds.dna(kind);
                // The model's 23 + 7 parts stand in for the game's 73 + 9: a find's parts count for the same share of them.
                findParts += dev.primordia.core.home.HomeFinds.parts(kind) * (FOSSIL_PARTS + LOOT_PARTS) / (double) GAME_PARTS;
                boolean chest = kind == dev.primordia.core.home.HomeFinds.Kind.CRASHED_SHIP;
                while (findParts >= 1) {
                    findParts--;
                    if (chest && lootLeft > 0) { lootLeft--; unlocked++; }
                    else if (!chest && fossilLeft > 0) { fossilLeft--; unlocked++; }
                }
            }
            double away = 1 - r.homeFindsPerHour() * MINUTES_A_FIND / 60;
            int earned = (int) Math.round((biome + kills + food + fossil + samples + social + study + instincts) * away) + finds;
            int newLevel = DnaRewards.level(lifetime + earned);
            for (int l = level + 1; l <= newLevel; l++) pendingMigration += r.migration(l);
            lifetime += earned + nest;
            level = DnaRewards.level(lifetime);
            out.add(new Hour(biome, kills, food, fossil, samples, social, nest, unlocked, earned + nest, study, instincts, finds));
        }
        return out;
    }

    /**
     * The species the next impress (or wild kill) goes to: when focused, the one closest to its bond; otherwise
     * the species least worked so far. Null if none is left to work.
     */
    static Known target(List<Known> known, boolean focus, boolean impress) {
        Known best = null;
        for (Known k : known) {
            if (focus && k.bonded) continue;
            int n = impress ? k.befriended : k.hunted;
            int bestN = best == null ? 0 : impress ? best.befriended : best.hunted;
            if (best == null || (focus ? n > bestN : n < bestN)) best = k;
        }
        return best;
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
        row.accept("Hour 1: study ladder", Hour::study);
        row.accept("Hour 1: Daily Instincts", Hour::instincts);
        row.accept("Hour 1: home finds", Hour::finds);
        row.accept("Hour 1: total DNA", Hour::total);
        row.accept("Parts unlocked after hour 1", Hour::partsUnlocked);
        sb.append("| Migrations and raids, first 10 hours | 0 | ").append(a.stream().limit(10).mapToInt(Hour::nest).sum()).append(" |\n");
        sb.append("| Hour 5 total DNA | ").append(b.get(4).total()).append(" | ").append(a.get(4).total()).append(" |\n");
        sb.append("| DNA over 10 hours | ").append(sum(b, 10)).append(" | ").append(sum(a, 10)).append(" |\n");
        sb.append("| Parts unlocked after 5 hours | ").append(b.get(4).partsUnlocked()).append(" | ").append(a.get(4).partsUnlocked()).append(" |\n");
        sb.append("| Hours to unlock 20 of 30 parts | ").append(hoursToUnlock(BEFORE, 20, 30)).append(" | ").append(hoursToUnlock(NOW, 20, 30)).append(" |\n");
        sb.append("| Hours to unlock every part | ").append(hoursToUnlockAll(BEFORE, 30)).append(" | ").append(hoursToUnlockAll(NOW, 30)).append(" |\n");
        sb.append("| Levels and growth steps in hours 1 to 10 | | ").append(java.util.Arrays.toString(rewardsByHour(NOW, 10))).append(" |\n");
        double[] lb = levelHours(BEFORE, 14), la = levelHours(NOW, 14);
        for (int l = 2; l <= DnaRewards.MAX_LEVEL; l++)
            sb.append("| Level ").append(l).append(" reached (hours) | ").append(String.format("%.1f", lb[l - 1])).append(" | ")
                    .append(String.format("%.1f", la[l - 1])).append(" |\n");
        sb.append("| Share of DNA from kills, meals and repeat impresses, 10 hours | ").append(grindShare(BEFORE)).append("% | ")
                .append(grindShare(NOW)).append("% |\n");
        sb.append("| Zombie farm, DNA per hour | ").append(farmPerHour(BEFORE)).append(" | ").append(farmPerHour(NOW)).append(" |\n");
        return sb.toString();
    }

    /** Hours (fractional) at which each level is reached on an average run; index 0 is level 1. */
    public static double[] levelHours(Rules r, int hours) {
        return levelHours(r, TYPICAL, hours);
    }

    public static double[] levelHours(Rules r, Play play, int hours) {
        List<Hour> run = run(r, play, hours);
        double[] reach = new double[DnaRewards.MAX_LEVEL];
        double sum = 0;
        for (int h = 0; h < run.size(); h++) {
            double before = sum;
            sum += run.get(h).total();
            for (int l = 1; l < reach.length; l++)
                if (reach[l] == 0 && sum >= DnaRewards.LEVEL_DNA[l]) reach[l] = h + (DnaRewards.LEVEL_DNA[l] - before) / run.get(h).total();
        }
        return reach;
    }

    /** Percent of the first 10 hours' DNA that comes from repeatable acts: kills, meals and impresses. */
    public static int grindShare(Rules r) {
        List<Hour> run = run(r, 10);
        int grind = 0, all = 0;
        for (Hour h : run) {
            grind += h.kills() + h.food();
            all += h.total();
        }
        // Impresses are inside social with new-species DNA: count the repeat-impress part.
        grind += 10 * IMPRESSES_PER_HOUR * r.impress(20, 0);
        return (int) Math.round(100.0 * grind / Math.max(1, all));
    }

    static int sum(List<Hour> hours, int n) {
        return hours.stream().limit(n).mapToInt(Hour::total).sum();
    }

    public static void main(String[] args) {
        System.out.print(table());
    }
}
