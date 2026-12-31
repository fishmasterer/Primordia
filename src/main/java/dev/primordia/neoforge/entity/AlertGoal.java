package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.companion.SenseRules;
import dev.primordia.core.companion.SenseRules.Sense;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * It has noticed danger its owner hasn't ({@link PackSenses}): it stops, makes one short sound and stares that way, with a
 * glance back at its owner. One that sees it stands stock still; one that hears it tips its head and listens.
 */
final class AlertGoal extends Goal {
    /** An owner who walks on this far isn't kept waiting for. */
    private static final double TOO_FAR = 10;

    private final CreatureEntity c;
    @Nullable private PackSenses.Cue cue;
    private int ticks;

    AlertGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        cue = PackSenses.cue(c);
        return cue != null && c.getOwner() instanceof ServerPlayer p && PackSenses.able(c, p);
    }

    @Override
    public boolean canContinueToUse() {
        return cue != null && PackSenses.cue(c) == cue && c.getOwner() instanceof ServerPlayer p && PackSenses.able(c, p) && c.distanceTo(p) <= TOO_FAR;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void start() {
        ticks = 0;
        c.getNavigation().stop();
        c.talk(cue.sense() == Sense.EARS ? BodyTalk.WATCH : BodyTalk.ALERT, 0);
        Voices.say(c, Voice.Utterance.GROWL);
    }

    @Override
    public void stop() {
        if (c.talk() == BodyTalk.WATCH || c.talk() == BodyTalk.ALERT) c.talk(BodyTalk.NONE, 0);
        cue = null;
    }

    @Override
    public void tick() {
        if (cue == null) return;
        int t = ticks++;
        LivingEntity owner = c.getOwner();
        boolean glance = owner != null && t >= SenseRules.GLANCES_AT && t < SenseRules.GLANCES_AT + SenseRules.GLANCES;
        c.getLookControl().setLookAt(glance ? owner : cue.danger(), 30, 30);
    }
}
