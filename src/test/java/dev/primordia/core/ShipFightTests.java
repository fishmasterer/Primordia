package dev.primordia.core;

import dev.primordia.core.voyage.fight.DropRules;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.ship.ShipClass;

import java.util.Random;

/** Dependency-free checks for ship fights: Spore's money drop, and later the ship mind, aimed fire and adrift. Run with {@code ./gradlew shipFightTests}. */
public final class ShipFightTests {
    private static int passed, failed;

    public static void main(String[] args) {
        kinds();
        dropChances();
        dropSizes();
        dropGrowsWithStrengthOnly();
        dropBelowTakenWhole();
        System.out.println("Ship fight tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void kinds() {
        boolean ok = true;
        for (ShipKind k : ShipKind.values()) ok &= ShipKind.byId(k.id).orElseThrow() == k;
        check("every kind is found by its id", ok && ShipKind.byId("great_gun").isEmpty());
        check("classes: merchant and gunship B, flagship C, the rest A", ShipKind.MERCHANT.shipClass == ShipClass.B && ShipKind.GUNSHIP.shipClass == ShipClass.B
                && ShipKind.FLAGSHIP.shipClass == ShipClass.C && ShipKind.FIGHTER.shipClass == ShipClass.A && ShipKind.RAIDER.shipClass == ShipClass.A);
    }

    static void dropChances() {
        check("chances by kind, as the design sets them", DropRules.chance(ShipKind.FIGHTER) == 0.25 && DropRules.chance(ShipKind.BOMBER) == 0.40
                && DropRules.chance(ShipKind.RAIDER) == 0.60 && DropRules.chance(ShipKind.INTERCEPTOR) == 0.30 && DropRules.chance(ShipKind.GUNSHIP) == 0.50
                && DropRules.chance(ShipKind.FLAGSHIP) == 1.0 && DropRules.chance(ShipKind.MERCHANT) == 0.0);
        for (ShipKind k : ShipKind.values()) {
            Random r = new Random(7);
            int hits = 0, n = 20000;
            for (int i = 0; i < n; i++) if (DropRules.roll(k, 0, r) > 0) hits++;
            check(k.id + " drops about as often as its chance", Math.abs(hits / (double) n - DropRules.chance(k)) < 0.015);
        }
        Random r = new Random(1);
        boolean never = true;
        for (int i = 0; i < 2000; i++) never &= DropRules.roll(ShipKind.MERCHANT, DropRules.MAX_STEP, r) == 0;
        check("a merchant never drops money (it drops cargo)", never);
        never = true;
        for (int i = 0; i < 200; i++) never &= DropRules.roll(ShipKind.FIGHTER, 2, 0.0, r) == 0;
        check("a chance of 0 drops nothing", never);
    }

    static void dropSizes() {
        check("a class A drop at step 0 is 2 to 3", DropRules.least(ShipKind.FIGHTER, 0) == 2 && DropRules.most(ShipKind.FIGHTER, 0) == 3);
        check("a class A drop at the top step is 3 to 5 (the design's 2 to 4, and a half again)", DropRules.least(ShipKind.FIGHTER, DropRules.MAX_STEP) == 3
                && DropRules.most(ShipKind.FIGHTER, DropRules.MAX_STEP) == 5);
        check("class B 4 to 7, class C 8 to 13 at step 0", DropRules.least(ShipKind.GUNSHIP, 0) == 4 && DropRules.most(ShipKind.GUNSHIP, 0) == 7
                && DropRules.least(ShipKind.FLAGSHIP, 0) == 8 && DropRules.most(ShipKind.FLAGSHIP, 0) == 13);
        check("a drop is a third of a strongbox, a whole number, at least 1", DropRules.size(9) == 3 && DropRules.size(10) == 3 && DropRules.size(1) == 1
                && DropRules.size(0) == 1 && DropRules.size(40) == 13);
        for (ShipKind k : ShipKind.values()) {
            if (DropRules.chance(k) == 0) continue;
            for (int step = 0; step <= DropRules.MAX_STEP; step++) {
                Random r = new Random(step * 31L + k.ordinal());
                boolean in = true;
                int lo = Integer.MAX_VALUE, hi = 0;
                for (int i = 0; i < 4000; i++) {
                    int n = DropRules.roll(k, step, 1.0, r);
                    in &= n >= DropRules.least(k, step) && n <= DropRules.most(k, step);
                    lo = Math.min(lo, n);
                    hi = Math.max(hi, n);
                }
                check(k.id + " step " + step + " drops stay in range and reach both ends", in && lo == DropRules.least(k, step) && hi == DropRules.most(k, step));
            }
        }
        check("steps out of range are brought in", DropRules.strength(-3) == 1.0 && DropRules.strength(99) == 1.5 && DropRules.least(ShipKind.FIGHTER, 99) == DropRules.least(ShipKind.FIGHTER, DropRules.MAX_STEP));
    }

    /** The rule reads only the ship's kind and its owners' step: there is no input for the player, their ship or party. */
    static void dropGrowsWithStrengthOnly() {
        boolean grows = true;
        for (ShipKind k : ShipKind.values()) {
            if (DropRules.chance(k) == 0) continue;
            for (int step = 1; step <= DropRules.MAX_STEP; step++) {
                grows &= DropRules.least(k, step) >= DropRules.least(k, step - 1) && DropRules.most(k, step) >= DropRules.most(k, step - 1);
                grows &= mean(k, step) > mean(k, step - 1);
            }
        }
        check("the average drop grows with every strength step, and the ends never shrink", grows);
        check("strength runs 1 to 1.5", DropRules.strength(0) == 1.0 && DropRules.strength(DropRules.MAX_STEP) == 1.5);
        Random a = new Random(5), b = new Random(5);
        boolean same = true;
        for (int i = 0; i < 500; i++) same &= DropRules.roll(ShipKind.GUNSHIP, 2, a) == DropRules.roll(ShipKind.GUNSHIP, 2, b);
        check("the same roll gives the same drop: nothing else goes in", same);
    }

    /** Destroying always pays less than the whole strongbox a taken ship gives (design 6.4, test 2, the drop's side). */
    static void dropBelowTakenWhole() {
        boolean below = true;
        for (ShipKind k : ShipKind.values())
            for (int step = 0; step <= DropRules.MAX_STEP; step++)
                below &= DropRules.most(k, step) < Math.round(DropRules.strongboxMin(k.shipClass) * DropRules.strength(step));
        check("the best drop is below the poorest strongbox of the same ship", below);
        // A fighter's average worth per kill, beside a lot of spice (10 to 40): pocket change, as in Spore.
        double perKill = DropRules.chance(ShipKind.FIGHTER) * mean(ShipKind.FIGHTER, 1);
        check("a Corsair fighter pays under 1 credit a kill on average (" + String.format("%.2f", perKill) + ")", perKill < 1.0 && perKill > 0.4);
    }

    private static double mean(ShipKind k, int step) {
        Random r = new Random(11);
        long sum = 0;
        int n = 20000;
        for (int i = 0; i < n; i++) sum += DropRules.roll(k, step, 1.0, r);
        return sum / (double) n;
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + name);
        }
    }
}
