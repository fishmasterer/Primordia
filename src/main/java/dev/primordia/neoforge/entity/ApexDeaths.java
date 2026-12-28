package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.DeathMotion;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Server side: what is heard as an apex dies, timed to {@link DeathMotion}. What is seen of it, each client draws for itself. */
final class ApexDeaths {
    private ApexDeaths() {}

    static void sound(CreatureEntity boss, String body, int tick) {
        if (tick == DeathMotion.lands(body, true)) say(boss, PrimordiaSounds.STOMP.get(), 1.6f, 0.45f);
        if ("mantis".equals(body)) switch (tick) {
            case 36 -> say(boss, PrimordiaSounds.APEX_MANTIS_SCYTHE.get(), 2, 0.7f); // both of them into the ground
            case 55 -> say(boss, PrimordiaSounds.APEX_MANTIS_SCYTHE.get(), 1.2f, 1.3f); // one of them out again
            default -> {}
        }
        if ("bellow".equals(body) && tick == 36) say(boss, PrimordiaSounds.APEX_BELLOW_ROAR.get(), 1.6f, 0.7f); // the one that breaks
        if ("mire".equals(body)) switch (tick) {
            case 26 -> say(boss, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.2f, 0.5f);
            case 48 -> say(boss, SoundEvents.FROG_LONG_JUMP, 2, 0.35f);
            case 55 -> say(boss, SoundEvents.FROG_LONG_JUMP, 1, 0.3f);
            case 85 -> say(boss, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1, 0.8f);
            case 97 -> say(boss, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.4f, 0.6f);
            default -> {}
        }
    }

    // Not playSound: a dying creature may be silent already.
    private static void say(CreatureEntity boss, SoundEvent what, float loud, float pitch) {
        boss.level().playSound(null, boss.getX(), boss.getY(), boss.getZ(), what, boss.getSoundSource(), loud, pitch);
    }
}
