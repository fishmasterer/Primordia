package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.voyage.headquarters.HqPlan.Spot;
import dev.primordia.core.voyage.headquarters.HqPlan.Use;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** What the capitals that are cities have in common (docs/headquarters.md): their ground, the state they are drawn in, and small helps. */
public abstract class Capital {
    /** How it stands with the empire that lives there: a look of the same place, whose spots and boxes are the same in all of them. */
    public enum State { BUSY, ATTACKED, CONQUERED, PARTNERED }

    /** Half the city's width and depth, where the city starts behind its landing field, and where that field ends. */
    public static final int HALF = 80, FRONT = 80, FIELD = 146;
    /** What every light becomes while the city is attacked. */
    static final String ALARM = "primordia:carnelite_lamp";
    /** The colours of the empires that keep a door on Envoys' Row. */
    static final String[] GUESTS = {"yellow", "light_blue", "purple", "lime", "orange", "white", "cyan", "pink"};

    final Mason m = new Mason(new CityBuilder.Plan(FIELD));
    final List<Spot> spots = new ArrayList<>();
    /** The empire's dye, and that of the town it is won by or partnered with. */
    final String own, other;
    final State state;
    /** The guns that are knocked out, by their order among the spots. */
    final Set<Integer> guns;
    final int seed;

    Capital(HqModels.Dress dress, String other, State state, Set<Integer> gunsOut) {
        this.own = dress.colour();
        this.other = other;
        this.state = state;
        this.guns = gunsOut;
        this.seed = (int) dress.seed();
    }

    void spot(Use use, double x, int y, double z, int yaw) {
        spots.add(new Spot(use, x + .5, y, z + .5, yaw));
    }

    /** The cloth of a banner: the empire's, the winner's, or each by turns where they are partners. */
    String cloth(int i) {
        return switch (state) {
            case BUSY, ATTACKED -> own;
            case CONQUERED -> other;
            case PARTNERED -> Math.floorMod(i, 2) == 0 ? own : other;
        };
    }

    /** A piece of a banner: its rod, its middle or the fringe at its end. {@code axis} is the way it hangs along. */
    static String banner(String dye, String axis, String part) {
        return "primordia:capital_banner[axis=" + axis + ",dye=" + dye + ",part=" + part + "]";
    }

    boolean attacked() {
        return state == State.ATTACKED;
    }

    boolean won() {
        return state == State.CONQUERED;
    }

    /** While it is attacked every one of these lights burns red. */
    void alarm(String... lights) {
        if (!attacked()) return;
        List<int[]> lit = new ArrayList<>();
        m.p.forEach((x, y, z, b) -> {
            for (String l : lights) if (b.endsWith(l)) lit.add(new int[] {x, y, z});
        });
        for (int[] at : lit) m.set(at[0], at[1], at[2], ALARM);
    }

    /** A fire that smokes high enough to be seen from outside the walls. */
    void smoke(int x, int y, int z) {
        m.set(x, y - 1, z, "coal_block");
        m.set(x, y, z, "campfire[lit=true,signal_fire=true]");
        for (int h = 1; h <= 5; h++) m.set(x, y + h, z, "air");
    }

    /** A building's own way of counting, turned to the world: {@code u} from left to right as one stands before its door, {@code v} inward. */
    final class House {
        final int x0, z0, wide, deep, base;
        final String door;

        House(int x0, int z0, String door) {
            this(x0, z0, door, 10, 9, 0);
        }

        /** @param base the height of the ground it stands on */
        House(int x0, int z0, String door, int wide, int deep, int base) {
            this.x0 = x0;
            this.z0 = z0;
            this.door = door;
            this.wide = wide;
            this.deep = deep;
            this.base = base;
        }

        int[] at(int u, int v) {
            return switch (door) {
                case "south" -> new int[] {x0 + u, z0 + deep - 1 - v};
                case "north" -> new int[] {x0 + wide - 1 - u, z0 + v};
                case "east" -> new int[] {x0 + deep - 1 - v, z0 + wide - 1 - u};
                default -> new int[] {x0 + v, z0 + u};
            };
        }

        void set(int u, int y, int v, String b) {
            int[] at = at(u, v);
            m.set(at[0], base + y, at[1], b);
        }

        /** The compass name of a way: in from the door, out of it, to the right as one stands before it, and what a ladder on the right wall faces. */
        String toward(String way) {
            int[] a = at(0, 0), b = switch (way) {
                case "in" -> at(0, 1);
                case "out" -> at(0, -1);
                case "right" -> at(1, 0);
                default -> at(-1, 0);
            };
            return b[0] > a[0] ? "east" : b[0] < a[0] ? "west" : b[1] > a[1] ? "south" : "north";
        }
    }
}
