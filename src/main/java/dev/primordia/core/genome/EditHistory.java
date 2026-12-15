package dev.primordia.core.genome;

import java.util.ArrayDeque;
import java.util.Deque;

/** Undo and redo for the editor: whole genome copies, which are small. */
public final class EditHistory {
    public static final int LIMIT = 100;
    private final Deque<Genome> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

    /** Records {@code before} as the state to go back to after a change. Clears redo. */
    public void record(Genome before) {
        undo.push(before);
        while (undo.size() > LIMIT) undo.removeLast();
        redo.clear();
    }

    /** The state to show after undoing from {@code current}, or {@code current} if there is nothing to undo. */
    public Genome undo(Genome current) {
        if (undo.isEmpty()) return current;
        redo.push(current);
        return undo.pop();
    }

    public Genome redo(Genome current) {
        if (redo.isEmpty()) return current;
        undo.push(current);
        return redo.pop();
    }

    public boolean canUndo() { return !undo.isEmpty(); }
    public boolean canRedo() { return !redo.isEmpty(); }
}
