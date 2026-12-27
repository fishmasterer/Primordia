package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.tribe.NameBeam;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TribeViewPayload;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/**
 * The crossbeam on top of a founded Totem with its tribe's name cut into both sides ({@link NameBeam}), painted wings at its ends, and
 * the tribe's feathers standing on it. Where something is built right on top of the pole there is no room for it. While a tribe is being
 * founded the beam bears the name as it is typed ({@link FoundScreen}).
 */
public final class TotemBeam implements BlockEntityRenderer<TotemBlockEntity> {
    private static final int RED = 0xFFC8402E, TEAL = 0xFF2E9A8C, OCHRE = 0xFFE0902E, BONE = 0xFFE5DBC0, WHITE = 0xFFFFFFFF, CUT = 0xFFFAD68C, EDGE = 0xFF4A2C16, EMBER = 0xFFFFE9A0;
    private static final int[] PAINT = {RED, TEAL, OCHRE}, FEATHERS = {RED, BONE, TEAL, BONE};
    /** How far off the letters are still drawn, in blocks. */
    private static final double READ = 48;

    /** What is being written on a beam that is not there yet: the Totem, the name so far, the light the name gives (0 to 1), and whether to show where it goes on. */
    record Typing(BlockPos totem, String name, double glow, boolean caret) {}

    @Nullable static Typing typing;

    TotemBeam(BlockEntityRendererProvider.Context c) {}

    @Override
    public int getViewDistance() { return 128; }

    @Override
    public AABB getRenderBoundingBox(TotemBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(0, 3 + TotemBlock.MAX_TROPHIES, 0).inflate(NameBeam.reach(), 0, 0.5);
    }

    /** The heads that stand on the pole as whole blocks. */
    static int heads(TotemBlockEntity be) {
        var s = be.getBlockState();
        return s.getBlock() instanceof TotemBlock && s.getValue(TotemBlock.TALL) ? s.getValue(TotemBlock.TROPHIES) : 0;
    }

