package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.GlowLight;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Bodies that glow, and raiders with torches, light up the dark around them ({@link GlowLight}). The light is only drawn, by mixins that ask here
 * for the light at a block, at an entity and at the edge of the view; the level's own light is left alone. The blocks
 * round a light are drawn again when it moves, which it does a whole block at a time.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class GlowLightClient {
    private GlowLightClient() {}

    private static final int EVERY = 4;
    /** The light of each glowing body, by entity id. */
    private static final Map<Integer, GlowLight.Spot> lit = new HashMap<>();
    /** The same for the threads that draw chunks, which read it while the game goes on. */
    private static volatile List<GlowLight.Spot> spots = List.of();

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        lit.clear();
        spots = List.of();
    }

    /** Another world is drawn anew anyway. */
    @SubscribeEvent
    public static void moved(ClientPlayerNetworkEvent.Clone e) {
        lit.clear();
        spots = List.of();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused() || mc.player.tickCount % EVERY != 0) return;
        Map<Integer, GlowLight.Spot> now = new HashMap<>();
        if (PrimordiaConfig.get(PrimordiaClientConfig.GLOW_LIGHT)) {
            var eye = mc.gameRenderer.getMainCamera().getPosition();
            mc.level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye, GlowLight.SEEN * 2, GlowLight.SEEN * 2, GlowLight.SEEN * 2), o -> glows(mc.player, o)).stream()
                    .filter(o -> o.position().distanceTo(eye) <= GlowLight.SEEN)
                    .sorted(Comparator.comparingDouble(o -> o.position().distanceTo(eye) - (lit.containsKey(o.getId()) ? GlowLight.KEEPS : 0)))
                    .limit(GlowLight.MOST).forEach(o -> {
                        var at = new GlowLight.Spot(o.getX(), o.getY(0.5), o.getZ());
                        var was = lit.get(o.getId());
                        now.put(o.getId(), was == null ? at : was.follow(at));
                    });
        }
        if (now.equals(lit)) return;
        Set<GlowLight.Section> changed = new HashSet<>();
        lit.forEach((id, was) -> { if (!was.equals(now.get(id))) GlowLight.touched(was, changed); });
        now.forEach((id, is) -> { if (!is.equals(lit.get(id))) GlowLight.touched(is, changed); });
        lit.clear();
        lit.putAll(now);
        spots = List.copyOf(now.values());
        for (GlowLight.Section s : changed) mc.levelRenderer.setSectionDirty(s.x(), s.y(), s.z());
    }

    /** One that glows where its light would show: not by day, nor one whose light would give a hidden player away. */
    private static boolean glows(Player me, LivingEntity o) {
        if (!o.isAlive() || o.isSpectator() || o != me && o.isInvisible()) return false;
        boolean torch = o instanceof CreatureEntity r && r.tribeTool().equals("raid_torch");
        boolean glow = torch || PrimordiaConfig.get(PrimordiaConfig.ELEMENTS) && (o instanceof CreatureEntity c ? c.has(Abilities.GLOW) : o instanceof Player p && Forms.has(p, Abilities.GLOW) && !Stages.isSpawnling(p));
        return glow && o.level().getMaxLocalRawBrightness(BlockPos.containing(o.getX(), o.getEyeY(), o.getZ())) < GlowLight.AT_BODY;
    }

    /** Minecraft's packed light for a block, with the glow round it. Its low half is the block light, in sixteenths. */
    public static int blocks(BlockAndTintGetter in, BlockPos at, int packed) {
        List<GlowLight.Spot> now = spots;
        // Only the world: the scenes of screens are drawn from small worlds of their own.
        if (now.isEmpty() || !(in instanceof RenderChunkRegion || in instanceof Level)) return packed;
        int glow = (int) (light(now, at) * 16);
        return glow <= (packed & 0xFFFF) ? packed : packed & 0xFFFF0000 | glow;
    }

    /** The block light at a place, 0 to 15, with the glow round it. */
    public static int level(BlockPos at, int light) {
        List<GlowLight.Spot> now = spots;
        return now.isEmpty() ? light : Math.max(light, (int) Math.round(light(now, at)));
    }

    private static double light(List<GlowLight.Spot> now, BlockPos at) {
        return GlowLight.at(now, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
    }
}
