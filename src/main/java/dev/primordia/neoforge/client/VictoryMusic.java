package dev.primordia.neoforge.client;

import dev.primordia.core.crown.VictoryTune;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.network.ArenaWonPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * The tune in an arena that is won, while its players wait to be taken home. It starts once the apex has fallen, or after the scene in
 * which its move is given, and is as long as the wait that is left ({@link VictoryTune}). No other music plays until they are home.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class VictoryMusic {
    private VictoryMusic() {}

    /** Ticks a scene that is due may come late; ticks the tune takes to fade if it isn't over when they go. */
    private static final int LATE = 10, FADE = 20;
    private static final List<Supplier<SoundEvent>> EVENTS = List.of(PrimordiaSounds.VICTORY_MUSIC_1, PrimordiaSounds.VICTORY_MUSIC_2, PrimordiaSounds.VICTORY_MUSIC_3);

    /** Where it was won, or null while there is nothing to play for. */
    private static ClientLevel level;
    private static int settles, left;
    private static boolean started;

    public static void told(ArenaWonPayload m) {
        level = Minecraft.getInstance().level;
        settles = m.settles() + LATE;
        left = m.left();
        started = false;
    }

    /** Whether the Music channel is kept for it: from the win until they are home. */
    static boolean holds() { return level != null; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (level == null || mc.isPaused()) return;
        if (mc.level != level || --left < -FADE * 2) { // the game stops every sound on the way between worlds
            level = null;
            return;
        }
        if (settles > 0) settles--;
        if (started || settles > 0 || MomentPlayer.playing()) return;
        started = true;
        int which = VictoryTune.pick(left);
        if (which >= 0) mc.getSoundManager().play(new Tune(EVENTS.get(which).get()));
    }

    private static final class Tune extends AbstractTickableSoundInstance {
        private final ClientLevel at = level;

        Tune(SoundEvent e) {
            super(e, SoundSource.MUSIC, SoundInstance.createUnseededRandom());
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public void tick() {
            if (level != at || left <= 0) stop();
            else volume = Math.min(1, left / (float) FADE);
        }
    }
}
