package dev.primordia.neoforge.nest;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings for migration and raids (config/primordia-nest-server.toml). */
public final class NestConfig {
    private NestConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue RAIDS;
    public static final ModConfigSpec.BooleanValue MIGRATION;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        RAIDS = b.comment("Wild creatures you've angered sometimes raid your Nest's food store at night, while you are near it.")
                .define("nestRaids", true);
        MIGRATION = b.comment("Reaching evolution levels 2, 3 and 4 gives a Migration Scent that leads to a new Nest site.")
                .define("migration", true);
        SPEC = b.build();
    }

    public static boolean get(ModConfigSpec.BooleanValue v) {
        try {
            return v.get();
        } catch (IllegalStateException e) {
            return v.getDefault();
        }
    }
}
