package dev.primordia.core;

import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.TribeMarket;
import dev.primordia.core.tribe.TribeMarket.Face;
import dev.primordia.core.tribe.TribeMarket.Stock;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Swapping goods with a rival tribe (docs/tribe-market.md). Dependency-free. */
public final class TribeMarketTests {
    private static int passed, failed;
    private static final List<String> DESERT = List.of("minecraft:sand", "minecraft:clay_ball"), PLAINS = List.of("minecraft:wheat", "minecraft:leather", "minecraft:white_wool");

    public static void main(String[] args) {
        goods();
        words();
        faces();
        noLoops();
        days();
        income();
        System.out.println("TribeMarketTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void goods() {
        Set<String> crafts = new HashSet<>();
        boolean apart = true, three = true, known = true;
        for (RivalKind k : RivalKind.values()) {
            crafts.add(TribeMarket.craft(k));
            for (List<String> land : List.of(DESERT, PLAINS, List.<String>of())) for (long seed = -20; seed < 20; seed++) for (long day = 0; day < 40; day += 9) {
                List<String> has = TribeMarket.has(k, seed, land), wants = TribeMarket.wants(k, seed, land, day);
                apart &= wants.stream().noneMatch(has::contains) && wants.stream().noneMatch(land::contains);
                three &= wants.size() == 3 && !has.isEmpty() && has.size() <= 3;
                known &= TribeMarket.GOODS.containsAll(has) && TribeMarket.GOODS.containsAll(wants);
            }
        }
        check("five kinds make five different things", crafts.size() == 5);
        check("a tribe never wants what it has or its land gives", apart);
        check("three wants, and one to three goods to swap", three);
        check("all of it can be had in Tribe", known);
        check("the wants change as a city's do", !TribeMarket.wants(RivalKind.PROUD, 5, DESERT, 0).equals(TribeMarket.wants(RivalKind.PROUD, 5, DESERT, 9))
                && TribeMarket.wants(RivalKind.PROUD, 5, DESERT, 0).equals(TribeMarket.wants(RivalKind.PROUD, 5, DESERT, 8)));
    }

    private static final List<String> HAS = List.of("minecraft:coal", "minecraft:sand", "minecraft:clay_ball"), WANTS = List.of("minecraft:oak_log", "minecraft:white_wool", "minecraft:cod");

    private static Stock desert() { return TribeMarket.fresh(HAS, WANTS, 0); }

    static void words() {
        Stock s = desert();
        check("it has enough of what it sells", TribeMarket.word(s, "minecraft:sand") == PriceBand.PLENTY);
        check("it needs what it wants", TribeMarket.word(s, "minecraft:oak_log").wanted());
        check("the rest is a fair price", TribeMarket.word(s, "minecraft:wheat") == PriceBand.FAIR);
        check("it can lay out three crates of each", HAS.stream().allMatch(g -> TribeMarket.good(s, g).whole() == 3));
        Stock full = TribeMarket.swapped(s, Map.of("minecraft:oak_log", 6), Map.of("minecraft:sand", 1));
        check("each crate brings less than the one before", TribeMarket.good(s, "minecraft:oak_log").pays(3) < TribeMarket.good(s, "minecraft:oak_log").pays(0));
        Stock later = full;
        for (int d = 1; d < 5; d++) later = TribeMarket.swapped(TribeMarket.on(later, HAS, WANTS, d), Map.of("minecraft:oak_log", 6), Map.of());
        check("a tribe brought too much says so", TribeMarket.word(later, "minecraft:oak_log").ordinal() <= PriceBand.PLENTY.ordinal());
    }

    static void faces() {
        Stock s = desert();
        Map<String, Integer> sand = Map.of("minecraft:sand", 3);
        check("nothing asked for is no trade", TribeMarket.face(s, Map.of("minecraft:oak_log", 1), Map.of()) == Face.WAITING);
        check("nothing given is no trade", TribeMarket.face(s, Map.of(), sand) == Face.WAITING);
        check("one crate it needs is fair for two it has plenty of", TribeMarket.face(s, Map.of("minecraft:oak_log", 1), Map.of("minecraft:sand", 2)).trades());
        check("one crate it doesn't need isn't", !TribeMarket.face(s, Map.of("minecraft:cobblestone", 1), Map.of("minecraft:sand", 2)).trades());
        Set<Face> seen = new HashSet<>();
        for (int mine = 1; mine < 8; mine++) for (int theirs = 1; theirs < 4; theirs++) seen.add(TribeMarket.face(s, Map.of("minecraft:cobblestone", mine), Map.of("minecraft:sand", theirs)));
        check("every face can be seen", seen.containsAll(Set.of(Face.FAR, Face.NEAR, Face.FAIR, Face.GENEROUS)));
        check("a fourth crate can't be had of three", !TribeMarket.may(s, HAS, Map.of("minecraft:oak_log", 9), Map.of("minecraft:sand", 4)));
        check("nor a good it doesn't swap", !TribeMarket.may(s, HAS, Map.of("minecraft:oak_log", 9), Map.of("minecraft:wheat", 1)));
        check("nor the same good both ways", !TribeMarket.may(s, HAS, Map.of("minecraft:sand", 9), Map.of("minecraft:sand", 1)));
        check("a fair swap can be made", TribeMarket.may(s, HAS, Map.of("minecraft:oak_log", 1), Map.of("minecraft:sand", 1)));
    }

    /** Whatever is swapped at one tribe and straight back, no crate is gained. */
    static void noLoops() {
        boolean never = true;
        for (String a : HAS) for (String b : HAS) if (!a.equals(b)) for (int n = 1; n <= 3; n++) for (int m = 1; m <= 3; m++) {
            Stock s = desert();
            // Give n of b for m of a at the best the tribe takes, then a back for more b than was given.
            if (!TribeMarket.may(s, HAS, Map.of(b, n), Map.of(a, m))) continue;
            Stock t = TribeMarket.swapped(s, Map.of(b, n), Map.of(a, m));
            never &= !TribeMarket.may(t, HAS, Map.of(a, m), Map.of(b, n + 1)) && !TribeMarket.may(t, HAS, Map.of(a, m), Map.of(b, n));
        }
        check("a swap and a swap straight back never gains", never);
    }

    static void days() {
        Stock s = desert(), sold = TribeMarket.swapped(s, Map.of(), Map.of("minecraft:sand", 3));
        check("no day passed, nothing changes", TribeMarket.on(sold, HAS, WANTS, 0) == sold);
        check("a tribe left alone stays as it is", TribeMarket.good(TribeMarket.on(s, HAS, WANTS, 20), "minecraft:sand").whole() == 3);
        int week = TribeMarket.good(TribeMarket.on(sold, HAS, WANTS, 7), "minecraft:sand").whole();
        check("what was taken comes back over days: " + week + " after a week", week >= 1 && TribeMarket.good(TribeMarket.on(sold, HAS, WANTS, 1), "minecraft:sand").whole() < 2);
    }

    /** The most iron a player with wood without end can get out of the tribe that has it, going there every day for 30 days. */
    static void income() {
        List<String> has = List.of("minecraft:iron_ingot"), wants = List.of("minecraft:oak_log", "minecraft:cod", "minecraft:string");
        Stock s = TribeMarket.fresh(has, wants, 0);
        int iron = 0, wood = 0;
        for (int day = 0; day < 30; day++) {
            s = TribeMarket.on(s, has, wants, day);
            for (int n; (n = Math.min(1, TribeMarket.good(s, "minecraft:iron_ingot").whole())) > 0; ) {
                int w = 1;
                while (w < 64 && !TribeMarket.may(s, has, Map.of("minecraft:oak_log", w), Map.of("minecraft:iron_ingot", n))) w++;
                if (w == 64) break;
                s = TribeMarket.swapped(s, Map.of("minecraft:oak_log", w), Map.of("minecraft:iron_ingot", n));
                iron += n;
                wood += w;
            }
        }
        System.out.println("  30 days with one tribe: " + iron * CRATE + " iron for " + wood * CRATE + " logs");
        check("a tribe is no iron mine", iron <= 16);
        check("and logs alone get dear", wood > iron * 2);
    }

    private static final int CRATE = TribeMarket.CRATE;

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }
}
