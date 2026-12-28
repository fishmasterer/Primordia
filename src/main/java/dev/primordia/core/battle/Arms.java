package dev.primordia.core.battle;

import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.weapon.Piece.Kind;

/**
 * What a fighter fights with, and what that does to its blows: a long horn is a spear, a club on a tail a mace, blades on arms a sword. What
 * lands harder comes slower, so that none is simply better over time; what they are good for is where they strike from and what they get through.
 *
 * @param kind    what its blows do: blades cut, points pierce and clubs crush, and hide and shell stop each of those differently
 * @param reach   blocks further than a bite that it strikes
 * @param slow    what the ticks of its blows, and between them, are multiplied by
 * @param hits    what the damage of each is multiplied by
 * @param crushes whether it is heavy enough for a blow from above to go through a shield
 * @param shield  whether it has a shield up too, which turns a blow aside from any side
 */
public record Arms(Kind kind, double reach, double slow, double hits, boolean crushes, boolean shield) {
    /** A plain bite. */
    public static final Arms NONE = new Arms(Kind.PIERCE, 0, 1, 1, false, false);
    /** The least blocks further than a bite that a point must reach to hold off whoever comes in under it. */
    static final double LONG = 0.5;
    /** Blocks one is held off by a point, and how much oftener one with a shield has it up in time. */
    static final double WARDS = 0.7, SHIELDS = 1.1;
    /** How much slower one strikes past its own shield, and what is left of its blow. */
    private static final double BURDEN = 1.1, BURDENED = 0.8;
    /** The share of a crushing blow that still goes through a shield, and of any heavy one through a bare guard. */
    static final double THROUGH_SHIELD = 0.3, THROUGH_GUARD = 0.5;
    /** Blocks nearer than a bite strikes from at which a foe is inside a long point, and what is left of its blow there. */
    static final double INSIDE = 0.45, INSIDE_HITS = 0.75;
    /** Ticks a thrust that was turned aside leaves its striker open for beyond what a swing does, which is soon brought round again. */
    static final int THRUST_STUCK = 4;
    /** What a shield stands before it is beaten down for the rest of the fight, in the blows of one's own tier: about so many guarded, or half as many from a club. */
    static final double SHIELD_LASTS = 7;

    /** How hard each kind strikes, on the scale of {@link #ARMOUR}: only how these compare to that matters, for what gets through. */
    private static final double CUTS = 70, PIERCES = 40, CRUSHES = 45;
    /** How thick the hide of a fighter of tier 0 to 6 counts for, by its training and gear, and how much thicker that of a heavy or shielded one, and thinner of one who runs or shoots. */
    private static final double[] ARMOUR = {2, 4, 7, 10, 13, 17, 21};
    private static final double THICK = 1.35, THIN = 0.6;

    /** By what its body strikes with first, and whether it has a shield besides. */
    public static Arms of(FightStyle.Kit kit) {
        boolean shield = kit.strikes().contains(FightStyle.SHIELD);
        FightStyle with = kit.strikes().stream().filter(s -> s != FightStyle.SHIELD).findFirst().orElse(FightStyle.SHIELD);
        Arms a = switch (with) {
            case HORN -> new Arms(Kind.PIERCE, 0.7, 1, 1.03, false, false);
            case BLADE -> new Arms(Kind.CUT, 0.35, 0.95, 0.95, false, false);
            case CLUB -> new Arms(Kind.BLUNT, 0.35, 1.15, 1.09, true, false);
            case TUSK -> new Arms(Kind.PIERCE, 0.15, 1.05, 1.05, true, false);
            case PINCER -> new Arms(Kind.CUT, 0.15, 1, 1, false, false);
            case HACKLE -> new Arms(Kind.CUT, 0, 0.95, 0.95, false, false);
            case CREST -> new Arms(Kind.PIERCE, 0.1, 0.85, 0.87, false, false);
            case HUMP -> new Arms(Kind.BLUNT, 0, 1.15, 1.09, true, false);
            case SHIELD -> new Arms(Kind.BLUNT, 0, 1, 1, false, false);
            default -> NONE;
        };
        return shield ? new Arms(a.kind, a.reach, a.slow * BURDEN, a.hits * BURDENED, a.crushes, true) : a;
    }

    /** Whether its point holds off whoever comes in under it, as a spear's does. */
    boolean wards() {
        return kind == Kind.PIERCE && reach >= LONG;
    }

    int ticks(int plain) {
        return (int) Math.round(plain * slow);
    }

    /** How thick one's hide counts for against a blow. */
    static double armour(Fighter f) {
        double a = ARMOUR[Math.max(0, Math.min(ARMOUR.length - 1, f.tier))];
        if (f.has(Troop.Trait.HEAVY) || f.has(Troop.Trait.SHIELDED)) return a * THICK;
        return f.has(Troop.Trait.FAST) || f.has(Troop.Trait.SHOOTER) || f.has(Troop.Trait.THROWER) ? a * THIN : a;
    }

    /**
     * What a blow of this kind does through such a hide, over what the three kinds do on average: how much hide stops is in a fighter's health
     * already. Bare, all three come to about the same; the thicker it is, the more a crushing blow does beside a cut.
     */
    static double through(Kind kind, double armour) {
        double sum = 0;
        for (Kind k : Kind.values()) sum += share(k, armour);
        return share(kind, armour) * Kind.values().length / sum;
    }

    /**
     * The share of a blow that gets through. Hide spreads all of it thin, and stops so much outright, but for the part that is felt through
     * anything: little of a cut, most of a blunt blow.
     */
    private static double share(Kind kind, double armour) {
        double strikes = kind == Kind.CUT ? CUTS : kind == Kind.PIERCE ? PIERCES : CRUSHES;
        double felt = kind == Kind.CUT ? 0.1 : kind == Kind.PIERCE ? 0.25 : 0.6, stops = kind == Kind.CUT ? 0.5 : kind == Kind.PIERCE ? 0.33 : 0.2;
        double left = strikes * 50 / (50 + armour);
        return (felt * left + (1 - felt) * Math.max(0, left - armour * stops)) / strikes;
    }
}
