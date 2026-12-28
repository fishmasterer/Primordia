package dev.primordia.core;

import com.google.gson.JsonParser;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.war.MarchEvent;
import dev.primordia.core.civ.war.MarchEvent.Answer;
import dev.primordia.core.civ.war.MarchEvent.Facts;
import dev.primordia.core.civ.war.MarchEvent.Near;
import dev.primordia.core.civ.war.MarchEvent.What;
import dev.primordia.core.civ.war.MarchLog;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What comes up in a party on the road ({@link MarchEvent}, docs/march-events.md). */
final class MarchTests {
    private MarchTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("march: " + name, ok);
    }

    static void run() {
        Set<MarchEvent> seen = new HashSet<>();
        Facts calm = new Facts(20, 0, 1, false, 80, 300, false, Near.NONE, false);
        check("a party that is well has nothing to ask", MarchEvent.of(calm, MarchLog.NONE, 0).isEmpty());
        for (Facts f : List.of(new Facts(20, 2, 1, false, 80, 300, false, Near.NONE, false), new Facts(7, 7, 3, true, 10, 900, true, Near.WAR, true)))
            check("a scratch or two is nothing, and a handful asks nothing", MarchEvent.of(f, MarchLog.NONE, 0).isEmpty());
        for (Facts f : List.of(new Facts(20, 5, 1, false, 80, 300, false, Near.NONE, false), new Facts(20, 0, 2, false, 50, 300, false, Near.NONE, false),
                new Facts(20, 0, 1, false, 80, 600, false, Near.NONE, false), new Facts(20, 0, 1, false, 80, 100, false, Near.NONE, false),
                new Facts(20, 0, 1, false, 80, 300, true, Near.NONE, false), new Facts(20, 0, 1, false, 80, 300, false, Near.PEACE, false),
                new Facts(20, 0, 1, false, 80, 300, false, Near.WAR, false))) {
            List<MarchEvent> all = MarchEvent.of(f, MarchLog.NONE, 0);
            check("one cause brings one thing up: " + all, all.size() == 1);
            seen.addAll(all);
        }
        List<MarchEvent> won = MarchEvent.of(new Facts(20, 5, 2, true, 50, 600, true, Near.WAR, true), MarchLog.NONE, 0);
        check("right after a victory it is about that", won.equals(List.of(MarchEvent.FALLEN, MarchEvent.SHARE, MarchEvent.VETERAN)));
        seen.addAll(won);
        check("everything can come up", seen.size() == MarchEvent.values().length);

        for (MarchEvent e : MarchEvent.values()) {
            check(e.id() + " has its answers", e.answers.size() == 3 && e.answers.stream().map(Answer::id).distinct().count() == 3 && MarchEvent.byId(e.id()).equals(Optional.of(e)));
            check(e.id() + " has one that is free", e.answers.getLast().sure(What.MONEY) >= 0 && e.answers.getLast().sure(What.FOOD) >= 0);
            Answer quiet = e.settled(), middle = e.answers.get(1);
            check(e.id() + " costs no standing, name or money when nobody answers", quiet.deed().isEmpty() && quiet.sure(What.STANDING) == 0 && quiet.sure(What.MONEY) == 0);
            check(e.id() + " hurts nobody more likely then than by the middle answer", quiet.luck().stream().noneMatch(x -> x.what() != What.MORALE) || quiet.chance() <= middle.chance());
            check(e.id() + " has no two that do the same", e.answers.stream().map(a -> List.of(a.sure(), a.chance(), a.luck(), a.deed())).distinct().count() == 3);
            for (Answer a : e.answers) check(e.id() + "." + a.id() + " is lucky or not", a.luck().isEmpty() == (a.chance() == 0) && a.chance() < 100);
        }
        words();

        MarchLog asked = MarchLog.NONE.asked(MarchEvent.DEBT, 10, 0, Optional.of(new UUID(1, 2)));
        check("one thing at a time", MarchEvent.of(new Facts(20, 5, 1, false, 80, 300, false, Near.NONE, false), asked, 40).isEmpty());
        check("they wait a day", !asked.late(10) && !asked.late(11) && asked.late(12));
        MarchLog done = asked.answered();
        check("then there is quiet", !done.late(50) && !done.may(MarchEvent.HURT, 11) && done.may(MarchEvent.HURT, 12) && done.city().isEmpty());
        check("and the same comes up much later", !done.may(MarchEvent.DEBT, 21) && done.may(MarchEvent.DEBT, 22));
        check("a town whose days are fewer isn't kept waiting", MarchLog.NONE.asked(MarchEvent.DEBT, 500, 2, Optional.empty()).answered().may(MarchEvent.DEBT, 3)
                && MarchLog.NONE.asked(MarchEvent.DEBT, 500, 2, Optional.empty()).late(3));

        Claimant home = new Claimant(Claimant.SETTLEMENT, new UUID(9, 3));
        UUID kin = new UUID(9, 2);
        Roster r = Roster.NONE.with(Squad.levies(new UUID(9, 1), 10, kin, home)).with(Squad.trained(new UUID(9, 4), Squad.Rank.VETERAN, Optional.empty(), 4, kin, home));
        check("a share is one at least, and never more than there are", MarchEvent.share(4, 14) == 1 && MarchEvent.share(50, 5) == 3 && MarchEvent.share(100, 5) == 5 && MarchEvent.share(50, 0) == 0);
        check("some are hurt, one stack after the other", MarchEvent.hurt(r, 0, 3, 1).fit(0) == 11 && MarchEvent.hurt(r, 0, 12, 1).fit(0) == 2 && MarchEvent.hurt(r, 0, 3, 1).size() == 14);
        check("but never all", MarchEvent.hurt(r, 0, 50, 0).fit(0) == 1);
        Map<Squad.Rank, Integer> best = ranks(MarchEvent.goes(r, 0, true)), least = ranks(MarchEvent.goes(r, 0, false));
        check("the best goes, or the least", best.get(Squad.Rank.VETERAN) == 3 && best.get(Squad.Rank.LEVY) == 10 && least.get(Squad.Rank.VETERAN) == 4 && least.get(Squad.Rank.LEVY) == 9);
        Roster one = Roster.NONE.with(Squad.levies(new UUID(9, 5), 1, kin, home));
        check("the last one stays", MarchEvent.goes(one, 0, true).size() == 1);
        check("drill teaches", MarchEvent.drilled(r, 0, 5).stacks().stream().allMatch(s -> s.xp() > 0));
    }

    private static Map<Squad.Rank, Integer> ranks(Roster r) {
        return r.stacks().stream().collect(java.util.stream.Collectors.toMap(Squad::rank, Squad::size));
    }

    /** Everything that is said has its words. */
    private static void words() {
        try {
            var lang = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"))).getAsJsonObject();
            String at = "primordia.msg.civ.march.";
            for (MarchEvent e : MarchEvent.values()) {
                check(e.id() + " has words", lang.has(at + e.id() + ".title") && lang.has(at + e.id() + ".said"));
                for (Answer a : e.answers) {
                    String k = at + e.id() + "." + a.id();
                    check(k + " has words", lang.has(k) && (a.luck().isEmpty() ? lang.has(k + ".after") : lang.has(k + ".after.luck") && lang.has(k + ".after.plain")));
                    a.sure().forEach(x -> check(x.what() + " has words", lang.has(at + "does." + x.what().name().toLowerCase(java.util.Locale.ROOT) + (x.n() < 0 ? ".less" : ""))));
                    a.luck().forEach(x -> check(x.what() + " has words", lang.has(at + "does." + x.what().name().toLowerCase(java.util.Locale.ROOT) + (x.n() < 0 ? ".less" : ""))));
                }
            }
        } catch (java.io.IOException e) {
            check("the words can be read: " + e, false);
        }
    }
}
