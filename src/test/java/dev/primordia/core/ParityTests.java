package dev.primordia.core;

import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.TerraRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Dependency-free checks for the Spore parity work (project handoff {@code spore-parity}): the Kiln's forge and its
 * Kindling. Run with {@code ./gradlew parityTests}.
 */
public final class ParityTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        kindlingCharges();
        kindlingRefusals();
        kindlingRaises();
        forgeSpeech();
        kindlingPools();
        System.out.println("Parity tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- C1 ----------------------------------------------------------------------------------------------------

    static void kindlingCharges() {
        check("a town has 42 charges", Kindling.CHARGES == 42 && Kindling.left(0) == 42);
        check("each use spends one", Kindling.left(1) == 41 && Kindling.left(41) == 1);
        check("never below none", Kindling.left(42) == 0 && Kindling.left(60) == 0);
    }

    static void kindlingRefusals() {
        var barren = TerraRules.Stage.BARREN;
        check("works over a planet that isn't Living", Kindling.refusal(0, true, false, barren).isEmpty()
                && Kindling.refusal(41, true, false, TerraRules.Stage.SETTLED).isEmpty());
        check("spent after 42", Kindling.refusal(42, true, false, barren).equals(Optional.of(Kindling.Refusal.SPENT)));
        check("spent comes first", Kindling.refusal(42, false, true, TerraRules.Stage.LIVING).equals(Optional.of(Kindling.Refusal.SPENT)));
        check("the home world and the Deep are no planet", Kindling.refusal(0, false, false, barren).equals(Optional.of(Kindling.Refusal.NOT_A_PLANET)));
        check("the Kiln itself is left alone", Kindling.refusal(0, true, true, barren).equals(Optional.of(Kindling.Refusal.STORY)));
        check("a Living planet needs nothing", Kindling.refusal(0, true, false, TerraRules.Stage.LIVING).equals(Optional.of(Kindling.Refusal.LIVING)));
    }

    static void kindlingRaises() {
        boolean all = true, living = true;
        for (int air = 0; air <= 100; air += 5)
            for (int heat = 0; heat <= 100; heat += 5)
                for (int rooted = 0; rooted <= 3; rooted++) {
                    Climate c = Climate.start(air, heat).withRooted(rooted);
                    all &= Kindling.neverLowers(c);
                    Climate r = Kindling.raised(c);
                    living &= TerraRules.settle(TerraRules.Stage.BARREN, r, 0) == TerraRules.Stage.LIVING && r.airStart() == air && r.heatStart() == heat;
                }
        check("no colony's climate is ever moved away from the middle", all);
        check("every climate is raised to Living, holds without a census, and keeps where it began", living);
    }

    static void forgeSpeech() {
        check("many worlds make a gardener, whatever else", Kindling.ending(3, Kindling.Gloam.BROKE) == Kindling.Ending.GARDENER
                && Kindling.ending(9, Kindling.Gloam.PEACE) == Kindling.Ending.GARDENER);
        check("peace with the Gloam", Kindling.ending(0, Kindling.Gloam.PEACE) == Kindling.Ending.PEACEMAKER);
        check("broke the Gloam", Kindling.ending(2, Kindling.Gloam.BROKE) == Kindling.Ending.BREAKER);
        check("neither", Kindling.ending(1, Kindling.Gloam.NEITHER) == Kindling.Ending.WAYFARER);
        List<Kindling.Line> s = Kindling.speech("Emberwick", Philosophy.SCHOLAR, 2, Kindling.Gloam.PEACE, List.of());
        check("it wakes with the town's name", s.get(0).key().equals("wake") && s.get(0).args().equals(List.of("Emberwick")));
        check("it names the philosophy", s.get(1).key().equals("who.scholar"));
        check("it counts the worlds", s.get(2).key().equals("worlds.many") && s.get(2).args().equals(List.of("2")));
        check("and ends with the gift", s.get(s.size() - 1).key().equals("gift") && s.get(s.size() - 1).args().equals(List.of("42")));
        check("relic lines go before the gift", Kindling.speech("A", Philosophy.WANDERER, 0, Kindling.Gloam.NEITHER, List.of("relic.x")).get(6).key().equals("relic.x"));
        String lang;
        try {
            lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            check("lang file readable", false);
            return;
        }
        List<String> missing = new java.util.ArrayList<>();
        for (Philosophy p : Philosophy.values())
            for (int worlds : new int[] {0, 1, 5})
                for (Kindling.Gloam g : Kindling.Gloam.values())
                    for (Kindling.Line l : Kindling.speech("T", p, worlds, g, List.of()))
                        if (!lang.contains("\"primordia.kiln.voice." + l.key() + "\"")) missing.add(l.key());
        check("every line the forge can say is in the lang file: " + missing, missing.isEmpty());
    }

    /** However a player moves between towns or lights the hearth again, they never draw on more than one pool of 42. */
    static void kindlingPools() {
        Kindling.Pools pools = new Kindling.Pools();
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), late = new java.util.UUID(0, 3);
        java.util.UUID townOne = new java.util.UUID(1, 1), townTwo = new java.util.UUID(1, 2);
        check("nobody holds a pool before the hearth is lit", pools.of(a, Optional.of(townOne)).isEmpty());
        check("the first lighting makes a pool", pools.light(a, Optional.of(townOne), new java.util.UUID(9, 1)));
        java.util.UUID pool = pools.of(a, Optional.of(townOne)).orElseThrow();
        check("a townmate draws on it too", pools.of(b, Optional.of(townOne)).equals(Optional.of(pool)));
        pools.joined(late, townOne);
        check("one who joins later draws on it", pools.of(late, Optional.empty()).equals(Optional.of(pool)));
        for (int i = 0; i < 10; i++) pools.spend(pool);
        check("leaving the town keeps the same pool", pools.of(a, Optional.empty()).equals(Optional.of(pool)));
        check("founding another town keeps it too", pools.of(a, Optional.of(townTwo)).equals(Optional.of(pool)));
        check("lighting the hearth again from the new town makes no pool", !pools.light(a, Optional.of(townTwo), new java.util.UUID(9, 2)));
        check("and the new town draws on the old pool", pools.of(new java.util.UUID(0, 7), Optional.of(townTwo)).equals(Optional.of(pool)));
        check("the townmate who stayed keeps it once they have drawn", !pools.light(b, Optional.of(townOne), new java.util.UUID(9, 3)));
        check("all of it is still one pool of 42, 10 used", pools.used.size() == 1 && Kindling.left(pools.used(pool)) == 32);
    }

    static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }
}
