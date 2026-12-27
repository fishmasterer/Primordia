package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * How a player's garage and a town's shelf take designs. Neither ever loses one it has unless it is told which: a design
 * whose name is taken by another is kept under the next free number ("Cart 2"), and a full one takes no more.
 */
public final class VehicleBook {
    private VehicleBook() {}

    /**
     * The designs after one was handed in, the last saved first.
     *
     * @param as the design as it is kept, perhaps under another name, or empty if it wasn't
     */
    public record Kept(List<DesignEntry> book, Optional<DesignEntry> as) {}

    /** Adds a design where there is room for it: {@code most} is how many fit, and {@code fresh} the entry it would be. */
    public static Kept keep(List<DesignEntry> book, int most, DesignEntry fresh) {
        List<DesignEntry> out = new ArrayList<>(book);
        Optional<DesignEntry> has = has(book, fresh.name(), fresh.code());
        if (has.isPresent()) {
            out.remove(has.get());
            out.add(0, has.get());
            return new Kept(List.copyOf(out), has);
        }
        if (book.size() >= most) return new Kept(List.copyOf(out), Optional.empty());
        DesignEntry as = named(book, fresh);
        out.add(0, as);
        return new Kept(List.copyOf(out), Optional.of(as));
    }

    /** The same vehicle under the same name, perhaps numbered when it was first saved. */
    public static Optional<DesignEntry> has(List<DesignEntry> book, String name, String code) {
        if (!taken(book, name)) return Optional.empty();
        return book.stream().filter(b -> b.name().equalsIgnoreCase(name) && b.same(code)).findFirst()
                .or(() -> book.stream().filter(b -> numbered(b.name(), name) && b.same(code)).findFirst());
    }

    /** Another vehicle that has the name already, so that whoever saves this one is asked what to do. */
    public static Optional<DesignEntry> clash(List<DesignEntry> book, String name, String code) {
        return has(book, name, code).isPresent() ? Optional.empty() : book.stream().filter(b -> b.name().equalsIgnoreCase(name)).findFirst();
    }

    /** Puts a design in place of the one with this id, which keeps its id and its author. Empty if there is none, or it is locked. */
    public static Kept replace(List<DesignEntry> book, UUID id, VehicleDesign d, long day) {
        Optional<DesignEntry> was = open(book, id);
        if (was.isEmpty()) return new Kept(book, Optional.empty());
        List<DesignEntry> out = new ArrayList<>(book);
        out.remove(was.get());
        DesignEntry as = named(out, was.get().with(d, day));
        out.add(0, as);
        return new Kept(List.copyOf(out), Optional.of(as));
    }

    /** Lets go of the design with this id to make room for another. Changes nothing if there is none, or it is locked. */
    public static Kept swap(List<DesignEntry> book, int most, UUID go, DesignEntry fresh) {
        if (open(book, go).isEmpty()) return new Kept(book, Optional.empty());
        Kept kept = keep(without(book, go), most, fresh);
        return kept.as().isEmpty() ? new Kept(book, Optional.empty()) : kept;
    }

    /** The designs without the one with this id, which stays if it is locked. */
    public static List<DesignEntry> delete(List<DesignEntry> book, UUID id) {
        return open(book, id).isEmpty() ? book : without(book, id);
    }

    public static List<DesignEntry> lock(List<DesignEntry> book, UUID id, boolean on) {
        return book.stream().map(b -> b.id().equals(id) ? b.locked(on) : b).toList();
    }

    private static List<DesignEntry> without(List<DesignEntry> book, UUID id) {
        return book.stream().filter(b -> !b.id().equals(id)).toList();
    }

    private static Optional<DesignEntry> open(List<DesignEntry> book, UUID id) {
        return book.stream().filter(b -> b.id().equals(id) && !b.locked()).findFirst();
    }

    /** The entry under its own name, or under the next free number where another has that. */
    private static DesignEntry named(List<DesignEntry> book, DesignEntry e) {
        String as = e.name();
        for (int n = 2; taken(book, as); n++) as = name(e.name(), n);
        if (as.equals(e.name())) return e;
        String to = as;
        return new DesignEntry(e.id(), to, e.design().map(d -> d.withName(to).encode()).orElse(e.code()), e.author(), e.by(), e.created(), e.updated(), e.locked());
    }

    private static boolean taken(List<DesignEntry> book, String name) {
        return book.stream().anyMatch(b -> b.name().equalsIgnoreCase(name));
    }

    /** A name with this number after it in place of any it had, cut short if both don't fit. */
    static String name(String name, int n) {
        String base = name.replaceFirst(" \\d{1,4}$", ""), end = " " + n;
        return (base.length() + end.length() > VehicleDesign.MAX_NAME ? base.substring(0, VehicleDesign.MAX_NAME - end.length()).strip() : base) + end;
    }

    /** Whether a name here is one that {@link #keep} gives a design of that name. */
    private static boolean numbered(String has, String name) {
        int at = has.lastIndexOf(' ');
        return at > 0 && has.substring(at + 1).matches("\\d{1,4}") && has.equalsIgnoreCase(name(name, Integer.parseInt(has.substring(at + 1))));
    }
}
