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
 *
 * <p>Spore first (parity brief D1): each one is one of Spore's archetypes and its power is that archetype's, doing what
 * Spore's does; a power of ours may sit beside it. See {@link #archetype}.
 */
public enum Philosophy {
    SHEPHERD(Path.PEACEFUL, "Shepherd", Set.of("devout", "minstrel"), Set.of("warlike")),
    WARDEN(Path.PEACEFUL, "Warden", Set.of("builder", "warden"), Set.of("warlike")),
    MERCHANT(Path.MIDDLE, "Merchant", Set.of("trader", "envoy"), Set.of("devout")),
    SCHOLAR(Path.MIDDLE, "Scholar", Set.of("builder", "scholar"), Set.of("warlike")),
    CONQUEROR(Path.AGGRESSIVE, "Conqueror", Set.of("warlike"), Set.of("devout", "warden")),
    ZEALOT(Path.AGGRESSIVE, "Zealot", Set.of("devout"), Set.of("trader", "envoy")),
    /** Peaceful and middle, two of each. */
    BARD(Path.PEACEFUL, "Bard", Set.of("minstrel", "envoy"), Set.of("warlike")),
    /** Peaceful and aggressive, two of each. */
    KNIGHT(Path.AGGRESSIVE, "Knight", Set.of("warden", "warlike"), Set.of("minstrel")),
    /** Middle and aggressive, two of each. */
    DIPLOMAT(Path.MIDDLE, "Diplomat", Set.of("envoy", "trader"), Set.of("warlike")),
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
    /** Merchant: money for each Trade Post sold at, and the most paid at once. */
    public static final int POST_PAYS = 8, MOST_PAID = 64;
    /** Scholar: stars within this many times the drive's range are charted. */
    public static final int CHART_RANGE = 2;
    /** Conqueror: how many raiders come and how long they stay. */
    public static final int RAIDERS = 3, RAIDER_SECONDS = 60;
    /** Zealot: how near a war party must be, and how long it fights for you. */
    public static final int TURN_RANGE = 64, TURN_SECONDS = 30;
    /** Shepherd (Ecologist's Safari Vacuum): how far it reaches, and how many of each species come up. */
    public static final int SAFARI_RANGE = 96, SAFARI_PAIR = 2;
    /** Bard (Soothing Song): how far from the pilot's star an empire's star is near, in map units (its standing is the {@code song} deed's). */
    public static final int SONG_RANGE = 40;
    /** Knight (Summon Mini-U): how long the ship stays. */
    public static final int ESCORT_SECONDS = 180;
    /** Diplomat (Static Cling): how far it reaches and how long what it holds stays held. */
    public static final int CLING_RANGE = 64, CLING_SECONDS = 20;
    /** Scientist's Gravitation Wave: how near the pilot an empire's post must be to be levelled, in blocks. */
    public static final int WAVE_RANGE = 96;
    /** Zealot's Fanatical Frenzy: days the town must play before it may turn another star. */
    public static final int FRENZY_REST_DAYS = 5;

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
        if (top == Path.NONE && n.size() == 2 && n.values().stream().allMatch(v -> v == 2)) {
            boolean peace = n.containsKey(Path.PEACEFUL), middle = n.containsKey(Path.MIDDLE);
            return peace && middle ? BARD : peace ? KNIGHT : DIPLOMAT;
        }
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

    /** Spore's archetype this one is, by its {@code cEmpire::eArchetype} name; empty for the Wanderer, which is ours. */
    public String archetype() {
        return switch (this) {
            case SHEPHERD -> "Ecologist";
            case WARDEN -> "Shaman";
            case MERCHANT -> "Trader";
            case SCHOLAR -> "Scientist";
            case CONQUEROR -> "Warrior";
            case ZEALOT -> "Zealot";
            case BARD -> "Bard";
            case KNIGHT -> "Knight";
            case DIPLOMAT -> "Diplomat";
            case WANDERER -> "";
        };
    }

    /**
     * Whether a power that acts on a planet's own (Fanatical Frenzy, Raider Rally, Gravitation Wave, Static Cling) may
     * be used there: never where another town has a colony or claim, nor at a star a town holds. No bought PvP.
     */
    public static boolean mayStrike(boolean otherTownThere, boolean townHoldsStar) {
        return !otherTownThere && !townHoldsStar;
    }

    /** What a first meeting with an empire of this temperament adds to the meter. */
    public int standing(String temperament) {
        return likes.contains(temperament) ? LIKED : dislikes.contains(temperament) ? DISLIKED : 0;
    }

    /** The Merchant's draw for having sold at this many Trade Posts. */
    public static int merchantPays(int posts) {
        return Math.min(MOST_PAID, Math.max(0, posts) * POST_PAYS);
    }

    /** Whether a power used on {@code lastDay} (-1 for never) is ready on {@code day}. */
    public static boolean ready(long lastDay, long day) {
        return lastDay < 0 || day != lastDay;
    }
}
