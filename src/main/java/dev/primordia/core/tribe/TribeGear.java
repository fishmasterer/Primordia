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
 * @param pins      fishing spots the chief pinned for the fishers, at most {@link FishingRules#PINS} (brief T3 extra)
 * @param smoked    food points kept on the Smoke Rack ({@link SmokeRules}, brief T extra)
 * @param hunts     member → kills it has made as a hunter; at {@link NamedWeapons#HUNTS} its weapon has a name
 * @param champion the one member whose weapon is bound with a giant's bone (docs/giant-bone.md)
 */
public record TribeGear(Map<String, Weapon> jobs, boolean staff, boolean freeSpear, List<Spot> drums, boolean toArms,
                        TribeOrder before, Map<UUID, Long> demanded, long fueled, List<Spot> pins, int smoked,
                        Map<UUID, Integer> hunts, Map<Weapon, String> designs, Optional<Champion> champion) {
    /** A block in the world. */
    public record Spot(String dim, int x, int y, int z) {}

    /** Who carries it, and the giant it came from, or "" for a bone nobody knows the giant of. */
    public record Champion(UUID member, String giant) {}

    public static final TribeGear NONE = new TribeGear(Map.of(), false, false, List.of(), false, TribeOrder.WORK, Map.of(), -1);

    public TribeGear(Map<String, Weapon> jobs, boolean staff, boolean freeSpear, List<Spot> drums, boolean toArms,
                     TribeOrder before, Map<UUID, Long> demanded) {
        this(jobs, staff, freeSpear, drums, toArms, before, demanded, -1);
    }

    public TribeGear(Map<String, Weapon> jobs, boolean staff, boolean freeSpear, List<Spot> drums, boolean toArms,
                     TribeOrder before, Map<UUID, Long> demanded, long fueled) {
        this(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, List.of(), 0, Map.of(), Map.of(), Optional.empty());
    }

    public TribeGear {
        jobs = Map.copyOf(jobs == null ? Map.of() : jobs);
        designs = Map.copyOf(designs == null ? Map.of() : designs);
        drums = List.copyOf(drums == null ? List.of() : drums);
        if (champion == null) champion = Optional.empty();
        if (before == null) before = TribeOrder.WORK;
        demanded = Map.copyOf(demanded == null ? Map.of() : demanded);
        pins = List.copyOf(pins == null ? List.of() : pins);
        smoked = Math.max(0, Math.min(smoked, SmokeRules.CAP));
        hunts = Map.copyOf(hunts == null ? Map.of() : hunts);
    }

    /** The weapon a hunter or a guard takes before the chief says otherwise: a hunter keeps its distance, a guard meets a crowd. */
    public static Weapon usual(String role) {
        return Roles.HUNTER.equals(role) ? Weapon.SPEAR : Weapon.AXE;
    }

    /** The weapon the chief picked for this job. */
    public Weapon pick(String role) {
        return jobs.getOrDefault(role, usual(role));
    }

    public TribeGear withPick(String role, Weapon w) {
        Map<String, Weapon> m = new HashMap<>(jobs);
        if (w == usual(role)) m.remove(role);
        else m.put(role, w);
        return new TribeGear(m, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    /** The design the chief hung for this weapon; empty for a plain one, and for one with a piece this version doesn't know. */
    public Optional<dev.primordia.core.weapon.Design> design(Weapon w) {
        return Optional.ofNullable(designs.get(w)).flatMap(dev.primordia.core.weapon.Design::parse);
    }

    /** Hangs a design in the place of its own kind ({@link KinBlows#kindOf}). */
    public TribeGear withDesign(dev.primordia.core.weapon.Design d) {
        Map<Weapon, String> m = new EnumMap<>(Weapon.class);
        m.putAll(designs);
        m.put(KinBlows.kindOf(d), d.code());
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, hunts, m, champion);
    }

    public boolean champion(UUID member) { return champion.filter(c -> c.member().equals(member)).isPresent(); }

    /** Another champion, or none. */
    public TribeGear withChampion(Champion c) {
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, hunts, designs, Optional.ofNullable(c));
    }

    public TribeGear withStaff(boolean s) {
        return new TribeGear(jobs, s, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    public TribeGear withFreeSpear(boolean f) {
        return new TribeGear(jobs, staff, f, drums, toArms, before, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    public TribeGear withDrum(Spot s) {
        if (drums.contains(s)) return this;
        List<Spot> d = new java.util.ArrayList<>(drums);
        d.add(s);
        return new TribeGear(jobs, staff, freeSpear, d, toArms, before, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    public TribeGear withoutDrum(Spot s) {
        if (!drums.contains(s)) return this;
        List<Spot> d = new java.util.ArrayList<>(drums);
        d.remove(s);
        return new TribeGear(jobs, staff, freeSpear, d, toArms, before, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    /** The alarm struck: remember the order to go back to (not if it is already ringing). */
    public TribeGear sounded(TribeOrder now) {
        if (toArms) return this;
        return new TribeGear(jobs, staff, freeSpear, drums, true, now == TribeOrder.HOLD ? TribeOrder.WORK : now, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    public TribeGear stoodDown() {
        return new TribeGear(jobs, staff, freeSpear, drums, false, TribeOrder.WORK, demanded, fueled, pins, smoked, hunts, designs, champion);
    }

    public TribeGear withDemand(UUID rival, long day) {
        Map<UUID, Long> d = new HashMap<>(demanded);
        d.put(rival, day);
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, d, fueled, pins, smoked, hunts, designs, champion);
    }

    /** The firepit was fed at dusk on {@code day}. */
    public TribeGear withFueled(long day) {
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, day, pins, smoked, hunts, designs, champion);
    }

    // ---- the Tribe extras: pinned fishing spots, the Smoke Rack, named weapons -----------------------------------

    /** Pins a fishing spot, or unpins it if a pin stands in the same spot already; refused (unchanged) past {@link FishingRules#PINS}. */
    public TribeGear togglePin(Spot s) {
        List<Spot> p = new java.util.ArrayList<>(pins);
        if (!p.removeIf(o -> FishingRules.sameSpot(o, s))) {
            if (p.size() >= FishingRules.PINS) return this;
            p.add(s);
        }
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, p, smoked, hunts, designs, champion);
    }

    public TribeGear withSmoked(int n) {
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, n, hunts, designs, champion);
    }

    /** Kills this member has made as a hunter. */
    public int huntsOf(UUID member) {
        return hunts.getOrDefault(member, 0);
    }

    /** One more kill for this hunter (the count stops at {@link NamedWeapons#MAX_COUNT}). */
    public TribeGear hunted(UUID member) {
        Map<UUID, Integer> h = new HashMap<>(hunts);
        h.merge(member, 1, (a, b) -> Math.min(NamedWeapons.MAX_COUNT, a + b));
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, h, designs, champion);
    }

    /** Forgets the kill counts of anyone not in {@code members} (they left the tribe). */
    public TribeGear keepHunts(java.util.Set<UUID> members) {
        if (members.containsAll(hunts.keySet())) return this;
        Map<UUID, Integer> h = new HashMap<>(hunts);
        h.keySet().retainAll(members);
        return new TribeGear(jobs, staff, freeSpear, drums, toArms, before, demanded, fueled, pins, smoked, h, designs, champion);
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
     * The weapon a member in {@code role} takes, out of those the tribe {@code owns}: a hunter or guard the one the chief
     * picked for its job, or the hardest hitter there is while the tribe has none of those. Other jobs take one only
     * under the alarm.
     */
    public Optional<Weapon> weaponFor(String role, java.util.Set<Weapon> owns) {
        if (!toArms && !TribeCombatRules.fighter(role)) return Optional.empty();
        Weapon want = pick(role);
        return owns.contains(want) ? Optional.of(want) : owns.stream().max(java.util.Comparator.comparingDouble(w -> w.attack));
    }
}
