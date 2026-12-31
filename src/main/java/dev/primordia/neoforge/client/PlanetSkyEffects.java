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
import dev.primordia.core.galaxy.SkyBall;
import dev.primordia.core.galaxy.SkyPixels;
import dev.primordia.neoforge.client.ground.PackSky;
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
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * The sky of a generated planet (docs/planet-sky.md): the game's own sky in the planet's colours, with its sun
 * coloured and sized by its star, a second sun for a double star, up to three moons with phases on paths of their
 * own, a ring, and the giant a moon circles ({@link SkyBalls}), all in flat cells ({@link SkyPixels}). A story planet has its star's sun and
 * a moon like home's. A planet saved before planets had characters is drawn as the game draws any sky. One for planets with air and one for those without, which have no clouds or sunrise and stay dark.
 */
final class PlanetSkyEffects extends DimensionSpecialEffects.OverworldEffects {
    /** How far off the sky is drawn, as the game draws its sun and moon. */
    private static final float FAR = 100;
    /** A story planet's one moon: as the home world's. */
    private static final PlanetCharacter.Moon HOME_MOON = new PlanetCharacter.Moon(1, 0xD8D8D4, 8);

    private final boolean air;

    PlanetSkyEffects(boolean air) {
        this.air = air;
    }

    @Override
    public float getCloudHeight() {
        return air ? super.getCloudHeight() : Float.NaN;
    }

