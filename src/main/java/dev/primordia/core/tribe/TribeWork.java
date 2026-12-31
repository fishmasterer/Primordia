package dev.primordia.core.tribe;

import dev.primordia.core.job.Allocation;
import dev.primordia.core.job.JobCatalogue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A tribe's work settings: job head counts, the current order, the huts it has staked, and (job system redesign,
 * "Who gets which job") Auto, the jobs the chief locked to a hand-set count, pinned members and the job order. Kept
 * apart from {@link Tribe} (saved as {@code primordia_tribe_work}) so the record the Totem and rival code share keeps
 * its shape. Immutable.
 *
 * @param auto     the tribe sets its own counts from what it needs ({@link dev.primordia.core.job.AutoCounts})
 * @param locked   jobs whose count the chief set by hand; Auto leaves them alone
 * @param pins     members pinned to a job; the tribe never moves them
 * @param jobOrder jobs in fill order, first filled first when there are fewer members than seats
 * @param gear     the weapon racks' settings, the chief's staff, the alarm drums (brief T, {@link TribeGear})
 */
public record TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order, List<HutPlan> huts, String startTool,
                        boolean auto, Set<String> locked, Map<UUID, String> pins, List<String> jobOrder, TribeGear gear) {
    public TribeWork {
        if (gear == null) gear = TribeGear.NONE;
        targets = Map.copyOf(targets);
        huts = List.copyOf(huts);
        if (order == null) order = TribeOrder.WORK;
        if (startTool == null) startTool = "";
        locked = Set.copyOf(locked == null ? Set.of() : locked);
        pins = Map.copyOf(pins == null ? Map.of() : pins);
        jobOrder = List.copyOf(Allocation.fullOrder(jobOrder == null ? List.of() : jobOrder, JobCatalogue.tribeIds()));
    }

    /** Work with no tools beyond its huts (saves from before the tribe tools). */
    public TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order, List<HutPlan> huts, String startTool,
                     boolean auto, Set<String> locked, Map<UUID, String> pins, List<String> jobOrder) {
        this(tribe, targets, order, huts, startTool, auto, locked, pins, jobOrder, TribeGear.NONE);
    }

    /** Work as saved before the job system redesign: no Auto, no pins, the default order. */
    public TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order, List<HutPlan> huts, String startTool) {
        this(tribe, targets, order, huts, startTool, false, Set.of(), Map.of(), List.of());
    }

    /** Work without a starting tool (saves from before starting tools). */
    public TribeWork(UUID tribe, Map<String, Integer> targets, TribeOrder order, List<HutPlan> huts) {
        this(tribe, targets, order, huts, "");
    }

    /** A new tribe: the default counts, with Auto on. */
    public static TribeWork fresh(UUID tribe, dev.primordia.core.progress.Diet diet) {
        return new TribeWork(tribe, RoleAssignment.defaultTargets(diet), TribeOrder.WORK, List.of(), HutKind.startingRole(diet),
                true, Set.of(), Map.of(), List.of());
    }

    public int target(String role) {
        return targets.getOrDefault(role, 0);
    }

    public TribeWork withTarget(String role, int n) {
        Map<String, Integer> t = new HashMap<>(targets);
        t.put(role, Math.max(0, n));
        return new TribeWork(tribe, t, order, huts, startTool, auto, locked, pins, jobOrder, gear);
    }

    /** Every count at once (Auto's answer). */
    public TribeWork withTargets(Map<String, Integer> t) {
        return new TribeWork(tribe, t, order, huts, startTool, auto, locked, pins, jobOrder, gear);
    }

    /** The chief's own count for a job: locked to that number while Auto runs the rest. */
    public TribeWork withChiefTarget(String role, int n) {
        Set<String> l = new HashSet<>(locked);
        l.add(role);
        return withTarget(role, n).withLocked(l);
    }

    /** Hands a locked job back to Auto. */
    public TribeWork unlocked(String role) {
        Set<String> l = new HashSet<>(locked);
        l.remove(role);
        return withLocked(l);
    }

    public boolean isLocked(String role) {
        return locked.contains(role);
    }

    private TribeWork withLocked(Set<String> l) {
        return new TribeWork(tribe, targets, order, huts, startTool, auto, l, pins, jobOrder, gear);
    }

    /** Lets the members find their own work: Auto on, and no job held at a number. */
    public TribeWork letChoose() {
        return auto && locked.isEmpty() ? this : withAuto(true).withLocked(Set.of());
    }

    public TribeWork withAuto(boolean on) {
        return new TribeWork(tribe, targets, order, huts, startTool, on, locked, pins, jobOrder, gear);
    }

    /** Pins a member to a job, or unpins it with a null or empty job. */
    public TribeWork withPin(UUID member, String job) {
        Map<UUID, String> p = new HashMap<>(pins);
        if (job == null || job.isEmpty()) p.remove(member);
        else p.put(member, job);
        return new TribeWork(tribe, targets, order, huts, startTool, auto, locked, p, jobOrder, gear);
    }

    /** Pins only for these members (a member that left loses its pin). */
    public TribeWork pinsOnly(Set<UUID> members) {
        if (members.containsAll(pins.keySet())) return this;
        Map<UUID, String> p = new HashMap<>(pins);
        p.keySet().retainAll(members);
        return new TribeWork(tribe, targets, order, huts, startTool, auto, locked, p, jobOrder, gear);
    }

    /**
     * The job order as saved: without the Hauler, Scout, Earthworks and Fisher while they stand last, where loading puts them
     * anyway. So a tribe that never moved them saves as it did before they were tribe jobs.
     */
    public List<String> savedJobOrder() {
        List<String> o = trimmed(jobOrder, List.of(JobCatalogue.FISHER));
        return trimmed(o, List.of(JobCatalogue.HAULER, JobCatalogue.SCOUT, dev.primordia.core.sim.Roles.EARTHWORKS));
    }

    /** {@code o} without {@code last} if it ends with it (and holds more). */
    private static List<String> trimmed(List<String> o, List<String> last) {
        int cut = o.size() - last.size();
        return cut > 0 && o.subList(cut, o.size()).equals(last) ? o.subList(0, cut) : o;
    }

    public TribeWork withJobOrder(List<String> o) {
        return new TribeWork(tribe, targets, order, huts, startTool, auto, locked, pins, o, gear);
    }

    /** Moves a job one place up ({@code by} -1) or down (+1) in the job order. */
    public TribeWork movedJob(String job, int by) {
        return withJobOrder(Allocation.move(jobOrder, job, by));
    }

    public TribeWork withHut(HutPlan p) {
        List<HutPlan> h = new ArrayList<>(huts);
        h.removeIf(x -> x.order().equals(p.order()));
        h.add(p);
        return new TribeWork(tribe, targets, order, h, startTool, auto, locked, pins, jobOrder, gear);
    }

    public TribeWork withoutHut(UUID order) {
        List<HutPlan> h = new ArrayList<>(huts);
        h.removeIf(x -> x.order().equals(order));
        return new TribeWork(tribe, targets, this.order, h, startTool, auto, locked, pins, jobOrder, gear);
    }

    public int built(HutKind k) {
        return HutRules.built(huts, k);
    }

    /** Hut plans not yet finished (being built or repaired). */
    public int openPlans() {
        int n = 0;
        for (HutPlan h : huts) if (!h.done() || h.repairing()) n++;
        return n;
    }

    /** Does the tribe have this role's tool: its starting tool, or one a finished hut stocks? */
    public boolean hasTool(String role) {
        if (!startTool.isEmpty() && startTool.equals(role)) return true;
        return HutKind.stocking(role).map(k -> built(k) > 0).orElse(false);
    }

    public TribeWork withOrder(TribeOrder o) {
        return new TribeWork(tribe, targets, o, huts, startTool, auto, locked, pins, jobOrder, gear);
    }

    /** The same work with a starting tool (saves from before starting tools get theirs on first use). */
    public TribeWork withGear(TribeGear g) {
        return new TribeWork(tribe, targets, order, huts, startTool, auto, locked, pins, jobOrder, g);
    }

    /**
     * The weapons the tribe owns: all three with an Armoury, else those of its old racks that stand, and the spear a tribe
     * from before the racks was given ({@link TribeGear#freeSpear}).
     */
    public java.util.EnumSet<Weapon> weapons() {
        for (HutKind k : HutKind.values()) if ((k == HutKind.ARMOURY || k.rack()) && built(k) > 0) return java.util.EnumSet.allOf(Weapon.class);
        java.util.EnumSet<Weapon> out = java.util.EnumSet.noneOf(Weapon.class);
        if (gear.freeSpear()) out.add(Weapon.SPEAR);
        return out;
    }

    /** The instruments kin can play at a performance: all three with a Drum Circle, or a stand from before it, which does the same work. */
    public java.util.EnumSet<MusicRules.Instrument> stands() {
        for (HutKind k : HutKind.values()) if ((k == HutKind.DRUM_CIRCLE || k.instrument().isPresent()) && built(k) > 0) return java.util.EnumSet.allOf(MusicRules.Instrument.class);
        return java.util.EnumSet.noneOf(MusicRules.Instrument.class);
    }

    /** The same work with the six jobs of a tribe ({@link dev.primordia.core.job.JobFold}). Pins wait for their member, whose body may not be able to build. */
    public TribeWork folded() { return folded(Map.of(), job -> true); }

    /** The same, with each place going where its member goes ({@link dev.primordia.core.job.JobFold#seats}). */
    public TribeWork folded(Map<String, List<String>> went, java.util.function.Predicate<String> open) {
        var into = dev.primordia.core.job.JobFold.INTO.keySet();
        if (java.util.Collections.disjoint(targets.keySet(), into) && java.util.Collections.disjoint(locked, into)) return this;
        return new TribeWork(tribe, dev.primordia.core.job.JobFold.seats(targets, locked, auto, went, open), order, huts, startTool, auto, dev.primordia.core.job.JobFold.held(locked), pins, jobOrder, gear);
    }

    public TribeWork withStartTool(String tool) {
        return new TribeWork(tribe, targets, order, huts, tool, auto, locked, pins, jobOrder, gear);
    }
}
