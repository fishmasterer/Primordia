package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetClock;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.neoforge.worldgen.PlanetSkyMsg;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The sky of a generated planet (docs/planet-sky.md): the game's own sky in the planet's colours, with its sun
 * coloured and sized by its star, a second sun for a double star, up to three moons with phases on paths of their
 * own, a ring, and the giant a moon circles. A planet saved before planets had characters is drawn as the game draws
 * any sky. One for planets with air and one for those without, which have no clouds or sunrise and stay dark.
 */
final class PlanetSkyEffects extends DimensionSpecialEffects.OverworldEffects {
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    /** How far off the sky is drawn, as the game draws its sun and moon. */
    private static final float FAR = 100;
    /** A home-sized moon, as the angle from its middle to its edge. */
    private static final double MOON_DEGREES = 3.2;

    private final boolean air;

    PlanetSkyEffects(boolean air) {
        this.air = air;
    }

    @Override
    public float getCloudHeight() {
        return air ? super.getCloudHeight() : Float.NaN;
    }

    private static PlanetHeavens.Sun sunOf(ClientLevel level) {
        PlanetSkyMsg m = PlanetSkyClient.forLevel(level);
        return m == null ? PlanetHeavens.HOME_SUN : PlanetHeavens.sun(m.starKind(), m.heavens().secondSun());
    }

    @Override
    public float[] getSunriseColor(float time, float partial) {
        if (!air) return null;
        float[] c = super.getSunriseColor(time, partial);
        ClientLevel level = Minecraft.getInstance().level;
        if (c == null || level == null) return c;
        int sun = sunOf(level).colour();
        return new float[]{c[0] * (0.4f + 0.6f * (sun >> 16 & 255) / 255f), c[1] * (0.4f + 0.6f * (sun >> 8 & 255) / 255f), c[2] * (0.4f + 0.6f * (sun & 255) / 255f), c[3]};
    }

