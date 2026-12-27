package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.FallenStone;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.Place;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ShipClient;
import dev.primordia.neoforge.client.moment.OpeningClient.Show;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static dev.primordia.core.moment.Ease.soft;
import static dev.primordia.neoforge.client.moment.OpeningMoment.art;

/** Draws the ship's opening: the ship, its light, the player in it, the stone, and the inside. {@link Opening} says where all of it is. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class OpeningArt {
    private OpeningArt() {}

    private static final RenderType MOUTH = RenderType.eyes(art("ship_door")), BLOCKS = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
    private static final ResourceLocation[] WOMB = {art("womb_0"), art("womb_1"), art("womb_2")};
    private static final float TAU = Mth.TWO_PI;

    /**
     * The ship: the Gloam's raider with all of their own parts in it, but unarmed. The Gloam took these ships when they took
     * the Kiln; this one is older than that ({@code docs/opening.md}).
     */
    private static final ShipLayout SHIP = ShipLayout.decode("m1|x|5c595f,9a3a4a||landing_gear=201,203;tool_mount=202;gloam_ember_engine=111,311;star_drive=211;wing=1124,312;gloam_reactor=212;"
            + "gloam_hold=213;bay_door=313;cockpit=214;docking_collar=314;fin=221;gloam_tank=222;gloam_plating=223;gloam_ward_shield=232").orElseThrow();
    /** How much larger than life it is, and blocks from its feet to its belly before that. */
    private static final float SIZE = 3, BELLY = 1.2f;

    /** How far off the ship may come from here: near the edge of what this client sees. */
    private static double reach() { return Minecraft.getInstance().gameRenderer.getRenderDistance() * 0.9; }

    /** Whether the local player is inside this show's ship, or falling from it, so doesn't see it. */
    private static boolean hidden(Show s, double t) { return s.mine() && !Opening.shipShown(t); }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (OpeningClient.shows().isEmpty()) return;
        boolean solid = e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES, light = e.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER;
        if (!solid && !light) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (Show s : OpeningClient.shows()) {
            double t = s.film(pt);
            if (OpeningClient.leads(s) && s.open) {
                Opening.Ship ship = Opening.ship(t, s.place, reach());
                if (solid) {
                    if (!hidden(s, t)) hull(buffers, cam, s.place, ship, (float) Opening.looms(t));
                    stone(buffers, cam, s, t);
                } else light(buffers, e.getCamera(), s, ship, t);
            }
            if (!s.mine()) continue;
            if (solid) things(buffers, cam, s, t);
            else if (Opening.inside(t)) inside(e.getCamera(), t);
            else if (Opening.shell(t) != null) round(t);
        }
        buffers.endBatch();
    }

    // ---- the ship and the stone -----------------------------------------------------------------------------------

    private static void hull(MultiBufferSource.BufferSource buffers, Vec3 cam, Place place, Opening.Ship ship, float looms) {
        PoseStack ps = new PoseStack();
        ps.translate(ship.x() - cam.x, ship.y() - cam.y, ship.z() - cam.z);
        ps.mulPose(Axis.YP.rotation((float) (place.turn() + ship.yaw())));
        ps.mulPose(Axis.XP.rotation((float) ship.pitch()));
        ps.mulPose(Axis.ZP.rotation((float) ship.roll()));
        ps.scale(looms, looms, looms);
        ps.pushPose();
        ps.translate(0, -Opening.KEEL - BELLY * SIZE, 0);
        ps.scale(SIZE, SIZE, SIZE);
        // Lit by the sky wherever it hangs, and a little by its own lamps, so it is never a hole in the night.
        ShipClient.ShipRenderer.staged(SHIP, ps, buffers, LightTexture.pack(5 + (int) (6 * Math.min(1, ship.reveal())), 15), scaled(ship.rgb(), Math.max(0.6, ship.seam())), (float) ship.reveal());
        ps.popPose();
        if (ship.core() > 0.01) {
            // The door in its belly slides open.
            float w = 3.6f * (float) ship.open(), l = 3.6f, y = (float) -Opening.KEEL - 0.08f;
            float[] c = scaled(ship.rgb(), ship.core());
            VertexConsumer v = buffers.getBuffer(MOUTH);
            for (float[] at : new float[][]{{-w, -l, 0, 0}, {w, -l, 1, 0}, {w, l, 1, 1}, {-w, l, 0, 1}}) v.addVertex(ps.last(), at[0], y, at[1]).setColor(c[0], c[1], c[2], 1).setUv(at[2], at[3])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(ps.last(), 0, -1, 0);
        }
        buffers.endBatch();
    }

    private static void stone(MultiBufferSource.BufferSource buffers, Vec3 cam, Show s, double t) {
        double y = Opening.stone(t, s.place);
        if (Double.isNaN(y) || s.mine() && t >= 54.6) return;
        PoseStack ps = new PoseStack();
        ps.translate(s.place.poolX() - cam.x, y - cam.y, s.place.poolZ() - cam.z);
        ps.mulPose(Axis.YP.rotation((float) (t * 1.6)));
        ps.mulPose(Axis.XP.rotation((float) (t * 1.1)));
        VertexConsumer v = buffers.getBuffer(BLOCKS);
        for (FallenStone.Block b : FallenStone.CLUMP) {
            TextureAtlasSprite tex = sprite(b.stuff());
            // Lit by the sky and its own lanterns, as the ship is.
            int light = b.stuff() == FallenStone.Stuff.LANTERN ? LightTexture.FULL_BRIGHT : LightTexture.pack(9, 15);
            for (int f = 0; f < 6; f++) {
                if (b.next()[f]) continue;
                int[] n = FallenStone.WAYS[f];
                for (int q = 0; q < 4; q++) {
                    int[] k = SleepArt.SIDES[f][q];
                    v.addVertex(ps.last(), (float) b.x() + k[0], (float) b.y() + k[1], (float) b.z() + k[2]).setColor(1f, 1f, 1f, 1f).setUv(tex.getU(q == 1 || q == 2 ? 1 : 0), tex.getV(q < 2 ? 1 : 0))
                            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(ps.last(), n[0], n[1], n[2]);
                }
            }
        }
        buffers.endBatch(BLOCKS);
    }

    private static TextureAtlasSprite sprite(FallenStone.Stuff stuff) {
        return SleepArt.sprite(switch (stuff) {
            case DEEPSLATE -> "cobbled_deepslate";
            case BLACKSTONE -> "blackstone";
            case PRISMARINE -> "dark_prismarine";
            case LANTERN -> "sea_lantern";
        });
    }

    private static float[] scaled(double[] rgb, double k) {
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) out[i] = (float) Ease.clamp(rgb[i] * k);
        return out;
    }

    // ---- light ------------------------------------------------------------------------------------------------------

    private static void light(MultiBufferSource.BufferSource buffers, Camera camera, Show s, Opening.Ship ship, double t) {
        Place p = s.place;
        Vec3 cam = camera.getPosition();
        VertexConsumer v = buffers.getBuffer(RenderType.dragonRays());
        float x = (float) (p.x() - cam.x), y = (float) (p.y() - cam.y), z = (float) (p.z() - cam.z);
        float[] warm = {1, 0.72f, 0.42f}, sea = {(float) ship.rgb()[0], (float) ship.rgb()[1], (float) ship.rgb()[2]};
        // Far off it is only a star that moves.
        double star = 0.95 * soft(0, 0.8, t) * (1 - soft(5.2, 8, t));
        if (star > 0.01) {
            Vec3 d = new Vec3(ship.x() - cam.x, ship.y() - cam.y, ship.z() - cam.z);
            glint(v, camera, d.scale(0.97), (float) (d.length() * 0.012), warm, (float) star);
        }
        double beam = Opening.beam(t);
        if (beam > 0.01) {
            // From below and inside, less of it, or it is all there is to see.
            double k = beam * (s.mine() && t > Opening.LIFT + 1 ? 0.30 : 0.75);
            float top = (float) (ship.y() - Opening.KEEL - p.y());
            column(v, x, y, z, top, 2.3f, 2.9f, warm, (float) k, t);
            column(v, x, y, z, top, 1.25f, 1.6f, warm, (float) (k * 0.8), t + 7);
            disc(v, x, y + 0.12f, z, 0, 2.3f, warm, (float) (0.5 * beam), (float) (0.35 * beam));
            disc(v, x, y + 0.12f, z, 2.3f, 6, warm, (float) (0.35 * beam), 0);
        }
        float px = (float) (p.poolX() - cam.x), py = (float) (p.water() + 0.04 - cam.y), pz = (float) (p.poolZ() - cam.z);
        double drop = Opening.stone(t, p);
        if (!Double.isNaN(drop) && !(s.mine() && t >= 54.6)) {
            float sy = (float) (drop - cam.y), tail = (float) Math.min(ship.y() - 6 - drop, 6 + (t - Opening.DROP) * 14);
            if (tail > 0) column(v, px, sy, pz, tail, 0.9f, 0.15f, sea, 0.45f, t);
            // Faint, or it is a round ball of light and the blocks can't be seen.
            glint(v, camera, new Vec3(px, sy, pz), 4, sea, 0.18f);
        }
        double[] rings = Opening.rings(t);
        if (rings != null && !hidden(s, t)) for (int i = 0; i < 4; i++) {
            double r = (rings[1] - i * 0.55) * 7;
            if (r <= 0) continue;
            float a = (float) (0.55 * rings[0] * Math.exp(-r * 0.075));
            disc(v, px, py, pz, (float) Math.max(0, r - 0.9), (float) r, sea, 0, a);
            disc(v, px, py, pz, (float) r, (float) r + 0.9f, sea, a, 0);
        }
        // Daylight coming down through the water.
        double under = t - Opening.SPLASH;
        if (s.mine() && under > 0) for (int i = 0; i < 9; i++) {
            double a = random(i, 8) * TAU, r = 1 + random(i, 9) * 4.5, k = (0.10 + 0.07 * Math.sin(t * 0.6 + i * 2)) * soft(0.8, 3, under) * (1 - soft(8, 10, under));
            float w = 0.25f + 0.5f * random(i, 4);
            column(v, (float) (px + Math.cos(a) * r), (float) (p.bed() - 0.5 - cam.y), (float) (pz + Math.sin(a) * r), (float) (p.water() - 0.1 - p.bed() + 0.5), w * 0.8f, w, new float[]{0.75f, 1, 0.85f}, (float) k, 0);
        }
        buffers.endBatch(RenderType.dragonRays());
    }

    /** An upright shaft of light, in streaks that climb; thin at its edges, as a round thing of mist is. */
    private static void column(VertexConsumer v, float x, float y, float z, float high, float low, float top, float[] rgb, float k, double t) {
        int around = 28, up = 12;
        for (int i = 0; i < around; i++) {
            float a = TAU * i / around, b = TAU * (i + 1) / around;
            float ca = Mth.cos(a), sa = Mth.sin(a), cb = Mth.cos(b), sb = Mth.sin(b), speed = 0.6f + 0.8f * random(i, 2);
            for (int j = 0; j < up; j++) {
                float h0 = (float) j / up, h1 = (float) (j + 1) / up, r0 = Mth.lerp(h0, low, top), r1 = Mth.lerp(h1, low, top), y0 = y + high * h0, y1 = y + high * h1;
                // The streaks slide between two still noises, so nothing jumps from one step to the next.
                double slide = j - t * 2.4 * speed;
                int cell = Mth.floor(slide);
                float f = (float) (slide - cell), streak = t == 0 ? 1 : 0.6f + 0.4f * Mth.lerp(f, random(i, cell & 1023), random(i, cell + 1 & 1023));
                float s0 = k * streak * Mth.lerp(h0, 0.55f, 1) * 0.42f, s1 = k * streak * Mth.lerp(h1, 0.55f, 1) * 0.42f;
                float ea = edge(x, z, ca, sa), eb = edge(x, z, cb, sb);
                quad(v, rgb, x + ca * r0, y0, z + sa * r0, s0 * ea, x + cb * r0, y0, z + sb * r0, s0 * eb, x + cb * r1, y1, z + sb * r1, s1 * eb, x + ca * r1, y1, z + sa * r1, s1 * ea);
            }
        }
    }

    private static float edge(float x, float z, float nx, float nz) {
        float d = Math.max(0.01f, Mth.sqrt(x * x + z * z));
        return (float) Math.pow(Math.abs((x * nx + z * nz) / d), 1.6);
    }

    private static void disc(VertexConsumer v, float x, float y, float z, float in, float out, float[] rgb, float k0, float k1) {
        int around = out > 8 ? 48 : 28;
        for (int i = 0; i < around; i++) {
            float a = TAU * i / around, b = TAU * (i + 1) / around;
            float ca = Mth.cos(a), sa = Mth.sin(a), cb = Mth.cos(b), sb = Mth.sin(b);
            quad(v, rgb, x + ca * in, y, z + sa * in, k0, x + cb * in, y, z + sb * in, k0, x + cb * out, y, z + sb * out, k1, x + ca * out, y, z + sa * out, k1);
        }
    }

    /**
     * Ends a batch of light drawn on the sky, at {@code AFTER_SKY}. The game hasn't turned the scene to the view yet by then,
     * so points given from the camera, as everywhere else, would stick to the screen.
     */
    static void endOnSky(MultiBufferSource.BufferSource buffers, RenderLevelStageEvent e) {
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix().set(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        buffers.endBatch(RenderType.dragonRays());
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** A soft point of light that faces the view. */
    static void glint(VertexConsumer v, Camera camera, Vec3 at, float size, float[] rgb, float k) {
        Vector3f l = camera.getLeftVector(), u = camera.getUpVector();
        for (int i = 0; i < 12; i++) {
            float a = TAU * i / 12, b = TAU * (i + 1) / 12;
            for (int flip = 0; flip < 2; flip++) {
                float a0 = flip == 0 ? a : b, b0 = flip == 0 ? b : a;
                for (float r : new float[]{size, size * 0.35f}) {
                    v.addVertex((float) at.x, (float) at.y, (float) at.z).setColor(rgb[0], rgb[1], rgb[2], Math.min(1, k));
                    v.addVertex((float) at.x + r * (l.x * Mth.cos(a0) + u.x * Mth.sin(a0)), (float) at.y + r * (l.y * Mth.cos(a0) + u.y * Mth.sin(a0)), (float) at.z + r * (l.z * Mth.cos(a0) + u.z * Mth.sin(a0))).setColor(rgb[0], rgb[1], rgb[2], 0);
                    v.addVertex((float) at.x + r * (l.x * Mth.cos(b0) + u.x * Mth.sin(b0)), (float) at.y + r * (l.y * Mth.cos(b0) + u.y * Mth.sin(b0)), (float) at.z + r * (l.z * Mth.cos(b0) + u.z * Mth.sin(b0))).setColor(rgb[0], rgb[1], rgb[2], 0);
                }
            }
        }
    }

    /** Seen from both sides. */
    static void quad(VertexConsumer v, float[] c, float ax, float ay, float az, float ka, float bx, float by, float bz, float kb, float cx, float cy, float cz, float kc, float dx, float dy, float dz, float kd) {
        float[][] p = {{ax, ay, az, ka}, {bx, by, bz, kb}, {cx, cy, cz, kc}, {dx, dy, dz, kd}};
        for (int i : new int[]{0, 1, 2, 0, 2, 3, 2, 1, 0, 3, 2, 0}) v.addVertex(p[i][0], p[i][1], p[i][2]).setColor(c[0], c[1], c[2], Mth.clamp(p[i][3], 0, 1));
    }

    static float random(int a, int b) {
        int n = (a + 1) * 374761393 + (b + 7) * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFFFFFF) / (float) 0x1000000;
    }

    // ---- the player ---------------------------------------------------------------------------------------------------

    /** Before anything else draws the player: they are in the light, or gone. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void player(RenderPlayerEvent.Pre e) {
        Show s = OpeningClient.of(e.getEntity().getId());
        if (s == null || !(e.getEntity() instanceof AbstractClientPlayer p)) return;
        float pt = e.getPartialTick();
        double t = s.film(pt);
        if (!Opening.bodyShown(t)) {
            e.setCanceled(true);
            return;
        }
        if (t < Opening.LIFT - 0.4 || t >= Opening.CRACK) return;
        e.setCanceled(true);
        Opening.Lifted l = Opening.lifted(t);
        Vec3 at = p.getPosition(pt);
        double k = l.toNest();
        // Under a roof the light carries nobody up through it.
        double up = s.open ? l.up() : Math.min(0.4, l.up());
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate((s.place.x() - at.x) * k, (s.place.y() + 0.35 - at.y) * k + up, (s.place.z() - at.z) * k);
        ps.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot)));
        ps.mulPose(Axis.YP.rotation((float) l.spin()));
        ps.translate(0, 0.9, 0);
        ps.mulPose(Axis.XP.rotation((float) l.lean()));
        ps.translate(0, -0.9, 0);
        ps.scale(-0.9375f, -0.9375f, 0.9375f);
        ps.translate(0, -1.501f, 0);
        PlayerModel<AbstractClientPlayer> m = e.getRenderer().getModel();
        m.setAllVisible(!p.isSpectator());
        m.crouching = m.riding = m.young = false;
        m.attackTime = m.swimAmount = 0;
        m.setupAnim(p, 0, 0, 0, 0, (float) (-25 * l.arms()));
        m.rightArm.zRot = (float) l.arms();
        m.leftArm.zRot = (float) -l.arms();
        m.rightArm.xRot = (float) l.sway();
        m.leftArm.xRot = (float) -l.sway();
        m.rightLeg.xRot = (float) l.sway() * 0.8f;
        m.leftLeg.xRot = (float) -l.sway() * 0.8f;
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
        int light = LightTexture.pack(Math.max(LightTexture.block(e.getPackedLight()), (int) (14 * Opening.beam(t))), LightTexture.sky(e.getPackedLight()));
        m.renderToBuffer(ps, e.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(p.getSkin().texture())), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    /** What they carried slips out and falls back to the Nest, a thing at a time. */
    private static void things(MultiBufferSource.BufferSource buffers, Vec3 cam, Show s, double t) {
        if (!s.open || t < 19.5 || t > 24.4) return;
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < s.things.size(); i++) {
            double from = 19.5 + i * 0.28, q = t - from;
            if (q < 0) continue;
            double y = height(from) - 3 * q - 5 * q * q;
            if (y < 0.4) continue;
            double[] at = s.place.at((random(i, 0) - 0.5) * 0.9, y, 0.6 + random(i, 1) * 0.7);
            PoseStack ps = new PoseStack();
            ps.translate(at[0] - cam.x, at[1] - cam.y, at[2] - cam.z);
            ps.mulPose(Axis.YP.rotation((float) (q * 3 + i)));
            ps.mulPose(Axis.XP.rotation((float) (q * 4 * (random(i, 2) - 0.5))));
            mc.getItemRenderer().renderStatic(s.things.get(i), ItemDisplayContext.GROUND, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ps, buffers, mc.level, i);
        }
    }

    private static double height(double t) {
        double k = Ease.clamp((t - 19) / 5.3);
        return 0.8 + Ease.mix(2.2, 29, k * k * (1.9 - 0.9 * k));
    }

    // ---- inside ---------------------------------------------------------------------------------------------------------

    /** The walls of the ship from within: ribs that meet above and below, and rush away as you shrink. Over everything the world drew. */
    private static void inside(Camera camera, double t) {
        Opening.Womb womb = Opening.womb(t);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float beat = (float) (0.72 + 0.28 * womb.beat()), far = (float) (2 * Math.log(womb.reach()) / Math.log(34));
        walls(WOMB[0], beat, 1);
        if (far > 0) walls(WOMB[1], beat, Math.min(1, far));
        if (far > 1) walls(WOMB[2], beat, far - 1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        if (womb.port() > 0.001) port(v, (float) womb.port());
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        float[] mote = {0.45f, 1, 0.85f};
        double x = t - Opening.SWAP;
        for (int i = 0; i < 80; i++) {
            double r = (0.6 + random(i, 0) * 2.6) * (1 + 1.5 * soft(3.2, 8.6, x)), a = random(i, 1) * TAU + t * 0.05, y = (random(i, 2) * 3 + x * 0.10 * (1 + random(i, 3))) % 3 - 1.5;
            glint(v, camera, new Vec3(Math.cos(a) * r, y * 1.4, Math.sin(a) * r), (i % 5 == 0 ? 0.045f : 0.02f) * (0.6f + random(i, 4)), mote, 0.6f * beat);
        }
        BufferUploader.drawWithShader(v.buildOrThrow());
        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        if (womb.gone() < 1) hands(womb, t);
        RenderSystem.disableBlend();
    }

    private static void walls(ResourceLocation tex, float light, float alpha) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int around = 36, down = 24;
        for (int i = 0; i < around; i++) for (int j = 0; j < down; j++) for (int[] c : new int[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
            float a = TAU * (i + c[0]) / around, h = Mth.PI * (j + c[1]) / down;
            v.addVertex(8 * Mth.sin(h) * Mth.cos(a), 8 * Mth.cos(h), 8 * Mth.sin(h) * Mth.sin(a)).setUv(9f * (i + c[0]) / around, (float) (j + c[1]) / down).setColor(light, light, light, alpha);
        }
        BufferUploader.drawWithShader(v.buildOrThrow());
    }

    /** The way out, below: daylight in a ragged round. */
    private static void port(BufferBuilder v, float wide) {
        float[] day = {0.86f, 0.89f, 0.77f};
        int n = 54;
        for (int i = 0; i < n; i++) {
            float[] p0 = rim(i, n, wide), p1 = rim(i + 1, n, wide), q0 = rim(i, n, wide * 1.5f + 0.08f), q1 = rim(i + 1, n, wide * 1.5f + 0.08f);
            corner(v, new float[]{0, -8, 0}, day, 1);
            corner(v, p0, day, 1);
            corner(v, p1, day, 1);
            quad(v, day, p0[0], p0[1], p0[2], 0.6f, p1[0], p1[1], p1[2], 0.6f, q1[0], q1[1], q1[2], 0, q0[0], q0[1], q0[2], 0);
        }
    }

    private static float[] rim(int i, int n, float wide) {
        float a = TAU * i / n, w = Math.min(3, wide * (1 + 0.05f * Mth.sin((i % n) * 2.4f)));
        return new float[]{8 * Mth.sin(w) * Mth.cos(a), -8 * Mth.cos(w), 8 * Mth.sin(w) * Mth.sin(a)};
    }

    private static void corner(BufferBuilder v, float[] at, float[] rgb, float a) { v.addVertex(at[0], at[1], at[2]).setColor(rgb[0], rgb[1], rgb[2], a); }

    /** Your own two hands before you, going a speck at a time. */
    private static void hands(Opening.Womb womb, double t) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        double x = t - Opening.SWAP;
        PlayerSkin skin = p.getSkin();
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, skin.texture());
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int side = -1; side <= 1; side += 2) {
            float size = (float) Ease.mix(1, 0.8, soft(3, 6, x)) * 0.9375f / 16;
            Matrix4f m = new Matrix4f()
                    .translate((float) (side * (0.34 + 0.05 * soft(2, 6, x))), (float) (-0.39 + 0.10 * soft(0, 2.2, x) + side * 0.02 * Math.sin(t * 1.3)), -0.55f)
                    .rotateY((float) (side * (0.30 + 0.1 * Math.sin(t * 0.9 + side)))).rotateX((float) (1.95 + 0.12 * Math.sin(t * 1.1 + side))).rotateZ(side * 0.22f).scale(size);
            arm(v, m, skin.model() == PlayerSkin.Model.SLIM ? 3 : 4, side > 0 ? 40 : 32, side > 0 ? 16 : 48, (float) womb.gone(), (float) (0.55 + 0.35 * womb.beat()), new float[]{0.8f, 1, 0.97f}, new float[]{0.35f, 1, 0.9f});
        }
        if (womb.gone() < 1) {
            var built = v.build();
            if (built != null) BufferUploader.drawWithShader(built);
        }
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** The stone round the player in the fall: blocks before the eye with a hole to see out by, that crack and then fly apart. Over everything the world drew. */
    private static void round(double t) {
        Opening.Shell shell = Opening.shell(t);
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.getModelViewStack().pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        BufferBuilder v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (FallenStone.Block b : FallenStone.ROUND) block(v, b, sprite(b.stuff()), shell, true);
        var built = v.build();
        if (built != null) BufferUploader.drawWithShader(built);
        // The cracks of a block being mined, blended as the game blends them.
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.SRC_COLOR);
        v = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (FallenStone.Block b : FallenStone.ROUND) {
            int step = FallenStone.cracked(b, t);
            if (step >= 0) block(v, b, SleepArt.sprite("destroy_stage_" + step), shell, false);
        }
        built = v.build();
        if (built != null) BufferUploader.drawWithShader(built);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.getModelViewStack().popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void block(BufferBuilder v, FallenStone.Block b, TextureAtlasSprite tex, Opening.Shell shell, boolean lit) {
        float gone = (float) FallenStone.gone(b, shell.open());
        if (gone >= 1) return;
        float x = (float) b.x() + 0.5f, y = (float) b.y() + 0.5f, z = (float) b.z() + 0.5f, r = Mth.sqrt(x * x / 2 + y * y), out = 6 * gone * gone / Math.max(0.5f, Mth.sqrt(x * x + y * y));
        Matrix4f m = new Matrix4f().translate(x + x * out, y + y * out, z);
        if (gone > 0) m.rotateXYZ(gone * 3 * (float) (b.late() - 0.5), gone * 2 * (float) (0.5 - b.late()), gone * 1.5f);
        for (int f = 0; f < 6; f++) {
            if (b.next()[f] && shell.open() <= 0) continue;
            // Dark on the inside; the sides of the hole have the daylight on them.
            float k = !lit ? 1 : b.stuff() == FallenStone.Stuff.LANTERN ? (float) Math.min(1, 0.55 + 0.4 * shell.cracks()) : f == 4 ? Math.max(0.16f, 0.95f - 0.18f * r) : f == 2 ? 1 : f == 3 ? 0.7f : 0.85f;
            for (int q = 0; q < 4; q++) {
                int[] c = SleepArt.SIDES[f][q];
                v.addVertex(m, c[0] - 0.5f, c[1] - 0.5f, c[2] - 0.5f).setUv(tex.getU(q == 1 || q == 2 ? 1 : 0), tex.getV(q < 2 ? 1 : 0)).setColor(k, k, k, 1f);
            }
        }
    }

    /** One arm from the shoulder down, a face for every dot of the skin that is still there. The dots about to go shine. */
    static void arm(BufferBuilder v, Matrix4f m, int wide, int u, int w, float gone, float light, float[] tint, float[] shine) {
        int deep = 4, high = 12;
        // Faces in the skin's own order: right side, front, left side, back; then the two ends.
        int[][] faces = {{u, w + deep, deep, high}, {u + deep, w + deep, wide, high}, {u + deep + wide, w + deep, deep, high}, {u + 2 * deep + wide, w + deep, wide, high}, {u + deep + wide, w, wide, deep}};
        float x0 = -wide / 2f, z0 = -deep / 2f;
        for (int f = 0; f < faces.length; f++) for (int i = 0; i < faces[f][2]; i++) for (int j = 0; j < faces[f][3]; j++) {
            float speck = random(faces[f][0] + i, faces[f][1] + j);
            if (speck < gone) continue;
            boolean going = gone > 0 && speck < gone + 0.12f;
            float shade = light * new float[]{0.75f, 0.9f, 0.75f, 0.9f, 1}[f], r = going ? shine[0] : shade * tint[0], g = going ? shine[1] : shade * tint[1], b = going ? shine[2] : shade * tint[2];
            for (int[] c : new int[][]{{0, 0}, {0, 1}, {1, 1}, {1, 0}}) {
                float a = i + c[0], d = j + c[1];
                float[] at = switch (f) {
                    case 0 -> new float[]{x0, 2 - d, z0 + deep - a};
                    case 1 -> new float[]{x0 + a, 2 - d, z0};
                    case 2 -> new float[]{x0 + wide, 2 - d, z0 + a};
                    case 3 -> new float[]{x0 + wide - a, 2 - d, z0 + deep};
                    default -> new float[]{x0 + a, 2 - high, z0 + d};
                };
                // The middle of the dot, so a neighbour's colour never bleeds in.
                v.addVertex(m, at[0], at[1], at[2]).setUv((faces[f][0] + i + 0.5f) / 64, (faces[f][1] + j + 0.5f) / 64).setColor(r, g, b, 1);
            }
        }
    }
}
