package dev.primordia.core;

import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.faction.Memories;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.StarMemory;
import dev.primordia.core.voyage.Temperament;
import dev.primordia.core.voyage.talk.TalkRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Standing made of memories (brief G): caps, repeats, fading, peace, the sum and old worlds. Dependency-free. */
public final class MemoryTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        VoyageTests.loadTemperaments();
        caps();
        repeats();
        fading();
        peace();
        sums();
        kinds();
        System.out.println("MemoryTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static final DeedTuning GIFT = new DeedTuning(4, 0.5, 0, 30, 0.5, 1), INSULT = new DeedTuning(-3, 1, -15, 0, 0.25, 1),
            KEPT = new DeedTuning(-10, 1, -30, 0, 0, 1), WAR = new DeedTuning(-12, 1, -12, 0, 0.5, 1);

    static void caps() {
        Random r = new Random(7);
        Map<String, Memory> m = new LinkedHashMap<>();
        boolean held = true;
        for (int i = 0; i < 1000; i++) {
            long day = i / 7;
            DeedTuning t = r.nextBoolean() ? GIFT : INSULT;
            Memories.add(m, t == GIFT ? "gift" : "insult", t, 0.5 + r.nextDouble() * 3, day, "");
            if (r.nextInt(5) == 0) Memories.fade(m, k -> k.equals("gift") ? GIFT : INSULT, r.nextBoolean(), Set.of());
            for (Memory x : m.values()) {
                DeedTuning t2 = x.kind().equals("gift") ? GIFT : INSULT;
                if (x.value() > t2.max() + 1e-9 || x.value() < t2.min() - 1e-9) held = false;
            }
        }
        check("caps hold under 1,000 random events", held);
        Map<String, Memory> full = new LinkedHashMap<>();
        for (int d = 0; d < 20; d++) Memories.add(full, "gift", GIFT, 1, d, "");
        var after = Memories.add(full, "gift", GIFT, 1, 21, "Alex");
        check("a gift at its cap adds nothing, and says so", full.get("gift").value() == 30 && after.noEffect() && after.capped()
                && Memories.capped(full.get("gift"), GIFT) && !full.get("gift").by().equals("Alex"));
        Map<String, Memory> part = new LinkedHashMap<>();
        Memories.add(part, "gift", new DeedTuning(4, 1, 0, 6, 0, 1), 1, 1, "");
        var some = Memories.add(part, "gift", new DeedTuning(4, 1, 0, 6, 0, 1), 1, 2, "Sam");
        check("an event that would pass the cap adds only what fits", some.added() == 2 && some.capped() && !some.noEffect() && part.get("gift").by().equals("Sam"));
        Map<String, Memory> mixed = new LinkedHashMap<>();
        Memories.add(mixed, "x", new DeedTuning(5, 1, -10, 10, 0, 1), 1, 1, "");
        check("an event the other way is never held by the cap", Memories.add(mixed, "x", new DeedTuning(-30, 1, -10, 10, 0, 1), 1, 1, "").added() == -15
                && mixed.get("x").value() == -10);
    }

    static void repeats() {
        Map<String, Memory> m = new LinkedHashMap<>();
        double a = Memories.add(m, "gift", GIFT, 1, 3, "").added(), b = Memories.add(m, "gift", GIFT, 1, 3, "").added(), c = Memories.add(m, "gift", GIFT, 1, 3, "").added();
        double next = Memories.add(m, "gift", GIFT, 1, 4, "").added();
        check("each further event the same day is worth its share of the one before: " + a + " " + b + " " + c, a == 4 && b == 2 && c == 1);
        check("and the next day it starts afresh", next == 4);
        check("an event carries its size", Memories.add(new LinkedHashMap<>(), "gift", new DeedTuning(2, 1, 0, 30, 0, 0.5), 8, 1, "").added() == 8);
        Map<String, Memory> once = new LinkedHashMap<>();
        Memories.add(once, "spoke", new DeedTuning(1, 0, 0, 5, 0, 1), 1, 1, "");
        check("a repeat of 0 counts once a day", Memories.add(once, "spoke", new DeedTuning(1, 0, 0, 5, 0, 1), 1, 1, "").added() == 0);
    }

    static void fading() {
        Map<String, Memory> m = new LinkedHashMap<>();
        Memories.add(m, "gift", GIFT, 1, 1, "");
        Memories.add(m, "insult", INSULT, 1, 1, "");
        Memories.add(m, "kept", KEPT, 1, 1, "");
        for (int d = 0; d < 8; d++) Memories.fade(m, MemoryTests::row, true, Set.of());
        check("a good memory fades to exactly 0, and goes", !m.containsKey("gift"));
        check("a grudge fades by its decay: " + m.get("insult"), m.get("insult").value() == -1);
        for (int d = 0; d < 40; d++) Memories.fade(m, MemoryTests::row, true, Set.of());
        check("and stops at 0", !m.containsKey("insult") && !Memories.fade(new LinkedHashMap<>(Map.of("kept", m.get("kept"))), MemoryTests::row, true, Set.of()));
        check("a row with no decay never moves", m.get("kept").value() == -10);
        Map<String, Memory> off = new LinkedHashMap<>();
        Memories.add(off, "gift", GIFT, 1, 1, "");
        Memories.add(off, "insult", INSULT, 1, 1, "");
        Memories.fade(off, MemoryTests::row, false, Set.of());
        check("with nobody on, good memories keep and grudges still fade", off.get("gift").value() == 4 && off.get("insult").value() == -2.75);
        Memories.fade(off, MemoryTests::row, true, Set.of("gift"));
        check("a kind fed this dawn does not fade the same dawn", off.get("gift").value() == 4);
    }

    static DeedTuning row(String kind) {
        return switch (kind) {
            case "gift" -> GIFT;
            case "insult" -> INSULT;
            case "kept" -> KEPT;
            default -> WAR;
        };
    }

    static void peace() {
        Map<String, Memory> m = new LinkedHashMap<>();
        Memories.add(m, "gift", GIFT, 1, 1, "");
        Memories.add(m, "kept", KEPT, 1, 1, "");
        Memories.add(m, "insult", INSULT, 1, 1, "");
        Memories.peace(m, EmpireDeeds.WAS_AT_WAR, WAR, 2);
        check("peace wipes every memory, even one that never fades, and leaves the war as a grudge: " + m,
                m.size() == 1 && m.get(EmpireDeeds.WAS_AT_WAR).value() == -12);
        Memories.peace(m, EmpireDeeds.WAS_AT_WAR, WAR, 2, 0, -9);
        check("a floor softens the war memory: " + m, m.get(EmpireDeeds.WAS_AT_WAR).value() == -9);
        Memories.peace(m, EmpireDeeds.WAS_AT_WAR, WAR, 2, 20, -9);
        check("above the floor it is the whole grudge: " + m, m.get(EmpireDeeds.WAS_AT_WAR).value() == -12);
        Memories.peace(m, EmpireDeeds.WAS_AT_WAR, WAR, 2, -15, -9);
        check("but never made a good memory: " + m, m.isEmpty());
    }

    static void sums() {
        Random r = new Random(11);
        boolean equal = true;
        for (int i = 0; i < 200; i++) {
            Map<String, Memory> m = new LinkedHashMap<>();
            int fixed = r.nextInt(41) - 20;
            for (int k = 0; k < 6; k++) Memories.add(m, "k" + k, new DeedTuning(r.nextInt(21) - 10, 1, -60, 60, 0, 1), 1, 1, "");
            double sum = fixed;
            for (Memory x : m.values()) sum += x.value();
            if (Memories.total(fixed, m.values()) != Math.max(-100, Math.min(100, Math.round(sum)))) equal = false;
        }
        check("the sum, clamped, is always the meter", equal);
        boolean kept = true;
        for (int meter = -100; meter <= 100; meter++)
            for (int fixed : new int[]{-100, -20, 0, 6, 10, 20}) {
                var m = Memories.migrate(meter, fixed, 5, EmpireDeeds.OLD_STANDING, EmpireDeeds.OLD_GRUDGE);
                if (Memories.total(fixed, m.values()) != meter) kept = false;
                if (meter - fixed > 0 && !m.containsKey(EmpireDeeds.OLD_STANDING) || meter - fixed < 0 && !m.containsKey(EmpireDeeds.OLD_GRUDGE)) kept = false;
            }
        check("migration keeps every old meter to the point", kept);
        check("an old good standing wears off slower than an old grudge", DeedKind.row(EmpireDeeds.OLD_STANDING, "trader").decay() == 0.25
                && DeedKind.row(EmpireDeeds.OLD_GRUDGE, "trader").decay() == 0.5);
        List<Long> asked = new java.util.ArrayList<>();
        check("a third demand in thirty days pushes them too far", !Memories.pushedTooFar(asked, 1) && !Memories.pushedTooFar(asked, 10) && Memories.pushedTooFar(asked, 20)
                && !Memories.pushedTooFar(new java.util.ArrayList<>(List.of(1L, 10L)), 45));
    }

    /** What others remember of a star taken by force, and what an empire makes of how the town won Civilization. */
    static void stars() {
        String star = EmpireDeeds.TOOK_THEIR_STAR;
        for (String t : List.of("trader", "devout", "envoy", "warlike")) {
            var row = DeedKind.row(star, t);
            double own = t.equals("warlike") ? 3 : -6;
            check(t + " feels a star taken by force", row.worth(StarMemory.heard(row, false, false)) == own);
            check(t + ", an ally of the loser, feels it more", Math.abs(row.worth(StarMemory.heard(row, true, false)) + 12) < 1e-9);
            check(t + " halves a grudge for mercy, never praise", row.worth(StarMemory.heard(row, false, true)) == (own < 0 ? -3 : 3) && Math.abs(row.worth(StarMemory.heard(row, true, true)) + 6) < 1e-9);
        }
        var row = DeedKind.row(star, "trader");
        java.util.Map<String, Memory> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 9; i++) Memories.add(m, star, row, 1, 4, "");
        check("each star counts in full the same day, to -30 at most: " + m, m.get(star).value() == -30);
        Memories.fade(m, k -> row, true, java.util.Set.of());
        check("it fades a tenth of a point a day", m.get(star).value() == -29.9);
        String[] who = {"warlike", "trader", "devout", "builder", "scholar", "warden", "minstrel", "envoy"};
        int[][] first = {{12, -6, -12, -3, -6, -12, -6, -12}, {-6, 0, 12, 3, 6, 6, 12, 6}, {0, 12, -3, 6, 3, 0, 3, 6}, {-3, 6, 6, 6, 6, 6, 6, 12}};
        String[] ways = {EmpireDeeds.WON_FORCE, EmpireDeeds.WON_INFLUENCE, EmpireDeeds.WON_TRADE, EmpireDeeds.WON_UNION};
        for (int w = 0; w < ways.length; w++) for (int i = 0; i < who.length; i++) {
            check(who[i] + " and " + ways[w], DeedKind.feels(ways[w], who[i]) == first[w][i] && DeedKind.row(ways[w], who[i]).decay() == 0.5);
            // Nobody goes to war over how you won Civilization, whatever your philosophy.
            var t = Temperament.of(who[i]);
            check(who[i] + " never starts a war over " + ways[w], t.start() + first[w][i] - TalkRules.FIT_MOST > t.declaresAt());
        }
        check("a union comes before the way most cities were won, and no way at all is no memory", StarMemory.firstMeeting(dev.primordia.core.lineage.Path.AGGRESSIVE, true).equals(java.util.Optional.of(EmpireDeeds.WON_UNION))
                && StarMemory.firstMeeting(dev.primordia.core.lineage.Path.AGGRESSIVE, false).equals(java.util.Optional.of(EmpireDeeds.WON_FORCE)) && StarMemory.firstMeeting(dev.primordia.core.lineage.Path.NONE, false).isEmpty());
    }

    static void kinds() throws Exception {
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        boolean files = true, names = true, rows = true;
        for (String k : EmpireDeeds.LIST) {
            if (!Files.exists(Path.of("src/main/resources/data/primordia/empire_deeds/" + k + ".json"))) { files = false; System.out.println("  no tuning file: " + k); }
            if (!lang.contains("\"primordia.ui.voyage.heard." + k + "\"")) { names = false; System.out.println("  no name: " + k); }
            boolean ours = k.equals(EmpireDeeds.OLD_STANDING) || k.equals(EmpireDeeds.OLD_GRUDGE) || k.equals(EmpireDeeds.DECREE)
                    || k.equals(EmpireDeeds.GLOAM_PEACE); // the price of that peace is the same with everyone, and the screen names it
            if (!ours && DeedKind.of(k).byTemperament().isEmpty()) { rows = false; System.out.println("  no temperament row: " + k); }
        }
        stars();
        check("every kind has a tuning file", files && DeedKind.REGISTRY.all().size() == EmpireDeeds.LIST.size());
        check("every kind has a name", names);
        check("every kind is felt its own way by at least one temperament", rows);
        boolean known = true;
        for (String k : EmpireDeeds.LIST) for (String t : DeedKind.of(k).byTemperament().keySet()) if (!Temperament.REGISTRY.all().containsKey(t)) known = false;
        check("every temperament a row names exists", known);
        boolean sane = true;
        for (String k : EmpireDeeds.LIST) {
            List<String> problems = new java.util.ArrayList<>();
            DeedKind.of(k).fallback().problems("default", problems::add);
            DeedKind.of(k).byTemperament().forEach((t, row) -> row.problems(t, problems::add));
            if (!problems.isEmpty()) { sane = false; System.out.println("  " + k + ": " + problems); }
        }
        check("every row's base is within its caps", sane);
        check("the first words keep each temperament's old feeling", DeedKind.feels(EmpireDeeds.GREET_WARM, "envoy") == 3 && DeedKind.feels(EmpireDeeds.GREET_WARM, "builder") == 1
                && DeedKind.feels(EmpireDeeds.GREET_PROUD, "warlike") == 3 && DeedKind.feels(EmpireDeeds.GREET_PROUD, "devout") == -3 && DeedKind.feels(EmpireDeeds.WORLD_LOWERED, "warden") == -15);
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
