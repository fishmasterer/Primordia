package dev.primordia.neoforge.client;

import dev.primordia.core.part.GenomeValidator;

import java.util.Set;

/** What the client knows about its own player's progression, kept current by SyncEvolutionPayload. */
public final class ClientState {
    /** The player's own Tide Pool growth and food log (meaningful only while a Spawnling). */
    public static volatile dev.primordia.neoforge.network.SyncSpawnlingPayload spawnling = new dev.primordia.neoforge.network.SyncSpawnlingPayload(0, 0, 0, dev.primordia.core.tidepool.TidePoolRules.MOISTURE_MAX, 0);

    private ClientState() {}

    private static volatile int dna;
    private static volatile Set<String> unlocked = Set.of();

    private static volatile int lifetimeDna;
    /** The complexity cap as the server counts it (-1 until the first sync: then it comes from lifetime DNA alone). */
    static volatile int complexityCap = -1;
    /** Social stance, as this client last asked for it. */
    public static volatile boolean socialStance;
    /** Pack, pack limit and Impress encounter for the HUD (HudStatePayload). */
    /** The tribe strip under the pack roster (Tribe stage). */
    /** The troops this player leads. */
    public static volatile dev.primordia.neoforge.network.PartyHudPayload party = dev.primordia.neoforge.network.PartyHudPayload.NONE;
    public static volatile dev.primordia.neoforge.network.TribeHudPayload tribe = dev.primordia.neoforge.network.TribeHudPayload.NONE;
    public static volatile dev.primordia.neoforge.network.HudStatePayload hud = dev.primordia.neoforge.network.HudStatePayload.EMPTY;
    /** How rivals near you feel, for the marks over their Totems ({@link RivalMoodMarks}). */
    public static volatile dev.primordia.neoforge.network.RivalMoodsPayload rivalMoods = dev.primordia.neoforge.network.RivalMoodsPayload.EMPTY;
    /** Allies lying downed nearby, for the world markers and HUD pointers ({@link DownedMarkers}). */
    public static volatile dev.primordia.neoforge.network.DownedAlliesPayload downed = dev.primordia.neoforge.network.DownedAlliesPayload.EMPTY;
    /** Teammates in this dimension, for their world labels ({@link TeammateMarkers}). */
    public static volatile dev.primordia.neoforge.network.TeammatesPayload teammates = dev.primordia.neoforge.network.TeammatesPayload.EMPTY;

    /** Your town's crews and who wears a name tag, while you are near it ({@link TownWheelScreen}, {@link FriendTags}). */
    public static volatile dev.primordia.neoforge.network.TownPeoplePayload townPeople = dev.primordia.neoforge.network.TownPeoplePayload.NONE;

    /** Whether your pack is in a fight, for the order wheel ({@link WhistleOrdersScreen}). */
    public static volatile dev.primordia.neoforge.network.PackFightPayload packFight = dev.primordia.neoforge.network.PackFightPayload.NONE;

    public static void set(int newDna, Set<String> newUnlocked, int newLifetime) {
        lifetimeDna = newLifetime;
        set(newDna, newUnlocked);
    }

    public static int lifetimeDna() { return lifetimeDna; }

    private static volatile String style = "";
    /** {social acts, predator acts, apex dealt (0 or 1), rivals won, town levels, kinds of planet landed on}. */
    private static volatile java.util.List<Integer> stage = java.util.List.of(0, 0, 0, 0, 0, 0);

    public static void set(int newDna, Set<String> newUnlocked, int newLifetime, String newStyle, java.util.List<Integer> newStage) {
        style = newStyle;
        stage = newStage.size() == 6 ? java.util.List.copyOf(newStage) : java.util.List.of(0, 0, 0, 0, 0, 0);
        set(newDna, newUnlocked, newLifetime);
    }

    public static dev.primordia.core.progress.StageGoals.Style style() { return dev.primordia.core.progress.StageGoals.Style.parse(style); }

    public static int socialActs() { return stage.get(0); }

    public static int predatorActs() { return stage.get(1); }

    public static boolean apexDealt() { return stage.get(2) == 1; }

    /** How far the later stages have grown your body. */
    public static dev.primordia.core.progress.BodyGrowth.Ladder grown() {
        return new dev.primordia.core.progress.BodyGrowth.Ladder(stage.get(3), stage.get(4), stage.get(5));
    }

    /** Your evolution level as shown, 1 to 8. */
    public static int shownLevel() { return grown().level(lifetimeDna); }

    /** How far you are to the next one, 0 to 1. */
    public static double levelProgress() { return grown().progress(lifetimeDna); }

    public static void set(int newDna, Set<String> newUnlocked) {
        dna = newDna;
        unlocked = Set.copyOf(newUnlocked);
    }

    public static int dna() { return dna; }

    public static Set<String> unlocked() { return unlocked; }

    public static GenomeValidator.PlayerContext context() {
        return new GenomeValidator.PlayerContext(unlocked, dna, complexityCap());
    }

    /** The complexity cap, Tribe and Civilization raises included. */
    public static int complexityCap() {
        int cap = complexityCap;
        return cap >= 0 ? cap : dev.primordia.core.progress.CreatureGoals.complexityCapFor(lifetimeDna());
    }
}
