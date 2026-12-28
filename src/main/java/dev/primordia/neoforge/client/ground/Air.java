package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.shaders.FogShape;
import dev.primordia.core.air.HomeAir;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.Tags;
import org.jetbrains.annotations.Nullable;

/** The home world's air ({@link HomeAir}) as the camera has it: it changes slowly from one land to the next, and is not there in caves or water. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Air {
    private Air() {}

    /** Never so thick that one can't see this far, in blocks. */
    private static final float LEAST = 72;

    @Nullable private static HomeAir.Air air;
    private static HomeAir.Air want = HomeAir.Air.CLEAR;

    static void forget() { air = null; }

    static boolean home(Level level) { return level.dimension() == Level.OVERWORLD; }

    static void tick(ClientLevel level, Vec3 eye, long now) {
        if (!home(level)) {
            air = null;
            return;
        }
        if (now % 10 == 0 || air == null) {
            BlockPos at = BlockPos.containing(eye);
            double open = Math.min(1, level.getBrightness(LightLayer.SKY, at) / 8.0);
            HomeAir.Air here = HomeAir.of(land(level.getBiome(at)), level.getDayTime(), eye.y - level.getSeaLevel(), level.getRainLevel(1));
            want = HomeAir.Air.CLEAR.toward(here, open);
        }
        air = air == null ? want : air.toward(want, 0.03);
    }

    /** What kind of land a biome is. */
    static HomeAir.Land land(Holder<Biome> b) {
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH)) return HomeAir.Land.OCEAN;
        if (b.is(Tags.Biomes.IS_SWAMP)) return HomeAir.Land.SWAMP;
        if (b.is(BiomeTags.IS_JUNGLE)) return HomeAir.Land.JUNGLE;
        if (b.is(BiomeTags.IS_BADLANDS)) return HomeAir.Land.BADLANDS;
        if (b.is(Tags.Biomes.IS_DESERT)) return HomeAir.Land.DESERT;
        if (b.is(BiomeTags.IS_SAVANNA)) return HomeAir.Land.SAVANNA;
        if (b.is(Tags.Biomes.IS_SNOWY) || b.is(Tags.Biomes.IS_ICY)) return HomeAir.Land.SNOW;
        if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) return HomeAir.Land.MOUNTAIN;
        return b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) ? HomeAir.Land.FOREST : HomeAir.Land.PLAINS;
    }

    private static boolean shows(net.minecraft.client.Camera camera) {
        return air != null && Grounding.on() && camera.getFluidInCamera() == FogType.NONE
                && !(camera.getEntity() instanceof net.minecraft.world.entity.LivingEntity l && (l.hasEffect(MobEffects.BLINDNESS) || l.hasEffect(MobEffects.DARKNESS)));
    }

    /** The sky, leaning a little to the air's colour, or null: as it was. */
    @Nullable
    public static Vec3 sky(ClientLevel level, Vec3 c) {
        if (air == null || !home(level) || !Grounding.on()) return null;
        return LairPresence.lean(lean(c, air.tint() * 0.45), 0.55);
    }

    /** A colour leaning to the air's, no brighter than it was: the air is dark at night. */
    private static Vec3 lean(Vec3 c, double k) {
        double bright = Math.max(c.x, Math.max(c.y, c.z));
        return c.lerp(new Vec3(air.r() * bright, air.g() * bright, air.b() * bright), k);
    }

    @SubscribeEvent
    public static void colour(ViewportEvent.ComputeFogColor e) {
        if (!shows(e.getCamera())) return;
        Vec3 c = LairPresence.lean(lean(new Vec3(e.getRed(), e.getGreen(), e.getBlue()), air.tint()), 1);
        e.setRed((float) c.x);
        e.setGreen((float) c.y);
        e.setBlue((float) c.z);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void depth(ViewportEvent.RenderFog e) {
        if (e.getMode() != FogRenderer.FogMode.FOG_TERRAIN || e.getType() != FogType.NONE || !shows(e.getCamera()) || air.haze() < 0.01 && LairPresence.near() < 0.01) return;
        float was = e.getFarPlaneDistance(), far = LairPresence.sight(Math.max(Math.min(was, LEAST), (float) (was * air.sight())));
        e.setFarPlaneDistance(far);
        e.setNearPlaneDistance(Math.min(e.getNearPlaneDistance(), (float) (far * (0.9 - Math.max(0.85 * air.haze(), 0.65 * LairPresence.near())))));
        e.setFogShape(FogShape.CYLINDER);
        e.setCanceled(true); // which is how the event takes the new depths
    }
}
