package dev.primordia.core.tribe;

import dev.primordia.core.sim.Roles;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A tribe's tools beyond its huts (brief T, Spore's tribe tools): who each weapon rack arms, the chief's staff, the
 * alarm drums and whether the tribe stands to arms. Part of {@link TribeWork}, saved with it under {@code Gear}.
 * Immutable. The racks themselves are huts ({@link HutKind#RACK_CLUB} and the rest), so whether one stands is read from
 * the hut plans.
 *
 * @param arms      whom each rack arms; a rack missing here arms anyone
 * @param staff     the chief has raised a Chief's Staff at the Totem
 * @param freeSpear a tribe from before the racks that had a Watch Post: it owns a spear rack that needs no building,
 *                  so its hunters hit as hard as they did (brief T1)
 * @param drums     where the tribe's Alarm Drums stand
 * @param toArms    the alarm drum was struck: every grown member holds the Totem with a weapon until the raid ends
 * @param before    the order to go back to when the alarm ends
 * @param demanded  rival → the day the chief last demanded tribute from it with the staff
 * @param fueled    the day the firepit was last fed its logs at dusk (brief T4), or -1 if never
 */
public record TribeGear(Map<Weapon, Arms> arms, boolean staff, boolean freeSpear, List<Spot> drums, boolean toArms,
                        TribeOrder before, Map<UUID, Long> demanded, long fueled) {
    /** Whom a rack's weapon goes to. Set by the chief using the rack with an empty hand. */
    public enum Arms {
        ANY, HUNTERS, GUARDS;

        public Arms next() { return values()[(ordinal() + 1) % values().length]; }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Arms parse(String s) {
            if (s != null) for (Arms a : values()) if (a.name().equalsIgnoreCase(s)) return a;
            return ANY;
        }

        /** Whether a member in {@code role} may take a weapon from a rack set like this, outside an alarm. */
        public boolean serves(String role) {
            return switch (this) {
                case ANY -> TribeCombatRules.fighter(role);
                case HUNTERS -> Roles.HUNTER.equals(role);
                case GUARDS -> Roles.GUARD.equals(role);
            };
        }
    }

    /** A block in the world. */
    public record Spot(String dim, int x, int y, int z) {}

    public static final TribeGear NONE = new TribeGear(Map.of(), false, false, List.of(), false, TribeOrder.WORK, Map.of(), -1);

    public TribeGear(Map<Weapon, Arms> arms, boolean staff, boolean freeSpear, List<Spot> drums, boolean toArms,
                     TribeOrder before, Map<UUID, Long> demanded) {
        this(arms, staff, freeSpear, drums, toArms, before, demanded, -1);
    }

    public TribeGear {
        arms = arms == null || arms.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(arms));
        drums = List.copyOf(drums == null ? List.of() : drums);
        if (before == null) before = TribeOrder.WORK;
        demanded = Map.copyOf(demanded == null ? Map.of() : demanded);
    }

    public Arms armsOf(Weapon w) {
        return arms.getOrDefault(w, Arms.ANY);
    }

    public TribeGear withArms(Weapon w, Arms a) {
        Map<Weapon, Arms> m = new EnumMap<>(Weapon.class);
        m.putAll(arms);
        if (a == Arms.ANY) m.remove(w);
        else m.put(w, a);
        return new TribeGear(m, staff, freeSpear, drums, toArms, before, demanded, fueled);
    }

    public TribeGear withStaff(boolean s) {
        return new TribeGear(arms, s, freeSpear, drums, toArms, before, demanded, fueled);
    }

    public TribeGear withFreeSpear(boolean f) {
        return new TribeGear(arms, staff, f, drums, toArms, before, demanded, fueled);
    }

    public TribeGear withDrum(Spot s) {
        if (drums.contains(s)) return this;
        List<Spot> d = new java.util.ArrayList<>(drums);
        d.add(s);
        return new TribeGear(arms, staff, freeSpear, d, toArms, before, demanded, fueled);
    }

    public TribeGear withoutDrum(Spot s) {
        if (!drums.contains(s)) return this;
        List<Spot> d = new java.util.ArrayList<>(drums);
        d.remove(s);
        return new TribeGear(arms, staff, freeSpear, d, toArms, before, demanded, fueled);
    }

    /** The alarm struck: remember the order to go back to (not if it is already ringing). */
    public TribeGear sounded(TribeOrder now) {
        if (toArms) return this;
        return new TribeGear(arms, staff, freeSpear, drums, true, now == TribeOrder.DEFEND ? TribeOrder.WORK : now, demanded, fueled);
    }

    public TribeGear stoodDown() {
        return new TribeGear(arms, staff, freeSpear, drums, false, TribeOrder.WORK, demanded, fueled);
    }

    public TribeGear withDemand(UUID rival, long day) {
        Map<UUID, Long> d = new HashMap<>(demanded);
        d.put(rival, day);
        return new TribeGear(arms, staff, freeSpear, drums, toArms, before, d, fueled);
    }

    /** The firepit was fed at dusk on {@code day}. */
    public TribeGear withFueled(long day) {
        return new TribeGear(arms, staff, freeSpear, drums, toArms, before, demanded, day);
    }

    /** Whether the firepit burns on {@code day}: fed at this dusk or the one before (it burns through the night). */
    public boolean lit(long day) {
        return fueled >= 0 && day - fueled <= 1;
    }

    /** Whether the chief may demand tribute from this rival today: once a day per rival. */
    public boolean mayDemand(UUID rival, long today) {
        Long last = demanded.get(rival);
        return last == null || last < today;
    }

    /**
     * The weapon a member in {@code role} takes. {@code racks} holds each weapon the tribe owns, with how far its rack
     * stands from the member. Outside an alarm a hunter or guard takes the nearest rack set for its job, else the
     * nearest rack set for anyone; other jobs take none. Under the alarm everyone takes the nearest rack of any kind.
     */
    public Optional<Weapon> weaponFor(String role, Map<Weapon, Double> racks) {
        if (toArms) return nearest(racks, w -> true);
        if (!TribeCombatRules.fighter(role)) return Optional.empty();
        Optional<Weapon> own = nearest(racks, w -> armsOf(w) != Arms.ANY && armsOf(w).serves(role));
        return own.isPresent() ? own : nearest(racks, w -> armsOf(w) == Arms.ANY);
    }

    private static Optional<Weapon> nearest(Map<Weapon, Double> racks, java.util.function.Predicate<Weapon> ok) {
        Weapon best = null;
        double bd = Double.MAX_VALUE;
        for (Weapon w : Weapon.values()) {
            Double d = racks.get(w);
            if (d == null || !ok.test(w)) continue;
            if (d < bd) { bd = d; best = w; }
        }
        return Optional.ofNullable(best);
    }
}
