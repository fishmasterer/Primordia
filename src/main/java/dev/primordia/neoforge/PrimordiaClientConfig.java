package dev.primordia.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (config/primordia-client.toml). */
public final class PrimordiaClientConfig {
    private PrimordiaClientConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SHOW_ARMOUR;
    public static final ModConfigSpec.BooleanValue FIRST_PERSON_LIMB;
    public static final ModConfigSpec.BooleanValue SCREEN_SHAKE;
    public static final ModConfigSpec.ConfigValue<String> KEY_NAMES_SHOWN;
    public static final ModConfigSpec.BooleanValue INSTINCT_PROMPTS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        SHOW_ARMOUR = b.comment("Draw worn armour on creature bodies. It still protects when hidden.").define("showArmour", true);
        FIRST_PERSON_LIMB = b.comment("Show your forelimb or jaw in first person instead of an empty view.").define("firstPersonLimb", true);
        SCREEN_SHAKE = b.comment("Shake the camera a little when your lunge lands or a roar goes off. Also scaled by vanilla's Damage Tilt setting.")
                .define("screenShake", true);
        INSTINCT_PROMPTS = b.comment("Show short instinct prompts above the hotbar when you seem stuck. Each stops for good once you have done the thing.")
                .define("instinctPrompts", true);
        KEY_NAMES_SHOWN = b.comment("How many times each ability and display slot has shown its name on a key press (it stops at 3). Clear it to see the names again.")
                .define("keyNamesShown", "");
        SPEC = b.build();
    }
}
