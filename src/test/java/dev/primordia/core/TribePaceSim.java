package dev.primordia.core;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalRaidRules;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.RivalWants;
import dev.primordia.core.tribe.Tribe;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * How long winning all five rivals by peace takes. The meters, what each deed is worth in a row, raids and distances are the game's own
 * rules. How long a person needs for each thing is a guess, written out below, so the minutes are an estimate and not a
 * measurement of play. War is left out: how long a raid takes depends on fights this can't judge.
 */
final class TribePaceSim {
    private TribePaceSim() {}

    /** Guesses, in minutes: founding and first tools, a round of camp work after a trip, a song, and gathering one load. */
    static final double SETUP = 8, CAMP_ROUND = 5, SONG = 1.5, LOAD = 3.5, BOUT = 1.5, BEAST = 3, RAID = 3, GIFTS = 1, DAY = 20;
    /** Rounds of food, want and song at one camp before going home. */
    static final int ROUNDS = 4;
    /** Guesses: a sprint in blocks a minute, how much longer than a straight line the way is, and how often a song has no slip. */
    static final double SPRINT = 5.6 * 60, WINDING = 1.2, FLAWLESS = 0.4, BOUT_WON = 0.7;

    record Run(double first, double all, double longestWalk, double walked, int trips) {}

    private static final class Camp {
        RivalTribe r;
        int meter;
        double far;

        double walk() { return far * (r.hasTrail() ? 1 / (1 + RivalWants.TRAIL_SPEED) : WINDING) / SPRINT; }

        void add(RivalTribe.Outcome o) {
            r = o.rival();
            meter += o.meterDelta();
        }
    }

    static Run run(long seed) {
        Random rng = new Random(seed);
        List<Camp> camps = new ArrayList<>();
        int[] sizes = {6, 8, 8, 10, 12};
        Diet[] diets = {Diet.HERBIVORE, Diet.CARNIVORE, Diet.OMNIVORE};
        UUID tribe = new UUID(rng.nextLong(), rng.nextLong());
        for (int k = 0; k < sizes.length; k++) {
            Camp c = new Camp();
            c.r = RivalTribe.appear(new UUID(seed, k), tribe, k, "R", rng.nextLong(), new UUID(1, 1), diets[rng.nextInt(3)], 0,
                    new Tribe.Totem("minecraft:overworld", 0, 64, 0), sizes[k]);
            c.meter = c.r.startMeter();
            c.far = 150 + rng.nextDouble() * 250;
            camps.add(c);
        }
        double t = SETUP, first = -1, longest = 0, walked = 0;
        int trips = 0, raidDay = 0;
        while (!camps.isEmpty() && t < 600) {
            int day = (int) (t / DAY);
            // A hostile one may raid at night, and a raid beaten back is what the Warlike one wants.
            if (day > raidDay) {
                raidDay = day;
                List<Camp> angry = camps.stream().filter(c -> RivalRules.raids(c.meter)).toList();
                if (!angry.isEmpty() && rng.nextDouble() < RivalRaidRules.NIGHTLY_CHANCE) {
                    Camp c = angry.get(rng.nextInt(angry.size()));
                    t += RAID;
                    if (c.r.kind() == RivalKind.WARLIKE) c.add(c.r.wantMet(day));
                }
            }
            Camp to = camps.get(0);
            for (Camp c : camps) if (c.meter > to.meter) to = c;
            double walk = to.walk();
            if (to.r.meeting().wants(day) && to.r.kind() == RivalKind.HUNGRY) t += LOAD * to.r.wantLoads();
            t += walk;
            longest = Math.max(longest, walk);
            walked += 2 * walk;
            trips++;
            to.r = to.r.visited();
            int band = trips == 1 ? 1 : 3;
            boolean dared = false;
            // What a person would do at one camp before going home: its want, food and a song, by turns.
            for (int round = 0; round < ROUNDS && !to.r.offers(to.meter) && !dared; round++) {
                day = (int) (t / DAY);
                while (to.r.giftsLeft(day) > 0 && to.meter < RivalRules.GIFT_METER_CAP) {
                    int warm = RivalRules.giftMeter(to.meter, RivalRules.METER_GIFT);
                    to.r = to.r.gift(day).rival();
                    to.meter += warm;
                }
                t += GIFTS;
                if (to.r.meeting().wants(day)) switch (to.r.kind()) {
                    case HUNGRY -> {
                        if (round > 0) t += LOAD;
                        for (int i = to.r.wantLoads(); i > 0; i--) to.add(to.r.wantLoad(day));
                    }
                    case PROUD -> { t += BOUT; to.add(rng.nextDouble() < BOUT_WON ? to.r.wantMet(day) : to.r.championWon(day)); }
                    case FRIGHTENED -> { t += BEAST; to.add(to.r.wantMet(day)); }
                    case WARLIKE -> { dared = true; continue; }
                    default -> { }
                }
                if (to.r.offers(to.meter)) break;
                if (to.r.giftsLeft(day) == RivalRules.GIFTS_IN_A_ROW) to.r = to.r.gift(day).rival(); // a bite between songs
                t += SONG;
                to.add(to.r.trialPassed(0, day, band));
                if (to.r.kind() == RivalKind.MUSICAL && band >= 3 && to.r.meeting().wants(day) && rng.nextDouble() < FLAWLESS) to.add(to.r.wantMet(day));
            }
            if (dared) { // home for the raid
                t += walk + RAID;
                to.add(to.r.wantMet((int) (t / DAY)));
                for (int down = 0; down < 5; down++) to.add(to.r.raiderDefeated());
                t += CAMP_ROUND;
                if (!to.r.offers(to.meter)) continue;
            }
            if (to.r.offers(to.meter)) {
                camps.remove(to);
                for (Camp c : camps) c.meter += RivalWants.WORD_SPREADS;
                if (first < 0) first = t;
            }
            t += walk + CAMP_ROUND;
        }
        return new Run(first, t, longest * 60, walked, trips);
    }

    /** The middle run of many, by each number. */
    static Run middle(int runs) {
        List<Run> all = new ArrayList<>();
        for (int i = 0; i < runs; i++) all.add(run(i));
        return new Run(mid(all.stream().mapToDouble(Run::first)), mid(all.stream().mapToDouble(Run::all)), mid(all.stream().mapToDouble(Run::longestWalk)),
                mid(all.stream().mapToDouble(Run::walked)), (int) mid(all.stream().mapToDouble(Run::trips)));
    }

    private static double mid(java.util.stream.DoubleStream x) {
        double[] a = x.sorted().toArray();
        return a[a.length / 2];
    }
}
