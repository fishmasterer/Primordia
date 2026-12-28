package dev.primordia.core;

import dev.primordia.core.civ.rival.Pacts;
import dev.primordia.core.civ.rival.Pacts.Alliance;
import dev.primordia.core.civ.rival.Pacts.Answer;
import dev.primordia.core.civ.rival.Pacts.Call;
import dev.primordia.core.civ.rival.Pacts.Side;
import dev.primordia.core.civ.rival.Pacts.State;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** Alliances between rival civilizations ({@link Pacts}, docs/alliances.md). */
final class PactTests {
    private PactTests() {}

    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3), D = new UUID(0, 4);

    private static void check(String name, boolean ok) {
        CivTests.check("pacts: " + name, ok);
    }

    /** Everybody next to everybody, thinking nothing of each other. */
    private static class Plain implements Pacts.World {
        @Override public double border(UUID us, UUID them) { return 0.5; }
        @Override public double opinion(UUID us, UUID them) { return 0; }
        @Override public boolean war(UUID a, UUID b) { return false; }
        @Override public boolean trade(UUID a, UUID b) { return false; }
    }

    static void run() {
        Side large = new Side(A, 3), b = new Side(B, 2), c = new Side(C, 2);
        List<Side> three = List.of(large, b, c);
        Plain w = new Plain();
        check("half the border and half as strong again is a threat", Pacts.threat(0.5, 2, 3) >= Pacts.FEARS && Pacts.threat(0.5, 2, 2) < Pacts.FEARS && Pacts.threat(0, 1, 9) == 0);
        check("the small fear the large, who fears nobody", Pacts.feared(b, three, w::border).orElseThrow().by().equals(A) && Pacts.feared(large, three, w::border).isEmpty());
        check("so the two small ones are worth an alliance to each other, and the large one to nobody", Pacts.worth(b, c, three, w) >= Pacts.ENOUGH && Pacts.worth(b, large, three, w) < 0);
        check("not if they can't stand each other", Pacts.worth(b, c, three, new Plain() {
            @Override public double opinion(UUID us, UUID them) { return us.equals(B) ? -100 : 0; }
        }) < Pacts.ENOUGH);
        check("trade and an enemy of both bring them closer", Pacts.worth(b, c, three, new Plain() {
            @Override public boolean trade(UUID x, UUID y) { return true; }
            @Override public boolean war(UUID x, UUID y) { return x.equals(A) || y.equals(A); }
        }) > Pacts.worth(b, c, three, w));

        check("nobody looks for an ally in the first days", Pacts.dawn(State.NONE, three, w, Pacts.QUIET - 1, () -> 0).events().isEmpty());
        Pacts.Dawn d = Pacts.dawn(State.NONE, List.of(b, c, large), w, Pacts.QUIET, () -> 0.29);
        check("then the two small ones find each other", d.state().allies(B, C) && d.state().ally(A).isEmpty() && d.events().equals(List.of(new Pacts.Event(true, B, C))));
        State two = d.state();
        check("it goes on while they still need it", Pacts.dawn(two, three, w, Pacts.QUIET + Pacts.LASTS, () -> 1).state().allies(B, C) && Pacts.dawn(two, three, w, Pacts.QUIET + Pacts.LASTS, () -> 1).events().isEmpty());
        List<Side> even = List.of(new Side(A, 2), b, c);
        d = Pacts.dawn(two, even, w, Pacts.QUIET + Pacts.LASTS, () -> 1);
        check("and ends when there is nobody left to fear", d.state().alliances().isEmpty() && d.events().equals(List.of(new Pacts.Event(false, B, C))));
        check("but not before its time", Pacts.dawn(two, even, w, Pacts.QUIET + Pacts.LASTS - 1, () -> 1).state().allies(B, C));

        for (int seed = 0; seed < 200; seed++) {
            Random r = new Random(seed);
            State s = State.NONE;
            List<Side> four = List.of(large, b, c, new Side(D, 1));
            for (int day = 0; day < 60; day++) s = Pacts.dawn(s, four, w, day, r::nextDouble).state();
            State end = s;
            if (List.of(A, B, C, D).stream().anyMatch(x -> end.alliances().stream().filter(p -> p.has(x)).count() > 1)) check("nobody ever has two allies", false);
        }

        check("an ally comes", Pacts.called(2, 2, 3, false) == Answer.COMES && Pacts.called(1, 1, 4, false) == Answer.COMES);
        check("but not into a war nobody could win, nor out of one of their own", Pacts.called(1, 1, 4.1, false) == Answer.AFRAID && Pacts.called(2, 2, 3, true) == Answer.EXCUSED);

        State called = two.with(new Call(C, B, A));
        check("a call is kept once", called.with(new Call(C, B, A)).calls().size() == 1);
        check("the peace of the one they came for is theirs", called.after(A, B).equals(List.of(new Call(C, B, A))) && called.after(B, A).size() == 1 && called.after(A, C).isEmpty());
        Side town = new Side(A, 3, false);
        d = Pacts.dawn(State.NONE, List.of(town, b, c), w, Pacts.QUIET, () -> 0);
        check("two may ally for fear of players, who are nobody's ally themselves", d.state().allies(B, C) && d.state().ally(A).isEmpty());
        check("and not with them", Pacts.dawn(State.NONE, List.of(town, b, new Side(D, 9)), w, Pacts.QUIET, () -> 0).events().isEmpty());
        check("a call is idle once its cause is gone", called.idle((x, y) -> true).isEmpty() && called.idle((x, y) -> !x.equals(B)).equals(called.calls()));
        check("a war that is over needs no call", called.still((x, y) -> true).equals(called) && called.still((x, y) -> false).calls().isEmpty() && called.still((x, y) -> false).allies(B, C));
        check("a side that is no more is nobody's ally", called.only(Set.of(A, B)).equals(State.NONE) && called.only(Set.of(A, B, C)).equals(called));
        check("a side that goes by another id keeps its ally", called.renamed(x -> x.equals(C) ? D : x).allies(B, D) && called.renamed(x -> x.equals(C) ? D : x).calls().equals(List.of(new Call(D, B, A))));
        check("nobody goes for their ally, and gladly for their ally's enemy", Pacts.gain(two, B, C, (x, y) -> false) == 0 && Pacts.gain(two, B, A, (x, y) -> x.equals(C)) == Pacts.WAR_GAIN
                && Pacts.gain(two, B, A, (x, y) -> false) == 1 && Pacts.gain(two, A, B, (x, y) -> true) == 1);
        check("alone, one has no ally", two.without(B, C).ally(B).equals(Optional.empty()) && new Alliance(B, C, 9).other(B).equals(C));
    }
}
