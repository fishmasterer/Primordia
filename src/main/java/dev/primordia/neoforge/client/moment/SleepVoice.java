package dev.primordia.neoforge.client.moment;

import dev.primordia.neoforge.client.moment.SleepClient.Show;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import static dev.primordia.core.moment.Ease.soft;

/** A long sound of the sleep in the sleeper's own ears: it comes and goes by the film, so a skip takes it along. */
final class SleepVoice extends AbstractTickableSoundInstance {
    private final Show show;
    private final double from, to, loud;

    SleepVoice(Show show, SoundEvent sound, double from, double to, double loud) {
        super(sound, SoundSource.AMBIENT, RandomSource.create());
        this.show = show;
        this.from = from;
        this.to = to;
        this.loud = loud;
        this.looping = true;
        this.delay = 0;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
        tick();
    }

    @Override
    public void tick() {
        double t = show.film(0);
        if (SleepClient.of(show.player) != show || t > to) {
            stop();
            return;
        }
        volume = (float) (loud * soft(from, from + 1.6, t) * (1 - soft(to - 1.8, to, t)));
    }

    @Override
    public boolean canStartSilent() { return true; }
}
