package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.GreetBeats;
import dev.primordia.core.moment.GreetBeats.Heard;
import dev.primordia.core.moment.GreetBeats.Stand;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;

/**
 * An empire's ships come to look at a town it has only heard of ({@link GreetBeats}). They are only a picture, so nothing can hit them and they
 * hit nothing, and the player keeps the controls. It waits for the hail to be over, since most meetings begin with one.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Greeting {
    private Greeting() {}

    /** Ticks it waits for a talk to end. After that the greeting would be about nothing. */
    private static final int WAITS = 20 * 90;

    private static VoyageMomentPayload m;
    private static ShipLayout ship;
    private static ClientLevel level;
    private static Heard heard;
    private static Stand stand;
    private static int waited, ticks = -1;
    private static double yaw;

    static void told(VoyageMomentPayload told) {
        var of = StarWonView.ship(told.extra().getString("Theirs"));
        if (of.isEmpty()) return;
        m = told;
        ship = of.get();
        heard = Heard.values()[Math.clamp(told.level(), 0, Heard.values().length - 1)];
        stand = Stand.values()[Math.clamp(told.extra().getInt("Stand"), 0, Stand.values().length - 1)];
        waited = 0;
        ticks = -1;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (m == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || ticks >= 0 && mc.level != level || ++waited > WAITS && ticks < 0) {
            m = null;
            return;
        }
        if (mc.isPaused()) return;
        if (ticks < 0) {
            if (mc.screen != null || MomentPlayer.holding() || !me.isAlive()) return;
            if (!m.fact() && !mc.level.canSeeSky(me.blockPosition().above())) return;
            level = mc.level;
            yaw = me.getYRot();
        }
        if (++ticks > GreetBeats.LENGTH * 20) {
            m = null;
            return;
        }
        if (!m.fact()) {
            if (ticks == 1) VoyageMoment.sound(PrimordiaSounds.VOYAGE_MEET_SALUTE.get(), 0.4f);
            return;
        }
        if (ticks != (int) (GreetBeats.COME * 20)) return;
        switch (stand) {
            case FULL -> sings(1);
            case COMES -> sings(0.55f);
            case SIDE -> VoyageMoment.sound(PrimordiaSounds.VOYAGE_MEET_SHIELDS.get(), 0.5f);
            case WARY -> VoyageMoment.sound(PrimordiaSounds.VOYAGE_MEET_SHIELDS.get(), 0.9f);
            default -> {}
        }
    }

    /** The sound of the way the town won. Who won by song hears its own anthem, if it has one. */
    private static void sings(float volume) {
        switch (heard) {
            case TRADE -> VoyageMoment.sound(PrimordiaSounds.VOYAGE_STAR_TRADE.get(), volume * 0.6f);
            case INFLUENCE -> {
                if (volume == 1 && !m.tune().isEmpty()) VoyageMoment.anthem(m);
                else VoyageMoment.sound(PrimordiaSounds.VOYAGE_MEET_SONG.get(), volume);
            }
            default -> VoyageMoment.sound(PrimordiaSounds.VOYAGE_MEET_SALUTE.get(), volume);
        }
    }

    // ---- what is drawn ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (m == null || ticks < 0 || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || mc.player == null) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double t = (ticks + partial) / 20;
        Vec3 o = mc.player.getPosition(partial).subtract(e.getCamera().getPosition()); // they keep with the pilot
        var buffers = mc.renderBuffers().bufferSource();
        if (!m.fact()) {
            double[] at = GreetBeats.crosses(t);
            Vec3 p = o.add(turned(at[0], at[1], at[2]));
            StarWonView.hover(ship, p.x, p.y, p.z, yaw + 90, 0, -1, buffers, LevelRenderer.getLightColor(level, mc.player.blockPosition().above(20)));
            return;
        }
        boolean few = VoyageMoment.few();
        List<GreetBeats.Ship> ships = GreetBeats.ships(stand, heard, t, few);
        for (GreetBeats.Ship s : ships) {
            Vec3 p = o.add(turned(s.right(), s.up(), s.ahead()));
            StarWonView.hover(ship, p.x, p.y, p.z, yaw + s.turn(), s.dip(), -1, buffers, LightTexture.FULL_BRIGHT);
        }
        double k = GreetBeats.light(t), jump = Math.max(1 - Ease.soft(0, 0.7, t), Ease.soft(GreetBeats.LENGTH - 0.4, GreetBeats.LENGTH - 0.1, t)); // they come out of a jump, and go into one
        GrantLight.begin(buffers, e.getCamera());
        for (GreetBeats.Ship s : ships) GrantLight.glow(at(o, s, 0, 1.5, 0), 14, 0xBFE4FF, jump);
        if (stand.shields) shields(o, ships, k, t);
        if (stand == Stand.FULL) switch (heard) {
            case FORCE -> crossed(o, ships, k);
            case INFLUENCE -> ribbons(o, ships, k, t, few);
            case TRADE -> lamps(o, ships, k, t, Light.TRADE.hot, Light.TRADE.mid);
            default -> lamps(o, ships, k, t, 0xFFFFFF, 0xFFF6D8);
        }
        GrantLight.end();
    }

    private static Vec3 turned(double right, double up, double ahead) {
        double a = Math.toRadians(yaw), s = Math.sin(a), c = Math.cos(a);
        return new Vec3(-c * right - s * ahead, up, -s * right + c * ahead);
    }

    private static Vec3 at(Vec3 o, GreetBeats.Ship s, double right, double up, double ahead) { return o.add(turned(s.right() + right, s.up() + up, s.ahead() + ahead)); }

    /** Their beams, crossed over the pilot's way like lifted swords. */
    private static void crossed(Vec3 o, List<GreetBeats.Ship> ships, double k) {
        for (int i = 0; i < ships.size(); i++) {
            GreetBeats.Ship s = ships.get(i);
            double over = s.right() == 0 ? 0 : -Math.signum(s.right()) * 34;
            Vec3 from = at(o, s, 0, 2.5, -2), to = at(o, s, over * k, 2.5 + 24 * k, -8);
            GrantLight.line(from, to, 0.9, Light.FORCE.mid, 0.25 * k);
            GrantLight.line(from, to, 0.3, Light.FORCE.hot, 0.9 * k);
            GrantLight.glow(from, 2.2, Light.FORCE.mid, 0.6 * k);
        }
    }

    /** Song as light, from each of theirs to the pilot's ship. */
    private static void ribbons(Vec3 o, List<GreetBeats.Ship> ships, double k, double t, boolean few) {
        int parts = few ? 14 : 30;
        for (int i = 0; i < ships.size(); i++) {
            Vec3 from = at(o, ships.get(i), 0, 2, 0), to = o.add(turned(0, 1.5, 4)), was = from;
            for (int j = 1; j <= parts; j++) {
                double u = j / (double) parts, calm = Math.sin(Math.PI * u);
                Vec3 p = from.lerp(to, u).add(turned(2.2 * calm * Math.sin(u * 9 - t * 3 + i * 2), 1.6 * calm * Math.cos(u * 7 - t * 2.4 + i), 0));
                double lit = k * Ease.soft(u - 0.15, u, (t - GreetBeats.COME) / 1.6);
                GrantLight.line(was, p, 0.8, Light.INFLUENCE.mid, 0.28 * lit);
                GrantLight.line(was, p, 0.22, Light.INFLUENCE.hot, 0.8 * lit);
                if ((j + (int) (t * 6)) % 6 == 0) GrantLight.spark(p, 0.35, Light.INFLUENCE.hot, Light.INFLUENCE.mid, 0.9 * lit);
                was = p;
            }
        }
    }

    /** A lamp on each side of every ship, lit one pair after the other down the line. */
    private static void lamps(Vec3 o, List<GreetBeats.Ship> ships, double k, double t, int hot, int rgb) {
        for (int i = 0; i < ships.size(); i++) {
            double lit = k * Ease.soft(0, 0.3, t - GreetBeats.COME - 0.35 * (i / 2)) * (0.85 + 0.15 * Math.sin(t * 2.2 - i / 2));
            for (int s = -1; s <= 1; s += 2) {
                Vec3 p = at(o, ships.get(i), s * 3.2, 1.6, 0);
                GrantLight.spark(p, 0.45, hot, rgb, lit);
                GrantLight.glow(p, 3.4, rgb, 0.55 * lit);
            }
        }
    }

    private static void shields(Vec3 o, List<GreetBeats.Ship> ships, double k, double t) {
        for (GreetBeats.Ship s : ships) {
            Vec3 p = at(o, s, 0, 1.5, 0);
            GrantLight.glow(p, 8, 0x58B8FF, 0.32 * k * (0.85 + 0.15 * Math.sin(t * 5 + s.right())));
            if (stand == Stand.WARY) for (int e = -1; e <= 1; e += 2) GrantLight.spark(at(o, s, e * 0.9, 1.6, -4), 0.5, 0xFFB0A0, 0xFF3020, 0.95 * k);
        }
    }
}
