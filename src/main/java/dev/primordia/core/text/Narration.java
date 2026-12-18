package dev.primordia.core.text;

/**
 * Decides when a HUD card or toast is read aloud by the narrator: never the same words twice in a row, and at most
 * once every {@link #MIN_GAP_MS}, so sweeping the view across a herd doesn't queue a stream of names.
 * Pattern from Jade's overlay narration (written fresh here). No Minecraft imports.
 */
public final class Narration {
    public static final long MIN_GAP_MS = 500;

    private String last = "";
    private long lastAt = Long.MIN_VALUE;

    /** True if {@code text} should be read now (and notes it as read). */
    public boolean shouldSay(String text, long nowMs) {
        if (text == null || text.isBlank() || text.equals(last)) return false;
        if (lastAt != Long.MIN_VALUE && nowMs - lastAt < MIN_GAP_MS) return false;
        last = text;
        lastAt = nowMs;
        return true;
    }

    public void reset() {
        last = "";
        lastAt = Long.MIN_VALUE;
    }
}
