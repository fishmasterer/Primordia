package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.Activity;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.List;

/**
 * Small signs that somebody lives aboard: a pot, a plate and a mug after a meal, and the rug a shipmate sleeps on with its
 * mug or its book beside it. Only drawn, never in the way. The models are made by {@code tools/art/make_lived_in.py}.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
final class LivedIn {
    private LivedIn() {}

    private static final ModelResourceLocation POT = model("pot"), PLATE = model("plate"), MUG = model("mug"), RUG = model("rug"), BOOK = model("book");
    /** The rug's middle to its rim and how deep a body lies in it, at its own size in blocks, and the least and most it is scaled to for the body on it. */
    private static final float RIM = 15 / 16f, TOP = 2 / 16f, SMALL = 0.7f, LARGE = 1.25f;

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "block/lived_" + name));
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        for (ModelResourceLocation m : List.of(POT, PLATE, MUG, RUG, BOOK)) e.register(m);
    }

    /** What a meal left on a Larder and on the stove beside it. The pose is at the Larder's corner. */
    static void meal(Interiors.PanelBlockEntity be, PoseStack pose, MultiBufferSource buffers) {
        if (!be.laid() || Minecraft.getInstance().screen instanceof GalleyScreen) return; // the dishes to choose from stand there
        BlockPos at = be.getBlockPos();
        float yaw = 180 - be.getBlockState().getValue(Interiors.PanelBlock.FACING).toYRot();
        be.stove().ifPresent(s -> put(POT, be.on(s, Interiors.PanelBlockEntity.POT[0], Interiors.PanelBlockEntity.POT[1]), at, yaw + 30, 0.62f, pose, buffers));
        put(PLATE, be.on(at, Interiors.PanelBlockEntity.PLATE[0], Interiors.PanelBlockEntity.PLATE[1]), at, yaw + 20, 0.56f, pose, buffers);
        put(MUG, be.on(at, Interiors.PanelBlockEntity.MUG[0], Interiors.PanelBlockEntity.MUG[1]), at, yaw + 120, 0.42f, pose, buffers);
    }

    private static void put(ModelResourceLocation what, Vec3 to, BlockPos from, float yaw, float size, PoseStack pose, MultiBufferSource buffers) {
        int light = LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(to.x, to.y + 0.2, to.z));
        draw(what, to.x - from.getX(), to.y - from.getY(), to.z - from.getZ(), yaw, size, pose, buffers, light);
    }

    /** The rug under a shipmate that sleeps by the bunks. The pose is where it stands. Returns how much higher it lies on it, 0 without one. */
    static float rug(CreatureEntity c, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (c.activity() != Activity.REST || c.isTame() || !Interiors.is(c.level())) return 0;
        float size = Mth.clamp(c.getBbWidth() * 0.8f, SMALL, LARGE);
        // Two that lie close have their rugs one over the other, not in one another.
        draw(RUG, 0, Math.floorMod(c.getId(), 6) * 0.004, 0, 0, size, pose, buffers, light);
        double x = Mth.lerp(partial, c.xo, c.getX()), y = c.getY(), z = Mth.lerp(partial, c.zo, c.getZ()), out = size * RIM + 0.25;
        int first = Math.floorMod(c.getId(), 4);
        for (int i = 0; i < 4; i++) {
            double a = ((first + i) % 4 * 90 + 20) * Mth.DEG_TO_RAD, dx = Math.cos(a) * out, dz = Math.sin(a) * out;
            BlockPos there = BlockPos.containing(x + dx, y + 0.1, z + dz);
            if (!c.level().getBlockState(there).isAir() || !c.level().getBlockState(there.below()).isFaceSturdy(c.level(), there.below(), net.minecraft.core.Direction.UP)) continue;
            boolean reads = c.getId() % 2 == 0;
            draw(reads ? BOOK : MUG, dx, 0, dz, c.getId() * 47 % 360, reads ? 0.55f : 0.42f, pose, buffers, light);
            break;
        }
        return size * TOP;
    }

    /** One of the models, its foot's middle at a place. */
    private static void draw(ModelResourceLocation what, double x, double y, double z, float yaw, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.scale(size, size, size);
        pose.translate(-0.5, 0, -0.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, mc.getModelManager().getModel(what), 1, 1, 1, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        pose.popPose();
    }
}
