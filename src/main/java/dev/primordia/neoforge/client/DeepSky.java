package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarDrift;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The sky of the Deep: black, with the galaxy's other stars where the map has them, and this system's sun and planets
 * as real balls. They are far past where the game draws blocks, so each is drawn at a fixed distance, as much smaller
 * as it is brought nearer, from the furthest forward.
 */
final class DeepSky extends DimensionSpecialEffects {
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/galaxy/glow.png");
    /** How far off balls and stars are drawn: inside the shortest view distance. */
    private static final double SHELL = 60;
    private static final int ROUND = 48, TALL = 24;

    DeepSky() {
        super(Float.NaN, false, SkyType.NONE, false, true);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 colour, float brightness) {
        return Vec3.ZERO;
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partial, Matrix4f view, Camera camera, Matrix4f projection, boolean foggy, Runnable setupFog) {
        Vec3 at = camera.getPosition();
        draw(view, at.x, at.y, at.z, (ticks + partial) / 20.0);
        return true;
    }

    /** Draws the whole sky from a place in the Deep. {@code view} turns the world the camera's way; the projection is set already. */
    static void draw(Matrix4f view, double x, double y, double z, double seconds) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        double warp = DeepClient.warping();
        bendFrom();
        glows(b -> {
            dust(b, view);
            drifting(b, view, x, y, z);
            stars(b, view);
        });
        SystemLayout s = DeepClient.layout();
        if (s != null) {
            List<SystemLayout.Body> far = new ArrayList<>(s.bodies());
            far.sort(Comparator.comparingDouble((SystemLayout.Body b) -> b.distance(x, y, z)).reversed());
            glows(b -> comet(b, view, s.sun(), x, y, z));
            for (SystemLayout.Body b : far) body(view, s, b, x, y, z, seconds);
        }
        if (warp > 0) glows(b -> streaks(b, view, warp, seconds));
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    // ---- light ------------------------------------------------------------------------------------------------

    private interface Glows {
        void draw(BufferBuilder b);
    }

