package dev.primordia.neoforge.client;

import dev.primordia.core.battle.Impact;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.BlowPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;

/**
 * The noise of a melee under its single blows: it comes from where most of them land and grows with how many do, so that a line that gives way is
 * heard to move. Before anyone could tell that it goes round, another take fades in over it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class MeleeDin {
    private MeleeDin() {}

    /** What is left after a tick of what blows add up to: one counts for about a second and a half. */
    private static final double FADES = 0.967;
    /** How much has to go on for any noise, and for all of it: some twelve blows a second near by. */
    private static final double SOME = 3, ALL = 18;
    /** Ticks a take plays at least, up to twice that, and how long it takes to come or go. */
    private static final int TAKE = 260, SWAP = 50;
    private static final float LOUDEST = 0.75f;

    private static double much;
    private static Vec3 at = Vec3.ZERO;
    @Nullable private static Loop loop;

    static void heard(BlowPayload msg) {
        var level = Minecraft.getInstance().level;
        if (level == null || msg.impact().kind() == Impact.Kind.PUSHED) return;
        Entity to = level.getEntity(msg.to());
        if (to == null) return;
        much++;
        at = much < 2 ? to.position() : at.lerp(to.position(), 1 / Math.min(much, 12));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            much = 0;
            loop = null;
        }
        if (mc.level == null || mc.isPaused()) return;
        much *= FADES;
        if (loop != null && (loop.isStopped() || loop.left <= 0)) loop = null; // the old one goes on fading by itself
        if (loop == null && much > SOME) mc.getSoundManager().play(loop = new Loop());
    }

    private static final class Loop extends AbstractTickableSoundInstance {
        private int left;
        private float level;

        Loop() {
            super(PrimordiaSounds.BATTLE_DIN.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            volume = 0.0001f; // a sound at volume 0 is never started
            pitch = 0.92f + 0.16f * random.nextFloat();
            left = TAKE + random.nextInt(TAKE);
            x = at.x;
            y = at.y;
            z = at.z;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            left--;
            double loud = left <= 0 ? 0 : Math.sqrt(Mth.clamp((much - SOME / 2) / (ALL - SOME / 2), 0, 1));
            level = Mth.approach(level, (float) loud, 1f / SWAP);
            volume = Math.max(0.0001f, level * LOUDEST);
            x = Mth.lerp(0.1, x, at.x);
            y = Mth.lerp(0.1, y, at.y + 1);
            z = Mth.lerp(0.1, z, at.z);
            if (level <= 0 && (left <= 0 || much < SOME / 4)) stop();
        }
    }
}
