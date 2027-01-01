package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Watch;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.network.WatchPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import static dev.primordia.core.moment.Ease.soft;

/**
 * The ship that watches this player while they are still human ({@link Watch}, docs/start-valley.md): where it is this tick, what it
 * answers, what is heard of it, and the two moments of that day. {@link WatchArt} draws it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WatchClient {
    private WatchClient() {}

    /** Ticks of looking straight at it before it answers, and until it would again. */
    private static final int LOOKED = 50, AGAIN = 1200;
    private static final String SHOTS = System.getProperty("primordia.shots");

    private static WatchPayload told = WatchPayload.NONE;
    private static boolean wake;
    private static ClientLevel level;
    /** Where it was a tick ago and is now; null while there is none. */
    private static Watch.Stand was, now;
    private static float turnWas, turn;
    private static int answered = -1, leaving = -1, looking, shy, dusk = -1;
    /** The light it casts here, as a lamp nobody sees and only this client has. */
    private static BlockPos lamp;
    private static Voice hum, note;

    public static void told(WatchPayload m) {
        if (m.there() && told.there() && m.answers() > told.answers()) answer();
        told = m;
        wake |= m.wake() && (SHOTS == null || SHOTS.equals("firstday"));
    }

    /** It shines up twice, and is heard. */
    private static void answer() {
        if (now == null) return;
        answered = 0;
        OpeningMoment.sound(PrimordiaSounds.OPENING_HUM.get(), 0.35f, 1.25f);
    }

    /** Whether the ship is drawn where {@link Watch} says, so no other star need stand for it. */
    static boolean there() { return told.there(); }

    private static boolean on(Minecraft mc) {
        return told.there() && mc.level != null && mc.player != null && mc.level.dimension() == Level.OVERWORLD
                && !mc.player.isSpectator() && leaving < Watch.LEAVES * 20 && (leaving >= 0 || ClientForms.self().isEmpty());
    }

    private static boolean taken() { return OpeningClient.mine() != null || SleepClient.mine() != null; }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            lamp = null;
            was = now = null;
            answered = leaving = dusk = -1;
            level = mc.level;
            if (level == null) {
                told = WatchPayload.NONE;
                wake = false;
            }
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        if (wake && mc.screen == null && mc.player.isAlive()) {
            wake = false;
            if (ClientForms.self().isEmpty()) MomentPlayer.play(new DayMoments.Waking(), 0);
        }
        leaving = taken() ? leaving + 1 : -1;
        // Where it hangs over their Nest already, the opening's own ship takes its place at once.
        if (leaving == 0 && OpeningClient.mine() != null && now != null && now.up() < Watch.HANG + 4) leaving = (int) (Watch.LEAVES * 20);
        if (!on(mc)) {
            was = now = null;
            lamp(null);
            return;
        }
        long time = level.getDayTime();
        Watch.Stand to = Watch.stand(time);
        was = now == null ? to : now;
        // It keeps up with the clock, and goes there quickly but never at once when a night is slept through.
        now = now == null ? to : now.toward(to, 0.08);
        turnWas = was == to ? told.turn() : turn;
        turn = was == to ? told.turn() : (float) (turn + Math.IEEEremainder(told.turn() - turn, 2 * Math.PI) * 0.05);
        if (answered >= 0 && ++answered > Watch.ANSWERS * 20) answered = -1;
        if (leaving >= 0) {
            lamp(null);
            return;
        }
        Vec3 from = mc.player.getEyePosition(), d = at(1).subtract(from);
        // Stared at, it stares back.
        shy = Math.max(0, shy - 1);
        boolean seen = shy == 0 && mc.player.getViewVector(1).dot(d.normalize()) > 0.997 && level.canSeeSky(mc.player.blockPosition().above());
        looking = seen ? looking + 1 : 0;
        if (looking > LOOKED) {
            looking = 0;
            shy = AGAIN;
            answer();
        }
        double off = Math.sqrt(mc.player.blockPosition().distSqr(told.spot()));
        boolean light = now.beam() > 0.5;
        if (light && was.beam() <= 0.5 && off < 128)
            level.playLocalSound(told.spot(), PrimordiaSounds.OPENING_BEAM.get(), SoundSource.AMBIENT, 3, 1, true);
        lamp(light ? told.spot().above(2) : null);
        if (light && off < 64 && time % 3 == 0) {
            RandomSource r = level.random;
            double a = r.nextDouble() * Math.PI * 2, out = Math.sqrt(r.nextDouble()) * 2.2;
            level.addAlwaysVisibleParticle(ParticleTypes.END_ROD, told.spot().getX() + 0.5 + Math.cos(a) * out, told.spot().getY() + 0.2 + r.nextDouble() * 9, told.spot().getZ() + 0.5 + Math.sin(a) * out,
                    0, 0.02 + r.nextDouble() * 0.05, 0);
        }
        // The one time it comes down in plain sight, the eyes go to it.
        if (dusk < 0 && was.up() > 130 && now.up() <= 130 && was.up() - now.up() < 3 && mc.screen == null && d.length() < 260 && mc.player.hurtTime == 0
                && level.canSeeSky(mc.player.blockPosition().above())) {
            dusk = 1;
            MomentPlayer.play(new DayMoments.Dusk(), 0);
        }
        voices(mc);
    }

    private static void lamp(BlockPos at) {
        if (lamp != null && !lamp.equals(at)) {
            if (level != null && level.getBlockState(lamp).is(Blocks.LIGHT)) level.setBlock(lamp, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            lamp = null;
        }
        if (at == null || level.getGameTime() % 20 != 0 || !level.getBlockState(at).isAir()) return;
        level.setBlock(at, Blocks.LIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
        lamp = at;
    }

    // ---- asked by what draws it -------------------------------------------------------------------------------------

    /** Where it is now, or null when it isn't there to be seen. */
    static Watch.Stand stand(float partial) {
        if (now == null) return null;
        Watch.Stand s = was.toward(now, partial);
        return leaving < 0 ? s : Watch.leaving(s, (leaving + partial) / 20);
    }

    static BlockPos spot() { return told.spot(); }

    static float turn(float partial) { return Mth.lerp(partial, turnWas, turn); }

    static double answer(float partial) { return answered < 0 ? 0 : Watch.answer((answered + partial) / 20); }

    /** The middle of its hull in the world. Call only while {@link #stand} isn't null. */
    static Vec3 at(float partial) {
        Watch.Stand s = stand(partial);
        double yaw = Math.toRadians(told.ahead());
        return told.spot().getBottomCenter().add(-Math.sin(yaw) * s.ahead(), s.up(), Math.cos(yaw) * s.ahead());
    }

    // ---- its sounds -----------------------------------------------------------------------------------------------------

    private static void voices(Minecraft mc) {
        var sounds = mc.getSoundManager();
        if (now.up() > 200) return;
        if (hum == null || !sounds.isActive(hum)) sounds.play(hum = new Voice(PrimordiaSounds.OPENING_HUM.get(), false));
        if (note == null || !sounds.isActive(note)) sounds.play(note = new Voice(PrimordiaSounds.OPENING_NOTE.get(), true));
    }

    /** A hum that comes down with it, and in its light its one deep note, faintly. */
    private static final class Voice extends AbstractTickableSoundInstance {
        private final boolean deep;

        Voice(SoundEvent sound, boolean deep) {
            super(sound, SoundSource.AMBIENT, RandomSource.create());
            this.deep = deep;
            looping = true;
            delay = 0;
            relative = true;
            attenuation = SoundInstance.Attenuation.NONE;
            volume = 0;
        }

        @Override
        public void tick() {
            var p = Minecraft.getInstance().player;
            if (now == null || p == null || leaving >= 0 || now.up() > 210) {
                stop();
                return;
            }
            double off = Math.sqrt(p.blockPosition().distSqr(told.spot()));
            double to = deep ? 0.30 * now.beam() * (1 - soft(6, 40, off)) : 0.34 * (1 - soft(60, 190, now.up())) * (1 - soft(20, 110, off));
            volume = (float) Mth.lerp(0.1, volume, to);
        }

        @Override
        public boolean canStartSilent() { return true; }
    }
}
