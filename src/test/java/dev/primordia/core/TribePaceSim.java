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
 * How long winning all five rivals by peace takes. The meters, daily limits, raids and distances are the game's own
 * rules. How long a person needs for each thing is a guess, written out below, so the minutes are an estimate and not a
 * measurement of play. War is left out: how long a raid takes depends on fights this can't judge.
 */
final class TribePaceSim {
    private TribePaceSim() {}

    /** Guesses, in minutes: founding and first tools, a round of camp work after a trip, a song, and gathering one load. */
    static final double SETUP = 8, CAMP_ROUND = 5, SONG = 1.5, LOAD = 3.5, BOUT = 1.5, BEAST = 3, RAID = 3, GIFTS = 1, DAY = 20;
    /** Guesses: a sprint in blocks a minute, how much longer than a straight line the way is, and how often a song has no slip. */
    static final double SPRINT = 5.6 * 60, WINDING = 1.2, FLAWLESS = 0.4, BOUT_WON = 0.7;

    record Run(double first, double all, double longestWalk, double walked, int trips) {}

    private static final class Camp {
        RivalTribe r;
        int meter, giftDay = -1, songDay = -1;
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
            Camp to = null;
            for (Camp c : camps) if (c.songDay != day && (to == null || c.meter > to.meter)) to = c;
            if (to == null) { // everything done today: camp work until tomorrow
                t = (day + 1) * DAY;
                continue;
            }
            boolean want = to.r.meeting().wants(day);
            if (want && to.r.kind() == RivalKind.HUNGRY) t += LOAD * to.r.wantLoads();
            double walk = to.walk();
            t += walk;
            longest = Math.max(longest, walk);
            walked += 2 * walk;
            trips++;
            to.r = to.r.visited();
            for (int g = 0; g < RivalRules.GIFTS_PER_DAY && to.giftDay != day; g++) to.meter += RivalRules.giftMeter(to.meter, RivalRules.METER_GIFT);
            to.giftDay = day;
            t += GIFTS;
            if (want) switch (to.r.kind()) {
                case HUNGRY -> { for (int i = to.r.wantLoads(); i > 0; i--) to.add(to.r.wantLoad(day)); }
                case PROUD -> { t += BOUT; to.add(rng.nextDouble() < BOUT_WON ? to.r.wantMet(day) : to.r.championWon(day)); }
                case FRIGHTENED -> { t += BEAST; to.add(to.r.wantMet(day)); }
                default -> { }
            }
            t += SONG;
            to.add(to.r.trialPassed(0, day, trips == 1 ? 1 : 3));
            to.songDay = day;
            if (want && to.r.kind() == RivalKind.MUSICAL && rng.nextDouble() < FLAWLESS) to.add(to.r.wantMet(day));
            // So close that one or two more songs, at a third of their worth, do it: a player stays and plays them.
            for (int again = 0; again < 2 && RivalWants.JOIN - to.meter <= 2 * RivalWants.song(3, true) && !to.r.offers(to.meter); again++) {
                t += SONG;
                to.add(to.r.trialPassed(0, day, trips == 1 ? 1 : 3));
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
