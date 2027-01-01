package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.FloatSampleSource;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.Holder;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * Sky's own music in the game: one track while the creature journal is open, one in the creature editor, and two that take
 * turns in space. They play in the Music channel in place of the game's music, and fade in and out. A track that is no
 * longer wanted runs on unheard for a minute, so closing and opening the journal doesn't start it over. (The home screen's
 * theme is in {@link PrimordiaTitleScreen}.)
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PrimordiaMusic {
    private PrimordiaMusic() {}

    /** Ticks a fade takes, a silenced track is kept for, and the quiet between two space tracks. */
    private static final int FADE = 30, KEEP = 1200, GAP = 300;

    private static final Track JOURNAL = new Track(true, PrimordiaSounds.JOURNAL_MUSIC);
    private static final Track EDITOR = new Track(true, PrimordiaSounds.EDITOR_MUSIC);
    private static final Track SPACE = new Track(false, PrimordiaSounds.SPACE_MUSIC_1, PrimordiaSounds.SPACE_MUSIC_2);
    private static final Track[] ALL = {JOURNAL, EDITOR, SPACE};

    private static Music hush;
    private static ClientLevel level;

    /** The track that fits what the player is doing, or null to leave it to the game. */
    private static Track wanted(Minecraft mc) {
        if (mc.level == null || mc.player == null || VictoryMusic.holds()) return null;
        if (mc.screen instanceof JournalScreen) return JOURNAL;
        if (mc.screen instanceof EditorScreen) return EDITOR;
        return inSpace(mc) ? SPACE : null;
    }

    /** Whether one of these plays, or should: the pool's own music ({@link PoolMusic}) waits for it. */
    static boolean busy(Minecraft mc) {
        return wanted(mc) != null;
    }

    /** Out in the Deep, or inside a ship that is. */
    private static boolean inSpace(Minecraft mc) {
        if (Deep.is(mc.level)) return true;
        VoyagePayloads.Ride r = Interiors.is(mc.level) ? RideClient.now() : null;
        return r != null && r.is(VoyagePayloads.Ride.SPACE);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        // The game stops every sound on the way between dimensions, a ship's own door included.
        boolean moved = mc.level != level;
        level = mc.level;
        Track want = wanted(mc);
        for (Track t : ALL) t.tick(mc, t == want, moved);
    }

    /** Keeps the game's own music quiet while one of these plays, and for a while after. Null would start it the moment this ends. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void music(SelectMusicEvent e) {
        boolean ours = wanted(Minecraft.getInstance()) != null;
        for (Track t : ALL) ours |= t.heard();
        ours |= VictoryMusic.holds() || PoolMusic.holds(Minecraft.getInstance());
        if (!ours) return;
        if (hush == null) hush = new Music(Holder.direct(SoundEvents.EMPTY), 6000, 12000, true);
        e.setMusic(hush);
    }

    /** One place's music: a single track over and over, or several in turn that pick up where they were left. */
    private static final class Track {
        private final Supplier<SoundEvent>[] events;
        private final boolean loops;
        private int next, wait, unheard;
        /** How far into the current track it is, in ticks. */
        private int at;
        private Playing playing;

        @SafeVarargs
        Track(boolean loops, Supplier<SoundEvent>... events) {
            this.loops = loops;
            this.events = events;
        }

        boolean heard() {
            return playing != null && playing.loudness() > Playing.SILENT;
        }

        void tick(Minecraft mc, boolean wanted, boolean moved) {
            if (playing != null && (moved || !mc.getSoundManager().isActive(playing))) {
                if (!moved && !loops) { // it ran to its end
                    next = (next + 1) % events.length;
                    at = 0;
                    wait = GAP;
                }
                if (moved) playing.end();
                playing = null;
            }
            if (moved) wait = 0;
            if (wait > 0) wait--;
            if (playing != null) {
                at++;
                playing.wanted = wanted;
                unheard = heard() ? 0 : unheard + 1;
                if (!wanted && unheard > KEEP) {
                    playing.end();
                    playing = null;
                }
            } else if (wanted && wait == 0) {
                if (loops) at = 0;
                unheard = 0;
                wait = 20; // with the music turned off nothing starts: don't ask every tick
                mc.getSoundManager().play(playing = new Playing(events[next].get(), loops, at));
            }
        }
    }

    private static final class Playing extends AbstractTickableSoundInstance {
        static final float SILENT = 0.0001f; // a sound at volume 0 is never started
        private final int from;
        boolean wanted = true;

        Playing(SoundEvent e, boolean loops, int from) {
            super(e, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            this.from = from;
            looping = loops;
            delay = 0;
            volume = SILENT;
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public void tick() {
            volume = Mth.clamp(volume + (wanted ? 1f : -1f) / FADE, SILENT, 1);
        }

        /** How far the fade is. {@code getVolume} needs the sound file, which there is none of when the sound system didn't start (no audio device): it crashed. */
        float loudness() {
            return volume;
        }

        void end() {
            stop();
        }

        /** Starts part way in by decoding and dropping what was already heard, off the game's thread. */
        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean loops) {
            CompletableFuture<AudioStream> stream = super.getStream(buffers, sound, loops);
            return from == 0 ? stream : stream.thenApplyAsync(s -> skip(s, from), net.minecraft.Util.nonCriticalIoPool());
        }

        private static AudioStream skip(AudioStream s, int ticks) {
            if (!(s instanceof FloatSampleSource samples)) return s;
            long[] left = {(long) (s.getFormat().getSampleRate() * s.getFormat().getChannels() * (ticks / 20.0))};
            try {
                while (left[0] > 0 && samples.readChunk(v -> left[0]--)) { }
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
            return s;
        }
    }
}
