package dev.primordia.core.save;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * An ordered chain of save-format upgrades for one kind of saved data. Version 0 means "written before saves
 * were versioned" (no version field). Step {@code n} turns version {@code n} into {@code n + 1}, so data saved at
 * any older version reaches {@link #current()} by running the steps after it in order.
 *
 * <p>Pure Java so the chains can be tested without Minecraft; {@code T} is whatever tree the caller saves
 * ({@code Dynamic<?>} or {@code CompoundTag} in the mod, a map in the tests).
 *
 * <p>Rules for adding a step: never change or remove an old step (worlds in the wild were saved with it), only
 * append; bump the version whenever a field is renamed, moved, re-typed or its meaning changes. Adding a new
 * optional field with a default does not need a step.
 */
public final class Migrations<T> {
    private final String name;
    private final List<UnaryOperator<T>> steps;

    private Migrations(String name, List<UnaryOperator<T>> steps) {
        this.name = name;
        this.steps = List.copyOf(steps);
    }

    public static <T> Builder<T> of(String name) {
        return new Builder<>(name);
    }

    /** The version this code writes. */
    public int current() {
        return steps.size();
    }

    public String name() {
        return name;
    }

    /** What loading data saved at {@code version} does. */
    public enum Outcome { UP_TO_DATE, UPGRADED, NEWER }

    public Outcome outcome(int version) {
        if (version > current()) return Outcome.NEWER;
        return version == current() ? Outcome.UP_TO_DATE : Outcome.UPGRADED;
    }

    /**
     * Upgrades data saved at {@code version} to {@link #current()}. Data from a newer version of the mod (a world
     * opened in an older jar) is returned unchanged: the codecs read what they understand and keep defaults for
     * the rest, which beats throwing the player's data away.
     */
    public T upgrade(int version, T data) {
        T out = data;
        for (int v = Math.max(0, version); v < current(); v++) out = steps.get(v).apply(out);
        return out;
    }

    public static final class Builder<T> {
        private final String name;
        private final List<UnaryOperator<T>> steps = new ArrayList<>();

        private Builder(String name) {
            this.name = name;
        }

        /** The next step, from version {@code from} to {@code from + 1}. {@code from} must be the next free one. */
        public Builder<T> step(int from, UnaryOperator<T> step) {
            if (from != steps.size()) {
                throw new IllegalStateException(name + ": migration step from v" + from + " added out of order (expected v" + steps.size() + ")");
            }
            steps.add(step);
            return this;
        }

        public Migrations<T> build() {
            return new Migrations<>(name, steps);
        }
    }
}
