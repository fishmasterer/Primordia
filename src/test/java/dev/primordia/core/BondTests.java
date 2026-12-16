package dev.primordia.core;

import dev.primordia.core.companion.Bond;
import dev.primordia.core.progress.Diet;

import java.util.Random;

/** Dependency-free checks for the companion bond (0.13.0). Run with {@code ./gradlew bondTests}. */
public final class BondTests {
    private static int passed, failed;

    public static void main(String[] args) {
        tiersAndPerks();
        groomingHasACooldown();
        favouriteFoodCountsMore();
        wantsComeAnswerAndExpire();
        timeTogetherAndHunts();
        devotedSelfRevivesOncePerDay();
        savesRoundTrip();
        System.out.println("Bond tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void tiersAndPerks() {
        check("0 is wary", Bond.Tier.of(0) == Bond.Tier.WARY);
        check("20 is familiar", Bond.Tier.of(20) == Bond.Tier.FAMILIAR);
        check("69 is trusted", Bond.Tier.of(69) == Bond.Tier.TRUSTED);
        check("100 is devoted", Bond.Tier.of(100) == Bond.Tier.DEVOTED);
        Bond b = new Bond();
        check("no bonus at 0", b.statBonus() == 0 && b.reviveMultiplier() == 1 && b.pouchSlots() == 9);
        check("tier crossing reported", b.add(45));
        check("trusted revives longer", b.reviveMultiplier() > 1);
        b.add(30);
        check("loyal pouch has two rows", b.pouchSlots() == 18);
        b.add(500);
        check("clamped to max", b.value() == Bond.MAX && Math.abs(b.statBonus() - Bond.MAX_STAT_BONUS) < 1e-9);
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
            case HUNT -> b.killedWithOwner(t + 10);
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

    static void timeTogetherAndHunts() {
        Bond b = new Bond();
        check("away gives nothing", b.passTime(0, Bond.TOGETHER_INTERVAL_TICKS * 3, false) == 0);
        int g = 0;
        for (long t = 0; t < Bond.TOGETHER_INTERVAL_TICKS * 2; t += 20) g += b.passTime(t, 20, true);
        check("two intervals together", g == 2 * Bond.TOGETHER_GAIN);
        check("first kill", b.killedWithOwner(100) == Bond.KILL_GAIN);
        check("kill cooldown", b.killedWithOwner(101) == 0);
        check("after cooldown", b.killedWithOwner(100 + Bond.KILL_COOLDOWN_TICKS) == Bond.KILL_GAIN);
    }

    static void devotedSelfRevivesOncePerDay() {
        Bond b = new Bond();
        b.add(99);
        check("loyal can't", !b.trySelfRevive(0));
        b.add(1);
        check("devoted can", b.trySelfRevive(0));
        check("not twice a day", !b.trySelfRevive(Bond.SELF_REVIVE_COOLDOWN_TICKS - 1));
        check("next day", b.trySelfRevive(Bond.SELF_REVIVE_COOLDOWN_TICKS));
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
