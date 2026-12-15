package dev.primordia.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings (config/primordia-server.toml; a copy in a world's serverconfig folder overrides it for that world). All default to peaceful co-op. */
public final class PrimordiaConfig {
    private PrimordiaConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue CREATURE_PVP;
    public static final ModConfigSpec.BooleanValue TEAM_SHARED_DNA;
    public static final ModConfigSpec.IntValue MAX_PACK;
    public static final ModConfigSpec.IntValue DOWNED_SECONDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        CREATURE_PVP = b.comment("Let pack creatures attack other players and their creatures.").define("creaturePvp", false);
        TEAM_SHARED_DNA = b.comment("Split DNA a player earns evenly with their online teammates (scoreboard teams).")
                .define("teamSharedDna", false);
        MAX_PACK = b.comment("Most befriended creatures that can follow one player (your evolution level allows 2 to 5).").defineInRange("maxPack", 5, 0, 12);
        DOWNED_SECONDS = b.comment("How long a downed player or pack creature waits for a revive before dying.")
                .defineInRange("downedSeconds", 30, 5, 300);
        SPEC = b.build();
    }

    /** Reads a value, falling back to its default before the config is loaded (e.g. very early, or in tests). */
    public static <T> T get(ModConfigSpec.ConfigValue<T> v) {
        try {
            return v.get();
        } catch (IllegalStateException e) {
            return v.getDefault();
        }
    }
}
