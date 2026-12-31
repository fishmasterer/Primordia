package dev.primordia.core.voyage.fight;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Named Corsair flagships, for a town that has lit the Kiln: an empire puts a price on one, and it waits at its star with a gunship beside it until
 * somebody of the town comes. Nothing in the fight is new. A town has one bounty open at a time, and the next is offered a dawn after. Pure.
 */
public final class Bounties {
    private Bounties() {}

    /** What an empire pays for one: a bit over half of what a grown home earns in a dawn, for a fight of about five minutes. A first value. */
    public static final int PAY = 8_000;
    public static final int STANDING = 8;
    /** The party: the gunship covers the flagship, so it falls first. */
    public static final List<ShipKind> PARTY = List.of(ShipKind.FLAGSHIP, ShipKind.GUNSHIP);
    /** Of the stars it could be at, one of so many nearest the empire that asks. */
    public static final int NEAREST = 12;

    private static final List<String> FIRST = List.of("Red", "Old", "Quiet", "Iron", "Mother", "Lucky", "Pale", "Hollow", "Salt", "Laughing");
    private static final List<String> LAST = List.of("Marrow", "Vash", "Teeth", "Orsk", "Cinder", "Wick", "Dray", "Nettle", "Harrow", "Moll");

    /** The captain who flies the flagship at this star, and gives it its name. */
    public static String captain(int star, long seed) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + star);
        r.nextInt();
        return FIRST.get(r.nextInt(FIRST.size())) + " " + LAST.get(r.nextInt(LAST.size()));
    }

    /** Which of so many stars an empire's next bounty is at. */
    public static int pick(int stars, long day, int town, int empire) {
        return new SplittableRandom(day * 31 + town * 0x9E3779B97F4A7C15L + empire).nextInt(Math.min(NEAREST, stars));
    }
}
