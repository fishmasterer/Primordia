package dev.primordia.core;

import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.BondParts;
import dev.primordia.core.progress.Diet;

import java.util.Random;

/** Dependency-free checks for the companion bond (0.13.0). Run with {@code ./gradlew bondTests}. */
public final class BondTests {
    private static int passed, failed;

    public static void main(String[] args) {
        parts();
        tiersAndPerks();
        groomingHasACooldown();
        favouriteFoodCountsMore();
        wantsComeAnswerAndExpire();
        timeTogether();
        walksNeedDistance();
        savesRoundTrip();
        talentsMakeItGrowFaster();
        System.out.println("Bond tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tiersAndPerks() {
        check("0 is wary", Bond.Tier.of(0) == Bond.Tier.WARY);
        check("20 is familiar", Bond.Tier.of(20) == Bond.Tier.FAMILIAR);
        check("69 is trusted", Bond.Tier.of(69) == Bond.Tier.TRUSTED);
        check("100 is devoted", Bond.Tier.of(100) == Bond.Tier.DEVOTED);
        Bond b = new Bond();
        check("no bonus at 0", b.holdOnChance() == 0);
        check("tier crossing reported", b.add(45));
        check("trusted holds on 10%", b.holdOnChance() == 0.10);
        b.add(30);
        check("loyal holds on 15%", b.holdOnChance() == 0.15);
        b.add(500);
        check("clamped to max", b.value() == Bond.MAX);
        check("devoted holds on 25%", b.holdOnChance() == 0.25);
        check("no gain past max", !b.add(5) && b.value() == Bond.MAX);
    }

    static void groomingHasACooldown() {
        Bond b = new Bond();
        check("first groom", b.groom(1000) == Bond.GROOM_GAIN);
        check("too soon", b.groom(1000 + Bond.GROOM_COOLDOWN_TICKS - 1) == 0);
        check("wait reported", b.groomWait(1000) == Bond.GROOM_COOLDOWN_TICKS);
        check("ready again", b.groom(1000 + Bond.GROOM_COOLDOWN_TICKS) == Bond.GROOM_GAIN);
    }

    static void favouriteFoodCountsMore() {
        Bond b = new Bond();
        b.setFavourite("minecraft:apple");
        check("favourite", b.fed("minecraft:apple", 0) == Bond.FAVOURITE_GAIN);
        check("other food", b.fed("minecraft:bread", 0) == Bond.FOOD_GAIN);
        check("a third meal the same day adds no bond (0.16.3)", b.fed("minecraft:bread", 10) == 0 && b.fullToday(10));
        check("meals count again the next day", b.fed("minecraft:bread", Bond.DAY_TICKS + 5) == Bond.FOOD_GAIN);
        Bond saved = new Bond();
        saved.load(b.saveTimes(), "", "");
        check("the meal count is saved", saved.fed("minecraft:bread", Bond.DAY_TICKS + 6) == Bond.FOOD_GAIN && saved.fullToday(Bond.DAY_TICKS + 6));
        check("herbivore picks plants", Bond.favouriteChoices(Diet.HERBIVORE).contains("minecraft:apple")
                && !Bond.favouriteChoices(Diet.HERBIVORE).contains("minecraft:beef"));
        check("omnivore picks both", Bond.favouriteChoices(Diet.OMNIVORE).contains("minecraft:beef")
                && Bond.favouriteChoices(Diet.OMNIVORE).contains("minecraft:apple"));
        check("no mouth, no favourite", Bond.favouriteChoices(Diet.NONE).isEmpty());
    }

    static void wantsComeAnswerAndExpire() {
        Random r = new Random(7);
        Bond b = new Bond();
        b.setFavourite("minecraft:apple");
        check("no want at first", b.updateWant(0, true, r) == null);
        check("none before the gap", b.updateWant(Bond.WANT_MIN_GAP_TICKS - 1, true, r) == null);
        check("none while away", b.updateWant(Bond.WANT_MAX_GAP_TICKS, false, r) == null);
        long t = Bond.WANT_MAX_GAP_TICKS;
        Bond.Want w = b.updateWant(t, true, r);
        check("a want starts", w != null && b.want() == w);
        int gained = switch (w) {
            case GROOM -> b.groom(t + 10);
            case FAVOURITE -> b.fed("minecraft:apple", t + 10);
            case WALK -> b.walkedTo(Bond.WALK_DISTANCE, 0, t + 10);
        };
        check("answered want pays extra (" + w + ")", gained >= Bond.WANT_GAIN && b.want() == null);

        Bond late = new Bond();
        late.updateWant(0, true, r);
        late.updateWant(Bond.WANT_MAX_GAP_TICKS, true, r);
        Bond.Want lw = late.want();
        check("late want started", lw != null);
        late.updateWant(Bond.WANT_MAX_GAP_TICKS + Bond.WANT_WINDOW_TICKS + 1, true, r);
        check("unanswered want expires", late.want() == null);
        check("no favourite, no craving", !favouriteWantWithoutFavourite());
    }

    static boolean favouriteWantWithoutFavourite() {
        Random r = new Random(1);
        for (int i = 0; i < 200; i++) {
            Bond b = new Bond();
            b.updateWant(0, true, r);
            if (b.updateWant(Bond.WANT_MAX_GAP_TICKS, true, r) == Bond.Want.FAVOURITE) return true;
        }
        return false;
    }

    /** What it grows with its bond: three to choose from, the same until it has picked, and never so much that it changes how it moves or outgrows the cap. */
    static void parts() {
        check("none owed when wary, one a tier after", BondParts.owed(Bond.Tier.WARY, 0) == 0 && BondParts.owed(Bond.Tier.FAMILIAR, 0) == 1 && BondParts.owed(Bond.Tier.DEVOTED, 1) == 3 && BondParts.owed(Bond.Tier.TRUSTED, 4) == 0);
        var lookup = RealParts.PARTS;
        int full = 0, all = 0;
        var counts = new java.util.TreeMap<Integer, Integer>();
        var sizes = new java.util.TreeMap<String, Integer>();
        double attack = 0, might = 0, mostMight = 0;
        boolean three = true, same = true, moves = true, capped = true, undone = true;
        for (int row : new int[] {0, 1, 4, 5, 7, 10, 12}) for (int k = 0; k < 3; k++) for (long seed = 1; seed <= 4; seed++) {
            var born = RealParts.species(7, row, k);
            var body = born;
            java.util.List<String> grown = new java.util.ArrayList<>();
            java.util.Random rng = new java.util.Random(seed);
            for (int tier = 1; tier <= 4; tier++) {
                var offer = BondParts.offer(body, grown, lookup, seed);
                same &= offer.equals(BondParts.offer(body, grown, lookup, seed)) && new java.util.HashSet<>(offer).size() == offer.size();
                three &= tier > 2 || offer.size() == 3;
                sizes.merge(tier + ": " + offer.size(), 1, Integer::sum);
                if (offer.isEmpty()) break;
                String pick = offer.get(rng.nextInt(offer.size()));
                body = dev.primordia.core.genome.GenomeEdits.addPart(body, lookup.get(pick).orElseThrow());
                grown.add(pick);
            }
            all++;
            counts.merge(grown.size(), 1, Integer::sum);
            if (grown.size() == 4) full++;
            var was = dev.primordia.core.part.StatCalculator.profile(born, lookup);
            var is = dev.primordia.core.part.StatCalculator.profile(body, lookup);
            moves &= is.stats().speed() == was.stats().speed() && is.stats().jump() == was.stats().jump() && is.canMove() == was.canMove();
            undone &= BondParts.without(body, grown).equals(born);
            double more = Might.of(body, lookup, 0) / Might.of(born, lookup, 0);
            capped &= more <= BondParts.MOST_MIGHT;
            attack += is.stats().attack() - was.stats().attack();
            might += more;
            mostMight = Math.max(mostMight, more);
        }
        System.out.printf("Of 84, by how many grown: " + counts + ", choices at each tier: " + sizes + "%n");
        System.out.printf("Bond parts: %d of %d bodies grow four; +%.1f attack and %.2fx the Might on average, %.2fx at most%n", full, all, attack / all, might / all, mostMight);
        check("three at the first two tiers", three);
        check("the same three until it has picked, each once", same);
        check("its speed and jump stay", moves);
        check("no more than the cap", capped);
        check("its young are born without them", undone);
        check("nearly all grow four", full >= all * 0.9);
    }

    static void walksNeedDistance() {
        Random r = new Random(11);
        for (int i = 0; i < 100; i++) {
            Bond b = new Bond();
            b.updateWant(0, true, r, 5, 5);
            if (b.updateWant(Bond.WANT_MAX_GAP_TICKS, true, r, 5, 5) != Bond.Want.WALK) continue;
            check("short walk not enough", b.walkedTo(15, 5, Bond.WANT_MAX_GAP_TICKS + 1) == 0 && b.want() == Bond.Want.WALK);
            check("20 blocks answers it", b.walkedTo(5, 26, Bond.WANT_MAX_GAP_TICKS + 2) == Bond.WANT_GAIN && b.want() == null);
            return;
        }
        check("a walk want should come up", false);
    }

    static void timeTogether() {
        Bond b = new Bond();
        check("away gives nothing", b.passTime(0, Bond.TOGETHER_INTERVAL_TICKS * 3, false) == 0);
        int g = 0;
        for (long t = 0; t < Bond.TOGETHER_INTERVAL_TICKS * 2; t += 20) g += b.passTime(t, 20, true);
        check("two intervals together", g == 2 * Bond.TOGETHER_GAIN);
    }

    static void talentsMakeItGrowFaster() {
        Bond b = new Bond();
        b.warmer = 0.2;
        for (int i = 0; i < 10; i++) b.add(1);
        check("a fifth more, with nothing lost to rounding: " + b.value(), b.value() == 12);
        b.add(-5);
        check("and never faster down: " + b.value(), b.value() == 7);
    }

    static void savesRoundTrip() {
        Random r = new Random(3);
        Bond b = new Bond();
        b.setFavourite("minecraft:cod");
        b.add(33);
        b.groom(500);
        b.updateWant(0, true, r);
        b.updateWant(Bond.WANT_MAX_GAP_TICKS, true, r);
        Bond c = new Bond();
        c.load(b.saveTimes(), b.wantId(), b.favourite());
        check("value", c.value() == b.value());
        check("favourite", c.favourite().equals("minecraft:cod"));
        check("want", c.want() == b.want());
        check("groom cooldown kept", !c.canGroom(501));
        Bond empty = new Bond();
        empty.load(new long[0], "", "");
        check("old saves load empty", empty.value() == 0 && empty.want() == null);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
