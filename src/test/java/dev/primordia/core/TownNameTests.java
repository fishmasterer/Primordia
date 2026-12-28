package dev.primordia.core;

import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TownName.Deed;
import dev.primordia.core.civ.rival.TownName.Side;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.civ.rival.Voice.Temper;
import java.util.List;
import java.util.Map;

/** What a town is known for by its deeds ({@link TownName}): part of {@code ./gradlew civTests}. */
final class TownNameTests {
    private TownNameTests() {}

    private static void check(String name, boolean ok) {
        CivTests.check("a town's name: " + name, ok);
    }

    private static TownName at(Side s, int points) {
        return new TownName(Map.of(s, points), Map.of());
    }

    static void run() {
        check("nobody speaks of a new town", TownName.NONE.known().isEmpty() && TownName.NONE.level(Side.MERCY) == 0);
        check("it is spoken of from 25 and everybody has heard from 60, both ways", at(Side.FAITH, 24).level(Side.FAITH) == 0 && at(Side.FAITH, 25).level(Side.FAITH) == 1
                && at(Side.FAITH, 60).level(Side.FAITH) == 2 && at(Side.FAITH, -25).level(Side.FAITH) == -1 && at(Side.FAITH, -60).level(Side.FAITH) == -2);
        for (Side s : Side.values()) {
            boolean good = false, bad = false;
            for (Deed d : Deed.values()) if (d.side == s) {
                good |= d.by > 0;
                bad |= d.by < 0;
            }
            check(s.id() + " can be won and lost", good && bad);
        }
        check("one broken treaty is heard of", TownName.NONE.did(Deed.BROKE_TREATY, 3).level(Side.FAITH) == -1);

        TownName kept = TownName.NONE.did(Deed.KEPT_WORD, 5);
        check("a small deed counts once a day", kept.did(Deed.KEPT_WORD, 5).equals(kept) && kept.did(Deed.KEPT_WORD, 6).points(Side.FAITH) == 2 * Deed.KEPT_WORD.by);
        check("a great one every time", TownName.NONE.did(Deed.RAIDED_TRIBE, 5).did(Deed.RAIDED_TRIBE, 5).points(Side.MERCY) == 2 * Deed.RAIDED_TRIBE.by);
        TownName n = TownName.NONE;
        for (int day = 0; day < 100; day++) n = n.did(Deed.KEPT_WORD, day);
        check("it ends at 100", n.points(Side.FAITH) == TownName.MOST);
        check("two treaties broken undo most of the best name", n.did(Deed.BROKE_TREATY, 100).did(Deed.BROKE_TREATY, 100).level(Side.FAITH) == 1);

        TownName mixed = new TownName(Map.of(Side.MERCY, 30, Side.FAITH, -70, Side.GIVING, 5), Map.of());
        check("the strongest is named first, and what nobody speaks of is left out: " + mixed.known(), mixed.known().equals(List.of("faith.worst", "mercy.good")));
        Voice v = new Voice(Voice.Role.KEEPER, List.of(Temper.GENTLE, Temper.LOYAL), 0), sly = new Voice(Voice.Role.KEEPER, List.of(Temper.SLY, Temper.GENEROUS), 0);
        check("a voice goes by its two tempers", mixed.moves(v) == TownName.VOICE - 2 * TownName.VOICE && mixed.moves(sly) == 2 * TownName.VOICE);
        check("and speaks of what it feels most about", mixed.remarks(v).orElseThrow() == Temper.LOYAL && mixed.remarks(sly).orElseThrow() == Temper.SLY && TownName.NONE.remarks(v).isEmpty());
        check("a ruler goes by one side", mixed.moves(RivalTrait.MERCHANT) == -2 * TownName.RULER && mixed.moves(RivalTrait.DEVOUT) == TownName.RULER && mixed.moves(RivalTrait.MARTIAL) == 0);
        check("and a hermit by none", at(Side.MERCY, 100).moves(RivalTrait.HERMIT) == 0);
        java.util.Set<Side> cared = new java.util.HashSet<>();
        for (RivalTrait t : RivalTrait.values()) Side.of(t).ifPresent(cared::add);
        check("every side matters to some ruler", cared.size() == Side.values().length);
    }
}
