package dev.thumbwise;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/thumbwise-client.toml, and the mod's Config button in the game. */
public final class Settings {
    private Settings() {}

    public enum When { PHONE, ALWAYS, NEVER }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<When> WHEN;
    public static final ModConfigSpec.BooleanValue HOLD_ATTACK, NEAR_MISSES, AUTO_JUMP, BLOCK_ROWS, REACH_AROUND;
    public static final ModConfigSpec.DoubleValue NEAR_ANGLE;

    static {
        var b = new ModConfigSpec.Builder();
        WHEN = b.comment("When the mod does anything: PHONE while a phone is connected, ALWAYS, or NEVER.").translation("thumbwise.config.when").defineEnum("when", When.PHONE);
        HOLD_ATTACK = b.comment("Holding attack on a creature goes on hitting, each time the weapon is ready.").translation("thumbwise.config.holdAttack").define("holdAttack", true);
        NEAR_MISSES = b.comment("A hit that just misses a creature counts.").translation("thumbwise.config.nearMisses").define("nearMisses", true);
        NEAR_ANGLE = b.comment("How far off a hit may be, in degrees.").translation("thumbwise.config.nearAngle").defineInRange("nearAngle", 6.0, 0, 20);
        AUTO_JUMP = b.comment("Turns on the game's own auto-jump while the mod is at work.").translation("thumbwise.config.autoJump").define("autoJump", true);
        BLOCK_ROWS = b.comment("Holding use with a block lays a straight row as fast as you move.").translation("thumbwise.config.blockRows").define("blockRows", true);
        REACH_AROUND = b.comment("Placing at the air just past the block you stand on puts a block there.").translation("thumbwise.config.reachAround").define("reachAround", true);
        SPEC = b.build();
    }
}
