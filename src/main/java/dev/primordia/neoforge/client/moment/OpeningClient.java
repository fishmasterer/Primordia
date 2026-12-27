package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Cut;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.OpeningPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ship openings this client can see, its own and other players'. {@link OpeningArt} draws them; the player's own is
 * also an {@link OpeningMoment}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class OpeningClient {
    private OpeningClient() {}

    /** One player's opening, as the server told it. */
    static final class Show {
        final int player;
        final Place place;
        final BlockPos nest;
        final Cut cut;
        final boolean open;
        /** Some of what the player carried, to be seen falling back to the Nest. */
        final List<ItemStack> things = new ArrayList<>();
        int ticks;
        /** The film second a tick ago; which cues have been heard, a bit each; and how many heartbeats. */
        private double was;
        private int heard, beats;
        private boolean voiced;

        Show(OpeningPayload m) {
            player = m.player();
            nest = m.nest();
            place = new Place(nest.getX() + 0.5, nest.getY(), nest.getZ() + 0.5, m.pool().x, m.pool().y, m.pool().z, m.bed());
            cut = Opening.cut(m.shortened() ? Opening.Length.SHORT : Opening.Length.FULL, m.open());
            open = m.open();
            ticks = m.elapsed();
        }

        double film(float partial) { return cut.film((ticks + partial) / 20.0); }

        boolean mine() {
            var p = Minecraft.getInstance().player;
            return p != null && p.getId() == player;
        }
    }

    private static final Map<Integer, Show> shows = new HashMap<>();
    private static ClientLevel level;

    static Collection<Show> shows() { return shows.values(); }

    static Show of(int player) { return shows.get(player); }

    /** The local player's own opening, or null. */
    static Show mine() {
        var p = Minecraft.getInstance().player;
        return p == null ? null : shows.get(p.getId());
    }

    /** The film second the local player's own opening is at, or -1. For the screenshots. */
    public static double playing() {
        Show s = mine();
        return s == null ? -1 : s.film(0);
    }

    /** Friends who go together share a ship: whether this show is the one that draws it and sounds it here. */
    static boolean leads(Show s) {
        Show own = mine();
        if (own != null && own.nest.equals(s.nest)) return own == s;
        for (Show o : shows.values()) if (o.nest.equals(s.nest) && o.player < s.player) return false;
        return true;
    }

    public static void told(OpeningPayload m) {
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
            if (mine) OpeningMoment.seek(m.elapsed() / 20.0);
            return;
        }
        Show s = new Show(m);
        if (mc.level.getEntity(m.player()) instanceof Player p)
            for (ItemStack i : p.getInventory().items)
                if (!i.isEmpty() && !i.is(Primordia.JOURNAL_ITEM.get()) && s.things.size() < 6) s.things.add(i.copyWithCount(1));
        shows.put(m.player(), s);
        if (mine) OpeningMoment.begin(s);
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
            if (s.ticks / 20.0 >= s.cut.length()) shows.remove(s.player);
            else live(mc, s);
        }
    }

    // ---- what is heard, and what flies about ------------------------------------------------------------------------

    private static void live(Minecraft mc, Show s) {
        double t = s.film(0);
        boolean mine = s.mine();
        if (leads(s)) {
            if (!s.voiced && s.open) ShipVoice.begin(s);
            s.voiced = true;
            var ship = Opening.ship(t, s.place, 250);
            double[] nest = {s.place.x(), s.place.y() + 1, s.place.z()}, pool = {s.place.poolX(), s.place.water(), s.place.poolZ()},
                    hull = {ship.x(), ship.y(), ship.z()};
            cue(mc, s, 0, t, Opening.LIGHT, PrimordiaSounds.OPENING_BEAM.get(), nest, 0.9f);
            cue(mc, s, 1, t, 24.2, PrimordiaSounds.OPENING_DOOR.get(), hull, 1);
            cue(mc, s, 2, t, 31.6, PrimordiaSounds.OPENING_SHUDDER.get(), hull, 0.55f);
            cue(mc, s, 3, t, 34.9, PrimordiaSounds.OPENING_SHUDDER.get(), hull, 0.75f);
            cue(mc, s, 4, t, 38.4, PrimordiaSounds.OPENING_SHUDDER.get(), hull, 1);
            cue(mc, s, 5, t, Opening.DROP, PrimordiaSounds.OPENING_LAUNCH.get(), hull, 1);
            cue(mc, s, 6, t, mine ? Opening.SPLASH : Opening.hit(), PrimordiaSounds.OPENING_SPLASH.get(), pool, 1);
            cue(mc, s, 7, t, 65.2, PrimordiaSounds.OPENING_FAR.get(), hull, 0.8f);
            fly(mc.level, s, t, mine);
        }
        if (mine) {
            cue(mc, s, 8, t, Opening.CRACK, PrimordiaSounds.EGG_CRACK.get(), null, 0.8f);
            cue(mc, s, 9, t, 64.9, PrimordiaSounds.EGG_BREAK.get(), null, 0.8f);
            int beats = Opening.beats(t);
            double small = Opening.smallness(t);
            if (beats > s.beats && Math.abs(t - s.was) < 0.5) OpeningMoment.sound(PrimordiaSounds.OPENING_HEARTBEAT.get(), (float) (1 - 0.5 * small), (float) (1 + 0.8 * small));
            s.beats = beats;
        }
        s.was = t;
    }

    private static void cue(Minecraft mc, Show s, int bit, double t, double at, SoundEvent sound, double[] where, float volume) {
        if (t < at || t > at + 0.4 || (s.heard & 1 << bit) != 0) return;
        s.heard |= 1 << bit;
        if (s.mine()) OpeningMoment.sound(sound, volume, 1);
        // Loud enough to carry across the valley.
        else mc.level.playLocalSound(where[0], where[1], where[2], sound, SoundSource.AMBIENT, volume * 4, 1, true);
    }

    /** Bits of the stone. */
    private static final BlockParticleOption CHIPS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLED_DEEPSLATE.defaultBlockState());

    /** To one side or the other, never right before the eyes. */
    private static double spread(RandomSource r) { return (0.8 + r.nextDouble() * 1.4) * (r.nextBoolean() ? 1 : -1); }

    private static void fly(ClientLevel level, Show s, double t, boolean mine) {
        RandomSource r = level.random;
        Place p = s.place;
        if (t > Opening.LIGHT + 0.2 && t < 24.6 && s.ticks % 2 == 0) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * 2, up = s.open ? Math.max(0, t - Opening.LIFT) * r.nextDouble() * 3 : r.nextDouble();
            level.addAlwaysVisibleParticle(ParticleTypes.END_ROD, p.x() + Math.cos(a) * d, p.y() + 0.2 + up, p.z() + Math.sin(a) * d, 0, 0.12 + r.nextDouble() * 0.2, 0);
        }
        double hit = t - Opening.hit();
        if (s.open && hit >= 0 && hit < 0.4) for (int i = 0; i < 26; i++) {
            double a = r.nextDouble() * Math.PI * 2, out = 0.05 + r.nextDouble() * 0.25;
            level.addAlwaysVisibleParticle(i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.SPLASH, true, p.poolX() + Math.cos(a) * out * 3, p.water() + 0.2 + r.nextDouble() * 1.5,
                    p.poolZ() + Math.sin(a) * out * 3, Math.cos(a) * out, 0.2 + r.nextDouble() * 0.5, Math.sin(a) * out);
        }
        double drop = Opening.stone(t, p);
        if (s.open && !Double.isNaN(drop) && !(mine && t >= 54.6)) for (int i = 0; i < 4; i++)
            level.addAlwaysVisibleParticle(i == 0 ? ParticleTypes.END_ROD : CHIPS, true, p.poolX() + (r.nextDouble() - 0.5) * 2.4, drop + 1.5 + r.nextDouble() * 2, p.poolZ() + (r.nextDouble() - 0.5) * 2.4, 0, 0.05, 0);
        if (mine && t >= Opening.CRACK && t < Opening.CRACK + 0.8) {
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            for (int i = 0; i < 6; i++) level.addParticle(CHIPS, eye.x + spread(r), eye.y + r.nextDouble() * 2 - 0.6, eye.z + spread(r), 0, 0, 0);
        }
        double under = t - Opening.SPLASH;
        if (under < 0 || under > 6) return;
        int n = under < 0.8 ? 14 : under < 3 ? 3 : 1;
        double at = Math.max(p.bed() + 0.4, p.water() - 1 - under * 1.5);
        for (int i = 0; i < n; i++) level.addParticle(i % 2 == 0 ? ParticleTypes.BUBBLE : ParticleTypes.BUBBLE_COLUMN_UP, p.poolX() + spread(r),
                Math.min(p.water() - 0.3, at + r.nextDouble() * 1.6), p.poolZ() + spread(r), r.nextGaussian() * 0.05, 0.05 + r.nextDouble() * 0.1, r.nextGaussian() * 0.05);
    }
}
