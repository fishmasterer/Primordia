package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What stands before a rival city's great gate, so that anyone who comes near sees what kind of a neighbour it is (docs/city-moments.md): its
 * trait and what it leans to, read from the world and not from a screen. All places are the gate's own: x to the right of one who looks at it
 * and z away from it, in blocks, from {@link #CLEAR} before the middle of its wall.
 */
public final class CityFront {
    private CityFront() {}

    public enum Kind {
        /** Drills before its gate, with drums, spears and fires. */
        RAIDER,
        /** Sings to whoever comes, under bells and streamers. */
        PREACHER,
        /** Stalls and lanterns along the road. */
        TRADER,
        /** A crane, a scaffold and half a wall. */
        BUILDER,
        /** Thorns, mist, one lamp, and nobody. */
        HERMIT
    }

    /** How far a gatehouse reaches out from the line of the wall. */
    public static final int CLEAR = 3;

    /** How far from the wall anything of it stands, and the most people out there. */
    public static final int DEEP = 14, MOST = 12;

    /** What a Hermit has to think of a town to open its gate leaves and let the mist lift. */
    public static final int FRIEND = 25;

    /** A Builder and a Hermit are that whatever they lean to. */
    public static Kind of(RivalTrait trait, Optional<RivalAims.Leaning> leaning) {
        if (trait == RivalTrait.HERMIT || trait == RivalTrait.BUILDER) return trait == RivalTrait.HERMIT ? Kind.HERMIT : Kind.BUILDER;
        return leaning.map(CityFront::of).orElse(Kind.TRADER);
    }

    public static Kind of(RivalAims.Leaning leaning) {
        return switch (leaning) {
            case HAWK -> Kind.RAIDER;
            case PREACHER -> Kind.PREACHER;
            case DOVE -> Kind.TRADER;
        };
    }

    /** One of its people: where they stand, which way they face in degrees round from away from the gate towards x, and which of them it is. */
    public record Stand(double x, double z, double turn, double size, int nth) {}

    /** The people before the gate, in the order they matter: a phone shows the first half. By night only Raiders are out. */
    public static List<Stand> people(Kind kind, boolean night, boolean few) {
        List<Stand> out = new ArrayList<>();
        switch (kind) {
            case RAIDER -> {
                out.add(new Stand(0.6, 7, 80, 1.3, 0)); // who calls the step
                for (int i = 0; i < 9; i++) out.add(new Stand(4.2 + i % 3 * 2.3, 3.6 + i / 3 * 2.6, -90, 1.05, i + 1));
                out.add(new Stand(-6.6, 2.6, 20, 1, 10)); // the drummer
            }
            case PREACHER -> {
                if (night) break;
                out.add(new Stand(-1.8, 9.6, 30, 1.25, 0));
                for (int i = 0; i < 10; i++) {
                    double a = -0.25 + i % 6 * 0.5 + i / 6 * 0.25, r = 4.6 + i / 6 * 2;
                    out.add(new Stand(5.4 + Math.cos(a) * r * 0.8 - 2, 7.4 - Math.sin(a) * r * 0.7, -10 - 12 * Math.cos(a), 1, i + 1));
                }
            }
            case TRADER -> {
                if (night) break;
                out.add(new Stand(-3.4, 9.6, 25, 1.25, 0)); // waves you over
                double[][] at = {{4.2, 5.8, 65}, {-4.6, 4.8, -80}, {4.4, 10.6, 75}, {6.2, 3.4, 10}, {-6.6, 2, 0}, {6.8, 8.8, 0}, {3.4, 7.8, 40}, {-3.8, 6.4, -120}};
                for (int i = 0; i < at.length; i++) out.add(new Stand(at[i][0], at[i][1], at[i][2], 1, i + 1));
            }
            case BUILDER -> {
                if (night) break;
                out.add(new Stand(0.4, 9, -40, 1.25, 0)); // points at what goes up
                double[][] at = {{-7.6, 6.2, 190}, {-9.8, 6, 170}, {3.4, 7.4, 60}, {-5.4, 8.6, -60}, {9.6, 8.4, 200}, {4.6, 10, 100}};
                for (int i = 0; i < at.length; i++) out.add(new Stand(at[i][0], at[i][1], at[i][2], 1, i + 1));
            }
            case HERMIT -> {}
        }
        int most = few ? MOST / 2 : MOST;
        return out.size() > most ? List.copyOf(out.subList(0, most)) : List.copyOf(out);
    }
}
