package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.contest.RaceRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Movement;
import dev.primordia.neoforge.form.Wings;
import dev.primordia.neoforge.network.RacePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

/** What marks the ground of a contest in a colosseum: the ring of a stand, and the gates of a race with the warm air that rises under the next of them. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TrialClient {
    private TrialClient() {}

    /** Ticks between two drawings, and sparks in a gate and for each block of the ring's edge. */
    private static final int EVERY = 4, SPARKS = 28;
    private static final double EDGE = 2;
    /** Blocks from under a gate's middle that the warm air reaches, and how fast it lifts spread wings. */
    private static final double WARM = 5, LIFT = .42;

    private static RacePayload on = RacePayload.OVER;

    public static void told(RacePayload msg) {
        if (msg.next() != on.next() && msg.air()) WingsClient.rested(); // through a gate: three wingbeats more
        on = msg;
        Wings.raceHere = msg.air() && msg.next() >= 0;
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) { told(RacePayload.OVER); }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Pre e) {
        if (!(e.getEntity() instanceof LocalPlayer p) || p != Minecraft.getInstance().player || on.gates().isEmpty()) return;
        if (!ArenaLevel.colosseum(p.level())) {
            told(RacePayload.OVER);
            return;
        }
        if (p.tickCount % EVERY == 0) draw(p);
        if (on.air() && on.next() >= 0) lift(p);
    }

    private static void draw(LocalPlayer p) {
        if (on.ring() > 0) {
            Vec3 mid = Vec3.atBottomCenterOf(on.gates().getFirst());
            int n = (int) (2 * Math.PI * on.ring() * EDGE);
            double turn = p.tickCount * .01;
            var edge = new DustParticleOptions(new Vector3f(1, .36f, .06f), 1.9f); // it must show on sand, grass, snow and the white paint some of them have
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n + turn;
                spark(p, edge, new Vec3(mid.x + Math.cos(a) * on.ring(), mid.y + (i % 2 == 0 ? .2 : .7), mid.z + Math.sin(a) * on.ring()));
            }
            return;
        }
        for (int g = 0; g < on.gates().size(); g++) {
            Vec3 mid = Vec3.atCenterOf(on.gates().get(g));
            Vec3 from = Vec3.atCenterOf(on.gates().get((g + on.gates().size() - 1) % on.gates().size())), to = Vec3.atCenterOf(on.gates().get((g + 1) % on.gates().size()));
            Vec3 way = new Vec3(to.x - from.x, 0, to.z - from.z).normalize(); // it stands across the way from the last to the next
            boolean next = g == on.next();
            int n = next ? SPARKS * 2 : SPARKS;
            var made = next ? new DustParticleOptions(new Vector3f(1, .45f, .05f), 2.4f) : new DustParticleOptions(new Vector3f(.3f, .85f, 1), 1.5f);
            double turn = next ? p.tickCount * .03 : 0;
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n + turn, r = RaceRules.INSIDE - .5;
                spark(p, next && i % 7 == 0 ? ParticleTypes.FLAME : made, mid.add(-way.z * Math.cos(a) * r, Math.sin(a) * r, way.x * Math.cos(a) * r));
            }
            if (next) { // and the way to it, which may be up or behind
                Vec3 off = mid.subtract(p.getEyePosition());
                if (off.length() > 6) for (int i = 0; i < 5; i++)
                    spark(p, new DustParticleOptions(new Vector3f(1, .45f, .05f), .8f), p.getEyePosition().add(off.normalize().scale(3 + i * .8)).add(0, -.5, 0));
            }
            if (on.air() && g == on.next()) for (int i = 0; i < 4; i++)
                p.level().addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, mid.x + (p.getRandom().nextDouble() - .5) * WARM, mid.y - 1 - p.getRandom().nextDouble() * 10, mid.z + (p.getRandom().nextDouble() - .5) * WARM, 0, .25, 0);
        }
    }

    private static void spark(LocalPlayer p, ParticleOptions what, Vec3 at) { p.level().addAlwaysVisibleParticle(what, true, at.x, at.y, at.z, 0, 0, 0); }

    /** Warm air under the next gate carries a winged racer up to it. */
    private static void lift(LocalPlayer p) {
        Vec3 gate = Vec3.atCenterOf(on.gates().get(on.next()));
        if (!Forms.has(p, Abilities.GLIDE) || Math.hypot(p.getX() - gate.x, p.getZ() - gate.z) > WARM || p.getY() + .5 >= gate.y || !Movement.isGliding(p) && !Wings.free(p)) return;
        Vec3 v = p.getDeltaMovement();
        if (v.y >= LIFT) return;
        Movement.updraft = true;
        p.setDeltaMovement(v.x, LIFT, v.z);
    }
}
