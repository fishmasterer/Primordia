package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarSystem;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.Backdrop;
import dev.primordia.core.galaxy.deep.BallMesh;
import dev.primordia.core.galaxy.deep.CubeBall;
import dev.primordia.core.galaxy.deep.DeepScene;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ground.PackSky;
import dev.primordia.neoforge.voyage.Planets;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The sky of the Deep: the galaxy behind everything ({@link Backdrop}), then its stars and this system's sun, planets and
 * belt ({@link DeepScene}), put on the screen here. What it looks like is all in {@code core/galaxy/deep}, where
 * {@code ./gradlew deepPreview} draws it with no game running.
 */
final class DeepSky extends DimensionSpecialEffects {
    private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/gui/galaxy/glow.png");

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
        Matrix4f turned = new Matrix4f(view);
        Runnable draw = () -> draw(turned, at.x, at.y, at.z, (ticks + partial) / 20.0, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 - 24);
        if (PackSky.on()) PackSky.paint(PackSky.Over.ALL, draw);
        else draw.run();
        return true;
    }

    @Override
    public void adjustLightmapColors(ClientLevel level, float partial, float skyDarken, float blockLight, float skyLight, int block, int sky, org.joml.Vector3f colours) {
        StationView.light(level, block, colours);
    }

    private static final DeepScene SCENE = new DeepScene(Util.backgroundExecutor());
    private static final Brush BRUSH = new Brush();
    private static final int[] COLOURS = java.util.Arrays.stream(Star.Kind.values()).mapToInt(GalaxyMapScreen::colour).toArray();

    /**
     * Draws the whole sky from a place in the Deep. {@code view} turns the world the camera's way; the projection is set already.
     *
     * @param blocks how far off real asteroids are drawn here; 0 where none are, as from a ship's windows
     */
    static void draw(Matrix4f view, double x, double y, double z, double seconds, double blocks) {
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        SystemLayout s = DeepClient.layout();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        if (s != null) backdrop(view, s.sun().seed());
        Vec3 way = ShipFeel.way();
        double bend = ShipFeel.bend();
        BRUSH.begin(view);
        SCENE.draw(BRUSH, new DeepScene.Eye(x, y, z, seconds, new double[]{-view.m02(), -view.m12(), -view.m22()}, speed(x, y, z), blocks, bend, new double[]{way.x, way.y, way.z}, bend > 0 && ShipFeel.boosting()),
                new DeepScene.Place(s, DeepClient.kind(), DeepClient.pair(), DeepClient.sky(), COLOURS, DeepClient::look, DeepSky::heavens), DeepClient.aim());
        BRUSH.fresh();
        StationView.behind(view, x, y, z, seconds, blocks > 0);
        double warp = DeepClient.warping();
        if (warp > 0) streaks(BRUSH.glows(), view, warp, seconds);
        BRUSH.end();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
    }

    /** Home's one moon, as its nights have it. */
    private static final PlanetCharacter.Sky HOME = new PlanetCharacter.Sky(List.of(new PlanetCharacter.Moon(1, 0xC9CDD6, 8)), PlanetCharacter.Ring.NONE, false, Optional.empty());

    private static PlanetCharacter.Sky heavens(SystemLayout.Body b) {
        return b.kind() == SystemLayout.Kind.HOME ? HOME : DeepClient.heavens(b.id());
    }

    // ---- how fast the eye goes --------------------------------------------------------------------------------

    private static double wasX, wasY, wasZ;
    private static long wasAt;
    private static final double[] SPEED = new double[3];
    /** Nothing flies this fast, in blocks a second: whoever does was put somewhere else. */
    private static final double JUMP = 1500;

    /** The eye's speed, eased, from where it was a frame ago. */
    private static double[] speed(double x, double y, double z) {
        long now = Util.getNanos();
        double t = (now - wasAt) / 1e9;
        if (t < 1e-4) return SPEED;
        double vx = (x - wasX) / t, vy = (y - wasY) / t, vz = (z - wasZ) / t;
        boolean jumped = t > 0.5 || vx * vx + vy * vy + vz * vz > JUMP * JUMP;
        double k = 1 - Math.exp(-t * 6);
        SPEED[0] = jumped ? 0 : SPEED[0] + (vx - SPEED[0]) * k;
        SPEED[1] = jumped ? 0 : SPEED[1] + (vy - SPEED[1]) * k;
        SPEED[2] = jumped ? 0 : SPEED[2] + (vz - SPEED[2]) * k;
        wasX = x;
        wasY = y;
        wasZ = z;
        wasAt = now;
        return SPEED;
    }

    // ---- the backdrop -----------------------------------------------------------------------------------------

    private static final DynamicTexture[] FACES = new DynamicTexture[6];
    /** The star whose backdrop is on the textures, the one being made, and when the last came. */
    private static long shown, making;
    private static boolean any;
    private static long since;
    private static CompletableFuture<int[][]> next;

    private static void backdrop(Matrix4f view, long seed) {
        if ((!any || shown != seed) && (next == null || making != seed)) {
            making = seed;
            next = CompletableFuture.supplyAsync(() -> {
                int[][] out = new int[6][];
                for (int f = 0; f < 6; f++) out[f] = Backdrop.face(seed, f);
                return out;
            }, Util.backgroundExecutor());
        }
        if (next != null && next.isDone()) {
            if (!next.isCompletedExceptionally()) {
                int[][] made = next.join();
                for (int f = 0; f < 6; f++) paper(f, made[f]);
                since = Util.getMillis();
                shown = making;
                any = true;
            }
            next = null;
        }
        if (!any || shown != seed) return;
        float k = Math.min(1, (Util.getMillis() - since) / 900f); // it comes up out of the dark
        RenderSystem.setShaderColor(k, k, k, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        for (int f = 0; f < 6; f++) {
            RenderSystem.setShaderTexture(0, FACES[f].getId());
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            for (int[] c : new int[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                double[] at = CubeBall.box(f, c[0], c[1], 1);
                b.addVertex(view, (float) at[0] * 50, (float) at[1] * 50, (float) at[2] * 50).setUv(c[0], c[1]);
            }
            BufferUploader.drawWithShader(b.buildOrThrow());
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
    }

    private static void paper(int face, int[] rgb) {
        int n = Backdrop.SIDE;
        if (FACES[face] == null) FACES[face] = new DynamicTexture(n, n, false);
        NativeImage image = FACES[face].getPixels();
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            int c = rgb[j * n + i];
            image.setPixelRGBA(i, j, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255); // its own order: blue first
        }
        FACES[face].upload();
    }

    // ---- the pen ----------------------------------------------------------------------------------------------

    /** Puts what the scene draws on the screen, in as few batches as it comes in. */
    static final class Brush implements Pen {
        private Matrix4f view;
        private BufferBuilder open;
        private boolean soft, deep;
        private Ink ink = Ink.SOLID;
        /** Balls already on the graphics card, and the frame each was last drawn in. */
        private final Map<BallMesh, Loaded> loaded = new IdentityHashMap<>();
        private long frame;

        private static final class Loaded {
            final VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            long used;
        }

        void begin(Matrix4f view) {
            this.view = view;
            if (++frame % 100 == 0) loaded.values().removeIf(l -> {
                if (frame - l.used < 600) return false;
                l.buffer.close();
                return true;
            });
        }

        /** Lets go of every ball on the graphics card. */
        void close() {
            loaded.values().forEach(l -> l.buffer.close());
            loaded.clear();
        }

        void end() {
            flush();
            RenderSystem.depthMask(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX); // the world is drawn over all of this
        }

        /** Draws what is still open and leaves everything as the game's own drawing wants it, with how near things are kept. */
        void rest() {
            flush();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
        }

        private void flush() {
            if (open == null) return;
            MeshData m = open.build();
            open = null;
            if (m == null) return;
            if (soft) {
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, GLOW);
            } else RenderSystem.setShader(GameRenderer::getPositionColorShader);
            state(soft ? Ink.LIGHT : ink, !soft && deep);
            BufferUploader.drawWithShader(m);
        }

        private static void state(Ink ink, boolean deep) {
            if (deep) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            RenderSystem.depthMask(deep && ink == Ink.SOLID);
            if (ink == Ink.LIGHT) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
            else RenderSystem.defaultBlendFunc();
        }

        @Override
        public void ink(Ink ink, boolean depth) {
            if (open != null && !soft && this.ink == ink && deep == depth) return;
            flush();
            this.ink = ink;
            deep = depth;
        }

        @Override
        public void patch(double[] a, double[] b, double[] c, double[] d, int ca, int cb, int cc, int cd) {
            if (open != null && soft) flush();
            if (open == null) {
                soft = false;
                open = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            }
            open.addVertex(view, (float) a[0], (float) a[1], (float) a[2]).setColor(ca);
            open.addVertex(view, (float) b[0], (float) b[1], (float) b[2]).setColor(cb);
            open.addVertex(view, (float) c[0], (float) c[1], (float) c[2]).setColor(cc);
            open.addVertex(view, (float) d[0], (float) d[1], (float) d[2]).setColor(cd);
        }

        /** The open batch of soft lights. */
        BufferBuilder glows() {
            if (open != null && !soft) flush();
            if (open == null) {
                soft = true;
                open = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            }
            return open;
        }

        @Override
        public void glow(double x, double y, double z, double r, int rgb, double k) {
            k = Math.max(0, Math.min(1, k));
            int c = SpaceDraw.shade(rgb, k);
            if ((c & 0xFFFFFF) == 0) return;
            BufferBuilder b = glows();
            double len = Math.max(1e-6, Math.sqrt(x * x + y * y + z * z)), flat = Math.max(1e-6, Math.hypot(x, z));
            double rx = -z / flat * r, rz = x / flat * r; // to its side
            double ux = -x * y / (flat * len) * r, uy = flat / len * r, uz = -z * y / (flat * len) * r; // and up
            b.addVertex(view, (float) (x - rx - ux), (float) (y - uy), (float) (z - rz - uz)).setUv(0, 0).setColor(c);
            b.addVertex(view, (float) (x - rx + ux), (float) (y + uy), (float) (z - rz + uz)).setUv(0, 1).setColor(c);
            b.addVertex(view, (float) (x + rx + ux), (float) (y + uy), (float) (z + rz + uz)).setUv(1, 1).setColor(c);
            b.addVertex(view, (float) (x + rx - ux), (float) (y - uy), (float) (z + rz - uz)).setUv(1, 0).setColor(c);
        }

        @Override
        public void ball(BallMesh mesh, double x, double y, double z, double r) {
            flush();
            Loaded l = loaded.get(mesh);
            if (l == null) {
                loaded.put(mesh, l = new Loaded());
                BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i < mesh.size(); i++) for (int c = 0; c < 4; c++) {
                    int o = i * 12 + c * 3;
                    b.addVertex(mesh.at[o], mesh.at[o + 1], mesh.at[o + 2]).setColor(mesh.rgb[i]);
                }
                l.buffer.bind();
                l.buffer.upload(b.buildOrThrow());
            }
            l.used = frame;
            state(Ink.SOLID, true);
            l.buffer.bind();
            l.buffer.drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(view).translate((float) x, (float) y, (float) z).scale((float) r),
                    RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
            VertexBuffer.unbind();
        }

        @Override
        public void fresh() {
            flush();
            RenderSystem.depthMask(true); // or nothing is cleared
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }

    // ---- colours ----------------------------------------------------------------------------------------------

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

    /** Its colours before its water moved. */
    static Paint own(SystemLayout.Body b) {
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
