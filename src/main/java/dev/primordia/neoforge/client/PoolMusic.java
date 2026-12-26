package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.PoolSenses;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The pool's music: six loops of the same length that start together, one heard by a hatchling and one more with each
 * growth step. It plays a while, then rests, so a long swim isn't one loop over and over; a new step always brings it
 * back, so the new layer is heard as you grow.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolMusic {
    private PoolMusic() {}

    /** Ticks it plays (three rounds of the 32-second loop), ticks it rests, and ticks a layer takes to come in or go. */
    private static final int PLAY = 1920, REST = 1500, FADE = 80;
    private static final List<Supplier<SoundEvent>> EVENTS = List.of(PrimordiaSounds.POOL_MUSIC_1, PrimordiaSounds.POOL_MUSIC_2, PrimordiaSounds.POOL_MUSIC_3,
            PrimordiaSounds.POOL_MUSIC_4, PrimordiaSounds.POOL_MUSIC_5, PrimordiaSounds.POOL_MUSIC_6);

    private static final List<Layer> PLAYING = new ArrayList<>();
    /** Ticks left of playing, or of rest when below 0. */
    private static int left = -100, stepWas = -1;
    private static ClientLevel level;

    /** Whether the pool's music has the Music channel: for as long as a Spawnling swims, its rests included, and while it fades. */
    static boolean holds(Minecraft mc) {
        return PoolView.spawnling(mc) != null || !PLAYING.isEmpty();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (mc.level != level) { // the game stops every sound on the way between worlds
            level = mc.level;
            stop();
        }
        LocalPlayer p = PoolView.spawnling(mc);
        int step = p == null ? -1 : TidePool.data(p).step();
        boolean grew = stepWas >= 0 && step > stepWas;
        stepWas = step;
        if (p == null) left = Math.min(left, 0);
        else if (grew && !PLAYING.isEmpty()) left = Math.max(left, PLAY / 3);
        else if (left > 0) left--;
        else if (left < 0 && !grew) left++;
        else if (PLAYING.isEmpty() && !PrimordiaMusic.busy(mc)) {
            left = PLAY;
            for (Supplier<SoundEvent> s : EVENTS) {
                Layer l = new Layer(s.get());
                PLAYING.add(l);
                mc.getSoundManager().play(l);
            }
        }
        if (PLAYING.isEmpty()) return;
        boolean heard = false, wanted = p != null && left > 0 && !PrimordiaMusic.busy(mc);
        for (int i = 0; i < PLAYING.size(); i++) {
            Layer l = PLAYING.get(i);
            l.wanted = wanted && i < PoolSenses.layers(step);
            heard |= l.wanted || l.loudness() > Layer.SILENT;
        }
        if (!heard && (p == null || left <= 0)) {
            stop();
            left = -REST;
        }
    }

    private static void stop() {
        for (Layer l : PLAYING) l.end();
        PLAYING.clear();
    }

    private static final class Layer extends AbstractTickableSoundInstance {
        static final float SILENT = 0.0001f; // a sound at volume 0 is never started
        boolean wanted;

        Layer(SoundEvent e) {
            super(e, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            volume = SILENT;
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public void tick() {
            volume = Mth.clamp(volume + (wanted ? 1f : -1f) / FADE, SILENT, 1);
        }

        float loudness() {
            return volume;
        }

        void end() {
            stop();
        }
    }
}
