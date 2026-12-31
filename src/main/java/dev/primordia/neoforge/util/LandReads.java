package dev.primordia.neoforge.util;

import net.minecraft.Util;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * What a search for a place asks of land that isn't made yet. Reading it from noise is slow, tens of milliseconds a spot, so it is
 * done on another thread: the search stops with {@link NotYet} and is run again once {@link #ready}, when it is told at once what it
 * asked before. So it must change nothing until it has its answer.
 */
public final class LandReads {
    /** Thrown where a search has to wait for land that is still being read. */
    public static final class NotYet extends RuntimeException {
        private NotYet() {
            super(null, null, false, false);
        }
    }

    private static final NotYet NOT_YET = new NotYet();

    /** Whether the server waits for the land instead (test tools, and what is needed at once). */
    public boolean wait;
    private final Map<List<Object>, CompletableFuture<?>> asked = new HashMap<>();
    private CompletableFuture<?> last = CompletableFuture.completedFuture(null);

    /** Reads whose answers the server waits for. */
    public static LandReads atOnce() {
        LandReads l = new LandReads();
        l.wait = true;
        return l;
    }

    /** Whether what the search waits for is there. */
    public boolean ready() {
        return last.isDone();
    }

    /** Forgets what was read, for a search that goes on elsewhere. */
    public void clear() {
        asked.clear();
    }

    /** What {@code read} says of the land, which is all it may look at: it is run on another thread. {@code failed} is the answer if it breaks. */
    @SuppressWarnings("unchecked")
    public <T> T ask(List<Object> what, T failed, Supplier<T> read) {
        CompletableFuture<?> f = asked.get(what);
        if (f == null) {
            if (wait) return read.get();
            asked.put(what, last = CompletableFuture.supplyAsync(read, Util.backgroundExecutor()).exceptionally(e -> failed));
            throw NOT_YET; // always, so that a search goes the same way however quick the other thread is
        }
        if (!wait && !f.isDone()) throw NOT_YET;
        return (T) f.join();
    }
}
