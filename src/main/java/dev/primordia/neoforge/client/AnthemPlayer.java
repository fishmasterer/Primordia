package dev.primordia.neoforge.client;

import dev.primordia.core.civ.Anthem;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.network.AnthemPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Plays towns' anthems and their vehicles' horns ({@link Anthem}) with the game's own sounds, quieter further off, as loud
 * as the {@code anthemVolume} setting says. One anthem sounds at a time, and a town that was turned off is never heard.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class AnthemPlayer {
    private AnthemPlayer() {}

    /** The tick a tune breaks off at as a city is lost. */
    public static final int BREAKS = 52;
    /** The ticks before that in which it goes out under the sound of it breaking. */
    public static final int FADES = 20;

    /** A tune under way. {@code at} is null for one played to its writer alone. */
    private static final class Tune {
        final List<Anthem.Hit> hits;
        final Vec3 at;
        final boolean horn;
        boolean breaks;
        int tick, next;

        Tune(List<Anthem.Hit> hits, Vec3 at, boolean horn) {
            this.hits = hits;
            this.at = at;
            this.horn = horn;
        }
    }

    private static final List<Tune> PLAYING = new ArrayList<>();

    /** The server says a tune is played near. */
    public static void hear(AnthemPayloads.Play msg) {
        if (muted(msg.place()) || !msg.horn() && PLAYING.stream().anyMatch(t -> !t.horn)) return;
        Anthem.decode(msg.tune()).ifPresent(a -> PLAYING.add(new Tune(msg.horn() ? a.horn() : a.hits(), msg.pos().getCenter(), msg.horn())));
    }

    /** A town's tune that breaks off halfway, in place of any that sounds. */
    public static void broken(AnthemPayloads.Play msg) {
        if (muted(msg.place())) return;
        PLAYING.removeIf(t -> !t.horn);
        Anthem.decode(msg.tune()).ifPresent(a -> {
            Tune t = new Tune(a.hits().stream().filter(h -> h.tick() < BREAKS).toList(), msg.pos().getCenter(), false);
            t.breaks = true;
            PLAYING.add(t);
        });
    }

    /** Plays a tune to its writer, in place of any that sounds. */
    static void preview(Anthem a) {
        PLAYING.clear();
        PLAYING.add(new Tune(a.hits(), null, false));
    }

    /** One sound of a tune to this player alone, for who keeps the time themselves. */
    public static void note(Anthem.Hit h) { sound(Minecraft.getInstance(), new Tune(List.of(), null, false), h); }

    /** Stops the tune being tried out. */
    static void stop() {
        PLAYING.removeIf(t -> t.at == null);
    }

    /** The step the tune being tried out is on, or -1. */
    static int step(Anthem a) {
        for (Tune t : PLAYING) if (t.at == null) return t.tick / a.tempo().ticks % Anthem.STEPS;
        return -1;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (PLAYING.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            PLAYING.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Iterator<Tune> i = PLAYING.iterator(); i.hasNext(); ) {
            Tune t = i.next();
            while (t.next < t.hits.size() && t.hits.get(t.next).tick() <= t.tick) sound(mc, t, t.hits.get(t.next++));
            t.tick++;
            if (t.next >= t.hits.size()) i.remove();
        }
    }

    private static void sound(Minecraft mc, Tune t, Anthem.Hit h) {
        double near = t.at == null ? 1 : 1 - mc.player.position().distanceTo(t.at) / (Anthem.RANGE + 8.0);
        float volume = (float) (h.volume() * near * PrimordiaClientConfig.ANTHEM_VOLUME.get() / 100);
        if (t.breaks) volume *= Math.clamp((BREAKS - h.tick()) / (float) FADES, 0, 1);
        if (volume < 0.01f) return;
        mc.getSoundManager().play(new SimpleSoundInstance(ResourceLocation.parse(h.sound()), SoundSource.RECORDS, volume, h.pitch(),
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    // ---- towns that are not to be heard -------------------------------------------------------------------------

    private static Set<String> mutes() {
        Set<String> out = new LinkedHashSet<>(Arrays.asList(PrimordiaClientConfig.ANTHEMS_MUTED.get().split(",")));
        out.remove("");
        return out;
    }

    static boolean muted(UUID place) {
        return mutes().contains(place.toString());
    }

    static void mute(UUID place, boolean on) {
        Set<String> now = mutes();
        if (on) now.add(place.toString());
        else now.remove(place.toString());
        PrimordiaClientConfig.ANTHEMS_MUTED.set(String.join(",", now));
        PrimordiaClientConfig.SPEC.save();
    }
}
