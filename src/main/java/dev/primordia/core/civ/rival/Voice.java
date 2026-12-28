package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * One of the four people a rival city listens to (Bannerlord plan, "four voices in every city"). Saved with the city.
 * Their tempers decide what they make of a town's name ({@link TownName}).
 *
 * <p>What a voice thinks of a town is not kept here, since it differs for each town: it is the city's relation to the
 * town plus the voice's own {@link #lean}, kept in the standing's progress under {@link #ROUTE}. A lean of 0, which is
 * what every save has today, means the voice thinks as its city does.
 *
 * @param tempers what this person admires, two of them, never two of the same {@link Mark}
 * @param ofChief what it thinks of its own chief, -100 to 100; the chief's own is always 0
 */
public record Voice(Role role, List<Temper> tempers, int ofChief) {
    /** The standing's progress route that keeps each voice's lean, by {@link Role#id}. */
    public static final String ROUTE = "voices";

    /** Saved by {@link #id}. */
    public enum Role {
        CHIEF, KEEPER, CAPTAIN, SPEAKER;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Role> byId(String id) {
            for (Role r : values()) if (r.id().equals(id)) return Optional.of(r);
            return Optional.empty();
        }
    }

    /** What of a town's name they go by; each runs both ways. */
    public enum Mark { MERCY, FAITH, GIVING }

    /** What a person admires: one end of a {@link Mark}. Saved by {@link #id}. */
    public enum Temper {
        GENTLE(Mark.MERCY, 1), FIERCE(Mark.MERCY, -1), LOYAL(Mark.FAITH, 1), SLY(Mark.FAITH, -1), GENEROUS(Mark.GIVING, 1), GRASPING(Mark.GIVING, -1);

        public final Mark mark;
        /** 1 if it admires the mark's good end, -1 if the other. */
        public final int way;

        Temper(Mark mark, int way) {
            this.mark = mark;
            this.way = way;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Temper> byId(String id) {
            for (Temper t : values()) if (t.id().equals(id)) return Optional.of(t);
            return Optional.empty();
        }
    }

    public Voice {
        tempers = List.copyOf(tempers);
        ofChief = role == Role.CHIEF ? 0 : Math.max(-100, Math.min(100, ofChief));
    }

    /** The four voices a city begins with, one of each role in order: the same for the same seed every time. */
    public static List<Voice> cast(long seed) {
        Random r = new Random(seed ^ 0x566F69636573L);
        List<Voice> out = new ArrayList<>();
        for (Role role : Role.values()) {
            List<Mark> marks = new ArrayList<>(List.of(Mark.values()));
            Collections.shuffle(marks, r);
            out.add(new Voice(role, List.of(temper(marks.get(0), r.nextBoolean()), temper(marks.get(1), r.nextBoolean())), 0));
        }
        return List.copyOf(out);
    }

    /** {@code saved} with anyone missing, or short of two tempers, taken from {@link #cast}, one of each role in order. */
    public static List<Voice> complete(List<Voice> saved, long seed) {
        List<Voice> out = new ArrayList<>();
        for (Voice fresh : cast(seed)) out.add(saved.stream().filter(v -> v.role() == fresh.role()).findFirst()
                .map(v -> v.tempers().size() == fresh.tempers().size() ? v : new Voice(v.role(), fresh.tempers(), v.ofChief())).orElse(fresh));
        return List.copyOf(out);
    }

    private static Temper temper(Mark mark, boolean good) {
        for (Temper t : Temper.values()) if (t.mark == mark && t.way > 0 == good) return t;
        throw new IllegalStateException();
    }

    /** How far this voice of a city stands from the city's own relation to a town. */
    public static int lean(CityStanding s, Role role) {
        return s.progress(ROUTE, role.id());
    }

    /** What this voice of a city thinks of a town, where the city's relation to it is {@code relation}. */
    public static int opinion(CityStanding s, Role role, int relation) {
        return Math.max(-100, Math.min(100, relation + lean(s, role)));
    }
}
