package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.WoundTuning;

import java.util.Comparator;
import java.util.function.DoubleSupplier;

/**
 * What a lord's party does at a stop (docs/roaming-parties.md, "A stop"): it sells what it took, buys food, has its hurt seen to and hires. Money is
 * before the money scale. Pure; every number is ours, and none is playtested.
 */
public final class StopRules {
    private StopRules() {}

    /** Bands of recruits hired at one stop in a city, and at a tribe's camp. A band is {@link dev.primordia.core.civ.war.Offers#BAND} troops. */
    public static final int CITY_BANDS = 5, TRIBE_BANDS = 1;
    /** What troops at a tribe's camp count for beside those in a city: it has fewer. */
    public static final double CAMP = 0.5;
    /** How many troops a crate of food feeds for a dawn. */
    public static final int CRATE = 100;
    /** An army doesn't buy a food below this share of what the city is used to having of it. */
    public static final double FLOOR = 0.5;
    /** What a lord sets out with: so much, and more for each troop. */
    public static final int PURSE = 200, PURSE_EACH = 10;
    /** What a lord's city brings them each dawn, for each of its levels. */
    public static final int INCOME = 100;
    /** A city that doesn't have so many days of food for its own people sells none to an army that isn't at home there. */
    public static final int KEEPS = 5;
    /** Days a stop in a city or castle takes off a wound, and days one lasts. */
    public static final int EASES = 1, HURT = 2;
    /** The share of the beaten side's hurt whom the winner catches. */
    public static final double CAUGHT = 0.5;
    /** The share of a keeper's purse that a party leaves for others. */
    public static final double LEAVES = 0.5;

    public static double purse(int troops) {
        return PURSE + (double) PURSE_EACH * Math.max(0, troops);
    }

    /** Crates that feed so many troops for so many dawns. */
    public static int crates(int troops, int dawns) {
        return troops <= 0 || dawns <= 0 ? 0 : (int) Math.ceil((double) troops * dawns / CRATE);
    }

    /** Dawns so many crates feed them. */
    public static int dawns(int crates, int troops) {
        return troops <= 0 ? 0 : crates * CRATE / troops;
    }

    /** What a stop is worth to a party that has something to sell or many hurt, beside food ({@link RoamRules#supply}). */
    public static double worth(boolean laden, double hurt, double far) {
        return ((laden ? 2 : 0) + (hurt >= 0.25 ? 3 : 0)) * RoamRules.near(far);
    }

    /** Whether one who has come to a city anyway goes in. */
    public static boolean goesIn(boolean laden, boolean hurt, int food, boolean hires) {
        return laden || hurt || hires || food <= RoamRules.FED;
    }

    /** Every wound is a day nearer to its end. */
    public static Roster eased(Roster r, long today) {
        return r.each(s -> s.withHurt(s.stillHurt(today).stream().map(back -> back - EASES).filter(back -> back > today).toList()));
    }

    /**
     * So many of those who can fight fall where nobody sees it, the least trained first: some dead, the others hurt. One always stays standing.
     *
     * @param luck 0 to 1, asked once for each
     */
    public static Roster fall(Roster roster, int n, long today, DoubleSupplier luck) {
        Roster r = roster;
        for (int i = 0; i < n && r.fit(today) > 1; i++) {
            Squad s = r.stacks().stream().filter(x -> x.fit(today) > 0).min(Comparator.comparing(Squad::rank).thenComparing(Squad::id)).orElseThrow();
            r = r.fell(s.id(), luck.getAsDouble() < WoundTuning.now().diesUnseen(s.rank().tier(), false), today, today + HURT);
        }
        return new Roster(r.stacks().stream().filter(s -> s.size() > 0).toList());
    }

    /** What is left of a beaten side, and who was caught. */
    public record Caught(Roster left, Roster captives) {}

    /** The winner takes a share of the beaten side's hurt along, the best first, as far as {@code troops} can guard more than the {@code held} they have. */
    public static Caught caught(Roster beaten, int troops, int held, long today) {
        Roster left = beaten, taken = Roster.NONE;
        int room = Math.min(CaptiveRules.party(troops) - held, (int) ((beaten.size() - beaten.fit(today)) * CAUGHT));
        for (Squad s : beaten.stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed().thenComparing(Squad::id)).toList()) {
            int n = Math.min(room, s.size() - s.fit(today));
            if (n <= 0) continue;
            left = left.captured(s.id(), n, today);
            taken = taken.with(CaptiveRules.captive(s.withHurt(java.util.List.of()).withSize(n)));
            room -= n;
        }
        return new Caught(new Roster(left.stacks().stream().filter(s -> s.size() > 0).toList()), taken);
    }
}