    /** A blue giant's daylight is cold and a red dwarf's warm: the fog takes the star's light. */
    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 colour, float brightness) {
        Vec3 c = super.getBrightnessDependentFogColor(colour, brightness);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return c;
        int fog = sunOf(level).fog();
        return c.multiply((fog >> 16 & 255) / 255.0, (fog >> 8 & 255) / 255.0, (fog & 255) / 255.0);
    }

    /** Moons, a ring or a giant light the night: the sky's share of the light map is never lower than they leave it. */
    @Override
    public void adjustLightmapColors(ClientLevel level, float partial, float skyDarken, float flicker, float skyLight, int block, int sky, Vector3f colours) {
        PlanetSkyMsg m = PlanetSkyClient.forLevel(level);
        if (m == null) return;
        float least = 0.2f + 0.8f * (float) PlanetClock.nightFloor(m.heavens());
        if (skyDarken >= least) return;
        float shine = LightTexture.getBrightness(level.dimensionType(), sky);
        Vector3f was = new Vector3f(skyDarken, skyDarken, 1).lerp(new Vector3f(1, 1, 1), 0.35f).mul(shine * (skyDarken * 0.95f + 0.05f));
        Vector3f now = new Vector3f(least, least, 1).lerp(new Vector3f(1, 1, 1), 0.35f).mul(shine * (least * 0.95f + 0.05f));
        colours.add(now.sub(was).mul(0.96f));
    }

    private static boolean blinded(Camera camera) {
        return camera.getEntity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS));
    }

    /** The game's own sky, but with this planet's sun and what else hangs there. */
    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera, Matrix4f projection, boolean foggy, Runnable setupFog) {
        PlanetSkyMsg m = PlanetSkyClient.forLevel(level);
        if (m == null) return false;
        LevelRenderer lr = Minecraft.getInstance().levelRenderer;
        setupFog.run();
        if (foggy) return true;
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA || blinded(camera)) return true;
        if (lr.skyBuffer == null || lr.starBuffer == null || lr.darkBuffer == null) return false;
        PoseStack pose = new PoseStack();
        pose.mulPose(view);
        Vec3 colour = level.getSkyColor(camera.getPosition(), partial);
        FogRenderer.levelFogColor();
        Tesselator tesselator = Tesselator.getInstance();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor((float) colour.x, (float) colour.y, (float) colour.z, 1);
        ShaderInstance shader = RenderSystem.getShader();
        lr.skyBuffer.bind();
        lr.skyBuffer.drawWithShader(pose.last().pose(), projection, shader);
        VertexBuffer.unbind();
        RenderSystem.enableBlend();
        float turn = level.getTimeOfDay(partial);
        float[] sunrise = getSunriseColor(turn, partial);
        if (sunrise != null) sunrise(tesselator, pose, level, partial, sunrise);

        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        float clear = 1 - level.getRainLevel(partial);
        PlanetCharacter.Sky sky = m.heavens();
        PlanetHeavens.Sun sun = PlanetHeavens.sun(m.starKind(), sky.secondSun());
        Matrix4f at = pose.last().pose();
        if (sun.twin()) sun(tesselator, at, PlanetHeavens.onPath(turn - sun.trail() / 360.0, 0), 30 * sun.secondSize(), sun.second(), clear);
        sun(tesselator, at, PlanetHeavens.onPath(turn, 0), 30 * sun.size(), sun.colour(), clear);

        float stars = level.getStarBrightness(partial) * clear;
        if (stars > 0) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.mulPose(Axis.XP.rotationDegrees(turn * 360));
            RenderSystem.setShaderColor(stars, stars, stars, stars);
            FogRenderer.setupNoFog();
            lr.starBuffer.bind();
            lr.starBuffer.drawWithShader(pose.last().pose(), projection, GameRenderer.getPositionShader());
            VertexBuffer.unbind();
            setupFog.run();
            pose.popPose();
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (stars > 0.2f && PlanetWeatherClient.aurora(level)) aurora(tesselator, pose.last().pose(), ticks + partial, Math.min(1, (stars - 0.2f) * 2));

        // What hangs there, nearest last: the giant, the moons, the ring. They hide the stars and suns behind them.
        RenderSystem.defaultBlendFunc();
        double[] toSun = PlanetHeavens.onPath(turn, 0);
        float day = Mth.clamp((level.getSkyDarken(partial) - 0.2f) / 0.8f, 0, 1);
        double days = m.days(level.getGameTime());
        sky.giant().ifPresent(g -> ball(tesselator, at, PlanetHeavens.giantAt(m.seed()), PlanetHeavens.giantRadius(g), g.colour(), g.bands(), m.seed(), toSun, day, clear, 0.9f, 0.3f, 28));
        for (int i = 0; i < sky.moons().size(); i++) {
            PlanetCharacter.Moon moon = sky.moons().get(i);
            double[] where = PlanetHeavens.onPath(PlanetHeavens.moonTurn(turn, PlanetHeavens.orbit(i, moon, days)), PlanetHeavens.tilt(i, moon));
            ball(tesselator, at, where, MOON_DEGREES * moon.size(), moon.colour(), moon.colour(), 0, toSun, day, clear, 0.6f, 0, 10);
        }
        if (sky.ring().kind() != PlanetCharacter.RingKind.NONE) {
            double z = PlanetSkyClient.standingZ(level, camera.getPosition().z);
            ring(tesselator, at, sky.ring(), PlanetHeavens.latitude(z, PlanetRecipe.EDGE), day, clear);
        }

        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(0, 0, 0, 1);
        double below = Minecraft.getInstance().player == null ? 1 : Minecraft.getInstance().player.getEyePosition(partial).y - level.getLevelData().getHorizonHeight(level);
        if (below < 0) {
            pose.pushPose();
            pose.translate(0, 12, 0);
            lr.darkBuffer.bind();
            lr.darkBuffer.drawWithShader(pose.last().pose(), projection, shader);
            VertexBuffer.unbind();
            pose.popPose();
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
        return true;
    }

    /** The fall inside the planet's storm cells ({@link PlanetWeatherClient}): its biomes never rain, so the game draws none. */
    @Override
    public boolean renderSnowAndRain(ClientLevel level, int ticks, float partial, LightTexture light, double x, double y, double z) {
        return PlanetWeatherClient.render(level, ticks, partial, light, x, y, z);
    }

    @Override
    public boolean tickRain(ClientLevel level, int ticks, Camera camera) {
        return PlanetWeatherClient.tickRain(level, ticks, camera);
    }

    /** The game's clouds, and the storm cells as darker discs among them. */
    @Override
    public boolean renderClouds(ClientLevel level, int ticks, float partial, PoseStack pose, double x, double y, double z, Matrix4f view, Matrix4f projection) {
        PoseStack at = new PoseStack();
        at.mulPose(view);
        PlanetWeatherClient.cellsFromAbove(level, getCloudHeight() + 2, at.last().pose(), x, y, z);
        return false;
    }

    /** An aurora: three curtains low in the northern sky, swaying, green below and violet above. */
    private static void aurora(Tesselator t, Matrix4f m, float time, float bright) {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        for (int band = 0; band < 3; band++) {
            BufferBuilder b = t.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
            double base = 12 + band * 7, phase = band * 1.7;
            for (int i = 0; i <= 40; i++) {
                double yaw = Math.toRadians(-70 + i * 3.5 + band * 6);
                double sway = Math.sin(i * 0.35 + time * 0.012 + phase) * 4 + Math.sin(i * 0.9 - time * 0.02) * 1.5;
                double low = Math.toRadians(base + sway * 0.5), high = Math.toRadians(base + 16 + sway);
                float edge = (float) Math.sin(Math.PI * i / 40.0), a = 0.45f * bright * edge;
                b.addVertex(m, (float) (100 * Math.sin(yaw) * Math.cos(low)), (float) (100 * Math.sin(low)), (float) (-100 * Math.cos(yaw) * Math.cos(low))).setColor(0.3f, 1f, 0.55f, a);
                b.addVertex(m, (float) (100 * Math.sin(yaw) * Math.cos(high)), (float) (100 * Math.sin(high)), (float) (-100 * Math.cos(yaw) * Math.cos(high))).setColor(0.55f, 0.3f, 0.9f, 0f);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        }
        RenderSystem.defaultBlendFunc();
    }

    /** The glow round the sun at dawn and dusk, as the game draws it. */
    private static void sunrise(Tesselator t, PoseStack pose, ClientLevel level, float partial, float[] c) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(level.getSunAngle(partial)) < 0 ? 180 : 0));
        pose.mulPose(Axis.ZP.rotationDegrees(90));
        Matrix4f m = pose.last().pose();
        BufferBuilder b = t.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        b.addVertex(m, 0, 100, 0).setColor(c[0], c[1], c[2], c[3]);
        for (int j = 0; j <= 16; j++) {
            float a = j * Mth.TWO_PI / 16;
            b.addVertex(m, Mth.sin(a) * 120, Mth.cos(a) * 120, -Mth.cos(a) * 40 * c[3]).setColor(c[0], c[1], c[2], 0);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        pose.popPose();
    }

    /** Two directions square to {@code d} and to each other: its right and its up as seen from here. */
    private static double[][] frame(double[] d) {
        double[] up = Math.abs(d[1]) > 0.98 ? new double[]{0, 0, 1} : new double[]{0, 1, 0};
        double[] r = cross(d, up);
        normalise(r);
        double[] u = cross(r, d);
        return new double[][]{r, u};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static void normalise(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        for (int i = 0; i < 3; i++) v[i] /= l;
    }

    /** The game's sun picture, tinted and sized, facing you where the sun is. */
    private static void sun(Tesselator t, Matrix4f m, double[] d, double half, int rgb, float clear) {
        double[][] f = frame(d);
        double[] r = f[0], u = f[1];
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, SUN);
        RenderSystem.setShaderColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, clear);
        BufferBuilder b = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        double[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (double[] c : corners) {
            float x = (float) (d[0] * FAR + (r[0] * c[0] + u[0] * c[1]) * half), y = (float) (d[1] * FAR + (r[1] * c[0] + u[1] * c[1]) * half),
                    z = (float) (d[2] * FAR + (r[2] * c[0] + u[2] * c[1]) * half);
            b.addVertex(m, x, y, z).setUv((float) (c[0] + 1) / 2, (float) (c[1] + 1) / 2);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    /**
     * A ball lit by the sun, so that it shows its phase: a moon, or the giant with its bands. Its lit side is pale by
     * day; its dark side hides the stars at night and by day is gone (a moon) or faint (the giant).
     */
    private static void ball(Tesselator t, Matrix4f m, double[] d, double degrees, int colour, int bands, long seed, double[] toSun, float day, float clear,
                             float dayAlpha, float darkByDay, int rings) {
        double[][] f = frame(d);
        double[] r = f[0], u = f[1];
        double half = Math.tan(Math.toRadians(degrees)) * FAR;
        int round = rings * 2;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int k = 0; k < rings; k++)
            for (int s = 0; s < round; s++) {
                int[][] corners = {{k, s}, {k + 1, s}, {k + 1, s + 1}, {k, s + 1}};
                for (int[] c : corners) {
                    double rad = c[0] / (double) rings, a = c[1] * 2 * Math.PI / round;
                    double cu = rad * Math.cos(a), cv = rad * Math.sin(a), w = Math.sqrt(Math.max(0, 1 - cu * cu - cv * cv));
                    // The ball's face here, toward you; the sun lights what faces it.
                    double nx = cu * r[0] + cv * u[0] - w * d[0], ny = cu * r[1] + cv * u[1] - w * d[1], nz = cu * r[2] + cv * u[2] - w * d[2];
                    double light = Math.max(0, nx * toSun[0] + ny * toSun[1] + nz * toSun[2]);
                    int base = colour;
                    if (bands != colour) {
                        double lat = cv + 0.08 * Math.sin(cu * 5 + seed % 7);
                        double band = 0.5 + 0.5 * Math.sin(lat * 13 + (seed & 15));
                        base = mix(colour, bands, band * band);
                    }
                    float shade = (float) (0.05 + 0.95 * light);
                    float lit = (float) Math.min(1, light * 3);
                    float alpha = clear * Mth.lerp(lit, Mth.lerp(day, 0.95f, darkByDay), Mth.lerp(day, 1, dayAlpha));
                    float x = (float) (d[0] * FAR + (r[0] * cu + u[0] * cv) * half), y = (float) (d[1] * FAR + (r[1] * cu + u[1] * cv) * half),
                            z = (float) (d[2] * FAR + (r[2] * cu + u[2] * cv) * half);
                    b.addVertex(m, x, y, z).setColor((base >> 16 & 255) / 255f * shade, (base >> 8 & 255) / 255f * shade, (base & 255) / 255f * shade, alpha);
                }
            }
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static int mix(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    /** The ring, lying as it does from where you stand: a line overhead on the equator, a wide arch toward the edge of the map. */
    private static void ring(Tesselator t, Matrix4f m, PlanetCharacter.Ring ring, double latitude, float day, float clear) {
        double[] edges = PlanetHeavens.ringEdges(ring.kind());
        int steps = 160;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float bright = 0.7f + 0.3f * day;
        int bandsOf = ring.kind() == PlanetCharacter.RingKind.BROAD ? 4 : 1;
        for (int band = 0; band < bandsOf; band++) {
            double in = Mth.lerp(band / (double) bandsOf, edges[0], edges[1]), out = Mth.lerp((band + 0.85) / bandsOf, edges[0], edges[1]);
            float alpha = clear * (bandsOf == 1 ? 0.75f : band % 2 == 0 ? 0.6f : 0.38f) * (1 - 0.25f * day);
            strip(b, m, steps, i -> PlanetHeavens.turned(PlanetHeavens.ringPoint(latitude, in, i), ring.tilt()),
                    i -> PlanetHeavens.turned(PlanetHeavens.ringPoint(latitude, out, i), ring.tilt()), ring.colour(), bright, alpha);
        }
        // Seen edge-on, from near the equator, the ring is a bright thread across the sky.
        float thread = clear * 0.8f * (float) Math.max(0, 1 - Math.abs(latitude) / 6);
        if (thread > 0) {
            double mid = (edges[0] + edges[1]) / 2;
            strip(b, m, steps, i -> PlanetHeavens.turned(lift(PlanetHeavens.ringPoint(latitude, mid, i), -0.004), ring.tilt()),
                    i -> PlanetHeavens.turned(lift(PlanetHeavens.ringPoint(latitude, mid, i), 0.004), ring.tilt()), ring.colour(), bright, thread);
        }
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static double[] lift(double[] d, double by) {
        double[] out = {d[0], d[1], d[2] + by};
        normalise(out);
        return out;
    }

    private interface Edge {
        double[] at(double share);
    }

    private static void strip(BufferBuilder b, Matrix4f m, int steps, Edge inner, Edge outer, int rgb, float bright, float alpha) {
        float red = (rgb >> 16 & 255) / 255f * bright, green = (rgb >> 8 & 255) / 255f * bright, blue = (rgb & 255) / 255f * bright;
        for (int i = 0; i < steps; i++) {
            double[] a = inner.at(i / (double) steps), c = outer.at(i / (double) steps), d = outer.at((i + 1) / (double) steps), e = inner.at((i + 1) / (double) steps);
            if (a[1] < -0.05 && c[1] < -0.05 && d[1] < -0.05 && e[1] < -0.05) continue; // behind the planet
            for (double[] p : new double[][]{a, c, d, e})
                b.addVertex(m, (float) (p[0] * FAR), (float) (p[1] * FAR), (float) (p[2] * FAR)).setColor(red, green, blue, alpha);
        }
    }
}
