package dev.primordia.neoforge.civ.rival;

import net.minecraft.Util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * How far the search for a town's rival cities has come ({@link RivalCities#ensureRing}). Reading land from noise is slow, and a new
 * town reads that of a hundred spots: done in one go it stopped the server for three seconds. So each read is done on another thread,
 * and the search stops there and goes on from the same spot once it is back.
 */
final class RingSearch {
    /** Thrown where the search has to wait for land that is still being read. */
    static final class NotYet extends RuntimeException {
        private NotYet() {
            super(null, null, false, false);
        }
    }

    private static final NotYet NOT_YET = new NotYet();

    final UUID town;
    /** Whether the town had no city yet as the search began. */
    final boolean first;
    /** The band and the spot in it that are looked at, and how many more spots a city on a plan is held out for there. */
    int band, spot, big = BigCities.LOOKS;
    /** Whether the server waits for the land instead (test tools, and a ring that is needed at once). */
    boolean wait;
    private final Map<List<Object>, CompletableFuture<?>> asked = new HashMap<>();
    private CompletableFuture<?> last = CompletableFuture.completedFuture(null);

    RingSearch(UUID town, boolean first) {
        this.town = town;
        this.first = first;
    }

    /** Whether what it waits for is there. */
    boolean ready() {
        return last.isDone();
    }

    /** On to another spot: what was read for the last one is done with. */
    void at(int band, int spot, int big) {
        if (band != this.band || spot != this.spot) asked.clear();
        this.band = band;
        this.spot = spot;
        this.big = big;
    }

    /** What {@code read} says of the land, which is all it may look at: it is run on another thread. {@code failed} is the answer if it breaks. */
    @SuppressWarnings("unchecked")
    <T> T ask(List<Object> what, T failed, Supplier<T> read) {
        CompletableFuture<?> f = asked.get(what);
        if (f == null) {
            if (wait) return read.get();
            asked.put(what, f = last = CompletableFuture.supplyAsync(read, Util.backgroundExecutor()).exceptionally(e -> failed));
        }
        if (!wait && !f.isDone()) throw NOT_YET;
        return (T) f.join();
    }
}
