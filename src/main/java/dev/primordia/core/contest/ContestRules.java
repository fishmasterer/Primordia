package dev.primordia.core.contest;

import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;
import java.util.Set;
import java.util.UUID;

/** What every championship shares (docs/championships.md): how strong the fighters are and when one yields. And the old ones at a tribe's Totem, which nobody announces any more. */
public final class ContestRules {
    private ContestRules() {}

    /** Blocks from the Totem a chief may be to enter, and from the ring's middle before they have left it. */
    public static final int RING = 12, LEFT = 24;
    /** Ticks before the first bout and between two, and what a bout lasts before it is settled on points. */
    public static final int PAUSE = 100, BOUT = 90 * 20;
    /** A rival who has been out of reach this many ticks, below a pillar or behind a runner, is put back beside the player. */
    public static final int APART = 200;
    /** A fighter who would be left with this share of their health yields instead, and nobody dies. */
    public static final double YIELD = .3;

    // ---- the fighters -------------------------------------------------------------------------------------------

    public static final int GRADES = 6;

    /**
     * What a fighter of a grade has whatever their body, so that a tribe among giants meets no harder contest than one among mice. For a body
     * with 24 health: the first falls to bare hands, the third is an even fight for them, and the fourth takes iron or a good dodge.
     * The two best are lords, who only fight in cities.
     */
    public record Strength(double health, double attack, double armour) {}

    private static final Strength[] STRENGTH = {new Strength(50, 2.5, 0), new Strength(70, 3, 2), new Strength(95, 3.5, 4), new Strength(120, 4, 6), new Strength(150, 5, 8), new Strength(185, 6, 10)};
    /** Seven who come to a tribe: the first place is a beginner's, and the two best stand on the other side of the draw. */
    private static final int[] NEAR = {1, 2, 2}, FAR = {1, 3, 3, 4};

    public static Strength strength(int grade) { return STRENGTH[Math.max(1, Math.min(GRADES, grade)) - 1]; }

    public static double might(int grade) { return Math.sqrt(strength(grade).health * strength(grade).attack); }

    /** A blow that leaves this much or less ends the bout. */
    public static boolean yields(double health, double blow, double max) { return health - blow <= max * YIELD; }

    /** When time is up the player wins with the greater share of health left, if the rival has also lost half of theirs: one blow and a long run win nothing. */
    public static boolean onPoints(double yours, double theirs) { return yours > theirs && theirs <= .5; }

    /** Someone who could come: their tribe, and their species. */
    public record Guest(String from, UUID species, String speciesName) {}

    /** Seven fighters from these tribes, who take turns to send one. */
    public static List<Fighter> draw(List<Guest> guests, long seed) {
        if (guests.isEmpty()) return List.of();
        SplittableRandom random = new SplittableRandom(~seed);
        List<Guest> order = new ArrayList<>(guests);
        Collections.shuffle(order, random);
        List<Integer> far = new ArrayList<>();
        for (int g : FAR) far.add(g);
        Collections.shuffle(far, random);
        List<Fighter> out = new ArrayList<>();
        List<String> taken = new ArrayList<>();
        for (int i = 0; i < NEAR.length + FAR.length; i++) {
            Guest g = order.get(i % order.size());
            String name = dev.primordia.core.species.GivenNames.pick(g.speciesName, random.nextLong(), taken);
            taken.add(name);
            out.add(new Fighter(name, g.from, g.species, i < NEAR.length ? NEAR[i] : far.get(i - NEAR.length)));
        }
        return out;
    }

    // ---- the prize ----------------------------------------------------------------------------------------------

    /** One contest in this many has a weapon of tier I for its prize, a fine one. */
    private static final int LESSER = 4;

    /** A tribe's championship: a weapon of tier II, now and then of tier I, that teaches its winner something if any can, and that they can mostly wear. */
    public static Contest tribe(List<Guest> guests, Set<Piece.Family> fits, Set<Piece> known, long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        boolean lesser = random.nextInt(LESSER) == 0;
        Design d = CarvingRules.prize(fits, lesser ? 1 : CarvingRules.TRIBE_TIER, known, random);
        Quality q = CarvingRules.prizeQuality(d, random), least = lesser ? Quality.FINE : Quality.PLAIN;
        return new Contest(d, q.compareTo(least) < 0 ? least : q, draw(guests, seed), seed);
    }
}
