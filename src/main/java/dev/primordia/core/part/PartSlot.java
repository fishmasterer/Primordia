package dev.primordia.core.part;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Where a part goes on a body. The eight built-in slots are constants; datapacks can add more in
 * {@code data/<namespace>/slots/*.json}. Every slot has a {@link Kind}: the built-in slot whose shape, placement
 * and gait rules it borrows, so a new "tentacle" slot can walk like a leg without new code.
 *
 * <p>Compare slots by {@link #is} (same kind) when the rule is about shape or movement, and by identity when it
 * is about the slot itself.
 */
public final class PartSlot {
    /** The built-in slot shapes. Code that switches on a slot switches on {@link #kind()}. */
    public enum Kind { MOUTH, EYES, LEG, ARM, WING, FIN, BODY, DETAIL }

    public static final PartSlot MOUTH = builtin(Kind.MOUTH);
    public static final PartSlot EYES = builtin(Kind.EYES);
    public static final PartSlot LEG = builtin(Kind.LEG);
    public static final PartSlot ARM = builtin(Kind.ARM);
    public static final PartSlot WING = builtin(Kind.WING);
    public static final PartSlot FIN = builtin(Kind.FIN);
    public static final PartSlot BODY = builtin(Kind.BODY);
    public static final PartSlot DETAIL = builtin(Kind.DETAIL);

    private static final Map<String, PartSlot> BUILTIN = new LinkedHashMap<>();
    static {
        for (PartSlot s : List.of(MOUTH, EYES, LEG, ARM, WING, FIN, BODY, DETAIL)) BUILTIN.put(s.id, s);
    }
    /** Slots added by data, replaced on every datapack load and on sync from the server. */
    private static volatile Map<String, PartSlot> extra = Map.of();

    private final String id;
    private final Kind kind;
    private final String displayName;
    private final boolean locomotion;
    private final int order;
    private final int maxPerCreature;

    /**
     * @param id             "mouth" for built-ins, "namespace:name" for data slots
     * @param maxPerCreature most placed parts of this slot on one body; 0 means no limit of its own
     */
    public PartSlot(String id, Kind kind, String displayName, boolean locomotion, int order, int maxPerCreature) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("slot id is blank");
        this.id = id;
        this.kind = kind;
        this.displayName = displayName;
        this.locomotion = locomotion;
        this.order = order;
        this.maxPerCreature = Math.max(0, maxPerCreature);
    }

    private static PartSlot builtin(Kind k) {
        String id = k.name().toLowerCase(Locale.ROOT);
        boolean loco = k == Kind.LEG || k == Kind.WING || k == Kind.FIN;
        return new PartSlot(id, k, Character.toUpperCase(id.charAt(0)) + id.substring(1), loco, k.ordinal(), 0);
    }

    public String id() { return id; }
    public Kind kind() { return kind; }
    public String displayName() { return displayName; }
    public int maxPerCreature() { return maxPerCreature; }
    public boolean isBuiltin() { return BUILTIN.get(id) == this; }

    /** Same kind: the rule for {@code other}'s shape applies to this slot too. */
    public boolean is(PartSlot other) { return kind == other.kind; }

    /** Slots that let a creature move. A valid creature needs at least one, or must be a crawler. */
    public boolean isLocomotion() { return locomotion; }

    /** Sort key: built-ins first in their usual order, then data slots by their "order". */
    public int ordinal() { return order; }

    /** The enum-style name: "MOUTH" for built-ins, the full id for data slots. */
    public String name() { return isBuiltin() ? kind.name() : id; }

    @Override public String toString() { return id; }

    // ---- registry ------------------------------------------------------------------------------------------

    /** Built-in slots then data slots, in {@link #ordinal()} order. */
    public static PartSlot[] values() {
        List<PartSlot> all = new ArrayList<>(BUILTIN.values());
        all.addAll(extra.values());
        all.sort(Comparator.comparingInt(PartSlot::ordinal).thenComparing(PartSlot::id));
        return all.toArray(PartSlot[]::new);
    }

    /** Accepts "mouth", "MOUTH", "primordia:mouth" or a data slot's full id. */
    public static Optional<PartSlot> byId(String s) {
        if (s == null) return Optional.empty();
        String lower = s.toLowerCase(Locale.ROOT);
        PartSlot b = BUILTIN.get(lower.startsWith("primordia:") ? lower.substring("primordia:".length()) : lower);
        if (b != null) return Optional.of(b);
        return Optional.ofNullable(extra.get(lower));
    }

    public static PartSlot valueOf(String s) {
        return byId(s).orElseThrow(() -> new IllegalArgumentException("Unknown part slot: " + s));
    }

    /** Replaces the data slots. Built-in ids can't be redefined, so they are skipped. */
    public static void setDataSlots(Collection<PartSlot> slots) {
        Map<String, PartSlot> m = new LinkedHashMap<>();
        for (PartSlot s : slots) if (!BUILTIN.containsKey(s.id)) m.put(s.id.toLowerCase(Locale.ROOT), s);
        extra = Map.copyOf(m);
    }

    public static Collection<PartSlot> dataSlots() { return extra.values(); }

    public static boolean isBuiltinId(String id) { return byId(id).map(PartSlot::isBuiltin).orElse(false); }
}
