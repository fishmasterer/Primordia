package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.RainStormRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.List;

/**
 * The rain storm, as a director event (Spore's rain storm). Wind and far thunder first; then, where the server lets
 * the event start the weather ({@code wildEventsWeather}), the rain comes for the storm's length, or else it waits
 * for real rain and runs on top of it. While it runs, herds under the sky in the area make for cover and the young
 * huddle to a grown one ({@link HerdWeatherGoal}); thunder rolls now and then. It clears only rain it brought itself.
 */
final class RainStormScene implements Scene {
    private boolean controls, startedRain;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        controls = controlsWeather(level);
        if (level.dimensionType().hasFixedTime()) return "no weather here";
        return RainStormRules.mayStart(controls, level.isRaining()) ? null : "waits for real rain";
    }

    static boolean controlsWeather(ServerLevel level) {
        return RainStormRules.controlsWeather(PrimordiaConfig.get(PrimordiaConfig.WILD_EVENTS_WEATHER), level.getServer().isDedicatedServer());
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        if (left % 60 != 0) return;
        for (ServerPlayer p : live.audience())
            p.playNotifySound(left % 120 == 0 ? SoundEvents.LIGHTNING_BOLT_THUNDER : SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, 0.35f, 0.5f);
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        if (!level.isRaining()) {
            if (!controls) return false; // the rain it waited for has passed
            level.setWeatherParameters(0, (int) (live.endsAt - live.beginsAt) + 200, true, false);
            startedRain = true;
        }
        return true;
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        if (!level.isRaining()) return false; // real rain it rode on has stopped, or someone cleared the sky
        if (live.age() % RainStormRules.THUNDER_TICKS == 0)
            for (ServerPlayer p : live.audience()) p.playNotifySound(SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.6f, 0.6f + level.random.nextFloat() * 0.2f);
        return true;
    }

    @Override
    public void end(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        if (RainStormRules.clearsAtEnd(startedRain, level.isRaining())) level.setWeatherParameters(12000 + level.random.nextInt(12000), 0, false, false);
        for (ServerPlayer p : live.audience()) Notify.bar(p, Notify.Tone.NOTE, "wild_events.rain_storm.over");
    }

    @Override
    public boolean sendsForCover() {
        return true;
    }

    boolean startedRain() {
        return startedRain;
    }
}
