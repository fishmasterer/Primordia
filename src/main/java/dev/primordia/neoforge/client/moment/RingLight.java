package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.RingPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the ring of light every big moment of a town shares ({@link LightRing}). A moment with a view of its own calls {@link #draw} from
 * its own clock; one that leaves the player the controls sends a {@link RingPayload}, and the ring runs through the streets round them.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RingLight {
    private RingLight() {}

    /** How high its curtain stands, and how thick its front is on the ground, in blocks. */
    private static final double HIGH = 13, WIDE = 3.2;
    private static final int MOST = 220;

    private record Running(ClientLevel level, LightRing ring, LightRing.Light light, int trail, long from) {
        double at(float partial) { return (level.getGameTime() - from + partial) / 20; }
    }

    private static final List<Running> running = new ArrayList<>();

    /** The server says one runs here. */
    public static void told(RingPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || m.light() < 0 || m.light() >= LightRing.Light.values().length) return;
        run(mc.level, new LightRing(m.x(), m.y(), m.z(), m.far(), LightRing.LEADS, m.seconds(), LightRing.Light.values()[m.light()].inward()), LightRing.Light.values()[m.light()], m.trail());
    }

    /** Starts one round a player who keeps the controls. Its sound begins now, and it sets out {@link LightRing#LEADS} later. */
    static void run(ClientLevel level, LightRing ring, LightRing.Light light, int trail) {
        running.add(new Running(level, ring, light, trail, level.getGameTime()));
        sound(light, 0.9f);
    }

    /** The rush it is heard by, in the tone of its light. Gold has none: the town's own bell rings with it. */
    public static void sound(LightRing.Light light, float volume) {
        SoundEvent s = switch (light) {
            case FORCE -> PrimordiaSounds.CITY_RING_FORCE.get();
            case INFLUENCE -> PrimordiaSounds.CITY_RING_INFLUENCE.get();
            case TRADE -> PrimordiaSounds.CITY_RING_TRADE.get();
            case GOLD -> null;
            case LIFE -> PrimordiaSounds.VOYAGE_LIFE_FRONT.get();
            case GLOAM -> PrimordiaSounds.VOYAGE_RING_DARK.get();
        };
        if (s != null) flat(s, volume, 1);
    }

    /** A sound of the whole scene, from no one place. */
    static SoundInstance flat(SoundEvent s, float volume, float pitch) {
        SoundInstance i = new SimpleSoundInstance(s.getLocation(), SoundSource.PLAYERS, volume, pitch, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(i);
        return i;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!running.isEmpty()) running.removeIf(r -> r.level != Minecraft.getInstance().level || r.ring.over(r.at(0)));
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (running.isEmpty() || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        GrantLight.begin(buffers, e.getCamera());
        for (Running r : running) if (r.level == Minecraft.getInstance().level) draw(r.level, r.ring, r.light, r.trail, r.at(pt), e.getCamera().getPosition());
        GrantLight.end();
    }

    /**
     * One ring at a second of its moment, between {@link GrantLight#begin} and {@link GrantLight#end}: a bright line over streets and roofs
     * alike, with a curtain of light standing on it.
     * @param trail the colour that follows it, RGB, or -1 for none: the new banners', where nobody sees them go up
     */
    static void draw(ClientLevel level, LightRing ring, LightRing.Light light, int trail, double t, Vec3 cam) {
        draw(level, ring, light, trail, t, ring.strength(t), ring.radius(t), 1, cam);
    }

    /** One that lies still round a place, thin and low, so that nobody takes it for one that runs. */
    static void still(ClientLevel level, Vec3 at, double far, LightRing.Light light, double k, double t, Vec3 cam) {
        draw(level, new LightRing(at.x, at.y, at.z, far, 0, 1), light, -1, t * 0.2, k, far, 0.3, cam);
    }

    private static void draw(ClientLevel level, LightRing ring, LightRing.Light light, int trail, double t, double k, double r, double size, Vec3 cam) {
        if (k < 0.01 || r < 0.3) return;
        int n = Math.clamp((int) (r * 5), 32, MOST);
        double[] top = new double[n], x = new double[n], z = new double[n];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            x[i] = Math.cos(a);
            z[i] = Math.sin(a);
            top[i] = top(level, ring, ring.x() + x[i] * r, ring.z() + z[i] * r);
        }
        // What it has passed lies inside it, or outside one that closes in.
        double wide = Math.min(WIDE, r * 0.5) * size, back = ring.inward() ? -1 : 1, y = ring.y() - cam.y + 0.06;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double shimmer = 0.82 + 0.18 * Math.sin(i * 1.7 + t * 9), high = HIGH * size * (0.75 + 0.25 * Math.sin(i * 0.9 - t * 5));
            double ax = ring.x() - cam.x + x[i] * r, az = ring.z() - cam.z + z[i] * r, bx = ring.x() - cam.x + x[j] * r, bz = ring.z() - cam.z + z[j] * r;
            // The curtain stands on the streets, and the houses hide what is inside them.
            GrantLight.wall(ax, az, bx, bz, y - 0.5, 0.7, light.hot, 0.75 * k * shimmer, light.mid, 0.6 * k * shimmer);
            GrantLight.wall(ax, az, bx, bz, y + 0.2, high, light.mid, 0.6 * k * shimmer, light.mid, 0);
            // The line on whatever is on top there, unless the next step is a drop.
            if (Math.abs(top[i] - top[j]) > 1.1) continue;
            double ya = top[i] - cam.y + 0.07, yb = top[j] - cam.y + 0.07;
            GrantLight.strip(ring, cam, x[i], z[i], x[j], z[j], r - wide * back, r, ya, yb, light.mid, 0, light.hot, 0.85 * k * shimmer);
            GrantLight.strip(ring, cam, x[i], z[i], x[j], z[j], r, r + wide * 0.3 * back, ya, yb, light.hot, 0.85 * k * shimmer, light.mid, 0);
            if (trail >= 0) GrantLight.strip(ring, cam, x[i], z[i], x[j], z[j], Math.max(0, r - wide * 3.5 * back), r - wide * 0.4 * back, ya, yb, trail, 0, trail, 0.42 * k);
        }
        for (int i = 0; size == 1 && i < n / 3; i++) { // sparks the front throws up
            double u = (t * 0.9 + i * 0.377) % 1, a = i * 2.39996, d = r - u * 2.2 * back;
            GrantLight.spark(new Vec3(ring.x() - cam.x + Math.cos(a) * d, y + 0.4 + u * 4.5, ring.z() - cam.z + Math.sin(a) * d), 0.16, light.hot, light.mid, k * Math.sin(Math.PI * u));
        }
    }

    /** What one looks down on there, within reach of the ring's own ground. */
    static double top(ClientLevel level, LightRing ring, double x, double z) {
        int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        return Ease.clamp((h - ring.y() + 24) / 64) * 64 - 24 + ring.y();
    }
}
