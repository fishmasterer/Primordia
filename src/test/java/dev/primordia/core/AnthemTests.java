package dev.primordia.core;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static dev.primordia.core.CivTests.check;

/** A town's anthem ({@link Anthem}) and the stage's difficulty ({@link CivDifficulty}). Run by {@link CivTests}. */
final class AnthemTests {
    private AnthemTests() {}

    static void run() {
        lines();
        cities();
        playedIn();
        difficulty();
    }

    private static Anthem with(int notes) {
        List<Integer> steps = new ArrayList<>();
        for (int i = 0; i < Math.max(Anthem.STEPS, notes); i++) steps.add(i < notes ? i : Anthem.REST);
        return new Anthem(steps, Anthem.Tempo.QUICK, Anthem.Voice.IRON_XYLOPHONE, Anthem.Drums.MARCH, Anthem.Bed.CROWD);
    }

    private static void lines() {
        for (int n : new int[]{8, 16}) check("a tune of " + n + " notes reads back", Anthem.decode(with(n).encode()).filter(with(n)::equals).isPresent());
        check("7 notes are too few, and 17 too many", Anthem.decode(with(7).encode()).isEmpty() && Anthem.draft(with(7).encode()).isPresent()
                && !with(17).valid() && Anthem.decode(with(17).encode()).isEmpty());
        boolean refused = true;
        for (String bad : new String[]{null, "", "abc", "zbcdefghabcdefgh|quick|harp|march|wind", "abcdefghabcdefgh|quick|kazoo|march|wind", "abcdefghabcdefgh|quick|harp|march|wind|more"})
            refused &= Anthem.draft(bad).isEmpty();
        check("a line that is no tune is refused", refused);
        for (Anthem.Voice v : Anthem.Voice.values())
            check("the longest line fits what is sent: " + v, new Anthem(with(16).steps(), Anthem.Tempo.STEADY, v, Anthem.Drums.MARCH, Anthem.Bed.WATER).encode().length() <= 64);
        check("a note block's middle note is its own pitch", Anthem.pitch(12) == 1 && Anthem.pitch(24) == 2 && Anthem.pitch(0) == 0.5f);
        var hits = with(8).hits();
        check("the sounds are in order, with the drums the second time", hits.stream().map(Anthem.Hit::tick).sorted().toList().equals(hits.stream().map(Anthem.Hit::tick).toList())
                && hits.stream().filter(h -> h.sound().contains("basedrum")).allMatch(h -> h.tick() >= Anthem.STEPS * Anthem.Tempo.QUICK.ticks)
                && hits.stream().filter(h -> h.sound().contains("iron_xylophone")).count() == 8 * Anthem.TIMES);
        check("the horn is the first four notes", with(8).horn().size() == Anthem.HORN && with(8).horn().get(3).pitch() == Anthem.pitch(3));
        check("a whole anthem is over before the next may start", with(16).hits().get(with(16).hits().size() - 1).tick() < Anthem.GAP);
    }

    private static void cities() {
        boolean same = true, whole = true;
        var seen = new HashSet<String>();
        for (RivalTrait t : RivalTrait.values()) for (long seed = 0; seed < 200; seed++) {
            Anthem a = Anthem.ofCity(seed, t);
            same &= a.equals(Anthem.ofCity(seed, t));
            whole &= a.valid();
            seen.add(a.encode());
        }
        check("a city's tune is always the same, and a tune", same && whole);
        check("cities hardly ever share one: " + seen.size(), seen.size() > 950);
        boolean apart = true;
        for (long seed = 0; seed < 50; seed++) {
            Anthem war = Anthem.ofCity(seed, RivalTrait.MARTIAL), trade = Anthem.ofCity(seed, RivalTrait.MERCHANT);
            apart &= war.tempo().ticks > trade.tempo().ticks && mean(war) < mean(trade);
        }
        check("a warlike city's is lower and slower than a merchant one's", apart);
    }

