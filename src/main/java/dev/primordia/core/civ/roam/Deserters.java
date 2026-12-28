package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.util.Ids;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * Troops of a beaten lord who ran and don't go back (docs/deserters.md). As in Bannerlord, a big battle leaves armed bands behind: they are
 * real troops, better than most robbers, and prey on a road near by until somebody beats them or they have had enough. Pure.
 */
public final class Deserters {
    private Deserters() {}

    /** With fewer than this lost nobody has run. Bannerlord's number, and so is the chance that some have. */
    public static final int LOST = 15;
    public static final double CHANCE = 0.9;
    /** Bands after one battle at most, and after one where lords stood together on both sides. */
    public static final int MOST = 2, ARMIES = 3;
    /** How many are in a band. Of those who were lost at most half have run: the others fell. */
    public static final int LEAST = 6, FULL = 12;
    /** The same before a conquest, and the most such a band is worth: 8 Levies of a young town are worth 4.8, and must not meet a band that would go for every one of them. */
    public static final int FULL_EARLY = 8;
    public static final double WORTH_EARLY = 8;
    /** Ticks they rob a road before they go home. */
    public static final int STAYS = 3 * 24000;
    /** Bands of them in a world: on the full map of a conquest one for every {@link #SHARE} bands of robbers it may have, and one before that. */
    public static final int SHARE = 4;
    /** They go no further from the battle than this many times the usual gap between cities. */
    public static final double GAPS = 1.5;

    /** The most of their bands on the roads of a world. */
    public static int room(RoamRules.Limits most) {
        return Math.max(1, most.bands() / SHARE);
    }

    /** Whether a world is one of small armies still, before its conquest. */
    public static boolean early(RoamRules.Limits most) {
        return most.bands() <= RoamRules.BANDS;
    }

    /** A band as it may be in an early world: the best trained of it have gone their own way until it is worth no more than {@link #WORTH_EARLY}. */
    public static Roster early(Roster band) {
        Roster r = band;
        while (r.strength(0) > WORTH_EARLY) {
            Squad best = r.stacks().stream().max(Comparator.comparing(Squad::rank).thenComparing(Squad::id)).orElseThrow();
            r = r.change(best.id(), s -> s.withSize(s.size() - 1));
        }
        return r;
    }

    /**
     * How many there are in each band that comes out of a battle.
     *
     * @param lost   the troops the beaten lords have lost in it
     * @param armies whether lords stood together on both sides
     * @param room   how many more bands there may be
     * @param full   the most in one
     */
    public static List<Integer> bands(int lost, boolean armies, int room, int full) {
        int n = Math.min(Math.min(armies ? ARMIES : MOST, room), lost / LOST);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(Math.max(LEAST, Math.min(full, lost / n / 2)));
        return out;
    }

    /** The troops who are in one roster and no more in what is left of it. */
    public static List<Squad> gone(Roster before, Roster after) {
        List<Squad> out = new ArrayList<>();
        for (Squad s : before.stacks()) {
            int n = s.size() - after.stack(s.id()).map(Squad::size).orElse(0);
            if (n > 0) out.add(s.withHurt(List.of()).withXp(0).withSize(n));
        }
        return out;
    }

    /** So many of them, picked by chance, as a band of its own: each still the troop they were. {@code luck} gives a number under the one it is asked with. */
    public static Roster band(List<Squad> of, int n, IntUnaryOperator luck) {
        List<Squad> from = new ArrayList<>();
        for (Squad s : of) for (int i = 0; i < s.size(); i++) from.add(s);
        Roster r = Roster.NONE;
        for (int i = 0; i < n && !from.isEmpty(); i++) {
            Squad s = from.remove(luck.applyAsInt(from.size()));
            r = r.with(new Squad(Ids.next(), s.rank(), s.troop(), 1, List.of(), s.species(), s.home(), 0, 0));
        }
        return r;
    }
}
