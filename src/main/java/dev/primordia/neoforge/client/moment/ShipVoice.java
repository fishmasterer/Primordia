package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.client.moment.OpeningClient.Show;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import static dev.primordia.core.moment.Ease.soft;

/**
 * The ship's long sounds, as loud as the scene says: a hum while it is far, then its one deep note. The player it takes
 * hears it close; others hear it from where it hangs.
 */
final class ShipVoice extends AbstractTickableSoundInstance {
    private final Show show;
    private final boolean hum;

    private ShipVoice(Show show, SoundEvent sound, boolean hum) {
        super(sound, SoundSource.AMBIENT, RandomSource.create());
        this.show = show;
        this.hum = hum;
        this.looping = true;
        this.delay = 0;
        this.relative = show.mine();
        this.attenuation = relative ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR;
        tick();
    }

    static void begin(Show show) {
        var sounds = Minecraft.getInstance().getSoundManager();
        sounds.play(new ShipVoice(show, PrimordiaSounds.OPENING_HUM.get(), true));
        sounds.play(new ShipVoice(show, PrimordiaSounds.OPENING_NOTE.get(), false));
    }

    @Override
    public void tick() {
        if (OpeningClient.of(show.player) != show) {
            stop();
            return;
        }
        double t = show.film(0);
        volume = (float) (hum ? hum(t) : note(t));
        if (relative) return;
        volume *= 4;
        var ship = Opening.ship(t, show.place, 250);
        x = ship.x();
        y = ship.y();
        z = ship.z();
    }

    private static double hum(double t) { return 0.6 * soft(0.3, 4, t) * (1 - soft(6, 11, t)); }

    private double note(double t) {
        double k = soft(4, 13.5, t) * (1 - 0.35 * soft(14.4, 15, t));
        if (!relative) return k * (1 - soft(54.4, 60, t));
        // Inside it is only felt; in the fall there is wind and nothing else.
        return k * (1 - 0.75 * (soft(41.5, 42.2, t) - soft(51.8, 52.2, t))) * (1 - soft(54.4, 54.8, t));
    }

    @Override
    public boolean canStartSilent() { return true; }
}
