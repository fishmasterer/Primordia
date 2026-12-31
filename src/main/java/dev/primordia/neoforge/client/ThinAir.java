package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * Where there is no air, the world sounds dull, as if felt through the ground, until that world is Living (docs/space-moments.md). Music, buttons and
 * the sounds of a whole scene stay as they are. A machine whose sound can't do it hears everything as before.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ThinAir {
    private ThinAir() {}

    /** How much of a sound's height is left, and of all of it: about what a wall leaves, with little over 900 Hz. */
    private static final float HIGH = 0.06f, ALL = 0.9f;

    /** The world with no air this client was last told of, or null. */
    private static volatile ResourceLocation thin;
    /** The filter on the sound card: 0 before it is made, -1 where there can't be one. Sound thread only, but for a reload. */
    private static volatile int filter;

    /** The server says whether a world has air to carry sound. */
    public static void told(ResourceLocation world, boolean air) { thin = air ? null : world; }

    public static boolean dull(SoundInstance s) {
        var level = Minecraft.getInstance().level;
        return thin != null && level != null && level.dimension().location().equals(thin) && !s.isRelative() && s.getAttenuation() != SoundInstance.Attenuation.NONE
                && s.getSource() != SoundSource.MUSIC && s.getSource() != SoundSource.MASTER && s.getSource() != SoundSource.VOICE;
    }

    @SubscribeEvent
    public static void plays(PlaySoundSourceEvent e) {
        if (filter < 0 || !dull(e.getSound())) return;
        if (filter == 0) filter = make();
        if (filter > 0) AL11.alSourcei(e.getChannel().source, EXTEfx.AL_DIRECT_FILTER, filter);
    }

    /** The engine began again, on another device perhaps: its filters are gone. */
    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Again {
        private Again() {}

        @SubscribeEvent
        static void load(SoundEngineLoadEvent e) { filter = 0; }
    }

    private static int make() {
        long device = ALC10.alcGetContextsDevice(ALC10.alcGetCurrentContext());
        if (!ALC10.alcIsExtensionPresent(device, "ALC_EXT_EFX")) return -1;
        AL10.alGetError();
        int made = EXTEfx.alGenFilters();
        EXTEfx.alFilteri(made, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
        EXTEfx.alFilterf(made, EXTEfx.AL_LOWPASS_GAIN, ALL);
        EXTEfx.alFilterf(made, EXTEfx.AL_LOWPASS_GAINHF, HIGH);
        if (AL10.alGetError() == AL10.AL_NO_ERROR) return made;
        LogUtils.getLogger().warn("Primordia could not make sounds dull where there is no air");
        return -1;
    }
}
