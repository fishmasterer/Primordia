package dev.primordia.neoforge.client.moment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.Life;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Place;
import dev.primordia.core.moment.Sleep;
import dev.primordia.core.moment.SleepShell;
import dev.primordia.core.moment.SleepStage;
import dev.primordia.core.moment.SleepShell.Cube;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.moment.SleepClient.Show;
import dev.primordia.neoforge.moment.SleepGround;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** Draws the long sleep in the world: the sleeper, the shell, the grass and snow, and the giant. {@link Sleep} says where all of it is. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SleepArt {
    private SleepArt() {}

    private static final RenderType BLOCKS = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);
    private static final float[] AMBER = {1, 0.69f, 0.28f};
    /** How far from the middle the leaves of the shell are hinged. */
    private static final double HINGED = 1.15;

    static TextureAtlasSprite sprite(String block) {
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(ResourceLocation.withDefaultNamespace("block/" + block));
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (SleepClient.shows().isEmpty()) return;
        boolean solid = e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES, light = e.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER;
        if (!solid && !light) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        for (Show s : SleepClient.shows()) {
            double t = s.film(pt);
            boolean mine = s.mine() && SleepMoment.shown();
            if (!SleepClient.leads(s) || mine && Sleep.inside(t)) continue;
            if (light) {
                glow(buffers, e, s, t);
                continue;
            }
            shell(buffers.getBuffer(BLOCKS), cam, s, t, pt, mine);
            if (mine) {
                SleepLand land = SleepMoment.dressed();
                if (Sleep.grass(t) > 0.01) grass(buffers.getBuffer(BLOCKS), cam, land, Sleep.grass(t));
                if (Sleep.snow(t) > 0.01) snow(buffers.getBuffer(BLOCKS), cam, land, (float) Sleep.snow(t));
                SleepStage stage = SleepMoment.stage();
                if (s.giant != null && stage != null && stage.walk() != null) giant(buffers, cam, s, stage.walk().at(t), (float) (s.size() * stage.share()), t);
            }
            buffers.endBatch(BLOCKS);
        }
        buffers.endBatch();
    }

    // ---- the shell ------------------------------------------------------------------------------------------------------------

    private static final double[][] NORMALS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    /** Each side's four corners, as steps along x, y and z. */
    static final int[][][] SIDES = {{{1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}}, {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}}, {{0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}},
            {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}}, {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}}, {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}};

    private static void shell(VertexConsumer v, Vec3 cam, Show s, double t, float pt, boolean mine) {
        double grown = Sleep.grown(t), lid = Sleep.lid(t, s.pushes) + 0.03 * s.jolt(pt), sunk = Sleep.sunk(t), white = mine ? Sleep.snow(t) / 0.42 : 0, lit = Sleep.light(t);
        if (grown <= 0 || sunk >= 1) return;
        TextureAtlasSprite bark = sprite("stripped_spruce_log"), end = sprite("spruce_log"), moss = sprite("moss_block"), earth = sprite("rooted_dirt"), snow = sprite("snow"), plain = sprite("white_concrete");
        Place p = s.place;
        double turn = p.turn(), cos = Math.cos(turn), sin = Math.sin(turn);
        var level = Minecraft.getInstance().level;
        int here = LevelRenderer.getLightColor(level, BlockPos.containing(p.x(), p.y() + 2.9, p.z()));
        int warm = LightTexture.pack(Math.max(LightTexture.block(here), (int) (9 * lit)), LightTexture.sky(here));
        double[] at = new double[3], n = new double[3];
        for (Cube c : SleepShell.CUBES) {
            if (c.grows() > grown) continue;
            boolean light = c.stuff() == SleepShell.Stuff.LIGHT;
            boolean falls = c.leaf() >= 0 && lid > 0;
            for (int f = 0; f < 6; f++) {
                int next = c.next()[f];
                if (next >= 0) {
                    Cube o = SleepShell.CUBES.get(next);
                    if (o.grows() <= grown && (o.leaf() == c.leaf() || lid <= 0)) continue;
                }
                boolean snowy = white > c.snowed() && (f == 2 || f != 3 && c.next()[2] < 0);
                TextureAtlasSprite tex = snowy ? snow : switch (c.stuff()) {
                    case ROOT -> f == 2 || f == 3 ? end : bark;
                    case MOSS -> moss;
                    case EARTH -> earth;
                    case LIGHT -> plain;
                };
                float r = 1, g = 1, b = 1;
                if (light) {
                    float k = (float) (0.35 + 0.65 * lit);
                    r = AMBER[0] * k;
                    g = AMBER[1] * k;
                    b = AMBER[2] * k;
                }
                System.arraycopy(NORMALS[f], 0, n, 0, 3);
                if (falls) lean(n, c.leaf(), lid, true);
                float nx = (float) (n[0] * cos + n[2] * sin), nz = (float) (n[2] * cos - n[0] * sin);
                for (int[] k : SIDES[f]) {
                    at[0] = c.x() + k[0] * SleepShell.SIZE;
                    at[1] = c.y() + k[1] * SleepShell.SIZE;
                    at[2] = c.z() + k[2] * SleepShell.SIZE;
                    // The pictures run on from cube to cube, as they do on whole blocks.
                    double along = f < 2 ? at[2] : at[0], up = f == 2 || f == 3 ? at[2] : at[1];
                    float u0 = (float) wrap(f < 2 ? c.z() : c.x(), along), v0 = (float) wrap(f == 2 || f == 3 ? c.z() : c.y(), up);
                    if (falls) lean(at, c.leaf(), lid, false);
                    v.addVertex((float) (p.x() + at[0] * cos + at[2] * sin - cam.x), (float) (p.y() + at[1] - sunk * 2.9 - cam.y), (float) (p.z() + at[2] * cos - at[0] * sin - cam.z))
                            .setColor(r, g, b, 1).setUv(tex.getU(u0), tex.getV(1 - v0)).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light ? LightTexture.FULL_BRIGHT : warm)
                            .setNormal(nx, (float) n[1], nz);
                }
            }
        }
    }

    /** Where in a block's picture a corner falls, 0 to 1, for a cube that begins at {@code from}. */
    private static double wrap(double from, double at) { return Ease.clamp(at - Math.floor(from + 1e-6)); }

    /** Turns a point, or a direction, outward with the leaf it belongs to. */
    private static void lean(double[] at, int leaf, double angle, boolean way) {
        double w = SleepShell.way(leaf), ox = Math.cos(w), oz = Math.sin(w), high = way ? 0 : SleepShell.hinge(leaf), off = way ? 0 : HINGED;
        double out = at[0] * ox + at[2] * oz, side = at[2] * ox - at[0] * oz, r = out - off, y = at[1] - high, c = Math.cos(angle), s = Math.sin(angle);
        double o2 = off + r * c + y * s;
        at[1] = high + y * c - r * s;
        at[0] = ox * o2 - oz * side;
        at[2] = oz * o2 + ox * side;
    }

    private static void glow(MultiBufferSource.BufferSource buffers, RenderLevelStageEvent e, Show s, double t) {
        double k = Sleep.light(t) * (t > Sleep.BREAKS ? 0.4 : 1);
        if (k < 0.02) return;
        Vec3 cam = e.getCamera().getPosition();
        VertexConsumer v = buffers.getBuffer(RenderType.dragonRays());
        OpeningArt.glint(v, e.getCamera(), new Vec3(s.place.x() - cam.x, s.place.y() + 1.3 - cam.y, s.place.z() - cam.z), 3.4f, AMBER, (float) (0.22 * k));
        double grown = Sleep.grown(t), turn = s.place.turn();
        if (t < Sleep.BREAKS) for (int i = 0; i < SleepShell.CUBES.size(); i++) {
            Cube c = SleepShell.CUBES.get(i);
            if (c.stuff() != SleepShell.Stuff.LIGHT || c.grows() > grown || i % 5 != 0) continue;
            double x = c.x() * 1.05, z = c.z() * 1.05;
            OpeningArt.glint(v, e.getCamera(), new Vec3(s.place.x() + x * Math.cos(turn) + z * Math.sin(turn) - cam.x, s.place.y() + c.y() + 0.05 - cam.y,
                    s.place.z() + z * Math.cos(turn) - x * Math.sin(turn) - cam.z), 0.36f, AMBER, (float) (0.42 * k));
        }
        buffers.endBatch(RenderType.dragonRays());
    }

    // ---- the land ---------------------------------------------------------------------------------------------------------------

    private static void grass(VertexConsumer v, Vec3 cam, SleepLand land, double k) {
        TextureAtlasSprite grass = sprite("short_grass"), fern = sprite("fern");
        for (SleepLand.Tuft f : land.tufts()) {
            TextureAtlasSprite tex = f.fern() ? fern : grass;
            float up = (float) (Math.min(1, k * 1.3) * f.high()), x = (float) (f.x() - cam.x), y = (float) (f.y() - cam.y), z = (float) (f.z() - cam.z);
            int c = 0xFF000000 | f.colour();
            for (int i = 0; i < 2; i++) {
                float dx = 0.45f, dz = i == 0 ? 0.45f : -0.45f;
                corner(v, x - dx, y, z - dz, tex.getU0(), tex.getV1(), c, f.light(), 0, 1, 0);
                corner(v, x + dx, y, z + dz, tex.getU1(), tex.getV1(), c, f.light(), 0, 1, 0);
                corner(v, x + dx, y + up, z + dz, tex.getU1(), tex.getV0(), c, f.light(), 0, 1, 0);
                corner(v, x - dx, y + up, z - dz, tex.getU0(), tex.getV0(), c, f.light(), 0, 1, 0);
            }
        }
    }

    private static void snow(VertexConsumer v, Vec3 cam, SleepLand land, float deep) {
        TextureAtlasSprite snow = sprite("snow"), ice = sprite("snow");
        for (SleepLand.Top o : land.tops()) {
            TextureAtlasSprite tex = o.water() ? ice : snow;
            float h = o.water() ? 0.06f : deep, x = (float) (o.x() - cam.x), y0 = (float) (o.y() - cam.y), y = y0 + h, z = (float) (o.z() - cam.z);
            int c = o.water() ? 0xFFB9D3EC : 0xFFFFFFFF;
            corner(v, x, y, z + 1, tex.getU0(), tex.getV1(), c, o.light(), 0, 1, 0);
            corner(v, x + 1, y, z + 1, tex.getU1(), tex.getV1(), c, o.light(), 0, 1, 0);
            corner(v, x + 1, y, z, tex.getU1(), tex.getV0(), c, o.light(), 0, 1, 0);
            corner(v, x, y, z, tex.getU0(), tex.getV0(), c, o.light(), 0, 1, 0);
            if (o.water()) continue;
            for (int i = 0; i < 4; i++) {
                if (o.beside()[i] <= 0) continue;
                float ax = i == 0 ? x + 1 : x, bx = i == 1 ? x : x + 1, az = i == 2 ? z + 1 : z, bz = i == 3 ? z : z + 1, nx = i == 0 ? 1 : i == 1 ? -1 : 0, nz = i == 2 ? 1 : i == 3 ? -1 : 0;
                float low = y0 - 0.12f, vt = tex.getV(Math.min(1, h + 0.12f));
                corner(v, ax, low, az, tex.getU0(), vt, c, o.light(), nx, 0, nz);
                corner(v, bx, low, bz, tex.getU1(), vt, c, o.light(), nx, 0, nz);
                corner(v, bx, y, bz, tex.getU1(), tex.getV0(), c, o.light(), nx, 0, nz);
                corner(v, ax, y, az, tex.getU0(), tex.getV0(), c, o.light(), nx, 0, nz);
            }
        }
    }

    private static void corner(VertexConsumer v, float x, float y, float z, float u, float w, int argb, int light, float nx, float ny, float nz) {
        v.addVertex(x, y, z).setColor(argb).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(nx, ny, nz);
    }

    // ---- the giant --------------------------------------------------------------------------------------------------------------

    private static void giant(MultiBufferSource.BufferSource buffers, Vec3 cam, Show s, SleepStage.Stand g, float size, double t) {
        if (g == null) return;
        var player = Minecraft.getInstance().player;
        // Its feet go through the snow to the ground.
        double[] at = {g.x(), g.y(), g.z()};
        float yaw = (float) -Math.toDegrees(g.way());
        double phase = g.gone() / size * s.bones.plan().frequency(1);
        var motion = new CreatureRig.Motion(phase, t, 0, g.walks()).withLife(new Life(0, 0.75 * g.bows(), 0, 0, 0, 0, 1, 0, false));
        int light = LevelRenderer.getLightColor(player.level(), BlockPos.containing(at[0], at[1] + 4, at[2]));
        if (s.body == null) s.body = Primordia.CREATURE.get().create(player.level());
        if (s.body == null) return;
        s.body.moveTo(at[0], at[1], at[2], yaw, 0);
        s.body.yBodyRot = s.body.yBodyRotO = s.body.yHeadRot = s.body.yHeadRotO = yaw;
        PoseStack ps = new PoseStack();
        ps.translate(at[0] - cam.x, at[1] - cam.y, at[2] - cam.z);
        CreatureRenderer.renderOn(g.ground(new SleepGround(player.level()), size), s.body, s.giant, s.bones, motion, 0.10 * g.bows(), yaw, size, ps, buffers, light);
    }

    // ---- the sleeper --------------------------------------------------------------------------------------------------------------

    /** Whether this player lies in a Nest, away from where the game thinks they stand, so has no shadow there. */
    public static boolean lies(Player p) {
        Show s = SleepClient.of(p.getId());
        return s != null && s.film(0) < Sleep.BREAKS;
    }

    /** Before anything else draws the player: they lie curled up in the Nest, or are hidden in the shell. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void player(RenderPlayerEvent.Pre e) {
        Show s = SleepClient.of(e.getEntity().getId());
        if (s == null || !(e.getEntity() instanceof AbstractClientPlayer p)) return;
        float pt = e.getPartialTick();
        double t = s.film(pt);
        if (!Sleep.bodyShown(t)) {
            e.setCanceled(true);
            return;
        }
        if (t >= Sleep.BREAKS) return;
        e.setCanceled(true);
        double k = Sleep.curled(t);
        Vec3 at = p.getPosition(pt);
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate((s.place.x() - at.x) * k, (s.place.y() + 0.42 - at.y) * k, (s.place.z() - at.z) * k);
        float stands = 180 - Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot), lies = (float) Math.toDegrees(s.place.turn()) + 200;
        ps.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp((float) k, stands, lies)));
        ps.mulPose(Axis.ZP.rotationDegrees((float) (88 * k)));
        ps.translate(0, -0.94 * k, 0);
        ps.scale(-0.9375f, -0.9375f, 0.9375f);
        ps.translate(0, -1.501f, 0);
        PlayerModel<AbstractClientPlayer> m = e.getRenderer().getModel();
        m.setAllVisible(!p.isSpectator());
        m.crouching = m.riding = m.young = false;
        m.attackTime = m.swimAmount = 0;
        m.setupAnim(p, 0, 0, 0, 0, 0);
        float b = (float) (k * Math.PI / 180), breath = (float) (0.03 * Math.sin(t * 1.6) * k);
        m.head.xRot = m.hat.xRot = 28 * b + breath;
        m.rightArm.xRot = -62 * b + breath;
        m.leftArm.xRot = -50 * b + breath;
        m.rightLeg.xRot = -88 * b;
        m.leftLeg.xRot = -74 * b;
        m.rightSleeve.copyFrom(m.rightArm);
        m.leftSleeve.copyFrom(m.leftArm);
        m.rightPants.copyFrom(m.rightLeg);
        m.leftPants.copyFrom(m.leftLeg);
        int light = LightTexture.pack(Math.max(LightTexture.block(e.getPackedLight()), (int) (4 + 7 * Sleep.light(t))), LightTexture.sky(e.getPackedLight()));
        m.renderToBuffer(ps, e.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(p.getSkin().texture())), light, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
