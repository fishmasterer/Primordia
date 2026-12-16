package dev.primordia.core.stage;

import java.util.List;
import java.util.Optional;

/**
 * One evolution stage. The list is the single place the stage order lives; see ROADMAP.md, "Later stages".
 *
 * @param id       saved id ("creature", "tribe", ...); never rename one, saves and species records hold it
 * @param title    display name
 * @param next     the stage this one leads to, "" for the last
 * @param playable whether the stage is built yet. Finishing a stage whose next stage isn't playable records the
 *                 completion and keeps the player where they are; they move on once that stage ships.
 * @param optional whether the stage can be skipped (the Tide Pool is chosen at a Nest, not required)
 * @param entry    how a player gets into this stage once the one before is finished
 */
public record Stage(String id, String title, String next, boolean playable, boolean optional, Entry entry) {
    /**
     * How a stage starts. {@link #AUTO} stages start the moment the stage before ends (crawling ashore from the Tide
     * Pool makes you a creature). {@link #ACT} stages start only when the player does the act (placing a Totem for
     * Tribe, later a Town Hall): finishing the stage before only unlocks them, the way Terraria's hardmode waits until
     * you choose to fight the Wall of Flesh. So shipping a new ACT stage moves no one.
     */
    public enum Entry { AUTO, ACT }

    public static final String NONE = "none", TIDE_POOL = "tide_pool", CREATURE = "creature", TRIBE = "tribe",
            CIVILIZATION = "civilization", VOYAGE = "voyage";

    /** Every stage, in play order. Players who have not hatched yet are in {@link #NONE}, which is not listed. */
    public static final List<Stage> ALL = List.of(
            new Stage(TIDE_POOL, "Tide Pool", CREATURE, true, true, Entry.AUTO),
            new Stage(CREATURE, "Creature", TRIBE, true, false, Entry.AUTO),
            new Stage(TRIBE, "Tribe", CIVILIZATION, false, false, Entry.ACT),
            new Stage(CIVILIZATION, "Civilization", VOYAGE, false, false, Entry.ACT),
            new Stage(VOYAGE, "Voyage", "", false, false, Entry.ACT));

    public static Optional<Stage> byId(String id) {
        for (Stage s : ALL) if (s.id.equals(id)) return Optional.of(s);
        return Optional.empty();
    }

    public static boolean known(String id) {
        return NONE.equals(id) || byId(id).isPresent();
    }

    /** Position in {@link #ALL}; -1 for "none" or an unknown id. */
    public static int order(String id) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).id.equals(id)) return i;
        return -1;
    }

    public Optional<Stage> nextStage() {
        return byId(next);
    }
}
