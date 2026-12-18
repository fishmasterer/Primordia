package dev.primordia.neoforge.social;

import dev.primordia.core.social.Memory;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.wild.FoodChains;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

/**
 * What single wild creatures remember of single players (rules in {@link Memory}; the numbers are on the creature,
 * {@link CreatureEntity#memoryOf}). This is where good and bad turns are written down, witnesses included, and where
 * a wild creature is petted.
 */
public final class Memories {
    private Memories() {}

    /** Writes a turn into {@code c}'s memory of {@code p} and tells the player when the animal's feeling changes. */
    public static void note(CreatureEntity c, ServerPlayer p, int delta) {
        if (c.isTame() || c.level().isClientSide || p.gameMode.isCreative() || p.isSpectator()) return;
        Memory.Feeling before = Memory.feeling(c.memoryOf(p));
        c.setMemoryOf(p, Memory.change(c.memoryOf(p), delta));
        Memory.Feeling after = Memory.feeling(c.memoryOf(p));
        if (after == before) return;
        if (after == Memory.Feeling.TRUSTS)
            p.displayClientMessage(Notify.text("social.memory.trusts", c.getName().getString()).withStyle(ChatFormatting.GREEN), true);
        else if (after == Memory.Feeling.FEARS)
            p.displayClientMessage(Notify.text("social.memory.fears", c.getName().getString()).withStyle(ChatFormatting.RED), true);
    }

    /** {@code p} did something to {@code victim}: every other wild member of its herd close enough to see remembers. */
    public static void witnessed(CreatureEntity victim, ServerPlayer p, int delta) {
        for (CreatureEntity m : victim.level().getEntitiesOfClass(CreatureEntity.class, victim.getBoundingBox().inflate(Memory.WITNESS_RANGE),
                m -> m != victim && m.isAlive() && !m.isTame() && FoodChains.sameHerd(victim, m)))
            note(m, p, delta);
    }

    /**
     * Sneak and right-click a wild creature with an empty hand. One that trusts you (or whose kind is Friendly)
     * lets you: it settles if it was frightened and trusts you a little more. Any other shies away.
     *
     * @return true if it let itself be petted
     */
    public static boolean pet(ServerPlayer p, CreatureEntity c) {
        if (!Memory.letsYouPet(Social.band(p, c), c.memoryOf(p))) {
            p.displayClientMessage(Notify.text("social.memory.not_trusted", c.getName().getString()), true);
            if (c.getTarget() == null) FoodChains.spook(c, p);
            return false;
        }
        FoodChains.settle(c);
        c.remember();
        long now = c.level().getGameTime();
        if (now < c.petReadyAt) return true; // still enjoying the last one
        c.petReadyAt = now + Memory.PET_GAP_TICKS;
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
        c.level().broadcastEntityEvent(c, (byte) 7); // hearts
        note(c, p, Memory.PETTED);
        return true;
    }
}
