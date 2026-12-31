package dev.primordia.core.progress;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Badges.Badge;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The badges of the four stages before Voyage, in the same three tiers as its own ({@link dev.primordia.core.voyage.Badges}), and their
 * feats (docs/badges.md). They pay DNA once a tier and are worth no points: ranks, tools and fleets are Voyage's alone. The ids are saved. Pure.
 */
public final class StageBadges {
    private StageBadges() {}

    /** One badge and the stage it belongs to. */
    public record Of(String stage, Badge badge) {}

    public static final String POOL_FED = "pool_fed", POOL_HUNTS = "pool_hunts", OLD_ONE = "old_one",
            SPECIES_MET = "species_met", SPECIES_FRIENDS = "species_friends", SPECIES_HUNTED = "species_hunted", PARTS_FOUND = "parts_found", FOSSILS_DUG = "fossils_dug",
            LANDS_SEEN = "lands_seen", ALPHAS = "alphas", CROWN_LANDS = "crown_lands", NEST_RAIDS = "nest_raids",
            TRIBE_SIZE = "tribe_size", HUTS_BUILT = "huts_built", RIVALS_FRIENDS = "rivals_friends", RIVALS_BEATEN = "rivals_beaten", GIANTS = "giants",
            CITIES_FORCE = "cities_force", CITIES_INFLUENCE = "cities_influence", CITIES_TRADE = "cities_trade", TOWN_LEVEL = "town_level", VEHICLES_BUILT = "vehicles_built";

    public static final List<Of> ALL = List.of(
            of(Stage.TIDE_POOL, POOL_FED, 25, 60, 100), // bites in one life; about 100 are full size
            of(Stage.TIDE_POOL, POOL_HUNTS, 5, 25, 75),
            of(Stage.TIDE_POOL, OLD_ONE, 1, 3, 6),
            of(Stage.CREATURE, SPECIES_MET, 10, 25, 50),
            of(Stage.CREATURE, SPECIES_FRIENDS, 3, 10, 25),
            of(Stage.CREATURE, SPECIES_HUNTED, 3, 10, 25),
            of(Stage.CREATURE, PARTS_FOUND, 15, 40, 80),
            of(Stage.CREATURE, FOSSILS_DUG, 1, 5, 15),
            of(Stage.CREATURE, LANDS_SEEN, 5, 15, 30),
            of(Stage.CREATURE, ALPHAS, 1, 3, 8),
            of(Stage.CREATURE, CROWN_LANDS, 1, 4, 12),
            of(Stage.CREATURE, NEST_RAIDS, 1, 5, 15),
            of(Stage.TRIBE, TRIBE_SIZE, 6, 10, 14),
            of(Stage.TRIBE, HUTS_BUILT, 3, 7, 12),
            of(Stage.TRIBE, RIVALS_FRIENDS, 1, 3, 5),
            of(Stage.TRIBE, RIVALS_BEATEN, 1, 3, 5),
            of(Stage.TRIBE, GIANTS, 1, 3, 8),
            of(Stage.CIVILIZATION, CITIES_FORCE, 1, 3, 6),
            of(Stage.CIVILIZATION, CITIES_INFLUENCE, 1, 3, 6),
            of(Stage.CIVILIZATION, CITIES_TRADE, 1, 3, 6),
            of(Stage.CIVILIZATION, TOWN_LEVEL, 1, 3, 5),
            of(Stage.CIVILIZATION, VEHICLES_BUILT, 3, 10, 25));

    private static Of of(String stage, String id, int a, int b, int c) { return new Of(stage, new Badge(id, false, List.of(a, b, c))); }

    public static Optional<Badge> get(String id) {
        for (Of o : ALL) if (o.badge().id().equals(id)) return Optional.of(o.badge());
        return Optional.empty();
    }

    /** DNA for reaching a tier, once. A level of a creature takes 500 and more, so all of these together are about two. */
    public static int dna(int tier) {
        return switch (tier) {
            case 1 -> 5;
            case 2 -> 15;
            case 3 -> 30;
            default -> 0;
        };
    }

    // ---- feats -------------------------------------------------------------------------------------------------

    /** Something hard, done once: an advancement that stays hidden until it is earned, and pays nothing. */
    public enum Feat {
        /** The Old One beaten by one Spawnling. */
        OLD_ONE_ALONE,
        /** From hatching to a tribe without dying. */
        NEVER_FELL,
        /** From hatching to a tribe without a kill. */
        NO_KILLS,
        /** Every rival tribe won with no camp conquered. */
        NO_RAIDS,
        /** Every rival tribe conquered. */
        ALL_RAIDS,
        /** An apex befriended. */
        APEX_FRIEND;

        /** The advancement's path. */
        public String path() { return "feat/" + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** What is left to be earned at the end of the Creature stage by one who fell and killed so often. */
    public static List<Feat> creature(int deaths, int hunts) {
        List<Feat> out = new ArrayList<>();
        if (deaths == 0) out.add(Feat.NEVER_FELL);
        if (hunts == 0) out.add(Feat.NO_KILLS);
        return out;
    }

    /** What is earned at the end of the Tribe stage by a chief who won so many rivals by friendship and so many by force. */
    public static Optional<Feat> tribe(int friends, int beaten, int rivals) {
        if (rivals == 0 || friends + beaten < rivals) return Optional.empty();
        return beaten == 0 ? Optional.of(Feat.NO_RAIDS) : friends == 0 ? Optional.of(Feat.ALL_RAIDS) : Optional.empty();
    }
}
