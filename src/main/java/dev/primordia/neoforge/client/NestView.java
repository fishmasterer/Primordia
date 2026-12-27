package dev.primordia.neoforge.client;

import com.mojang.math.Axis;
import dev.primordia.core.nest.NestShots;
import dev.primordia.core.tribe.CampShots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The view of a real Nest that its pages are drawn over: which side to look from, and things lying on the ground before it. */
final class NestView {
    private NestView() {}

    /** The way from the Nest to the viewer, and the view itself. */
    record Look(double[] dir, CampShots.Shot shot) {}

    /** What a view costs before it is taken for showing more: for one that is only made do with. */
    record Try(CampShots.Shot shot, double cost) {}

    /**
     * The best view of a Nest: from the player's side and as meant if that shows enough, else from further round or higher up.
     *
     * @param shots the views to try from a direction
     * @param see   the spots that should be in sight from there
     */
    static Look look(BlockPos nest, Function<double[], List<Try>> shots, Function<double[], List<Vec3>> see) {
        var p = Minecraft.getInstance().player;
        double[] first = CampShots.dir(nest.getX() + 0.5, nest.getZ() + 0.5, p.getX(), p.getZ(), p.getYRot());
        double best = Double.NEGATIVE_INFINITY;
        Look out = null;
        for (int eighths : new int[]{0, 1, -1, 2, -2, 3, -3, 4}) {
            double[] dir = CampShots.turned(first, eighths);
            List<Vec3> what = see.apply(dir);
            for (Try t : shots.apply(dir)) for (double lift : CampShots.LIFTS) {
                CampShots.Shot whole = CampShots.lifted(t.shot(), lift);
                for (CampShots.Shot s : new CampShots.Shot[]{whole, CampView.fit(whole)}) {
                    double good = CampView.shows(s, what) - CampShots.trouble(eighths, lift, 0) - t.cost() - (s == whole ? 0 : 0.1);
                    if (good <= best) continue;
                    best = good;
                    out = new Look(dir, s);
                }
            }
        }
        return out;
    }

    /** Things lying before the Nest, the same size whatever their number is. */
    static CampView.More goods(BlockPos nest, double[] dir, List<ItemStack> what) {
        Minecraft mc = Minecraft.getInstance();
        List<ItemStack> all = List.copyOf(what.subList(0, Math.min(what.size(), NestShots.GOODS)));
        List<Vec3> at = new ArrayList<>();
        for (double[] a : NestShots.goods(PlaceScreen.bottom(nest), dir, all.size())) at.add(CampView.floor(a));
        float yaw = (float) Math.toDegrees(Math.atan2(dir[0], dir[1]));
        return (pose, cam, buffers) -> {
            for (int i = 0; i < all.size(); i++) {
                Vec3 v = at.get(i);
                boolean block = all.get(i).getItem() instanceof BlockItem && mc.getItemRenderer().getModel(all.get(i), mc.level, null, 0).isGui3d();
                pose.pushPose();
                pose.translate(v.x - cam.x, v.y - cam.y + (block ? 0.12 : 0.02), v.z - cam.z);
                pose.mulPose(Axis.YP.rotationDegrees(yaw + (i * 47 % 60) - 30));
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.scale(0.42f, 0.42f, 0.42f);
                mc.getItemRenderer().renderStatic(all.get(i), ItemDisplayContext.FIXED, LevelRenderer.getLightColor(mc.level, BlockPos.containing(v.add(0, 0.3, 0))),
                        OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, i);
                pose.popPose();
            }
        };
    }
}
