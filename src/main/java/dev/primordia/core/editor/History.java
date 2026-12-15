package dev.primordia.core.editor;

import java.util.ArrayDeque;
import java.util.Deque;

/** Undo and redo over whole copies of an immutable design, which are small. Works for any design type. */
public class History<D> {
    public static final int LIMIT = 100;
    private final Deque<D> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final int limit;

    public History() { this(LIMIT); }

    public History(int limit) { this.limit = limit; }

    /** Records {@code before} as the state to go back to after a change. Clears redo. */
    public void record(D before) {
        undo.push(before);
        while (undo.size() > limit) undo.removeLast();
        redo.clear();
    }

    /** The state to show after undoing from {@code current}, or {@code current} if there is nothing to undo. */
    public D undo(D current) {
        if (undo.isEmpty()) return current;
        redo.push(current);
        return undo.pop();
    }

    public D redo(D current) {
        if (redo.isEmpty()) return current;
        undo.push(current);
        return redo.pop();
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }

    public void clear() {
        undo.clear();
        redo.clear();
    }
}
