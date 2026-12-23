package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.galaxy.PlanetCharacter.WeatherKind;
import dev.primordia.core.galaxy.PlanetWeather;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.PlanetWeatherMsg;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A planet's weather as this client sees it (docs/planet-sky.md, "Weather"). The server sends the kind and the seed
 * ({@link PlanetWeatherMsg}); the storm cells are worked out here every frame, the same as on the server. A generated
 * planet's biomes never rain, so the game draws nothing: the fall is drawn here, column by column, only inside the
 * cells, with the game's rain and snow pictures tinted for the kind. Called from {@link PlanetSkyEffects}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PlanetWeatherClient {
    private PlanetWeatherClient() {}

    private static final ResourceLocation RAIN = ResourceLocation.withDefaultNamespace("textures/environment/rain.png");
    private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("textures/environment/snow.png");
    /** Sight in a dust storm and in fog, in blocks, and how far a nameplate shows in dust. */
    static final float DUST_SIGHT = 24, FOG_SIGHT = 40;
    private static final int DUST = 0x9A7650, ASH = 0x6E6A66;

    private static final Map<ResourceLocation, PlanetWeatherMsg> told = new HashMap<>();
    private static int soundTime;

    public static void arrive(PlanetWeatherMsg msg) {
        told.put(msg.dimension(), msg);
    }

    @Nullable
    static PlanetWeatherMsg forLevel(@Nullable ClientLevel level) {
        return level == null ? null : told.get(level.dimension().location());
    }

    /** How hard it storms at a place, and what. */
    static double storm(PlanetWeatherMsg m, ClientLevel level, double x, double z) {
        return PlanetWeather.at(m.cells(level.getGameTime()), x, z);
    }

    /** The kind and its strength at the camera; 0 when clear. */
    private static double here(PlanetWeatherMsg m, ClientLevel level) {
        Vec3 at = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return storm(m, level, at.x, at.z);
    }

    // ---- the light under a storm ---------------------------------------------------------------------------------

    /** The planet's own storm is what darkens its sky here, never the world's rain the server forwards. */
    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        ClientLevel level = Minecraft.getInstance().level;
        PlanetWeatherMsg m = forLevel(level);
        if (m == null) return;
        WeatherKind k = m.weatherKind();
        double s = k == WeatherKind.CLEAR ? 0 : here(m, level);
        boolean dims = k == WeatherKind.RAIN || k == WeatherKind.THUNDER || k == WeatherKind.SNOW || k == WeatherKind.ASH;
        level.setRainLevel(dims ? (float) s : 0);
        level.setThunderLevel(k == WeatherKind.THUNDER ? (float) s : 0);
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog e) {
        ClientLevel level = Minecraft.getInstance().level;
        PlanetWeatherMsg m = forLevel(level);
        if (m == null || e.getCamera().getFluidInCamera() != net.minecraft.world.level.material.FogType.NONE) return;
        WeatherKind k = m.weatherKind();
        float sight = k == WeatherKind.DUST ? DUST_SIGHT : k == WeatherKind.FOG ? FOG_SIGHT : 0;
        if (sight == 0) return;
        double s = here(m, level);
        if (s <= 0) return;
        float far = Mth.lerp((float) s, e.getFarPlaneDistance(), Math.min(e.getFarPlaneDistance(), sight));
        e.setFarPlaneDistance(far);
        e.setNearPlaneDistance(Math.min(e.getNearPlaneDistance(), far * 0.1f));
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void fogColour(ViewportEvent.ComputeFogColor e) {
        ClientLevel level = Minecraft.getInstance().level;
        PlanetWeatherMsg m = forLevel(level);
        if (m == null) return;
        WeatherKind k = m.weatherKind();
        int tint = k == WeatherKind.DUST ? DUST : k == WeatherKind.ASH ? ASH : k == WeatherKind.FOG ? 0xB8BCC0 : -1;
        if (tint < 0) return;
        float s = (float) here(m, level) * 0.8f;
        if (s <= 0) return;
        e.setRed(Mth.lerp(s, e.getRed(), (tint >> 16 & 255) / 255f));
        e.setGreen(Mth.lerp(s, e.getGreen(), (tint >> 8 & 255) / 255f));
        e.setBlue(Mth.lerp(s, e.getBlue(), (tint & 255) / 255f));
    }

    /** In a dust storm nobody's nameplate shows beyond sight. */
    @SubscribeEvent
    public static void nameplate(RenderNameTagEvent e) {
        if (!hidden(e.getEntity().getX(), e.getEntity().getZ(), e.getEntity().position())) return;
        e.setCanRender(TriState.FALSE);
    }

    /** Whether a thing at a place is hidden by a dust storm round the camera. */
    public static boolean hidden(double x, double z, Vec3 at) {
        ClientLevel level = Minecraft.getInstance().level;
        PlanetWeatherMsg m = forLevel(level);
        if (m == null || m.weatherKind() != WeatherKind.DUST || here(m, level) <= 0) return false;
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        return eye.distanceTo(at) > DUST_SIGHT;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        told.clear();
    }

    // ---- the fall ------------------------------------------------------------------------------------------------

    private static final float[] sizeX = new float[1024], sizeZ = new float[1024];

    static {
        for (int i = 0; i < 32; i++)
            for (int j = 0; j < 32; j++) {
                float x = j - 16, z = i - 16, len = Mth.sqrt(x * x + z * z);
                sizeX[i << 5 | j] = len == 0 ? 0 : -z / len;
                sizeZ[i << 5 | j] = len == 0 ? 0 : x / len;
            }
    }

    /** Draws the fall round the camera, only in the columns a cell is over. True when this is a planet with weather. */
    static boolean render(ClientLevel level, int ticks, float partial, LightTexture light, double cx, double cy, double cz) {
        PlanetWeatherMsg m = forLevel(level);
        if (m == null) return false;
        WeatherKind k = m.weatherKind();
        if (k == WeatherKind.CLEAR || k == WeatherKind.FOG) return true;
        List<PlanetWeather.Cell> cells = m.cells(level.getGameTime());
        if (cells.isEmpty() || PlanetWeather.at(cells, cx, cz) <= 0 && cells.stream().noneMatch(c -> Math.hypot(c.x() - cx, c.z() - cz) < c.radius() + 12)) return true;
        boolean streak = k == WeatherKind.RAIN || k == WeatherKind.THUNDER;
        int reach = Minecraft.useFancyGraphics() ? 10 : 5;
        int ix = Mth.floor(cx), iy = Mth.floor(cy), iz = Mth.floor(cz);
        float time = ticks + partial;
        light.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(Minecraft.useShaderTransparency());
        RenderSystem.setShader(GameRenderer::getParticleShader);
        RenderSystem.setShaderTexture(0, streak ? RAIN : SNOW);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        boolean any = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = iz - reach; z <= iz + reach; z++)
            for (int x = ix - reach; x <= ix + reach; x++) {
                double s = PlanetWeather.at(cells, x + 0.5, z + 0.5);
                if (s <= 0) continue;
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                int lo = Math.max(iy - reach, ground), hi = Math.max(iy + reach, ground);
                if (lo == hi) continue;
                int idx = (z - iz + 16) * 32 + x - ix + 16;
                double dx = sizeX[idx] * 0.5, dz = sizeZ[idx] * 0.5;
                RandomSource r = RandomSource.create((long) x * x * 3121 + x * 45238971L ^ (long) z * z * 418711 + z * 13761L);
                double ox = x + 0.5 - cx, oz = z + 0.5 - cz;
                float edge = (float) Math.sqrt(ox * ox + oz * oz) / reach;
                float alpha = (float) (((1 - edge * edge) * 0.5f + 0.5f) * s);
                pos.set(x, Math.max(iy, ground), z);
                int packed = LevelRenderer.getLightColor(level, pos);
                int colour;
                float v0, u0 = 0;
                if (streak) {
                    colour = BiomeColors.getAverageWaterColor(level, pos) | 0xFF000000;
                    colour = mix(colour, 0xFFFFFFFF, 0.55f);
                    int seed = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 255;
                    float speed = 3 + r.nextFloat();
                    v0 = -(((ticks & 131071) + seed) + partial) / 32f * speed % 32f;
                } else {
                    colour = k == WeatherKind.DUST ? 0xFF000000 | DUST : k == WeatherKind.ASH ? 0xFF000000 | ASH : 0xFFFFFFFF;
                    float slow = k == WeatherKind.ASH ? 1024f : 512f;
                    v0 = -((ticks & (int) slow - 1) + partial) / slow + (float) (r.nextDouble() + time * r.nextGaussian() * 0.001);
                    u0 = (float) (r.nextDouble() + time * 0.01 * r.nextGaussian());
                    if (k == WeatherKind.DUST) u0 += time * 0.08f; // blown sideways
                    v0 *= k == WeatherKind.DUST ? 0.3f : 1;
                }
                any = true;
                quad(b, x - cx, z - cz, dx, dz, lo - cy, hi - cy, u0, v0, lo, hi, colour, alpha, packed);
            }
        if (any) BufferUploader.drawWithShader(b.buildOrThrow());
        else b.build();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        light.turnOffLightLayer();
        return true;
    }

    private static void quad(BufferBuilder b, double x, double z, double dx, double dz, double y0, double y1, float u0, float v0, int lo, int hi, int rgb, float alpha, int light) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, bl = (rgb & 255) / 255f;
        b.addVertex((float) (x - dx + 0.5), (float) y1, (float) (z - dz + 0.5)).setUv(u0, lo * 0.25f + v0).setColor(r, g, bl, alpha).setLight(light);
        b.addVertex((float) (x + dx + 0.5), (float) y1, (float) (z + dz + 0.5)).setUv(u0 + 1, lo * 0.25f + v0).setColor(r, g, bl, alpha).setLight(light);
        b.addVertex((float) (x + dx + 0.5), (float) y0, (float) (z + dz + 0.5)).setUv(u0 + 1, hi * 0.25f + v0).setColor(r, g, bl, alpha).setLight(light);
        b.addVertex((float) (x - dx + 0.5), (float) y0, (float) (z - dz + 0.5)).setUv(u0, hi * 0.25f + v0).setColor(r, g, bl, alpha).setLight(light);
    }

    private static int mix(int a, int b, float k) {
        int r = (int) Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(k, a >> 8 & 255, b >> 8 & 255), bl = (int) Mth.lerp(k, a & 255, b & 255);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** Splashes and the sound of rain round the camera, inside a wet cell. True when this is a planet with weather. */
    static boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        PlanetWeatherMsg m = forLevel(level);
        if (m == null) return false;
        if (m.weatherKind() != WeatherKind.RAIN && m.weatherKind() != WeatherKind.THUNDER) return true;
        List<PlanetWeather.Cell> cells = m.cells(level.getGameTime());
        if (cells.isEmpty()) return true;
        RandomSource r = RandomSource.create(ticks * 312987231L);
        BlockPos at = BlockPos.containing(camera.getPosition());
        BlockPos last = null;
        int n = Minecraft.useFancyGraphics() ? 100 : 50;
        for (int i = 0; i < n; i++) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at.offset(r.nextInt(21) - 10, 0, r.nextInt(21) - 10));
            if (Math.abs(top.getY() - at.getY()) > 10 || r.nextDouble() > PlanetWeather.at(cells, top.getX() + 0.5, top.getZ() + 0.5)) continue;
            last = top;
            level.addParticle(ParticleTypes.RAIN, top.getX() + r.nextDouble(), top.getY() + 0.05, top.getZ() + r.nextDouble(), 0, 0, 0);
        }
        if (last != null && r.nextInt(3) < soundTime++) {
            soundTime = 0;
            boolean under = last.getY() > at.getY() + 1 && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at).getY() > at.getY();
            level.playLocalSound(last, under ? SoundEvents.WEATHER_RAIN_ABOVE : SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, under ? 0.1f : 0.2f, under ? 0.5f : 1, false);
        }
        return true;
    }

    // ---- seen from above, and the aurora -----------------------------------------------------------------------------

    /** The storm cells as dark discs at cloud height: from below a storm's roof, from a ship on the way down a place to avoid. */
    static void cellsFromAbove(ClientLevel level, float cloudY, Matrix4f view, double cx, double cy, double cz) {
        PlanetWeatherMsg m = forLevel(level);
        if (m == null || m.weatherKind() == WeatherKind.CLEAR) return;
        List<PlanetWeather.Cell> cells = m.cells(level.getGameTime());
        if (cells.isEmpty()) return;
        int rgb = switch (m.weatherKind()) {
            case DUST -> DUST;
            case ASH -> ASH;
            case SNOW, FOG -> 0xD8DCE0;
            default -> 0x4A5058;
        };
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, bl = (rgb & 255) / 255f;
        for (PlanetWeather.Cell c : cells) {
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            float y = (float) (cloudY - cy);
            b.addVertex(view, (float) (c.x() - cx), y, (float) (c.z() - cz)).setColor(r, g, bl, (float) (0.75 * c.strength()));
            for (int i = 0; i <= 48; i++) {
                double a = i * Math.PI * 2 / 48;
                b.addVertex(view, (float) (c.x() + Math.cos(a) * c.radius() - cx), y, (float) (c.z() + Math.sin(a) * c.radius() - cz)).setColor(r, g, bl, 0f);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        }
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** Whether tonight has an aurora here. */
    static boolean aurora(ClientLevel level) {
        PlanetWeatherMsg m = forLevel(level);
        return m != null && m.aurora();
    }
}
