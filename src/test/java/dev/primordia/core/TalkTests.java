package dev.primordia.core;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Temperament;
import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.core.voyage.talk.LineSet;
import dev.primordia.core.voyage.talk.Mood;
import dev.primordia.core.voyage.talk.Say;
import dev.primordia.core.voyage.talk.TalkLines;
import dev.primordia.core.voyage.talk.TalkRules;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dependency-free checks for talking with empires: their lines, moods, memory and calls. Run with {@code ./gradlew talkTests}. */
public final class TalkTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        VoyageTests.loadTemperaments();
        List<LineSet> sets = load();
        lines(sets);
        honesty(sets);
        moods();
        steps();
        memory();
        calls();
        System.out.println("Talk tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    @SuppressWarnings("unchecked")
    static List<LineSet> load() throws Exception {
        Map<String, LineSet.Book> books = new LinkedHashMap<>();
        try (var files = Files.list(Path.of("src/main/resources/data/primordia/empire_lines"))) {
            for (Path f : files.sorted().toList()) {
                List<LineSet> sets = new ArrayList<>();
                for (Object o : (List<Object>) ((Map<String, Object>) dev.primordia.core.look.Json.parse(Files.readString(f))).get("sets")) {
                    Map<String, Object> m = (Map<String, Object>) o;
                    sets.add(new LineSet((String) m.get("say"), strings(m.get("temperament")), strings(m.get("mood")), strings(m.get("stance")),
                            (String) m.getOrDefault("regard", ""), List.copyOf(strings2(m.get("lines")))));
                }
                books.put("primordia:" + f.getFileName().toString().replace(".json", ""), new LineSet.Book(sets));
            }
        }
        LineSet.REGISTRY.validator((id, book, all, problem) -> book.sets().forEach(s -> s.problems(problem)));
        var report = LineSet.REGISTRY.load(books, List.of());
        check("every file of lines loads with nothing wrong: " + report.problems(), report.problems().isEmpty() && LineSet.REGISTRY.all().size() == books.size());
        return TalkLines.all();
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings2(Object o) {
        return o == null ? List.of() : (List<String>) o;
    }

    private static Set<String> strings(Object o) {
        return new HashSet<>(strings2(o));
    }

    private static final Map<String, String> NAMES = Map.of("empire", "the Vashti Exchange", "town", "Harbour", "player", "Ana", "spice", "{spice}", "star", "Oro", "other", "the Korrund Ascendancy");

    static void lines(List<LineSet> sets) {
        boolean four = true, everyone = true, noRepeat = true, named = true;
        List<String> thin = new ArrayList<>();
        for (Say say : Say.values()) {
            long fallback = sets.stream().filter(s -> s.say().equals(say.id) && s.weight() == 0).mapToLong(s -> s.lines().size()).sum();
            if (fallback < 4) { four = false; thin.add(say.id); }
        }
        check("every occasion has four lines anyone can say (short: " + thin + ")", four);
        Set<String> regards = Set.of("", "liked", "disliked");
        for (String t : Temperament.REGISTRY.all().keySet()) for (Mood m : Mood.values()) for (String stance : List.of("neutral", "allied", "war")) for (String regard : regards) {
            TalkLines.Who who = new TalkLines.Who(t, m, stance, regard);
            for (Say say : Say.values()) {
                // An empire that craves nothing still has something to say everywhere but about its craving.
                Map<String, String> names = new LinkedHashMap<>(NAMES);
                if (say != Say.ASK_CRAVES && say != Say.GIFT_CRAVED) names.put("spice", "");
                if (say != Say.CALL_PLEA && say != Say.PLEA_YES) names.put("other", "");
                if (say != Say.CALL_GREET && say != Say.CALL_GIFT && say != Say.CALL_SIEGE && say != Say.GREET_FIRST) names.put("star", "");
                var a = TalkLines.pick(sets, say, who, 7, "", names);
                if (a.isEmpty()) { everyone = false; continue; }
                if (a.get().contains("{") && !a.get().contains("{spice}")) named = false;
                var b = TalkLines.pick(sets, say, who, 7, a.get(), names);
                if (b.isEmpty() || b.get().equals(a.get())) noRepeat = false;
            }
        }
        check("every temperament has a line for every occasion in every mood", everyone);
        check("no line is said twice running", noRepeat);
        check("every name in a line is filled in", named);
        var trader = new TalkLines.Who("trader", Mood.WARM, "neutral", "");
        check("a temperament's own lines come before the common ones", TalkLines.pool(sets, Say.GREET, trader).stream().anyMatch(l -> l.contains("customer"))
                && TalkLines.pool(sets, Say.GREET, trader).stream().noneMatch(l -> l.equals("{empire} hears you, {player}.")));
        check("a pool is filled from the common lines when a temperament has few", TalkLines.pool(sets, Say.WAR, trader).size() >= TalkLines.POOL);
        check("a line that names what isn't there is not said", !TalkLines.sayable("Bring {spice}.", Map.of("spice", "")) && TalkLines.sayable("Bring {spice}.", NAMES));
        check("a bad set is caught", problems(new LineSet("greet", Set.of(), Set.of("sleepy"), Set.of(), "", List.of("Hi {nobody}"))).size() == 2
                && problems(new LineSet("nothing", Set.of(), Set.of(), Set.of(), "", List.of())).size() == 2);
        for (String t : Temperament.REGISTRY.all().keySet())
            check(t + " speaks in its own voice when it greets and when it tells of itself",
                    sets.stream().anyMatch(s -> s.temperaments().contains(t) && s.say().equals("greet")) && sets.stream().anyMatch(s -> s.temperaments().contains(t) && s.say().equals("ask_self")));
    }

    private static List<String> problems(LineSet s) {
        List<String> out = new ArrayList<>();
        s.problems(out::add);
        return out;
    }

    /** Nothing is said that the rules don't back. */
    static void honesty(List<LineSet> sets) {
        // Words that say the town's standing rose or fell may only be in lines for an occasion where it did.
        List<String> up = List.of("think better", "thinks better", "think more of", "stands higher", "a little higher", "rises in", "regard for", "counts with us", "counts for something",
                "dearer to us", "fonder of", "goes up in", "gone up in", "opinion of you upward", "estimate of", "esteem", "will not be forgotten", "honour you for it", "in your debt");
        List<String> down = List.of("think less", "thought better of", "has cost you", "resentment", "an insult", "you insult", "not pleased", "angry with", "regret this");
        List<String> lies = new ArrayList<>();
        for (LineSet s : sets) {
            Say say = Say.byId(s.say()).orElseThrow();
            if (say == Say.ASK_SELF) continue; // tells the rules themselves
            for (String line : s.lines()) {
                String l = line.toLowerCase(java.util.Locale.ROOT);
                if (say.claim != Say.Claim.UP && up.stream().anyMatch(l::contains)) lies.add(say.id + ": " + line);
                if (say.claim != Say.Claim.DOWN && down.stream().anyMatch(l::contains)) lies.add(say.id + ": " + line);
            }
        }
        check("no line claims a change of standing on an occasion that has none: " + lies, lies.isEmpty());
        boolean honest = true;
        for (Say say : Say.values()) for (int delta : new int[]{-5, 0, 5}) {
            Say said = TalkRules.honest(say, delta);
            if (said.claim == Say.Claim.UP && delta <= 0 || said.claim == Say.Claim.DOWN && delta >= 0) honest = false;
            if (say.claim == Say.Claim.NONE && said != say) honest = false;
        }
        check("an occasion that claims a change is only spoken with that change", honest);
        check("a gift that moved nothing is shrugged at, not thanked for", TalkRules.reply("gift", true, 0, true, false) == Say.GIFT_SHRUG && TalkRules.reply("gift", true, 4, true, false) == Say.GIFT_CRAVED
                && TalkRules.reply("gift", true, 2, false, false) == Say.GIFT);
        check("a refused act is refused whatever it was", TalkRules.reply("ally", false, 0, false, false) == Say.REFUSED && TalkRules.reply("gift", false, 3, true, false) == Say.REFUSED);
        check("each act has its occasion", TalkRules.reply("sell", true, 0, false, false) == Say.SOLD && TalkRules.reply("war", true, -40, false, false) == Say.WAR
                && TalkRules.reply("demand", true, EmpireRules.DEMAND_MET, false, true) == Say.DEMAND_MET && TalkRules.reply("demand", true, EmpireRules.DEMAND_REFUSED, false, false) == Say.DEMAND_REFUSED
                && TalkRules.reply("ship", true, 0, false, true) == Say.SHIP_LENT && TalkRules.reply("ship", true, 0, false, false) == Say.SHIP_HOME
                && TalkRules.reply("job", true, 5, false, false) == Say.JOB_DONE && TalkRules.reply("job", true, 0, false, false) == Say.DONE
                && TalkRules.reply("tone_proud", true, 0, false, false) == Say.OPENING_PROUD && TalkRules.reply("plea_yes", true, 8, false, false) == Say.PLEA_YES);
        check("every call is an occasion of its own", java.util.Arrays.stream(Calls.Kind.values()).map(k -> k.say).distinct().count() == Calls.Kind.values().length);
        check("the first words a town can choose are deeds empires feel", EmpireDeeds.ALL.containsAll(List.of(EmpireDeeds.GREET_WARM, EmpireDeeds.GREET_PROUD))
                && DeedKind.feels(EmpireDeeds.GREET_PROUD, "warlike") > 0 && DeedKind.feels(EmpireDeeds.GREET_WARM, "warlike") < 0
                && DeedKind.feels(EmpireDeeds.GREET_WARM, "envoy") > 0 && DeedKind.feels(EmpireDeeds.GREET_PROUD, "envoy") < 0);
        check("a kind word or a hard one is an occasion, and so is a deed that moved nothing", TalkRules.reply("compliment", true, 2, false, false) == Say.COMPLIMENT
                && TalkRules.reply("insult", true, -3, false, false) == Say.INSULT && TalkRules.reply("compliment", true, 0, false, false, true) == Say.NO_EFFECT
                && TalkRules.reply("gift", true, 0, false, false, true) == Say.GIFT_SHRUG && TalkRules.reply("gift", true, 2, false, false, true) == Say.GIFT);
    }

    private static Empire empire(String trait) {
        return new Empire("x", trait, 1, "x", "frostclove", List.of(), 0, "");
    }

    static void moods() {
        Empire trader = empire("trader"), warlike = empire("warlike"), gloam = empire("hoarder");
        check("a friend is warm, a stranger wary, a town in the red cold", TalkRules.mood(trader, Stance.NEUTRAL, 30, 0, false) == Mood.WARM
                && TalkRules.mood(trader, Stance.NEUTRAL, 5, 0, false) == Mood.WARY && TalkRules.mood(trader, Stance.NEUTRAL, -10, 0, false) == Mood.COLD
                && TalkRules.mood(trader, Stance.ALLIED, 10, 0, false) == Mood.WARM);
        check("war, or the edge of it, is hostile", TalkRules.mood(trader, Stance.WAR, 0, 0, false) == Mood.HOSTILE && TalkRules.mood(trader, Stance.NEUTRAL, -50, 0, false) == Mood.HOSTILE
                && TalkRules.mood(warlike, Stance.NEUTRAL, -25, 0, false) == Mood.HOSTILE && TalkRules.mood(trader, Stance.NEUTRAL, -25, 0, false) == Mood.COLD);
        check("what was just done shows at once", TalkRules.mood(trader, Stance.NEUTRAL, 5, 4, false) == Mood.PLEASED && TalkRules.mood(trader, Stance.NEUTRAL, 5, -10, false) == Mood.COLD
                && TalkRules.mood(trader, Stance.NEUTRAL, -5, -10, false) == Mood.HOSTILE && TalkRules.mood(trader, Stance.WAR, -5, 4, false) == Mood.HOSTILE);
        check("the weaker side of a quarrel is afraid, and a friend never is", TalkRules.mood(trader, Stance.WAR, -30, 0, true) == Mood.AFRAID
                && TalkRules.mood(trader, Stance.NEUTRAL, -5, 0, true) == Mood.AFRAID && TalkRules.mood(trader, Stance.NEUTRAL, 30, 0, true) == Mood.WARM);
        check("the Gloam fear nobody", TalkRules.mood(gloam, Stance.WAR, -100, 0, true) == Mood.HOSTILE);
        check("an empire warns before it declares", TalkRules.warns(warlike, Stance.NEUTRAL, -25) && !TalkRules.warns(warlike, Stance.NEUTRAL, -10) && !TalkRules.warns(warlike, Stance.WAR, -60)
                && !TalkRules.warns(gloam, Stance.NEUTRAL, -100));
        check("no war without a warning a day old", !TalkRules.declaresNow(warlike, Stance.NEUTRAL, -40, -1) && !TalkRules.declaresNow(warlike, Stance.NEUTRAL, -40, 0)
                && TalkRules.declaresNow(warlike, Stance.NEUTRAL, -40, 1) && !TalkRules.declaresNow(warlike, Stance.NEUTRAL, -30, 5));
        check("a temperament has a view of a pilot's philosophy", TalkRules.regard(warlike, Philosophy.CONQUEROR).equals("liked") && TalkRules.regard(warlike, Philosophy.SHEPHERD).equals("disliked")
                && TalkRules.regard(trader, Philosophy.WANDERER).isEmpty() && TalkRules.regard(trader, null).isEmpty());
    }

    static void steps() {
        Empire trader = empire("trader"), gloam = empire("hoarder");
        var cold = TalkRules.next(trader, Stance.NEUTRAL, 8, false, 0);
        check("a stranger is told how far a pact and an alliance are: " + cold, cold.size() == 2 && cold.get(0).equals(new TalkRules.Step("pact", 20, 12)) && cold.get(1).equals(new TalkRules.Step("alliance", 70, 62)));
        var pact = TalkRules.next(trader, Stance.NEUTRAL, 30, true, 0);
        check("with a pact, only the alliance is ahead", pact.equals(List.of(new TalkRules.Step("alliance", 70, 40))));
        var edge = TalkRules.next(trader, Stance.NEUTRAL, -45, false, 0);
        check("near war, the town is told how near: " + edge, edge.get(0).equals(new TalkRules.Step("declares", -60, 15)) && edge.size() == 2);
        var war = TalkRules.next(trader, Stance.WAR, -30, false, 1);
        check("at war, peace by standing or by beaten war parties: " + war, war.contains(new TalkRules.Step("peace", -9, 21)) && war.contains(new TalkRules.Step("parties", 3, 2)));
        check("the Gloam ask for no peace", TalkRules.next(gloam, Stance.WAR, -100, false, 2).equals(List.of(new TalkRules.Step("peace", -9, 91))));
        check("a firm ally has nothing to reach or fear", TalkRules.next(trader, Stance.ALLIED, 80, true, 0).isEmpty() && TalkRules.next(trader, Stance.ALLIED, -20, true, 0).get(0).id().equals("breaks"));
    }

    static void memory() {
        check("standing is read in the glossary's five bands, from four thresholds in data", TalkRules.band(-50) == dev.primordia.core.social.Reputation.Band.HOSTILE
                && TalkRules.band(-49) == dev.primordia.core.social.Reputation.Band.WARY && TalkRules.band(0) == dev.primordia.core.social.Reputation.Band.NEUTRAL
                && TalkRules.band(30) == dev.primordia.core.social.Reputation.Band.FRIENDLY && TalkRules.band(70) == dev.primordia.core.social.Reputation.Band.ALLIED);
        for (int m = -100; m <= 100; m++)
            if (TalkRules.band(m) != dev.primordia.core.social.Reputation.band(m)) check("the bands agree with every other meter's at " + m, false);
        check("a philosophy fits a temperament it likes, and not one it dislikes, within ten", TalkRules.fit(dev.primordia.core.voyage.Philosophy.MERCHANT, "trader", Temperament.of("trader")) > 0
                && TalkRules.fit(dev.primordia.core.voyage.Philosophy.CONQUEROR, "warden", Temperament.of("warden")) == -TalkRules.FIT_MOST
                && TalkRules.fit(null, "trader", Temperament.of("trader")) == 0);
    }

    static void calls() {
        List<Calls.Call> waiting = new ArrayList<>();
        check("a call waits", Calls.add(waiting, new Calls.Call("a", Calls.Kind.THANKS, 1, "chart_star", 3)) && waiting.size() == 1);
        check("a lesser call does not take the place of a graver one from the same empire", Calls.add(waiting, new Calls.Call("a", Calls.Kind.WARNING, 1, "", 0))
                && !Calls.add(waiting, new Calls.Call("a", Calls.Kind.ANGER, 2, "x", -3)) && waiting.size() == 1 && waiting.get(0).kind() == Calls.Kind.WARNING);
        check("a graver one does", Calls.add(waiting, new Calls.Call("a", Calls.Kind.WAR, 2, "", -1)) && waiting.size() == 1 && waiting.get(0).kind() == Calls.Kind.WAR);
        for (String e : List.of("b", "c", "d")) Calls.add(waiting, new Calls.Call(e, Calls.Kind.THANKS, 2, "", 3));
        check("only a few wait, and the least of them makes room", waiting.size() == Calls.MOST && Calls.add(waiting, new Calls.Call("e", Calls.Kind.PLEA, 3, "a", 0)) && waiting.size() == Calls.MOST
                && Calls.from(waiting, "b").isEmpty() && Calls.from(waiting, "a").isPresent());
        check("a greeting does not push out anything graver", !Calls.add(waiting, new Calls.Call("f", Calls.Kind.GREET, 3, "", 0)) && waiting.size() == Calls.MOST);
        check("an old call lapses, and is handed back", Calls.lapse(waiting, 5).isEmpty() && Calls.lapse(waiting, 6).size() == 3 && Calls.from(waiting, "a").isEmpty() && Calls.from(waiting, "e").isPresent()
                && Calls.lapse(waiting, 7).equals(List.of(new Calls.Call("e", Calls.Kind.PLEA, 3, "a", 0))) && waiting.isEmpty());
        check("small things are not worth a call", !Calls.worthACall(2) && Calls.worthACall(3) && Calls.worthACall(-12));
    }

    private static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
