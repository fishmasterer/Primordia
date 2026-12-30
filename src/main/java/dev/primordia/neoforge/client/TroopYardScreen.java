package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the screens share where troops stand on open ground ({@link MusterYard}): the Party screen and Recruits. Facts are at the top on both sides. */
abstract class TroopYardScreen extends PlaceScreen {
    /** Under this width the lines about who is chosen are above the row of words, as the buttons need the bottom for themselves. */
    static final int NARROW = 560;
    /** The line height at the top. */
    static final int LINE = 13;

    /** The yard they stand in. */
    @Nullable MusterYard.Yard yard;
    /** The floor at each place already looked for. */
    final Map<Long, Vec3> floors = new HashMap<>();

    TroopYardScreen(Component title) { super(title); }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    /** The scale somebody is drawn at outside of a picture. */
    static float whole(CreatureEntity c) {
        TroopLooks.Look look = TroopLooks.of(c);
        return c.getScale() * c.getAgeScale() * (look == null ? 1 : (float) look.body().size());
    }

    /** How large somebody is as they are drawn here. */
    static double tall(CreatureEntity c) { return size(c) * whole(c) / Math.max(0.1f, c.getScale()); }

    Vec3 floor(double[] at) {
        return floors.computeIfAbsent(Math.round(at[0] * 20) * 31_000_003L ^ Math.round(at[2] * 20), z -> CampView.free(at, yard.dir()));
    }

    boolean narrow() { return w < NARROW; }

    /** Where the two lines about who is chosen are. */
    double textY() { return narrow() ? wordsY() - 30 : factsY(); }

    @Override
    double low() { return Math.min(super.low(), textY()); }

    @Override
    double shadeY() { return Math.min(super.shadeY(), textY() - 18); }

    /** What a crate holds, on top of it. */
    void good(PoseStack pose, MultiBufferSource buffers, int light, ItemStack what, double x, double y) {
        boolean block = what.getItem() instanceof BlockItem && minecraft.getItemRenderer().getModel(what, minecraft.level, null, 0).isGui3d();
        pose.pushPose();
        pose.translate(x, y + (block ? 0.2 : 0.14), 0);
        if (block) pose.scale(0.8f, 0.8f, 0.8f);
        else { // it leans back a little, with its front to the viewer
            pose.mulPose(Axis.XP.rotationDegrees(-35));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.scale(0.55f, 0.55f, 0.55f);
        }
        minecraft.getItemRenderer().renderStatic(what, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, minecraft.level, 0);
        pose.popPose();
    }

    static FinePress tip(FinePress b, String key, Object... args) { return tip(b, Component.literal(Tidepool.tr(key, args))); }

    /** Names in the yard keep off the lines at the top. */
    @Override
    boolean words(double x, double y, double wide) { return corners(x, y, wide); }

    /** A name over whoever has this id, over the middle of them if they are several. */
    void tag(String id, String line, String under, int colour) {
        List<Standing> all = standing.stream().filter(s -> s.id().equals(id)).toList();
        if (all.isEmpty()) return;
        Vec3 sum = Vec3.ZERO;
        double top = 0;
        for (Standing s : all) {
            sum = sum.add(s.feet());
            top = Math.max(top, s.feet().y + s.tall());
        }
        Vec3 at = sum.scale(1.0 / all.size());
        // Over the heads of its last row, not on them: seen from above, that one is higher up in the picture.
        double middle = 1 / CampView.perBlock(at), last = all.stream().mapToDouble(s -> 1 / CampView.perBlock(s.feet())).max().orElse(middle), deep = last - middle;
        tag(new Vec3(at.x, top + 0.3 + (deep > 0 && deep < 9 ? 0.6 * deep : 0), at.z), line, WHITE, under, colour, chosen().equals(id), id);
    }
}
