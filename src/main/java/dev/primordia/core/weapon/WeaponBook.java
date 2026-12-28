package dev.primordia.core.weapon;

import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Piece.Way;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;

/**
 * One player's weapons and the pieces they know. How good they are at carving is a skill of theirs ({@code Skill.CARVING}). Never changed in place: each act gives the book after it, so what is paid out
 * and the weapon that goes are always one step.
 *
 * @param points  learned so far of each piece that isn't free ({@link CarvingRules#needed})
 * @param designs saved to make later, newest last
 */
public record WeaponBook(Map<Piece, Double> points, double stamina, List<Weapon> weapons, List<Design> designs) {
    public static final WeaponBook EMPTY = new WeaponBook(Map.of(), CarvingRules.maxStamina(CarvingRules.FIRST_HAND), List.of(), List.of());
    public static final int MOST_DESIGNS = 24, MOST_WEAPONS = 60;

    public WeaponBook {
        // A damaged save may hold anything.
        stamina = Double.isFinite(stamina) ? Math.max(0, Math.min(CarvingRules.maxStamina(CarvingRules.BEST_HAND), stamina)) : CarvingRules.maxStamina(CarvingRules.FIRST_HAND);
        if (points.values().stream().anyMatch(d -> !Double.isFinite(d))) points = points.entrySet().stream().filter(e -> Double.isFinite(e.getValue()))
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        points = points.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(points));
        weapons = List.copyOf(weapons);
        designs = List.copyOf(designs);
    }

    // ---- what is known ------------------------------------------------------------------------------------------

    public boolean knows(Piece p) { return points.getOrDefault(p, 0.0) >= needed(p); }

    /** Points it takes this player to learn a piece: fewer once they have learned the one in its place in another family. */
    public double needed(Piece p) { return needed(points, p); }

    private static double needed(Map<Piece, Double> points, Piece p) {
        double full = CarvingRules.needed(p);
        if (full == 0 || p.slot == Slot.BLADE) return full;
        // Only one learned in full counts, so that two halves never make each other whole.
        for (Family f : Family.values()) if (f != p.family && points.getOrDefault(p.at(f, p.tier), 0.0) >= full) return full * CarvingRules.SHARED;
        return full;
    }

    /** 0 to 1. */
    public double learned(Piece p) { return knows(p) ? 1 : points.getOrDefault(p, 0.0) / needed(p); }

    public Set<Piece> known() {
        Set<Piece> out = EnumSet.noneOf(Piece.class);
        for (Piece p : Piece.values()) if (knows(p)) out.add(p);
        return out;
    }

    /**
     * After learning {@code gained} points: they go to a piece of {@code from} it doesn't know, the blade first, and what is left over, or all of
     * it when it knows them all, to one of the same family and the lowest tier it hasn't finished. Nothing over {@code openTier} is learned yet.
     */
    private WeaponBook learn(double gained, Design from, int openTier, RandomGenerator random) {
        Map<Piece, Double> now = new EnumMap<>(Piece.class);
        now.putAll(points);
        double left = gained;
        while (left > 1e-9) {
            Piece p = next(now, from, openTier, random);
            if (p == null) break;
            double had = now.getOrDefault(p, 0.0), needs = needed(now, p), takes = Math.min(left, needs - had);
            now.put(p, takes < left ? needs : had + takes);
            left -= takes;
        }
        return new WeaponBook(now, stamina, weapons, designs);
    }

    private static Piece next(Map<Piece, Double> points, Design from, int openTier, RandomGenerator random) {
        List<Piece> open = Arrays.stream(Piece.values()).filter(p -> p.family == from.family() && p.tier <= openTier && points.getOrDefault(p, 0.0) < needed(points, p)).toList();
        for (Piece p : from.pieces()) if (open.contains(p)) return p;
        int lowest = open.stream().mapToInt(p -> p.tier).min().orElse(0);
        List<Piece> of = open.stream().filter(p -> p.tier == lowest).toList();
        // One already begun is finished first, so points don't spread over many pieces nobody can use.
        List<Piece> begun = of.stream().filter(p -> points.getOrDefault(p, 0.0) > 0).toList();
        return of.isEmpty() ? null : CarvingRules.pick(begun.isEmpty() ? of : begun, random);
    }

    // ---- making and taking apart --------------------------------------------------------------------------------

    /** Why something can't be done, or {@link #NONE}. The game checks the materials. */
    public enum Bar { NONE, UNKNOWN_PIECE, TIER_CLOSED, TIRED, GONE, WORN, FULL }

    /** The book after, and what came of it: the weapon made, won or taken apart, and the points learned, which teach Carving as well ({@link CarvingRules#TEACHES}). */
    public record Done(WeaponBook book, Weapon weapon, double learned) {}

    public Bar canMake(Design d, int openTier) {
        if (d.topTier() > openTier) return Bar.TIER_CLOSED;
        if (!known().containsAll(d.pieces())) return Bar.UNKNOWN_PIECE;
        if (weapons.size() >= MOST_WEAPONS) return Bar.FULL;
        return stamina < CarvingRules.makeStamina(d) ? Bar.TIRED : Bar.NONE;
    }

    /** Only after {@link #canMake}. {@code hand} is how sure its maker's is ({@link CarvingRules#hand}). */
    public Done make(UUID id, Design d, String maker, int openTier, double hand, RandomGenerator random) { return make(id, d, maker, openTier, hand, 0, random); }

    /** The same for somebody who learns so much more of pieces. {@link Done#learned} stays what it is for everyone. */
    public Done make(UUID id, Design d, String maker, int openTier, double hand, double more, RandomGenerator random) {
        if (canMake(d, openTier) != Bar.NONE) throw new IllegalStateException("Can't make " + d.code());
        Weapon w = new Weapon(id, d, Quality.roll(hand, d, random), maker, false, Optional.empty());
        double gained = CarvingRules.pointsFromMaking(d);
        return new Done(tired(CarvingRules.makeStamina(d)).learn(gained * (1 + more), d, openTier, random).with(w), w, gained);
    }

    public Bar canSalvage(UUID id) {
        Weapon w = weapon(id).orElse(null);
        if (w == null) return Bar.GONE;
        if (w.wearer().isPresent()) return Bar.WORN;
        return stamina < CarvingRules.SALVAGE_STAMINA ? Bar.TIRED : Bar.NONE;
    }

    /** Only after {@link #canSalvage}. */
    public Done salvage(UUID id, int openTier, RandomGenerator random) { return salvage(id, openTier, 0, random); }

    public Done salvage(UUID id, int openTier, double more, RandomGenerator random) {
        if (canSalvage(id) != Bar.NONE) throw new IllegalStateException("Can't take apart " + id);
        Weapon w = weapon(id).orElseThrow();
        double gained = CarvingRules.pointsFromSalvage(w);
        return new Done(without(id).tired(CarvingRules.SALVAGE_STAMINA).learn(gained * (1 + more), w.design(), openTier, random), w, gained);
    }

    /** With a weapon that was won. When there is no room for it, only what it teaches is kept. */
    public Done won(Weapon w, int openTier, RandomGenerator random) {
        if (weapons.size() < MOST_WEAPONS) return new Done(with(w), w, 0);
        double gained = CarvingRules.pointsFromSalvage(w);
        return new Done(learn(gained, w.design(), openTier, random), w, gained);
    }

    private WeaponBook tired(double by) { return withStamina(stamina - by); }

    /** After so long at home, for somebody whose hand is this sure. */
    public WeaponBook rested(long ticks, double hand) {
        double most = CarvingRules.maxStamina(hand);
        return stamina >= most ? this : withStamina(Math.min(most, stamina + CarvingRules.rest(hand, ticks)));
    }

    private WeaponBook withStamina(double to) { return new WeaponBook(points, to, weapons, designs); }

    // ---- the weapons --------------------------------------------------------------------------------------------

    public Optional<Weapon> weapon(UUID id) { return weapons.stream().filter(w -> w.id().equals(id)).findFirst(); }

    /** All a body has on: one for each {@link Way} at most. */
    public List<Weapon> wornBy(UUID who) { return weapons.stream().filter(w -> w.wearer().filter(who::equals).isPresent()).toList(); }

    public Optional<Weapon> wornBy(UUID who, Way way) { return wornBy(who).stream().filter(w -> w.family().way == way).findFirst(); }

    /** With one more, or this one in place of the same weapon as it was. */
    public WeaponBook with(Weapon w) {
        List<Weapon> now = new ArrayList<>(without(w.id()).weapons);
        now.add(w);
        return withWeapons(now);
    }

    public WeaponBook without(UUID id) { return withWeapons(weapons.stream().filter(w -> !w.id().equals(id)).toList()); }

    /**
     * {@code who} wears this one now, in place of any other for the same {@link Way}, or of all others when they may have only {@code one}, as a
     * companion may. A weapon someone else wore comes off them.
     */
    public WeaponBook wear(UUID id, UUID who, boolean one) {
        Weapon on = weapon(id).orElse(null);
        if (on == null) return this;
        return each(w -> w.id().equals(id) ? w.wornBy(who) : w.wearer().filter(who::equals).isPresent() && (one || w.family().way == on.family().way) ? w.wornBy(null) : w);
    }

    /** Whatever {@code who} wore is only kept now. */
    public WeaponBook takeOff(UUID who) {
        return wornBy(who).isEmpty() ? this : each(w -> w.wearer().filter(who::equals).isPresent() ? w.wornBy(null) : w);
    }

    private WeaponBook each(UnaryOperator<Weapon> change) { return withWeapons(weapons.stream().map(change).toList()); }

    private WeaponBook withWeapons(List<Weapon> now) { return new WeaponBook(points, stamina, now, designs); }

    // ---- designs ------------------------------------------------------------------------------------------------

    /** Saved last, once. The oldest goes when there are too many. */
    public WeaponBook keep(Design d) {
        List<Design> now = new ArrayList<>(designs);
        now.remove(d);
        now.add(d);
        return new WeaponBook(points, stamina, weapons, now.subList(Math.max(0, now.size() - MOST_DESIGNS), now.size()));
    }

    public WeaponBook forget(Design d) { return new WeaponBook(points, stamina, weapons, designs.stream().filter(x -> !x.equals(d)).toList()); }
}
