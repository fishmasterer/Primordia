package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Sleep;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.SleepPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The long sleeps this client can see ({@link Sleep}), its own and other players'. {@link SleepArt} draws them; the player's
 * own is also a {@link SleepMoment}, and only they see the stars race and the winter pass.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SleepClient {
    private SleepClient() {}

    /** How high the giant's back is, in blocks. */
    private static final double GIANT = 5.2;

    /** One player's sleep, as the server told it. */
    static final class Show {
        final int player;
        final BlockPos nest;
        final Place place;
        final Cut cut;
        final boolean open;
        /** What passes in the winter, and its bones; null for nothing. */
        final Genome giant;
        final CreatureRig bones;
        /** The giant's body, made when it is first drawn. It is in no world. */
        CreatureEntity body;
        int ticks, pushes;
        /** Ticks since the last push. */
        int since = 1000;
        private double was;
        private int heard, beats;

        Show(SleepPayload m) {
            player = m.player();
            nest = m.nest();
            double a = Math.toRadians(m.yaw());
            double x = nest.getX() + 0.5, z = nest.getZ() + 0.5;
            place = new Place(x, nest.getY(), z, x - Math.sin(a) * 10, nest.getY(), z + Math.cos(a) * 10, nest.getY());
            cut = Sleep.cut(m.shortened(), m.open());
            open = m.open();
            ticks = m.elapsed();
            pushes = m.pushes();
            giant = m.giant().orElse(null);
            bones = giant == null ? null : new CreatureRig(giant, PartDataLoader.INSTANCE);
        }

        /** How big the giant is drawn, so that its back is as high as it should be. */
        float size() { return (float) Math.clamp(GIANT / Math.max(0.1, bones.bodyHeight() + giant.maxRadius()), 2, 10); }

        double film(float partial) { return cut.film((ticks + partial) / 20.0); }

        boolean mine() {
            var p = Minecraft.getInstance().player;
            return p != null && p.getId() == player;
        }

        int broken(double t) { return Sleep.broken(t, pushes); }

        /** 1 just as a push lands, then away to 0. */
        double jolt(float partial) { return Math.exp(-(since + partial) / 5.0); }
    }

    private static final Map<Integer, Show> shows = new HashMap<>();
    private static ClientLevel level;

    static Collection<Show> shows() { return shows.values(); }

    static Show of(int player) { return shows.get(player); }

    static Show mine() {
        var p = Minecraft.getInstance().player;
        return p == null ? null : shows.get(p.getId());
    }

    /** The film second the local player's own sleep is at, or -1. For the screenshots. */
    public static double playing() {
        Show s = mine();
        return s == null ? -1 : s.film(0);
    }

    /** Friends in one Nest share a shell: whether this show is the one that draws it and sounds it here. */
    static boolean leads(Show s) {
        Show own = mine();
        if (own != null && own.nest.equals(s.nest)) return own == s;
        for (Show o : shows.values()) if (o.nest.equals(s.nest) && o.player < s.player) return false;
        return true;
    }

    public static void told(SleepPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (level != mc.level) shows.clear();
        level = mc.level;
        boolean mine = m.player() == mc.player.getId();
        if (m.elapsed() < 0) {
            shows.remove(m.player());
            if (mine) MomentPlayer.stop();
            return;
        }
        Show had = shows.get(m.player());
        if (had != null && had.nest.equals(m.nest())) { // the same one, further on
            had.ticks = m.elapsed();
            if (m.pushes() > had.pushes) {
                had.pushes = m.pushes();
                pushed(mc, had);
            }
            if (mine) SleepMoment.seek(m.elapsed() / 20.0);
            return;
        }
        Show s = new Show(m);
        shows.put(m.player(), s);
        if (mine) SleepMoment.begin(s);
    }

    /** A push landed: heard, and seen from both sides. */
    static void pushed(Minecraft mc, Show s) {
        s.since = 0;
        crack(mc, s);
    }

    private static void crack(Minecraft mc, Show s) {
        play(mc, s, PrimordiaSounds.SLEEP_CRACK.get(), 0.9f, 0.9f + 0.12f * s.broken(s.film(0)));
        if (!s.mine()) dust(mc.level, s, 14, 0.12);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (shows.isEmpty()) return;
        if (mc.level == null || mc.level != level) {
            shows.clear();
            return;
        }
        if (mc.isPaused()) return;
        for (Show s : List.copyOf(shows.values())) {
            s.ticks++;
            s.since++;
            if (s.ticks / 20.0 >= s.cut.length()) shows.remove(s.player);
            else if (leads(s)) live(mc, s);
        }
    }

    // ---- what is heard, and what flies about ------------------------------------------------------------------------------

    private static void live(Minecraft mc, Show s) {
        double t = s.film(0), was = s.was;
        s.was = t;
        boolean mine = s.mine(), on = t > was && t - was < 0.5;
        if (mine) {
            voice(s, 0, t, 0, 9.5, 0.5, PrimordiaSounds.SLEEP_CRICKETS.get());
            voice(s, 1, t, Sleep.CLOSES, Sleep.WINTER + 1, 0.55, PrimordiaSounds.SLEEP_HUM.get());
            voice(s, 2, t, Sleep.WINTER - 0.8, Sleep.INSIDE + 3, 0.6, PrimordiaSounds.SLEEP_WIND.get());
            voice(s, 3, t, 39, Sleep.END, 0.6, PrimordiaSounds.SLEEP_DAWN.get());
        }
        if (once(s, 4, t, Sleep.CLOSES + 1) || once(s, 4, t, 13.3)) play(mc, s, PrimordiaSounds.SLEEP_ROOTS.get(), 0.7f, 1);
        if (mine && s.open && on) for (double step : Sleep.STEPS) if (was < step && t >= step) play(mc, s, PrimordiaSounds.SLEEP_STEP.get(), 0.9f, 1);
        if (mine) {
            int beats = Sleep.beats(t);
            if (beats > s.beats && on) OpeningMoment.sound(PrimordiaSounds.OPENING_HEARTBEAT.get(), (float) Sleep.beatLoudness(t), 1);
            s.beats = beats;
        }
        for (double by : new double[]{40.5, 42}) if (on && was < by && t >= by && s.pushes < s.broken(t)) pushed(mc, s); // left alone, it cracks by itself
        if (once(s, 5, t, Sleep.BREAKS)) {
            play(mc, s, PrimordiaSounds.SLEEP_OPEN.get(), 1, 1);
            if (s.open || !mine) dust(mc.level, s, 60, 0.3);
        }
        fly(mc, s, t, mine);
    }

    private static boolean once(Show s, int bit, double t, double at) {
        if (t < at || t > at + 0.5 || (s.heard & 1 << bit) != 0) return false;
        s.heard |= 1 << bit;
        return true;
    }

    private static void voice(Show s, int bit, double t, double from, double to, double loud, SoundEvent sound) {
        if (t < from || t > to - 0.5 || (s.heard & 1 << bit) != 0) return;
        s.heard |= 1 << bit;
        Minecraft.getInstance().getSoundManager().play(new SleepVoice(s, sound, from, to, loud));
    }

    private static void play(Minecraft mc, Show s, SoundEvent sound, float volume, float pitch) {
        if (s.mine()) OpeningMoment.sound(sound, volume, pitch);
        else mc.level.playLocalSound(s.place.x(), s.place.y() + 1, s.place.z(), sound, SoundSource.AMBIENT, volume, pitch, true);
    }

    private static void dust(ClientLevel level, Show s, int n, double hard) {
        RandomSource r = level.random;
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, up = 0.4 + r.nextDouble() * 1.8;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, (i % 3 == 0 ? Blocks.MOSS_BLOCK : i % 3 == 1 ? Blocks.ROOTED_DIRT : Blocks.SPRUCE_WOOD).defaultBlockState()),
                    s.place.x() + Math.cos(a) * 1.4, s.place.y() + up, s.place.z() + Math.sin(a) * 1.4, Math.cos(a) * hard, hard * r.nextDouble(), Math.sin(a) * hard);
        }
    }

    private static void fly(Minecraft mc, Show s, double t, boolean mine) {
        RandomSource r = mc.level.random;
        Place p = s.place;
        if (t > Sleep.CLOSES + 1 && t < Sleep.WINTER && s.ticks % 4 == 0) {
            double a = r.nextDouble() * Math.PI * 2, d = 1.6 + r.nextDouble() * 4;
            mc.level.addParticle(ParticleTypes.GLOW, p.x() + Math.cos(a) * d, p.y() + 0.4 + r.nextDouble() * 2, p.z() + Math.sin(a) * d, 0, 0.02, 0);
        }
        if (mine && t > Sleep.WINTER && t < Sleep.INSIDE - 1.2) {
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            for (int i = 0; i < 22; i++) {
                double[] at = p.at((r.nextDouble() - 0.5) * 30, 0, -1 + r.nextDouble() * 24);
                mc.level.addParticle(ParticleTypes.SNOWFLAKE, at[0], eye.y - 1 + r.nextDouble() * 7, at[2], 0.05, -0.08, 0.02);
            }
        }
    }
}
