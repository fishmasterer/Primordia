package dev.primordia.core.work;

import dev.primordia.core.ownership.Owner;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * One building job: put a blueprint at a spot for an owner. Builders that serve the owner (or an ally) pick it up,
 * work through {@link Blueprint#buildOrder} and pay for each block from the materials at the site.
 *
 * <p>Mutable, server-side only; saved in world data.
 */
public final class WorkOrder {
    public enum Status {
        /** Builders are working on it. */
        ACTIVE,
        /** Stopped until the site has the missing material ({@link #waitingFor}). */
        WAITING,
        DONE,
        CANCELLED;

        public boolean open() { return this == ACTIVE || this == WAITING; }
    }

    private final UUID id;
    private final Owner owner;
    private final String blueprint;
    private final String dimension;
    private final int x, y, z;
    private final int turns;
    /** Materials cost nothing (creative players, wild tribe camps, op commands). */
    private final boolean free;
    private int cursor;
    private Status status;
    private String waitingFor = "";
    private int placed;
    /** Times builders have done or skipped each step since the order started or reopened (not saved). */
    private final java.util.Map<Integer, Integer> tries = new java.util.HashMap<>();

    /**
     * A step done or skipped this many times that still isn't right is given up on (counted as settled), so no block
     * that keeps undoing itself (water flowing back, something we don't foresee) holds a building open forever.
     */
    public static final int MAX_TRIES = 3;

    public WorkOrder(UUID id, Owner owner, String blueprint, String dimension, int x, int y, int z, int turns, boolean free) {
        this(id, owner, blueprint, dimension, x, y, z, turns, free, 0, Status.ACTIVE, "", 0);
    }

    public WorkOrder(UUID id, Owner owner, String blueprint, String dimension, int x, int y, int z, int turns, boolean free,
                     int cursor, Status status, String waitingFor, int placed) {
        this.id = id;
        this.owner = owner;
        this.blueprint = blueprint;
        this.dimension = dimension;
        this.x = x; this.y = y; this.z = z;
        this.turns = Blueprint.orientation(turns); // quarter turns, plus Blueprint.MIRROR when flipped
        this.free = free;
        this.cursor = Math.max(0, cursor);
        this.status = status;
        this.waitingFor = waitingFor == null ? "" : waitingFor;
        this.placed = Math.max(0, placed);
    }

    public UUID id() { return id; }
    public Owner owner() { return owner; }
    public String blueprint() { return blueprint; }
    public String dimension() { return dimension; }
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public int turns() { return turns; }
    public boolean free() { return free; }
    public int cursor() { return cursor; }
    public Status status() { return status; }
    public String waitingFor() { return waitingFor; }
    /** Blocks builders have placed or cleared so far. */
    public int placed() { return placed; }

    public double distanceSq(double px, double py, double pz) {
        double dx = px - (x + 0.5), dy = py - y, dz = pz - (z + 0.5);
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * The next step that still needs doing, given which steps are {@code settled} (already right in the world, or
     * impossible such as bedrock in the way). Moves the cursor past settled steps. At the end it checks the whole
     * list once more, so a block broken behind the builders is redone; when nothing is left the order is done.
     */
    public Optional<Integer> next(List<Blueprint.Placement> steps, Predicate<Blueprint.Placement> settled) {
        if (!status.open()) return Optional.empty();
        while (cursor < steps.size()) {
            if (!finished(steps, cursor, settled)) return Optional.of(cursor);
            cursor++;
        }
        for (int i = 0; i < steps.size(); i++) {
            if (!finished(steps, i, settled)) {
                cursor = i;
                return Optional.of(i);
            }
        }
        status = Status.DONE;
        waitingFor = "";
        return Optional.empty();
    }

    /** Settled in the world, or tried {@link #MAX_TRIES} times already. */
    private boolean finished(List<Blueprint.Placement> steps, int i, Predicate<Blueprint.Placement> settled) {
        return tries.getOrDefault(i, 0) >= MAX_TRIES || settled.test(steps.get(i));
    }

    /** How far past the first open step a builder looks for a step no one else is on. */
    public static final int SHARE_WINDOW = 12;

    /**
     * As {@link #next(List, Predicate)}, but skips steps another builder is already on ({@code taken}), looking up to
     * {@link #SHARE_WINDOW} open steps ahead, so builders sharing an order work side by side instead of on one block.
     * When every step in reach is taken it returns the first one anyway.
     */
    public Optional<Integer> next(List<Blueprint.Placement> steps, Predicate<Blueprint.Placement> settled, java.util.function.IntPredicate taken) {
        Optional<Integer> first = next(steps, settled);
        if (first.isEmpty() || !taken.test(first.get())) return first;
        int seen = 0;
        for (int i = first.get() + 1; i < steps.size() && seen < SHARE_WINDOW; i++) {
            if (finished(steps, i, settled)) continue;
            if (!taken.test(i)) return Optional.of(i);
            seen++;
        }
        return first;
    }

    /** A builder did step {@code index}. */
    public void stepDone(int index) {
        placed++;
        passed(index);
    }

    /** A builder passed over step {@code index} without changing the world (it may not or cannot): not counted as placed. */
    public void stepSkipped(int index) {
        passed(index);
    }

    private void passed(int index) {
        tries.merge(index, 1, Integer::sum);
        if (index == cursor) cursor++;
        if (status == Status.WAITING) resume();
    }

    /** The site ran out of an item: builders wait until it is there. */
    public void waitFor(String itemId) {
        if (!status.open()) return;
        status = Status.WAITING;
        waitingFor = itemId;
    }

    public void resume() {
        if (status == Status.WAITING) {
            status = Status.ACTIVE;
            waitingFor = "";
        }
    }

    /** A finished order's building was damaged: builders go back through it from the start. */
    public void reopen() {
        if (status != Status.DONE) return;
        status = Status.ACTIVE;
        cursor = 0;
        waitingFor = "";
        tries.clear();
    }

    public void cancel() {
        if (status.open()) status = Status.CANCELLED;
    }

    /** The building this order raised was packed up or removed: closed for good, whatever state it was in. */
    public void retire() {
        status = Status.CANCELLED;
        waitingFor = "";
    }

    /** 0 to 1, by steps passed. */
    public double progress(int totalSteps) {
        if (status == Status.DONE) return 1;
        return totalSteps == 0 ? 0 : Math.min(1, cursor / (double) totalSteps);
    }
}