    private static double mean(Anthem a) {
        return a.steps().stream().filter(n -> n != Anthem.REST).mapToInt(n -> n).average().orElseThrow();
    }

    private static List<Anthem.Strike> strikes(int n, int gap) {
        List<Anthem.Strike> out = new ArrayList<>();
        long at = 1000;
        for (int i = 0; i < n; i++) {
            out.add(new Anthem.Strike(i, at));
            at += gap + i % 2; // nobody plays quite in time
        }
        return out;
    }

    private static void playedIn() {
        Anthem blank = Anthem.blank();
        check("too few notes, or too many, are no tune", Anthem.played(strikes(7, 10), Anthem.Voice.HARP, blank).isEmpty() && Anthem.played(strikes(17, 10), Anthem.Voice.HARP, blank).isEmpty());
        Anthem quick = Anthem.played(strikes(8, 5), Anthem.Voice.BELL, blank).orElseThrow(), slow = Anthem.played(strikes(16, 20), Anthem.Voice.BELL, blank).orElseThrow();
        check("it keeps the notes in order, one to a step, and the speed", quick.steps().subList(0, 8).equals(List.of(0, 1, 2, 3, 4, 5, 6, 7))
                && quick.tempo() == Anthem.Tempo.QUICK && slow.tempo() == Anthem.Tempo.SLOW && slow.notes() == 16 && quick.voice() == Anthem.Voice.BELL && quick.drums() == blank.drums());
        List<Anthem.Strike> held = new ArrayList<>(strikes(8, 10));
        for (int i = 4; i < 8; i++) held.set(i, new Anthem.Strike(i, held.get(i).tick() + 20));
        Anthem rests = Anthem.played(held, Anthem.Voice.HARP, blank).orElseThrow();
        check("a longer wait is rests: " + rests.encode(), rests.steps().subList(3, 7).equals(List.of(3, Anthem.REST, Anthem.REST, 4)));
        held.replaceAll(s -> new Anthem.Strike(s.note(), s.tick() + s.note() * 400L * (s.note() % 2)));
        check("however long the waits, it fits the sheet", Anthem.played(sorted(held), Anthem.Voice.HARP, blank).filter(a -> a.notes() == 8).isPresent());
    }

    private static List<Anthem.Strike> sorted(List<Anthem.Strike> l) {
        return l.stream().sorted(java.util.Comparator.comparingLong(Anthem.Strike::tick)).toList();
    }

    private static void difficulty() {
        check("the shares are Spore's", CivDifficulty.EASY.share() == 1 && CivDifficulty.NORMAL.share() == 0.75 && CivDifficulty.HARD.share() == 0.5);
        check("they scale what is paid and what comes back", CivDifficulty.NORMAL.pays(2000) == 1500 && CivDifficulty.HARD.pays(1) == 1 && CivDifficulty.HARD.pays(0) == 0
                && CivDifficulty.NORMAL.back(8) == 6 && CivDifficulty.HARD.back(1) == 0 && CivDifficulty.EASY.back(7) == 7);
        var s = CivDifficulty.Setting.WORLD;
        check("the world's own difficulty is followed unless the server says", s.in(0) == CivDifficulty.EASY && s.in(1) == CivDifficulty.EASY && s.in(2) == CivDifficulty.NORMAL
                && s.in(3) == CivDifficulty.HARD && CivDifficulty.Setting.HARD.in(0) == CivDifficulty.HARD);
        List<String> problems = new ArrayList<>();
        CivDifficulty.use(Map.of("hard", 0.25, "easy", 3.0, "brutal", 0.1), problems);
        check("a pack may change them, but never past the whole", CivDifficulty.HARD.share() == 0.25 && CivDifficulty.EASY.share() == 1 && CivDifficulty.NORMAL.share() == 0.75 && problems.size() == 1);
        CivDifficulty.use(Map.of(), problems);
    }
}
