package dev.primordia.core.tribe;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A rival camp's day (playtest, 25 Dec 2026: "their tribe members just stand around"). Each member shown at the camp
 * has a role like the player's own tribe's, drawn from the camp's land: snow and swamp camps fish, savanna and taiga
 * camps hunt, jungle and plains camps gather, and every camp of two or more keeps a guard. The day runs the same for
 * every camp: work from morning to late afternoon, the fire at dusk, sleep at night with the guards awake.
 *
 * <p>All of it is for show. Nothing a rival member does here moves a block, kills an animal or changes its record,
 * which stays the truth ({@code RivalSavedData}).
 */
public final class RivalRoutineRules {
    private RivalRoutineRules() {}

    /** A rival member's role, with the tool it carries (the same tools the player's tribe carries). */
    public enum Role {
        GATHERER("tribe_basket", 12),
        HUNTER("tribe_spear", 15),
        FISHER("tribe_fishing_spear", 16),
        BUILDER("tribe_mallet", 10),
        GUARD("tribe_shield", 7);

        /** The item id path of the tool it carries, drawn by the renderer. */
        public final String tool;
        /** How far from the camp's Totem its work takes it, in blocks; inside the camp's 16-block leash. */
        public final int range;

        Role(String tool, int range) {
            this.tool = tool;
            this.range = range;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }

        public static Role of(String id) {
            for (Role r : values()) if (r.id().equals(id)) return r;
            return GATHERER;
        }
    }

    /** Where a member's day is. */
    public enum Phase { WAKE, WORK, GATHER, SLEEP }

    /**
     * The roles a camp fills, in order, by the kit its camp is built from ({@link CampPlan#biome}). Slot 1 is always a
     * guard, so a camp of two or more has one; a camp shows at most six members.
     */
    static final Map<String, List<Role>> POOLS = Map.of(
            "plains", List.of(Role.GATHERER, Role.GUARD, Role.HUNTER, Role.BUILDER, Role.GATHERER, Role.HUNTER),
            "taiga", List.of(Role.HUNTER, Role.GUARD, Role.BUILDER, Role.GATHERER, Role.HUNTER, Role.BUILDER),
            "desert", List.of(Role.GATHERER, Role.GUARD, Role.BUILDER, Role.HUNTER, Role.BUILDER, Role.GATHERER),
            "savanna", List.of(Role.HUNTER, Role.GUARD, Role.HUNTER, Role.GATHERER, Role.BUILDER, Role.HUNTER),
            "snow", List.of(Role.FISHER, Role.GUARD, Role.HUNTER, Role.BUILDER, Role.FISHER, Role.HUNTER),
            "swamp", List.of(Role.FISHER, Role.GUARD, Role.GATHERER, Role.BUILDER, Role.FISHER, Role.GATHERER),
            "jungle", List.of(Role.GATHERER, Role.GUARD, Role.HUNTER, Role.GATHERER, Role.BUILDER, Role.GATHERER));
    /** Nether camps: hunters and guards first, the land being what it is. */
    static final List<Role> NETHER = List.of(Role.HUNTER, Role.GUARD, Role.BUILDER, Role.GATHERER, Role.HUNTER, Role.GUARD);

    /** The roles a camp built from {@code kit} fills, in order. Unknown kits fill like the plains. */
    public static List<Role> pool(String kit) {
        List<Role> p = POOLS.get(kit);
        if (p != null) return p;
        for (CampPlan.NetherKit k : CampPlan.NETHER) if (k.kit().name().equals(kit)) return NETHER;
        return POOLS.get("plains");
    }

    /** The role of the member in {@code slot} (0 up) of a camp built from {@code kit}. */
    public static Role roleOf(String kit, int slot) {
        List<Role> p = pool(kit);
        return p.get(Math.floorMod(slot, p.size()));
    }

    /** The lowest slot not in {@code used}: a member shown to replace a fallen one takes its place in the camp. */
    public static int freeSlot(java.util.Collection<Integer> used) {
        int s = 0;
        while (used.contains(s)) s++;
        return s;
    }

    // ---- the day -------------------------------------------------------------------------------------------------

    /** Ticks of the day (0 is sunrise) each phase starts at. */
    public static final int WORK_FROM = 1000, GATHER_FROM = 11500, SLEEP_FROM = 13500, WAKE_FROM = 23000;
    /** Members don't all drop their work at the same tick: each is up to this many ticks early or late. */
    public static final int SHIFT = 400;

    /** The phase at {@code dayTime} for a member whose day is shifted by {@code shift} ticks. */
    public static Phase phase(long dayTime, int shift) {
        int t = (int) Math.floorMod(dayTime + shift, 24000L);
        if (t >= WAKE_FROM || t < WORK_FROM) return Phase.WAKE;
        if (t < GATHER_FROM) return Phase.WORK;
        if (t < SLEEP_FROM) return Phase.GATHER;
        return Phase.SLEEP;
    }

    /** A member's shift, fixed for it: from {@code -SHIFT} to {@code SHIFT}. */
    public static int shift(long seed) {
        return (int) Math.floorMod(seed * 0x9E3779B97F4A7C15L >>> 17, (long) SHIFT * 2 + 1) - SHIFT;
    }

    /** Guards keep watch through the night; everyone else sleeps. */
    public static boolean sleeps(Role r) {
        return r != Role.GUARD;
    }

    /**
     * Where a guard's post is, as an offset from the Totem: on a ring 6 blocks out, the camp's guards spread round
     * it by slot, and moved on one place round when it changes post.
     */
    public static int[] post(int slot, int turn) {
        double a = Math.toRadians(45.0 * Math.floorMod(slot * 3 + turn, 8));
        return new int[]{(int) Math.round(Math.cos(a) * 6), (int) Math.round(Math.sin(a) * 6)};
    }

    /** Where a member sits at the fire at dusk or sleeps at night, as an offset from the fire: its own place round it. */
    public static int[] place(int slot, Phase phase) {
        double r = phase == Phase.SLEEP ? 5 : 3;
        double a = Math.toRadians(slot * 60.0 + (phase == Phase.SLEEP ? 30 : 0));
        return new int[]{(int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r)};
    }

    /** How long a member works at one spot before it moves on, in ticks (6 to 12 seconds). */
    public static int workTicks(int roll) {
        return 120 + Math.floorMod(roll, 121);
    }

    /** How long a chief stays at its Totem between walks round its camp, in ticks (20 to 40 seconds). */
    public static int chiefRest(int roll) {
        return 400 + Math.floorMod(roll, 401);
    }

    /** How much bigger a rival chief stands than its members, so it can be picked out of a crowd. */
    public static final double CHIEF_SCALE = 0.25;
}
