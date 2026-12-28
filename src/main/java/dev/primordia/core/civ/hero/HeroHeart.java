package dev.primordia.core.civ.hero;

import dev.primordia.core.civ.rival.TownName.Deed;
import dev.primordia.core.civ.rival.TownName.Side;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * What a hero makes of what their player's town does (docs/hero-hearts.md). Each cares for one thing. A deed against it upsets them and they say
 * so; at {@link #LAST} they give a last warning, and the next one after that is too much: whoever was hired leaves at dawn, and one's own kin and
 * friends stay but help with nothing until it is made up. Feelings settle by one a day. None of the numbers is playtested. Immutable.
 *
 * @param temper what they care for, or null for one from before heroes had a heart, until {@link Hero} gives them theirs
 * @param feels  how they feel about following their player, -{@link #MOST} to {@link #MOST}
 * @param says   what they speak up about and wait for an answer to
 * @param spoke  the day they last spoke up
 * @param until  the day until which a promise to them holds
 * @param doubts the day until which they believe no other, for one was broken
 * @param warned the day their player heard their last warning, or {@link #NEVER}
 * @param leaves whether they go at the next dawn
 * @param heard  whether their player has heard all this
 */
public record HeroHeart(Temper temper, int feels, Optional<Deed> says, long spoke, long until, long doubts, long warned, boolean leaves, boolean heard) {
    public static final long NEVER = -1;
    public static final HeroHeart NONE = new HeroHeart(null, 0, Optional.empty(), NEVER, NEVER, NEVER, NEVER, false, true);

    public static final int MOST = 100;
    /** From here on they are proud to follow, below the second they are unhappy, and at the last it is nearly over. */
    public static final int PROUD = 50, UPSET = -15, LAST = -50;
    /** A deed weighs this many times what it does in what people say of the town, and as much again if they were promised it wouldn't happen. */
    public static final int WEIGHT = 2;
    /** What a promise is worth at once, and the days it holds, and for how long nobody believes another after it was broken. */
    public static final int PROMISE = 10, HOLDS = 14;
    /** Days between two times they speak up, and until they give up waiting for an answer. */
    public static final int QUIET = 4, WAITS = 7;
    /** How much faster one who is proud learns. */
    public static final double KEEN = 0.25;

    /** What somebody cares for. Saved by {@link #id}. */
    public enum Temper {
        KIND(Side.MERCY, 1), HONEST(Side.FAITH, 1), GENEROUS(Side.GIVING, 1), BRAVE(Side.COURAGE, 1), FIERCE(Side.MERCY, -1);

        public final Side side;
        final int way;

        Temper(Side side, int way) {
            this.side = side;
            this.way = way;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Temper> byId(String id) {
            for (Temper t : values()) if (t.id().equals(id)) return Optional.of(t);
            return Optional.empty();
        }

        /** Somebody's own, the same each time it is asked. */
        public static Temper of(long seed) {
            long x = (seed ^ seed >>> 31) * 0x9E3779B97F4A7C15L;
            return values()[(int) Math.floorMod(x >>> 17, (long) values().length)];
        }

        public static Temper of(UUID id) {
            return of(id.getMostSignificantBits() * 31 + id.getLeastSignificantBits());
        }

        /** What a deed is to them, 0 if they don't care. Nobody is hard enough to mind the small kindnesses of a day, and a {@link #plight} weighs no more than in the town's name. */
        public int minds(Deed d) {
            return d.side != side || way < 0 && d.small ? 0 : d.by * way * (plight(d) ? 1 : WEIGHT);
        }
    }

    /** Something that goes on because a town is badly off, not a thing it chose to do. It can bring somebody to their last warning, but nobody leaves over it. */
    static boolean plight(Deed d) {
        return d == Deed.UNPAID || d == Deed.HUNGRY;
    }

    public HeroHeart {
        feels = Math.max(-MOST, Math.min(MOST, feels));
        if (feels > LAST) { // made up again
            warned = NEVER;
            leaves = false;
        }
    }

    public static HeroHeart of(Temper t) {
        return NONE.with(t);
    }

    public HeroHeart with(Temper t) {
        return new HeroHeart(t, feels, says, spoke, until, doubts, warned, leaves, heard);
    }

    /** 1 for proud, 0 for content, -1 for unhappy, -2 for one who has had nearly enough. */
    public int level() {
        return feels >= PROUD ? 1 : feels <= LAST ? -2 : feels <= UPSET ? -1 : 0;
    }

    /** The key of the word for a level. */
    public static String word(int level) {
        return switch (level) {
            case 1 -> "proud";
            case 0 -> "content";
            case -1 -> "upset";
            default -> "last";
        };
    }

    /** After the town did something on a day. {@code hired}: they came for pay, and can go. */
    public HeroHeart did(Deed d, long day, boolean hired) {
        int by = temper.minds(d);
        if (by == 0) return this;
        if (by > 0) return new HeroHeart(temper, feels + by, says, spoke, until, doubts, warned, leaves, heard);
        boolean broken = day < until;
        int now = feels + (broken ? 2 * by : by);
        boolean goes = leaves || hired && !plight(d) && now <= LAST && warned != NEVER && day > warned;
        boolean speaks = broken || goes && !leaves || feels > LAST && now <= LAST || spoke == NEVER || day >= spoke + QUIET;
        return new HeroHeart(temper, now, speaks ? Optional.of(d) : says, speaks ? day : spoke, broken ? NEVER : until, broken ? day + HOLDS : doubts, warned, goes, heard && !speaks);
    }

    /** Their player has heard what they had to say. */
    public HeroHeart told(long day) {
        return heard ? this : new HeroHeart(temper, feels, says, spoke, until, doubts, feels <= LAST && warned == NEVER ? day : warned, leaves, true);
    }

    /** Whether they would believe a promise that it won't happen again. */
    public boolean believes(long day) {
        return says.isPresent() && day >= doubts;
    }

    /** They were promised it won't happen again. Whoever was about to go stays to see. */
    public HeroHeart promised(long day) {
        return believes(day) ? new HeroHeart(temper, feels + PROMISE, Optional.empty(), spoke, day + HOLDS, doubts, warned, false, true) : this;
    }

    /** They were told that it had to be done. */
    public HeroHeart refused() {
        return says.isEmpty() ? this : new HeroHeart(temper, feels, Optional.empty(), spoke, until, doubts, warned, leaves, heard);
    }

    /** A new day: what was is a little further off. */
    public HeroHeart dawn(long day) {
        return new HeroHeart(temper, feels - Integer.signum(feels), spoke != NEVER && day >= spoke + WAITS && !leaves ? Optional.empty() : says, spoke, until, doubts, warned, leaves, heard);
    }
}
