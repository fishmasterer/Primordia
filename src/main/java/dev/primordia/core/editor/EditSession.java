package dev.primordia.core.editor;

import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The part of an editor that doesn't care what is being edited: a creature genome today, an outfit, hut,
 * building or vehicle later. It holds the saved design and the draft, applies edits with undo and redo, and
 * asks the design's {@link Rules} what is wrong and what saving would cost. Screens only draw and turn input
 * into edits; the server runs the same rules on save.
 *
 * @param <D> an immutable design
 */
public final class EditSession<D> {
    /** A problem that blocks saving: a short code for tests and highlights, and a message for players. */
    public record Problem(String code, String message) {}

    /** Everything an editor needs to know about one kind of design. */
    public interface Rules<D> {
        /** Problems with saving {@code after} over {@code before}; empty means it can be saved. */
        List<Problem> check(D before, D after);

        /** What saving costs (DNA for creatures, materials later). 0 if nothing changed. */
        int cost(D before, D after);
    }

    private final Rules<D> rules;
    private final History<D> history;
    private D original;
    private D draft;
    private List<Problem> problems;

    public EditSession(D original, Rules<D> rules) {
        this(original, rules, new History<>());
    }

    public EditSession(D original, Rules<D> rules, History<D> history) {
        this.original = Objects.requireNonNull(original);
        this.draft = original;
        this.rules = rules;
        this.history = history;
        recheck();
    }

    public D original() { return original; }
    public D draft() { return draft; }
    public List<Problem> problems() { return problems; }
    public boolean dirty() { return !draft.equals(original); }
    public boolean canSave() { return dirty() && problems.isEmpty(); }
    public int cost() { return rules.cost(original, draft); }
    public boolean canUndo() { return history.canUndo(); }
    public boolean canRedo() { return history.canRedo(); }

    /** Applies an edit. An edit that changes nothing is not recorded. Returns true if the draft changed. */
    public boolean apply(UnaryOperator<D> edit) {
        D next = edit.apply(draft);
        if (next == null || next.equals(draft)) return false;
        history.record(draft);
        draft = next;
        recheck();
        return true;
    }

    /** Replaces the draft without recording (live dragging); call {@link #commitDrag} when the drag ends. */
    public void preview(D next) {
        draft = Objects.requireNonNull(next);
        recheck();
    }

    /** Records a finished drag that started from {@code before}. */
    public void commitDrag(D before) {
        if (!before.equals(draft)) history.record(before);
    }

    public void undo() {
        draft = history.undo(draft);
        recheck();
    }

    public void redo() {
        draft = history.redo(draft);
        recheck();
    }

    /** Throws the draft away. */
    public void revert() {
        if (dirty()) history.record(draft);
        draft = original;
        recheck();
    }

    /** The server accepted the draft: it becomes the new original. */
    public void saved() {
        original = draft;
        recheck();
    }

    private void recheck() {
        problems = List.copyOf(rules.check(original, draft));
    }
}
