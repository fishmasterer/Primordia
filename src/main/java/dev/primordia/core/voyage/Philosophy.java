package dev.primordia.core.voyage;

import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Who your earlier lives made you (Galaxy phase 8). The paths of the four stages before Voyage settle it once, on
 * entering Voyage, and it never changes after. Each philosophy has one ship power and leans one way with the empires.
 * Pure; the game side is {@code neoforge.voyage.Deeds} and {@code ShipPowers}. Names are placeholders.
 */
public enum Philosophy {
    SHEPHERD(Path.PEACEFUL, "Shepherd", Set.of("devout", "minstrel"), Set.of("warlike")),
    WARDEN(Path.PEACEFUL, "Warden", Set.of("builder", "warden"), Set.of("warlike")),
    MERCHANT(Path.MIDDLE, "Merchant", Set.of("trader", "envoy"), Set.of("devout")),
    SCHOLAR(Path.MIDDLE, "Scholar", Set.of("builder", "scholar"), Set.of("warlike")),
    CONQUEROR(Path.AGGRESSIVE, "Conqueror", Set.of("warlike"), Set.of("devout", "warden")),
    ZEALOT(Path.AGGRESSIVE, "Zealot", Set.of("devout"), Set.of("trader", "envoy")),
    WANDERER(Path.NONE, "Wanderer", Set.of(), Set.of());

    /** The stages that count, in order. */
    public static final List<String> STAGES = List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION);
    /** What an empire whose temperament matches starts with on top, and what an opposite one starts with less. */
    public static final int LIKED = 10, DISLIKED = -5;

    // ---- the ship powers' numbers ----
    /** Shepherd: how far the calm reaches and how long it lasts. */
    public static final int CALM_RANGE = 48, CALM_SECONDS = 30;
    /** Warden: how far wild creatures turn friendly. It lasts a game day. */
    public static final int FRIEND_RANGE = 32;
    /** Merchant: emeralds for each Trade Post sold at, and the most paid at once. */
    public static final int POST_EMERALDS = 8, MOST_EMERALDS = 64;
    /** Scholar: stars within this many times the drive's range are charted. */
    public static final int CHART_RANGE = 2;
    /** Conqueror: how many raiders come and how long they stay. */
    public static final int RAIDERS = 3, RAIDER_SECONDS = 60;
    /** Zealot: how near a war party must be, and how long it fights for you. */
    public static final int TURN_RANGE = 64, TURN_SECONDS = 30;

    public final Path path;
    public final String displayName;
    /** The temperaments (an empire's trait id) that take to this philosophy, and those that don't. */
    public final Set<String> likes, dislikes;

    Philosophy(Path path, String displayName, Set<String> likes, Set<String> dislikes) {
        this.path = path;
        this.displayName = displayName;
        this.likes = likes;
        this.dislikes = dislikes;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Optional<Philosophy> byId(String id) {
        for (Philosophy p : values()) if (p.id().equals(id)) return Optional.of(p);
        return Optional.empty();
    }

    /**
     * The philosophy four paths make. All four alike give the pure one; the commonest path, with at least two marks
     * and more than any other, gives the mixed one; anything else is a Wanderer. {@link Path#NONE} is a missing mark.
     */
    public static Philosophy of(List<Path> paths) {
        Map<Path, Integer> n = new EnumMap<>(Path.class);
        for (Path p : paths) if (p != Path.NONE) n.merge(p, 1, Integer::sum);
        Path top = commonest(n);
        if (top == Path.NONE || n.get(top) < 2) return WANDERER;
        boolean all = n.get(top) == STAGES.size();
        return switch (top) {
            case PEACEFUL -> all ? SHEPHERD : WARDEN;
            case MIDDLE -> all ? MERCHANT : SCHOLAR;
            case AGGRESSIVE -> all ? CONQUEROR : ZEALOT;
            case NONE -> WANDERER;
        };
    }

    /** The path with more than any other, or NONE for a tie or nothing. */
    private static Path commonest(Map<Path, Integer> n) {
        Path top = Path.NONE;
        int most = 0;
        boolean tie = false;
        for (var e : n.entrySet()) {
            if (e.getValue() == most) tie = true;
            else if (e.getValue() > most) { top = e.getKey(); most = e.getValue(); tie = false; }
        }
        return tie ? Path.NONE : top;
    }

    /**
     * The four paths, in the order of {@link #STAGES}: three from the Lineage's marks and Civilization's from how the
     * town won its cities, since that stage leaves no mark.
     */
    public static List<Path> paths(List<LineageRules.Row> lineage, Collection<HeldKind> cities) {
        List<Path> out = new ArrayList<>();
        for (String stage : STAGES)
            out.add(stage.equals(Stage.CIVILIZATION) ? civilization(cities)
                    : lineage.stream().filter(r -> r.stage().equals(stage)).map(r -> Path.of(r.mark())).findFirst().orElse(Path.NONE));
        return out;
    }

    /** Civilization's path: the way most of the town's cities were won. Joined and charter cities don't count. */
    public static Path civilization(Collection<HeldKind> cities) {
        Map<Path, Integer> n = new EnumMap<>(Path.class);
        for (HeldKind k : cities) if (Path.of(k) != Path.NONE) n.merge(Path.of(k), 1, Integer::sum);
        return commonest(n);
    }

    /** What a first meeting with an empire of this temperament adds to the meter. */
    public int standing(String temperament) {
        return likes.contains(temperament) ? LIKED : dislikes.contains(temperament) ? DISLIKED : 0;
    }

    /** The Merchant's draw for having sold at this many Trade Posts. */
    public static int emeralds(int posts) {
        return Math.min(MOST_EMERALDS, Math.max(0, posts) * POST_EMERALDS);
    }

    /** Whether a power used on {@code lastDay} (-1 for never) is ready on {@code day}. */
    public static boolean ready(long lastDay, long day) {
        return lastDay < 0 || day != lastDay;
    }
}