    private static PlanetHeavens.Sun sunOf(ClientLevel level) {
        PlanetSkyClient.Shown s = PlanetSkyClient.shown(level);
        return s == null ? PlanetHeavens.HOME_SUN : s.sun();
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

    /** Moons, a ring or a giant light the night: the sky's share of the light map is never lower than they leave it. The lamps' share is less while the Gloam raid here. */
    @Override
    public void adjustLightmapColors(ClientLevel level, float partial, float skyDarken, float flicker, float skyLight, int block, int sky, Vector3f colours) {
        float dark = dev.primordia.neoforge.client.moment.RaidScene.dark(level, partial);
        if (dark > 0) { // takes back what the game has added for lamps, and nothing of the sky's
            float b = LightTexture.getBrightness(level.dimensionType(), block) * flicker;
            colours.sub(new Vector3f(b, b * ((b * 0.6f + 0.4f) * 0.6f + 0.4f), b * (b * b * 0.6f + 0.4f)).mul(0.96f * dark)).max(new Vector3f());
        }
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
        PlanetSkyClient.Shown shown = PlanetSkyClient.shown(level);
        if (shown == null) return false;
        LevelRenderer lr = Minecraft.getInstance().levelRenderer;
        FogType fluid = camera.getFluidInCamera();
        boolean unseen = fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA || blinded(camera);
        if (PackSky.on()) {
            // The air, its clouds and the sun are the pack's, as its light comes from that sun. Without air there is nothing of the pack's to keep.
            Matrix4f turned = new Matrix4f(view);
            if (!unseen && lr.skyBuffer != null && lr.starBuffer != null && lr.darkBuffer != null)
                PackSky.paint(air ? PackSky.Over.SKY : PackSky.Over.ALL, () -> paint(shown, level, ticks, partial, turned, camera, projection, setupFog, true));
            return false;
        }
        setupFog.run();
        if (foggy || unseen) return true;
        if (lr.skyBuffer == null || lr.starBuffer == null || lr.darkBuffer == null) return false;
        paint(shown, level, ticks, partial, view, camera, projection, setupFog, false);
        return true;
    }

    /**
     * Draws the sky.
     *
     * @param pack whether it goes beside a shader pack's ({@link PackSky}): then with air only what the pack has none of, and all that
     *             follows the sun leans as the pack's sun does
     */
    private void paint(PlanetSkyClient.Shown shown, ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera, Matrix4f projection, Runnable setupFog, boolean pack) {
        LevelRenderer lr = Minecraft.getInstance().levelRenderer;
        boolean whole = !pack || !air;
        setupFog.run();
        PoseStack pose = new PoseStack();
        pose.mulPose(view);
        Vec3 colour = level.getSkyColor(camera.getPosition(), partial);
        FogRenderer.levelFogColor();
        Tesselator tesselator = Tesselator.getInstance();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor((float) colour.x, (float) colour.y, (float) colour.z, 1);
        if (pack) RenderSystem.setShader(GameRenderer::getPositionShader);
        ShaderInstance shader = RenderSystem.getShader();
        if (whole) {
            lr.skyBuffer.bind();
            lr.skyBuffer.drawWithShader(pose.last().pose(), projection, shader);
            VertexBuffer.unbind();
        }
        RenderSystem.enableBlend();
        float turn = level.getTimeOfDay(partial);
        float[] sunrise = getSunriseColor(turn, partial);
        if (sunrise != null && whole) sunrise(tesselator, pose, level, partial, sunrise);

        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        float clear = 1 - level.getRainLevel(partial);
        // What lies still in the sky, and what goes round with the sun.
        Matrix4f still = pose.last().pose(), lean = pack ? new Matrix4f().rotateY(-Mth.HALF_PI).rotateZ(PackSky.lean() * Mth.DEG_TO_RAD).rotateY(Mth.HALF_PI) : new Matrix4f();
        Matrix4f at = new Matrix4f(still).mul(lean);

        float stars = level.getStarBrightness(partial) * clear;
        if (stars > 0 && whole) {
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
        if (whole && stars > 0.2f && PlanetWeatherClient.aurora(level)) aurora(tesselator, pose.last().pose(), ticks + partial, Math.min(1, (stars - 0.2f) * 2));

        // The suns over the stars, then what hangs there, nearest last: the giant, the moons, the ring.
        if (pack) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA); // how solid it is counts too
        else RenderSystem.defaultBlendFunc();
        float day = Mth.clamp((level.getSkyDarken(partial) - 0.2f) / 0.8f, 0, 1);
        int plain = Mth.color((float) colour.x, (float) colour.y, (float) colour.z) & 0xFFFFFF;
        List<SkyPixels.SunDisc> discs = new ArrayList<>();
        for (SkyPixels.SunAt sun : shown.suns()) {
            double[] where = sun.at(turn);
            if (!whole && sun == shown.suns().get(0)) continue; // the pack's own
            discs.add(sun.disc(turn));
            cells(tesselator, at, where, SkyPixels.pathFrame(where, 0), SkyPixels.CELL, SkyPixels.sunPicture(sun.look(), sun.cells()), clear);
        }
        PlanetSkyMsg m = shown.told();
        if (m == null) {
            // The game's moon: always opposite the sun, its phase by the day, so it is lit from where a sun would be for that.
            double phase = level.getMoonPhase() / 8.0;
            if (level.dimension().location().toString().equals(SkyBall.HOME_FROM)) SkyBalls.draw(tesselator, still, SkyBall.home(), leant(lean, SkyBall.HOME_SUN), day, plain, discs, clear);
            else if (whole) SkyBalls.draw(tesselator, at, SkyBall.moon(0, HOME_MOON, turn + 0.5, 0), PlanetHeavens.onPath(turn + phase, 0), day, plain, discs, clear);
        } else {
            List<SkyPixels.SunDisc> before = discs.stream().map(d -> new SkyPixels.SunDisc(leant(lean, d.at()), d.reach())).toList(); // as they stand before what lies still
            PlanetCharacter.Sky sky = m.heavens();
            double[] toSun = PlanetHeavens.onPath(turn, 0);
            double days = m.days(level.getGameTime());
            Vec3 here = PlanetSkyClient.standing(level, camera.getPosition());
            sky.giant().ifPresent(g -> SkyBalls.draw(tesselator, still, SkyBall.giant(g, m.seed(), here.x, here.y, here.z), leant(lean, toSun), day, plain, before, clear));
            for (int i = 0; i < sky.moons().size(); i++) {
                PlanetCharacter.Moon moon = sky.moons().get(i);
                double round = PlanetHeavens.moonTurn(turn, PlanetHeavens.orbit(i, moon, days));
                SkyBalls.draw(tesselator, at, SkyBall.moon(i, moon, round, PlanetHeavens.tilt(i, moon)), toSun, day, plain, discs, clear);
            }
            if (sky.ring().kind() != PlanetCharacter.RingKind.NONE) {
                ring(tesselator, still, sky.ring(), PlanetHeavens.latitude(here.z, PlanetRecipe.EDGE), day, clear);
            }
        }

        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(0, 0, 0, 1);
        double below = Minecraft.getInstance().player == null ? 1 : Minecraft.getInstance().player.getEyePosition(partial).y - level.getLevelData().getHorizonHeight(level);
        if (below < 0 && whole) {
            pose.pushPose();
            pose.translate(0, 12, 0);
            lr.darkBuffer.bind();
            lr.darkBuffer.drawWithShader(pose.last().pose(), projection, shader);
            VertexBuffer.unbind();
            pose.popPose();
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
    }

    private static double[] leant(Matrix4f lean, double[] way) {
        Vector3f v = lean.transformDirection(new Vector3f((float) way[0], (float) way[1], (float) way[2]));
        return new double[]{v.x, v.y, v.z};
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

    private static void normalise(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        for (int i = 0; i < 3; i++) v[i] /= l;
    }

    /**
     * A square picture of flat cells ({@code cell} a side), facing you where {@code d} points. Neighbours share their
     * corners exactly, so no crack shows between them.
     */
    private static void cells(Tesselator t, Matrix4f m, double[] d, double[][] frame, double cell, int[] argb, float clear) {
        if (clear <= 0) return;
        int side = (int) Math.round(Math.sqrt(argb.length)), wide = side + 1;
        double[] r = frame[0], u = frame[1];
        float[] at = new float[wide * wide * 3];
        for (int j = 0, k = 0; j < wide; j++)
            for (int i = 0; i < wide; i++) {
                double x = (i - side / 2.0) * cell, y = (j - side / 2.0) * cell;
                for (int a = 0; a < 3; a++) at[k++] = (float) (d[a] * SkyPixels.FAR + r[a] * x + u[a] * y);
            }
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int j = 0; j < side; j++)
            for (int i = 0; i < side; i++) {
                int c = argb[j * side + i];
                int alpha = (int) ((c >>> 24) * clear);
                if (alpha == 0) continue;
                c = alpha << 24 | c & 0xFFFFFF;
                int low = (j * wide + i) * 3, high = low + wide * 3;
                b.addVertex(m, at[low], at[low + 1], at[low + 2]).setColor(c);
                b.addVertex(m, at[low + 3], at[low + 4], at[low + 5]).setColor(c);
                b.addVertex(m, at[high + 3], at[high + 4], at[high + 5]).setColor(c);
                b.addVertex(m, at[high], at[high + 1], at[high + 2]).setColor(c);
            }
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    /** The ring, lying as it does from where you stand: a line overhead on the equator, a wide arch toward the edge of the map. */
    private static void ring(Tesselator t, Matrix4f m, PlanetCharacter.Ring ring, double latitude, float day, float clear) {
        double[] edges = PlanetHeavens.ringEdges(ring.kind());
        float bright = 0.7f + 0.3f * day;
        RenderSystem.disableCull(); // the south of the map sees its other face
        // Its plane as it lies, not bent onto the sky, so that a cell's sides stay straight.
        DynamicTexture picture = Math.abs(latitude) > 0.05 ? SkyBalls.ring(ring.kind()) : null;
        if (picture != null) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, picture.getId());
            BufferBuilder q = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int most = SkyPixels.ringReach(ring.kind());
            for (int j = 0; j < most; j += PATCH) for (int i = -most; i < most; i += PATCH) {
                int i1 = Math.min(most, i + PATCH), j1 = Math.min(most, j + PATCH);
                if (Math.hypot(Math.max(Math.abs(i), Math.abs(i1)), j1) * SkyPixels.RING_CELL < edges[0]) continue; // inside it
                double there = SkyPixels.ringFade(SkyPixels.ringPlace(latitude, (i + i1) / 2.0 * SkyPixels.RING_CELL, (j + j1) / 2.0 * SkyPixels.RING_CELL));
                if (there <= 0) continue;
                float alpha = (float) (clear * (1 - 0.25 * day) * there);
                corner(q, m, ring, latitude, i, j, most, bright, alpha);
                corner(q, m, ring, latitude, i1, j, most, bright, alpha);
                corner(q, m, ring, latitude, i1, j1, most, bright, alpha);
                corner(q, m, ring, latitude, i, j1, most, bright, alpha);
            }
            MeshData mesh = q.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        }
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = t.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // Seen edge-on, from near the equator, the ring is a bright thread across the sky.
        float thread = clear * 0.8f * (float) Math.max(0, 1 - Math.abs(latitude) / 6);
        if (thread > 0) {
            double mid = (edges[0] + edges[1]) / 2;
            strip(b, m, 160, i -> PlanetHeavens.turned(lift(PlanetHeavens.ringPoint(latitude, mid, i), -0.004), ring.tilt()),
                    i -> PlanetHeavens.turned(lift(PlanetHeavens.ringPoint(latitude, mid, i), 0.004), ring.tilt()), ring.colour(), bright, thread);
        }
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
    }

    /** One planet radius as drawn: the whole ring, 3.45 of them away at most, stays as near as the rest of the sky. */
    private static final double RADIUS = 28;

    /** The ring is drawn in patches of this many cells a side: small enough that it fades in steps where it goes down past the horizon. */
    private static final int PATCH = 24;

    private static void corner(BufferBuilder b, Matrix4f m, PlanetCharacter.Ring ring, double latitude, int i, int j, int most, float bright, float alpha) {
        double[] p = PlanetHeavens.turned(SkyPixels.ringPlace(latitude, i * SkyPixels.RING_CELL, j * SkyPixels.RING_CELL), ring.tilt());
        int rgb = ring.colour();
        b.addVertex(m, (float) (p[0] * RADIUS), (float) (p[1] * RADIUS), (float) (p[2] * RADIUS)).setUv((i + most) / (2f * most), j / (float) most)
                .setColor((rgb >> 16 & 255) / 255f * bright, (rgb >> 8 & 255) / 255f * bright, (rgb & 255) / 255f * bright, alpha);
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
            float there = (float) SkyPixels.ringFade(a);
            if (there <= 0) continue; // behind the planet
            for (double[] p : new double[][]{a, c, d, e})
                b.addVertex(m, (float) (p[0] * FAR), (float) (p[1] * FAR), (float) (p[2] * FAR)).setColor(red, green, blue, alpha * there);
        }
    }
}
