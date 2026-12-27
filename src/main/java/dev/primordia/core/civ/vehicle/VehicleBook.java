package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How a town's blueprint book takes a design. It never loses one it has: a design whose name is taken by another is kept
 * under the next free number ("Cart 2"), and a full book takes no more.
 */
public final class VehicleBook {
    private VehicleBook() {}

    /**
     * The book after a design was handed in, the last saved first.
     *
     * @param as the design as the book has it, perhaps under another name, or empty if the book was full
     */
    public record Kept(List<VehicleDesign> book, Optional<VehicleDesign> as) {}

    public static Kept keep(List<VehicleDesign> book, VehicleDesign d) {
        List<VehicleDesign> out = new ArrayList<>(book);
        String what = d.withName("").encode();
        // The same vehicle again, perhaps numbered when it was first saved, only moves to the front.
        if (taken(book, d.name())) for (VehicleDesign b : book) if ((b.name().equalsIgnoreCase(d.name()) || numbered(b.name(), d.name())) && b.withName("").encode().equals(what)) {
            out.remove(b);
            out.add(0, b);
            return new Kept(List.copyOf(out), Optional.of(b));
        }
        if (book.size() >= VehicleRules.BOOK_SIZE) return new Kept(List.copyOf(out), Optional.empty());
        VehicleDesign as = d;
        for (int n = 2; taken(book, as.name()); n++) as = d.withName(name(d.name(), n));
        out.add(0, as);
        return new Kept(List.copyOf(out), Optional.of(as));
    }

    private static boolean taken(List<VehicleDesign> book, String name) {
        return book.stream().anyMatch(b -> b.name().equalsIgnoreCase(name));
    }

    /** A name with this number after it in place of any it had, cut short if both don't fit. */
    static String name(String name, int n) {
        String base = name.replaceFirst(" \\d{1,4}$", ""), end = " " + n;
        return (base.length() + end.length() > VehicleDesign.MAX_NAME ? base.substring(0, VehicleDesign.MAX_NAME - end.length()).strip() : base) + end;
    }

    /** Whether a name in the book is one that {@link #keep} gives a design of that name. */
    private static boolean numbered(String has, String name) {
        int at = has.lastIndexOf(' ');
        return at > 0 && has.substring(at + 1).matches("\\d{1,4}") && has.equalsIgnoreCase(name(name, Integer.parseInt(has.substring(at + 1))));
    }
}
