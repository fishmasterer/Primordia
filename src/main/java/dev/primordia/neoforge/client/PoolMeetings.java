package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.PoolSenses;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Meeting the pool's life. A kind a Spawnling doesn't know yet calls once as it comes to the edge of the murk, and is
 * drawn as a dark shape. After a moment in clear sight it lights up, and the Journal's News page names it and says what
 * it does. Nothing is announced. Like the News page, this lasts until the player leaves the world.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PoolMeetings {
    private PoolMeetings() {}

    /** Ticks between looks, and ticks a shape takes to light up. */
    private static final int EVERY = 5, LIGHT_TICKS = 20;

    /** How well a kind is known: whether it has called, how long it has been in sight, and when it was met (-1: not yet). */
    private static final class Known {
        boolean called;
        int seen;
        long met = -1;
    }

    private static final Map<Kind, Known> KNOWN = new EnumMap<>(Kind.class);

    static void clear() {
        KNOWN.clear();
    }

    /** A Linkworm's segments are known with their head. */
    private static Kind of(MicroSwimmer m) {
        return m.kind() == Kind.LINK_SEGMENT ? Kind.LINKWORM : m.kind();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = PoolView.spawnling(mc);
        if (p == null || mc.isPaused() || p.tickCount % EVERY != 0 || !p.isUnderWater()) return;
        double murk = PoolView.murk();
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        for (MicroSwimmer m : p.clientLevel.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(murk))) {
            if (m.isMate() || m.hasGlowingTag() || !PoolSenses.met(m.kind())) continue;
            Known k = KNOWN.computeIfAbsent(m.kind(), x -> new Known());
            if (k.met >= 0) continue;
            Vec3 to = m.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            if (d > murk) continue;
            if (!k.called) {
                k.called = true;
                call(p, m);
            }
            boolean beside = d < PoolSenses.BESIDE + m.getBbHeight();
            boolean inSight = beside || d < PoolSenses.clear(murk) + m.getBbHeight() && to.dot(look) > 0.75 * d;
            if (!inSight || !p.hasLineOfSight(m) || (k.seen += EVERY) < PoolSenses.LOOK_TICKS) continue;
            k.met = p.level().getGameTime();
            ClientNews.add(Notify.text(m.kind().threat() ? Notify.Tone.NEWS : Notify.Tone.PLAIN, "tidepool.met", m.kind().name),
                    Notify.text("tidepool.about." + m.kind().name().toLowerCase(Locale.ROOT)), false);
        }
    }

    /** Its own voice, from where it is. */
    private static void call(LocalPlayer p, MicroSwimmer m) {
        for (Voice.Layer l : Voice.speak(Voices.profile(m), Voice.Utterance.CALL, new java.util.SplittableRandom(m.getId()))) {
            var sound = Voices.sound(l.sound());
            if (sound != null && l.delay() <= 0) p.clientLevel.playLocalSound(m.getX(), m.getY(), m.getZ(), sound, m.getSoundSource(), Math.max(0.6f, l.volume()), l.pitch(), false);
        }
    }

    /** The light to draw a creature with: none for a pool swimmer this Spawnling hasn't met, its own for anything else. */
    static int light(Entity entity, int light) {
        if (PoolPasser.is(entity)) return 0;
        if (!(entity instanceof MicroSwimmer m) || m.hasGlowingTag() || !PoolView.on() || PoolView.spawnling(Minecraft.getInstance()) == null) return light;
        Known k = KNOWN.get(of(m));
        long since = k == null || k.met < 0 ? 0 : m.level().getGameTime() - k.met;
        if (since >= LIGHT_TICKS) return light;
        float f = Math.max(0, since) / (float) LIGHT_TICKS;
        return LightTexture.pack((int) (LightTexture.block(light) * f), (int) (LightTexture.sky(light) * f));
    }
}
