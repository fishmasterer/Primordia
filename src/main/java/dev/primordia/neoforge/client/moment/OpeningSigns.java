package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Something is up there before the ship comes, in a world with no start valley for it to watch ({@link WatchClient}): while the player is still
 * human and has no Nest, one warm star moves among the others, and now and then the sky hums. Only for players who would see the ship.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class OpeningSigns {
    private OpeningSigns() {}

    /** Seconds the star takes to cross the sky and start again; ticks between hums. */
    private static final double CROSSING = 420;
    private static final int HUM_EVERY = 1500;
    private static int human;

    private static boolean on(Minecraft mc) {
        return !WatchClient.there() && mc.level != null && mc.player != null && mc.level.dimension() == Level.OVERWORLD && OpeningClient.shows().isEmpty() && SleepClient.shows().isEmpty()
                && MomentPlayer.length() != Opening.Length.OFF && !mc.player.isSpectator() && ClientForms.self().isEmpty();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        if (!on(mc)) {
            human = 0;
            return;
        }
        if (++human % HUM_EVERY == 500 && mc.level.canSeeSky(mc.player.blockPosition().above()))
            OpeningMoment.sound(PrimordiaSounds.OPENING_HUM.get(), 0.22f, 1);
    }

    @SubscribeEvent
    public static void star(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        Minecraft mc = Minecraft.getInstance();
        if (!on(mc)) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        float k = mc.level.getStarBrightness(pt) * 2 * (1 - mc.level.getRainLevel(pt));
        if (k < 0.02) return;
        double across = (mc.level.getGameTime() + pt) / 20 % CROSSING / CROSSING, a = Math.PI * (0.12 + 0.76 * across);
        k *= (float) Math.min(1, Math.min(across, 1 - across) * 20);
        Vec3 d = new Vec3(Math.cos(a), Math.sin(a) * 0.75, -0.55).normalize().scale(100);
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer v = buffers.getBuffer(RenderType.dragonRays());
        OpeningArt.glint(v, e.getCamera(), d, 1.5f, new float[]{1, 0.86f, 0.62f}, Math.min(1, k * 1.6f));
        OpeningArt.endOnSky(buffers, e);
    }
}