    @Override
    public void render(TotemBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        var state = be.getBlockState();
        if (level == null || !(state.getBlock() instanceof TotemBlock) || state.getValue(TotemBlock.HALF) != DoubleBlockHalf.LOWER) return;
        if (CampView.noBeam()) return;
        BlockPos pos = be.getBlockPos();
        Typing now = typing != null && typing.totem().equals(pos) && CampView.on() ? typing : null;
        TribeViewPayload.Look look = state.getValue(TotemBlock.CARVED) ? ClientTribes.totemAt(pos).orElse(null) : null;
        if (now == null && (look == null || look.name().isEmpty())) return;
        int heads = heads(be);
        BlockPos above = pos.above(2 + heads);
        if (!level.getBlockState(above).isAir()) return;
        int small = heads > 0 ? 0 : state.getValue(TotemBlock.TROPHIES);
        double foot = small > 0 ? NameBeam.footOverSmall(small) : NameBeam.foot(heads);
        if (small > 0 && foot + NameBeam.HIGH > 48 && !level.getBlockState(above.above()).isAir()) return;
        int lit = LevelRenderer.getLightColor(level, above);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        pose.translate(0, foot, 0);
        Font font = Tidepool.font();
        Component name = Tidepool.title(now != null ? now.name() : look.name());
        int text = font.width(name);
        double wide = NameBeam.wide(text);
        beam(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), wide, lit, look);
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (eye.distanceToSqr(pos.getX() + 0.5, above.getY(), pos.getZ() + 0.5) < READ * READ) {
            boolean south = eye.z >= pos.getZ() + 0.5;
            if (!south) pose.mulPose(Axis.YP.rotationDegrees(180)); // only the side that is seen
            float dot = (float) NameBeam.dot(text);
            boolean glows = now != null && now.glow() > 0.3;
            pose.pushPose();
            pose.translate(0, NameBeam.HIGH / 2, NameBeam.DEEP + 0.15);
            pose.scale(dot, -dot, dot);
            font.drawInBatch8xOutline(name.getVisualOrderText(), -text / 2f, -2.5f, glows ? EMBER : CUT, EDGE, pose.last().pose(), buffers, glows ? LightTexture.FULL_BRIGHT : lit);
            pose.popPose();
            if (now != null && now.caret() && Util.getMillis() / 500 % 2 == 0)
                new Boxes(pose, buffers.getBuffer(Sheets.cutoutBlockSheet()), LightTexture.FULL_BRIGHT).box("primordia:block/camp/cloth_plain", WHITE, text * dot / 2 + 0.8, 1.8, NameBeam.DEEP, 1, NameBeam.HIGH - 3.6, 0.6, false);
        }
        pose.popPose();
    }

    private static void beam(PoseStack pose, VertexConsumer to, double wide, int light, @Nullable TribeViewPayload.Look look) {
        Boxes b = new Boxes(pose, to, light);
        double deep = NameBeam.DEEP, high = NameBeam.HIGH, half = wide / 2;
        String cloth = "primordia:block/camp/cloth_plain";
        b.box("minecraft:block/stripped_oak_log", WHITE, -half, 0, -deep, wide, high, 2 * deep, true);
        for (int x : new int[]{-8, 5}) b.box("primordia:block/camp/hide", WHITE, x, -0.6, -deep - 0.1, 3, high + 1.2, 2 * deep + 0.2, false); // straps, under the letters
        for (int q : new int[]{-1, 1}) {
            for (int i = 0; i < NameBeam.WINGS.length; i++) {
                double[] w = NameBeam.WINGS[i];
                double z = 4 - i * 0.4;
                b.box(cloth, PAINT[i], q > 0 ? half + w[0] : -half - w[0] - NameBeam.WING, w[1], -z, NameBeam.WING, w[2], 2 * z, false);
            }
            for (int i = 0; i < FEATHERS.length; i++) {
                double tall = 9 - i * 1.6;
                b.box(cloth, FEATHERS[i], q * (half - 3 - i * 4) - 1.3, -tall, -0.7, 2.6, tall, 1.4, false);
            }
        }
        if (look == null) return;
        // The crest in the tribe's own colours, over the beam.
        int base = 0xFF000000 | look.base(), accent = 0xFF000000 | look.accent();
        b.box(cloth, accent, -5.5, high, -1, 3, 9, 2, false);
        b.box(cloth, base, -1.5, high, -1, 3, 14, 2, false);
        b.box(cloth, accent, 2.5, high, -1, 3, 9, 2, false);
    }

    /** Boxes with a block's texture on them at its own size, a sixteenth of a block to one of the pose. */
    record Boxes(PoseStack pose, VertexConsumer to, int light) {
        private static TextureAtlasSprite sprite(String name) {
            return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.parse(name));
        }

        /** {@code lying}: the grain runs along x, as on a log laid down. */
        void box(String texture, int argb, double x, double y, double z, double w, double h, double d, boolean lying) {
            TextureAtlasSprite s = sprite(texture);
            for (double at = 0; at < w; at += 16) {
                double n = Math.min(16, w - at), a = x + at, b = a + n;
                quad(s, argb, lying, n, h, 0, 0, 1, a, y, z + d, b, y, z + d, b, y + h, z + d, a, y + h, z + d);
                quad(s, argb, lying, n, h, 0, 0, -1, b, y, z, a, y, z, a, y + h, z, b, y + h, z);
                quad(s, argb, lying, n, d, 0, 1, 0, a, y + h, z + d, b, y + h, z + d, b, y + h, z, a, y + h, z);
                quad(s, argb, lying, n, d, 0, -1, 0, a, y, z, b, y, z, b, y, z + d, a, y, z + d);
            }
            quad(s, argb, false, d, h, 1, 0, 0, x + w, y, z + d, x + w, y, z, x + w, y + h, z, x + w, y + h, z + d);
            quad(s, argb, false, d, h, -1, 0, 0, x, y, z, x, y, z + d, x, y + h, z + d, x, y + h, z);
        }

        /** One face, its corners from the lower left and round against the clock. */
        private void quad(TextureAtlasSprite s, int argb, boolean lying, double w, double h, int nx, int ny, int nz, double... c) {
            float u = (float) Math.min(1, w / 16), v = (float) Math.min(1, h / 16);
            float[][] uv = lying ? new float[][]{{0, 0}, {0, u}, {v, u}, {v, 0}} : new float[][]{{0, v}, {u, v}, {u, 0}, {0, 0}};
            for (int i = 0; i < 4; i++)
                to.addVertex(pose.last(), (float) c[i * 3], (float) c[i * 3 + 1], (float) c[i * 3 + 2]).setColor(argb).setUv(s.getU(uv[i][0]), s.getV(uv[i][1]))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), nx, ny, nz);
        }
    }
}
