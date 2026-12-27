package dev.primordia.core.weapon;

import dev.primordia.core.weapon.Piece.Family;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The made weapons on a body in the creature editor, which nobody else sees until it is saved. It keeps to the rules of {@link WeaponBook#wear},
 * and remembers those the body has lost the limb for, so that they are on again when it comes back.
 */
public record Dressing(List<UUID> on) {
    public Dressing { on = List.copyOf(on); }

    public static Dressing of(WeaponBook book, UUID who) { return new Dressing(book.wornBy(who).stream().map(Weapon::id).toList()); }

    /** With this one on, in place of any other for the same {@link Piece.Way}, or of all others when the body may have only {@code one}. */
    public Dressing with(Weapon w, WeaponBook book, boolean one) {
        List<UUID> now = new ArrayList<>(on);
        now.removeIf(id -> one || id.equals(w.id()) || book.weapon(id).filter(x -> x.family().way != w.family().way).isEmpty());
        now.add(w.id());
        return new Dressing(now);
    }

    public Dressing without(UUID id) { return new Dressing(on.stream().filter(x -> !x.equals(id)).toList()); }

    /** Those the player still has and the body has a limb for. */
    public List<Weapon> weapons(WeaponBook book, Predicate<Family> fits) {
        return on.stream().flatMap(id -> book.weapon(id).stream()).filter(w -> fits.test(w.family())).toList();
    }

    /** What to ask for to get from one set to another: this one off, which takes off everything the body wears, and then these on. */
    public record Change(UUID off, List<UUID> wear) {
        public boolean none() { return off == null && wear.isEmpty(); }
    }

    public static Change change(List<Weapon> was, List<Weapon> now) {
        List<UUID> before = was.stream().map(Weapon::id).toList(), after = now.stream().map(Weapon::id).toList();
        // One put on takes the place of another for the same way of attacking by itself.
        UUID off = was.stream().filter(w -> now.stream().noneMatch(x -> x.family().way == w.family().way)).findFirst().map(Weapon::id).orElse(null);
        return new Change(off, after.stream().filter(id -> off != null || !before.contains(id)).toList());
    }
}