    /** Draws soft round lights, which add to what is behind them. */
    private static void glows(Glows g) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        g.draw(b);
        MeshData m = b.build();
        if (m == null) return;
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLOW);
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        BufferUploader.drawWithShader(m);
        RenderSystem.defaultBlendFunc();
    }

    /** One light, facing the eye, {@code r} across the half where it is. */
    private static void glow(BufferBuilder b, Matrix4f view, double x, double y, double z, double r, int rgb, double k) {
        k = Math.max(0, Math.min(1, k));
        int c = 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
        if ((c & 0xFFFFFF) == 0) return;
        double len = Math.max(1e-6, Math.sqrt(x * x + y * y + z * z)), flat = Math.max(1e-6, Math.hypot(x, z));
        double rx = -z / flat * r, rz = x / flat * r; // to its side
        double ux = -x * y / (flat * len) * r, uy = flat / len * r, uz = -z * y / (flat * len) * r; // and up
        b.addVertex(view, (float) (x - rx - ux), (float) (y - uy), (float) (z - rz - uz)).setUv(0, 0).setColor(c);
        b.addVertex(view, (float) (x - rx + ux), (float) (y + uy), (float) (z - rz + uz)).setUv(0, 1).setColor(c);
        b.addVertex(view, (float) (x + rx + ux), (float) (y + uy), (float) (z + rz + uz)).setUv(1, 1).setColor(c);
        b.addVertex(view, (float) (x + rx - ux), (float) (y - uy), (float) (z + rz - uz)).setUv(1, 0).setColor(c);
    }

    /** Stars too far off to visit, thicker along the galaxy's plane: way, size, colour and brightness. */
    private record Speck(double x, double y, double z, double r, int rgb, double k) {}

    private static Speck[] specks;

    private static void dust(BufferBuilder b, Matrix4f view) {
        if (specks == null) {
            SplittableRandom r = new SplittableRandom(23);
            specks = new Speck[700];
            for (int i = 0; i < specks.length; i++) {
                boolean haze = i < 90;
                double a = r.nextDouble() * 2 * Math.PI, band = (r.nextDouble() + r.nextDouble() + r.nextDouble() - 1.5) / 1.5;
                double up = haze ? band * 0.16 : i % 3 == 0 ? Math.asin(r.nextDouble() * 2 - 1) : band * 0.5;
                int rgb = haze ? (i % 3 == 0 ? 0x5A4A90 : i % 3 == 1 ? 0x2E4C86 : 0x6A4468) : r.nextInt(4) == 0 ? 0xFFE2C0 : 0xC8D6FF;
                specks[i] = new Speck(Math.cos(a) * Math.cos(up) * SHELL, Math.sin(up) * SHELL, Math.sin(a) * Math.cos(up) * SHELL,
                        haze ? 9 + r.nextDouble() * 9 : 0.09 + r.nextDouble() * 0.12, rgb, haze ? 0.16 + r.nextDouble() * 0.1 : 0.25 + 0.5 * r.nextDouble());
            }
        }
        for (Speck s : specks) {
            if (s.r > 5) glow(b, view, s.x, s.y, s.z, s.r, s.rgb, s.k);
            else bent(b, view, s.x, s.y, s.z, s.r, s.rgb, s.k);
        }
    }

    /** Stars near enough to drift by as the ship flies. */
    private static void drifting(BufferBuilder b, Matrix4f view, double x, double y, double z) {
        double[] at = new double[4];
        for (int layer = 0; layer < StarDrift.WIDE.length; layer++) for (int i = 0; i < StarDrift.EACH; i++) {
            if (!StarDrift.seen(layer, i, x, y, z, at)) continue;
            bent(b, view, at[0] * SHELL, at[1] * SHELL, at[2] * SHELL, 0.1 + 0.03 * (i % 5), i % 4 == 0 ? 0xFFE2C0 : 0xC8D6FF, at[3] * (0.35 + 0.08 * (i % 7)));
        }
    }

    /** The stars of the map, each where it is from here. */
    private static void stars(BufferBuilder b, Matrix4f view) {
        int[] sky = DeepClient.sky();
        for (int i = 0; i + 1 < sky.length; i += 2) {
            double a = (sky[i] >>> 16) / 65536.0 * 2 * Math.PI, up = (short) (sky[i] & 0xFFFF) / 65535.0 * Math.PI, k = (sky[i + 1] >> 8 & 255) / 255.0;
            Star.Kind kind = Star.Kind.values()[Math.min(Star.Kind.values().length - 1, sky[i + 1] & 255)];
            if (kind == Star.Kind.BLACK_HOLE) continue; // nothing to see from afar
            double x = Math.cos(a) * Math.cos(up) * SHELL, y = Math.sin(up) * SHELL, z = Math.sin(a) * Math.cos(up) * SHELL;
            int c = GalaxyMapScreen.colour(kind) & 0xFFFFFF;
            bent(b, view, x, y, z, 0.5 + 0.9 * k, c, 0.75 * k + 0.15);
            bent(b, view, x, y, z, 0.18 + 0.3 * k, 0xFFFFFF, 0.6 + 0.4 * k);
        }
    }

    // ---- the system -------------------------------------------------------------------------------------------

    /** What a body is painted with: its land, its sea and the air round it. */
    record Paint(int land, int sea, int air) {}

    /** A body's colours: its own, and bluer or dustier where its water has moved. */
    static Paint paint(SystemLayout.Body b) {
        Paint own = own(b);
        int[] water = DeepClient.water(b.id());
        if (water == null) return own;
        int[] now = dev.primordia.core.voyage.WaterRules.fromAfar(own.land, own.sea, water[0], water[1]);
        return new Paint(now[0], now[1], own.air);
    }

    private static Paint own(SystemLayout.Body b) {
        return switch (b.kind()) {
            case SUN, BLACK_HOLE -> {
                var pair = DeepClient.pair();
                int c = GalaxyMapScreen.colour(pair == null ? DeepClient.kind() : pair.primary()) & 0xFFFFFF;
                yield new Paint(c, c, c);
            }
            case GIANT -> {
                int[] c = StarSystem.colours(StarSystem.look(b.seed()));
                yield new Paint(c[0], c[1], c[0]);
            }
            case HOME -> new Paint(0x6FC06A, 0x3E86D0, 0x9CD0FF);
            case STORY -> {
                Planet p = Planets.all().get(b.id());
                int c = GalaxyMapScreen.colour(p) & 0xFFFFFF;
                yield new Paint(c, SpaceDraw.shade(c, 0.62) & 0xFFFFFF, c);
            }
            case GENERATED -> {
                long m = SpaceDraw.mix(b.seed() + 3);
                float hue = (m >>> 12 & 1023) / 1023f, rich = 0.25f + 0.35f * (m >>> 24 & 255) / 255f;
                int air = DeepClient.air(b.id()), land = air >= 0 ? air : Color.HSBtoRGB(hue, rich, 0.82f) & 0xFFFFFF;
                yield new Paint(land, SpaceDraw.shade(land, 0.6) & 0xFFFFFF, land);
            }
        };
    }

    /**
     * A double star's second sun, standing still beside the first (the same for every pilot): its own colour, a red
     * dwarf larger and duller, a blue giant smaller and harder, as on a planet's sky.
     */
    private static void companion(Matrix4f view, SystemLayout.Body sun, dev.primordia.core.galaxy.StarPairs.Pair pair, double cx, double cy, double cz, double seconds) {
        double size = dev.primordia.core.galaxy.PlanetHeavens.sun(pair).secondSize();
        double radius = sun.radius() * size, ox = sun.x() + sun.radius() * 3.4, oy = sun.y() + sun.radius() * 0.6, oz = sun.z() - sun.radius() * 1.2;
        double dx = ox - cx, dy = oy - cy, dz = oz - cz, d = Math.max(radius * 1.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double k = SHELL / d, x = dx * k, y = dy * k, z = dz * k, r = radius * k;
        int c = GalaxyMapScreen.colour(pair.companion()) & 0xFFFFFF;
        glows(g -> {
            glow(g, view, x, y, z, r * 4, c, 0.45);
            glow(g, view, x, y, z, r * 2.2, c, 0.85);
        });
        ball(view, x, y, z, r, SpaceDraw.shade(c, 1) & 0xFFFFFF, mixed(c, 0xFFFFFF, 0.6), null, sun.seed() + 1, seconds / 60);
        glows(g -> glow(g, view, x, y, z, r * 1.4, 0xFFFFFF, 0.5));
    }

    private static void body(Matrix4f view, SystemLayout s, SystemLayout.Body b, double cx, double cy, double cz, double seconds) {
        double dx = b.x() - cx, dy = b.y() - cy, dz = b.z() - cz, d = Math.max(b.radius() * 1.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double k = SHELL / d, x = dx * k, y = dy * k, z = dz * k, r = b.radius() * k;
        Paint p = paint(b);
        switch (b.kind()) {
            case SUN -> {
                double beat = 1 + 0.015 * Math.sin(seconds * 1.3) + 0.01 * Math.sin(seconds * 3.1);
                glows(g -> {
                    glow(g, view, x, y, z, r * 4.5 * beat, p.land, 0.5);
                    glow(g, view, x, y, z, r * 2.4 * beat, p.land, 0.9);
                });
                ball(view, x, y, z, r, SpaceDraw.shade(p.land, 1) & 0xFFFFFF, mixed(p.land, 0xFFFFFF, 0.6), null, b.seed(), seconds / 60);
                glows(g -> glow(g, view, x, y, z, r * 1.5, 0xFFFFFF, 0.55));
                var pair = DeepClient.pair();
                if (pair != null) companion(view, b, pair, cx, cy, cz, seconds);
            }
            case BLACK_HOLE -> {
                glows(g -> {
                    glow(g, view, x, y, z, r * 4, p.land, 0.45);
                    falling(g, view, x, y, z, r, p.land, seconds, false);
                    glow(g, view, x, y, z, r * 1.6, 0xE8D8FF, 0.9);
                });
                ball(view, x, y, z, r, 0, 0, null, 0, 0);
                glows(g -> falling(g, view, x, y, z, r, p.land, seconds, true));
            }
            default -> {
                SystemLayout.Body sun = s.sun();
                double[] light = {sun.x() - b.x(), sun.y() - b.y(), sun.z() - b.z()};
                glows(g -> glow(g, view, x, y, z, r * 2, p.air, 0.75)); // its air
                double[] lit = sun.kind() == SystemLayout.Kind.SUN ? light : null;
                boolean clouds = b.kind() == SystemLayout.Kind.GIANT;
                PlanetCharacter.Sky heavens = clouds ? ringed(b) : b.kind() == SystemLayout.Kind.GENERATED ? DeepClient.heavens(b.id()) : null;
                if (heavens != null) around(view, x, y, z, r, heavens, lit, b.seed(), seconds, false);
                ball(view, x, y, z, r, p.land, p.sea, lit, b.seed(), clouds ? seconds / 90 : 0, clouds);
                if (heavens != null) around(view, x, y, z, r, heavens, lit, b.seed(), seconds, true);
            }
        }
    }

    /** One gas giant in three has a ring. The moons round it are bodies of their own. */
    private static PlanetCharacter.Sky ringed(SystemLayout.Body b) {
        long m = SpaceDraw.mix(b.seed() + 41);
        if (Math.floorMod(m, 3) != 0) return null;
        int[] c = StarSystem.colours(StarSystem.look(b.seed()));
        return new PlanetCharacter.Sky(List.of(), new PlanetCharacter.Ring((m >>> 8 & 1) == 0 ? PlanetCharacter.RingKind.THIN : PlanetCharacter.RingKind.BROAD,
                mixed(c[0], 0xE8E0D0, 0.6), (int) (m >>> 12 & 15)), false, java.util.Optional.empty());
    }

    /** One star in three has a comet: a light far out over its planets, its tail blown away from the sun. */
    private static void comet(BufferBuilder g, Matrix4f view, SystemLayout.Body sun, double cx, double cy, double cz) {
        long m = SpaceDraw.mix(sun.seed() + 53);
        if (sun.kind() != SystemLayout.Kind.SUN || Math.floorMod(m, 3) != 0) return;
        double a = (m >>> 8 & 1023) / 1023.0 * 2 * Math.PI, out = 1500 + 1900 * (m >>> 20 & 1023) / 1023.0, up = 700 + 600 * (m >>> 32 & 1023) / 1023.0;
        double hx = Math.cos(a) * out, hz = Math.sin(a) * out, len = Math.sqrt(hx * hx + up * up + hz * hz);
        for (int i = 0; i < 40; i++) {
            double far = i * i * 0.75, x = sun.x() + hx + hx / len * far - cx, y = sun.y() + up + up / len * far - cy, z = sun.z() + hz + hz / len * far - cz;
            double d = Math.max(1, Math.sqrt(x * x + y * y + z * z)), k = SHELL / d;
            glow(g, view, x * k, y * k, z * k, (i == 0 ? 30 : 16 + i * 2.2) * k, i == 0 ? 0xFFFFFF : 0xA8D8F8, i == 0 ? 1 : 0.5 * (1 - i / 40.0));
        }
    }

    /**
     * A made planet's moons and ring round its ball, as its sky shows them from the ground (docs/planet-sky.md): the
     * half behind the ball first, the half in front after it.
     */
    private static void around(Matrix4f view, double x, double y, double z, double r, PlanetCharacter.Sky heavens, double[] light, long seed, double seconds, boolean near) {
        for (int i = 0; i < heavens.moons().size(); i++) {
            PlanetCharacter.Moon m = heavens.moons().get(i);
            double a = PlanetHeavens.orbit(i, m, seconds / 40) * 2 * Math.PI, out = r * (2.6 + 1.3 * i), tilt = Math.toRadians(PlanetHeavens.tilt(i, m));
            double mx = Math.cos(a) * out, my = Math.sin(a) * Math.sin(tilt) * out, mz = Math.sin(a) * Math.cos(tilt) * out;
            if ((mx * x + my * y + mz * z < 0) != near) continue;
            ball(view, x + mx, y + my, z + mz, r * 0.16 * m.size(), m.colour(), SpaceDraw.shade(m.colour(), 0.75) & 0xFFFFFF, light, seed + i, 0);
        }
        PlanetCharacter.Ring ring = heavens.ring();
        if (ring.kind() == PlanetCharacter.RingKind.NONE) return;
        double[] edges = PlanetHeavens.ringEdges(ring.kind());
        double lean = Math.toRadians(12 + ring.tilt());
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int steps = 96, argb = (ring.kind() == PlanetCharacter.RingKind.BROAD ? 0xA0 : 0xC8) << 24 | ring.colour() & 0xFFFFFF;
        for (int i = 0; i < steps; i++) {
            double a0 = 2 * Math.PI * i / steps, a1 = 2 * Math.PI * (i + 1) / steps, am = (a0 + a1) / 2;
            double fx = Math.cos(am), fy = Math.sin(am) * Math.sin(lean), fz = Math.sin(am) * Math.cos(lean);
            if ((fx * x + fy * y + fz * z < 0) != near) continue;
            for (double[] c : new double[][]{{a0, edges[0]}, {a0, edges[1]}, {a1, edges[1]}, {a1, edges[0]}}) {
                double cr = c[1] * r;
                b.addVertex(view, (float) (x + Math.cos(c[0]) * cr), (float) (y + Math.sin(c[0]) * Math.sin(lean) * cr), (float) (z + Math.sin(c[0]) * Math.cos(lean) * cr)).setColor(argb);
            }
        }
        MeshData mesh = b.build();
        if (mesh == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.defaultBlendFunc();
        BufferUploader.drawWithShader(mesh);
    }

    /** What is falling into a black hole: a tilted ring of light, the far side of it or the near. */
    private static void falling(BufferBuilder g, Matrix4f view, double x, double y, double z, double r, int rgb, double seconds, boolean near) {
        for (int i = 0; i < 240; i++) {
            double share = (SpaceDraw.mix(i * 6151L + 11) >>> 20 & 1023) / 1023.0, a = i * 2.39996 + seconds * (0.8 - 0.45 * share), out = r * (1.4 + 0.95 * share);
            double dx = Math.cos(a) * out, dy = Math.sin(a) * out * 0.22, dz = Math.sin(a) * out;
            if ((dx * x + dy * y + dz * z < 0) != near) continue;
            glow(g, view, x + dx, y + dy, z + dz, r * 0.26, i % 4 == 0 ? 0xFFE6C8 : rgb, 0.3 - 0.16 * share);
        }
    }

    private static int mixed(int a, int b, double k) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((a >> s & 255) * (1 - k) + (b >> s & 255) * k) << s;
        return out;
    }

    /** A ball of flat patches in two colours, lit from {@code light} (null for one that shines by itself). */
    private static void ball(Matrix4f view, double x, double y, double z, double r, int land, int sea, double[] light, long seed, double spin) {
        ball(view, x, y, z, r, land, sea, light, seed, spin, false);
    }

    /** @param clouds banded round, as a gas giant is */
    private static void ball(Matrix4f view, double x, double y, double z, double r, int land, int sea, double[] light, long seed, double spin, boolean clouds) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        double len = light == null ? 1 : Math.max(1e-6, Math.sqrt(light[0] * light[0] + light[1] * light[1] + light[2] * light[2]));
        for (int j = 0; j < TALL; j++) for (int i = 0; i < ROUND; i++) {
            double[] n = spot(i + 0.5, j + 0.5, spin);
            // Away from the eye. The margin keeps whole patches at the rim.
            if ((x + n[0] * r) * n[0] + (y + n[1] * r) * n[1] + (z + n[2] * r) * n[2] > r * 0.15) continue;
            double k = 1;
            if (light != null) {
                double lit = Math.max(0, (n[0] * light[0] + n[1] * light[1] + n[2] * light[2]) / len);
                k = 0.2 + 0.8 * Math.round(Math.sqrt(lit) * 6) / 6.0;
            }
            int argb = SpaceDraw.shade(clouds ? SpaceDraw.cloud(seed, i / (double) ROUND, j / (double) TALL, land, sea) : SpaceDraw.patch(seed, i, j) ? land : sea, k);
            for (int[] c : new int[][]{{i, j}, {i, j + 1}, {i + 1, j + 1}, {i + 1, j}}) {
                double[] v = spot(c[0], c[1], spin);
                b.addVertex(view, (float) (x + v[0] * r), (float) (y + v[1] * r), (float) (z + v[2] * r)).setColor(argb);
            }
        }
        MeshData m = b.build();
        if (m == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.defaultBlendFunc();
        BufferUploader.drawWithShader(m);
    }

    private static double[] spot(double i, double j, double spin) {
        double down = Math.PI * j / TALL, round = 2 * Math.PI * i / ROUND + spin;
        return new double[]{Math.sin(down) * Math.cos(round), Math.cos(down), Math.sin(down) * Math.sin(round)};
    }

    // ---- speed: light bent round a fast ship (parts-and-flight.md 5b) -----------------------------------------

    /** How hard the light bends this frame, and the way the ship goes. */
    private static double bendK, fx, fy, fz;
    private static boolean lines;

    private static void bendFrom() {
        bendK = ShipFeel.bend();
        Vec3 w = ShipFeel.way();
        fx = w.x;
        fy = w.y;
        fz = w.z;
        lines = bendK > 0 && ShipFeel.boosting();
    }

    /**
     * A star as seen from a fast ship: those ahead bunch toward the nose and turn blue, those behind spread out and redden.
     * On a boost each is drawn out into a short line of fading dots.
     */
    private static void bent(BufferBuilder b, Matrix4f view, double x, double y, double z, double r, int rgb, double k) {
        if (bendK <= 0.001) {
            glow(b, view, x, y, z, r, rgb, k);
            return;
        }
        double len = Math.sqrt(x * x + y * y + z * z), dx = x / len, dy = y / len, dz = z / len, cos = dx * fx + dy * fy + dz * fz;
        double px = dx - fx * cos, py = dy - fy * cos, pz = dz - fz * cos, plen = Math.sqrt(px * px + py * py + pz * pz);
        if (plen < 1e-5) {
            glow(b, view, x, y, z, r, rgb, k);
            return;
        }
        px /= plen;
        py /= plen;
        pz /= plen;
        int steps = lines ? 4 : 1;
        for (int i = 0; i < steps; i++) {
            double beta = bendK * (1 - 0.18 * i), c = dev.primordia.core.voyage.ship.SpeedFeel.seen(cos, beta), sn = Math.sqrt(Math.max(0, 1 - c * c));
            double shift = dev.primordia.core.voyage.ship.SpeedFeel.shift(cos, beta);
            glow(b, view, (fx * c + px * sn) * len, (fy * c + py * sn) * len, (fz * c + pz * sn) * len, r,
                    dev.primordia.core.voyage.ship.SpeedFeel.tint(rgb, shift), k * Math.min(1.6, shift) * (1 - 0.22 * i));
        }
    }

    // ---- warp -------------------------------------------------------------------------------------------------

    /** Stars drawn out into lines past the ship, longer and faster as the warp goes on ({@code k}, 0 to 1). */
    private static void streaks(BufferBuilder b, Matrix4f view, double k, double seconds) {
        double[] f = DeepClient.forward();
        double sx = -f[2], sz = f[0]; // the ship's side; it warps level
        double fast = 25 + 130 * k, length = 1.5 + 26 * k * k;
        for (int i = 0; i < 260; i++) {
            long m = SpaceDraw.mix(i * 7919L + 5);
            double a = (m & 1023) / 1023.0 * 2 * Math.PI, out = 3.5 + 22 * (m >>> 10 & 1023) / 1023.0;
            double along = 110 * ((m >>> 20 & 1023) / 1023.0) - (seconds * fast) % 110;
            if (along < -40) along += 110;
            double side = Math.cos(a) * out, up = Math.sin(a) * out;
            int c = i % 5 == 0 ? 0xB48AF0 : i % 3 == 0 ? 0x7FE3D4 : 0xDCE8FF;
            double bright = 0.85 * Math.min(1, k * 3) * Math.min(1, (70 - along) / 30);
            if (bright <= 0) continue;
            int rgb = 0xFF000000 | SpaceDraw.shade(c, bright);
            double w = 0.09; // thin, and turned to face the middle of the view
            double wx = -Math.sin(a) * w, wy = Math.cos(a) * w;
            for (int[] v : new int[][]{{-1, 0}, {1, 0}, {1, 1}, {-1, 1}}) {
                double q = along + v[1] * length, h = side + wx * v[0], u = up + wy * v[0];
                b.addVertex(view, (float) (f[0] * q + sx * h), (float) u, (float) (f[2] * q + sz * h)).setUv(v[0] < 0 ? 0.3f : 0.7f, 0.5f).setColor(rgb);
            }
        }
    }
}
