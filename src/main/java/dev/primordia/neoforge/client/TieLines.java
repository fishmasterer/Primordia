package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * With a Works or a Playhouse blueprint in hand: a line from where it would stand to each building that would bring it something, with how
 * much, and over every other free plot what it would earn there ({@link TownEffects#ties}). The lines stay for a few seconds once it is placed.
 */
final class TieLines {
    private TieLines() {}

    /** Ticks the lines stay, and how often the free plots are worked out again. */
    private static final int STAY = 100, AGAIN = 20;
    private static final int GOOD = 0xFFFFD040, BAD = 0xFFFF8060;
    /** How high over the ground a line runs. */
    private static final double HIGH = 5;

    /** One line: from where to where, what it says, and whether it is something bad, and whether those who live there will mind the smoke. */
    private record Line(Vec3 to, String says, boolean bad, boolean smoky) {}

    private record Shown(Vec3 from, List<Line> lines, long at) {}

    @Nullable private static Shown last;

    private record Free(Vec3 at, String says) {}

    private static List<Free> free = List.of();
    private static long worked = -AGAIN;
    @Nullable private static Object workedFor;

    /** The blueprint is pointed at a plot where it may go. */
    static void point(RenderLevelStageEvent e, Minecraft mc, BlockPos hall, List<TownBuilding.Placed> placed, List<CityPlan.Plot> stands, TownBuilding kind, int rings, int y) {
        Vec3 from = middle(hall, stands, y);
        List<Line> lines = new ArrayList<>();
        for (TownEffects.Tie t : TownEffects.ties(placed, stands, kind, rings))
            lines.add(new Line(t.by() == null ? new Vec3(hall.getX() + 0.5, y + HIGH, hall.getZ() + 0.5) : middle(hall, t.by().plots(), y), says(t.credits(), t.mood()), t.credits() <= 0 && t.mood() < 0,
                    kind == TownBuilding.WORKS && t.by() != null && t.by().kind() == TownBuilding.HOUSE));
        last = new Shown(from, lines, mc.level.getGameTime());
        draw(e, last);
        if (kind != TownBuilding.WORKS) return;
        if (lines.stream().allMatch(Line::bad)) HutStakePreview.label(e, mc, from.add(0, -1, 0), Tidepool.tr("town.link.no_house"), BAD);
        Object now = List.of(hall, placed, stands, rings);
        if (!now.equals(workedFor) || mc.level.getGameTime() - worked > AGAIN) {
            workedFor = now;
            worked = mc.level.getGameTime();
            List<Free> out = new ArrayList<>();
            for (CityPlan.Plot p : CityPlan.plots(rings)) {
                if (stands.contains(p) || placed.stream().anyMatch(b -> b.plots().contains(p))) continue;
                double money = TownEffects.ties(placed, List.of(p), kind, rings).stream().mapToDouble(TownEffects.Tie::credits).sum();
                if (money > 0) out.add(new Free(middle(hall, List.of(p), y).add(0, -HIGH + 1.5, 0), says(money, 0)));
            }
            free = out;
        }
        for (Free f : free) HutStakePreview.label(e, mc, f.at(), f.says(), GOOD);
    }

    /** Nothing new is pointed at: what was last shown stays a little. */
    static void after(RenderLevelStageEvent e) {
        if (last == null) return;
        long ago = Minecraft.getInstance().level.getGameTime() - last.at();
        if (ago < 0 || ago > STAY) last = null;
        else draw(e, last);
    }

    private static String says(double credits, int mood) {
        String money = credits == 0 ? "" : "+" + Tidepool.money(CivTuning.money(credits));
        return mood == 0 ? money : (money.isEmpty() ? "" : money + ", ") + Tidepool.tr("town.link.mood", (mood > 0 ? "+" : "") + mood);
    }

    private static Vec3 middle(BlockPos hall, List<CityPlan.Plot> plots, int y) {
        double x = 0, z = 0;
        for (CityPlan.Plot p : plots) {
            x += p.minX() + CityPlan.PLOT / 2.0;
            z += p.minZ() + CityPlan.PLOT / 2.0;
        }
        return new Vec3(hall.getX() + x / plots.size(), y + HIGH, hall.getZ() + z / plots.size());
    }

    private static void draw(RenderLevelStageEvent e, Shown s) {
        if (s.lines().isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (Line l : s.lines()) ribbon(quads, pose, s.from(), l.to(), cam, l.bad() ? BAD : GOOD);
        pose.popPose();
        buffers.endBatch(RenderType.debugQuads());
        for (Line l : s.lines()) HutStakePreview.label(e, mc, s.from().lerp(l.to(), 0.6).add(0, 0.6, 0), l.says(), l.bad() ? BAD : GOOD);
        for (Line l : s.lines()) if (l.smoky()) HutStakePreview.label(e, mc, l.to().add(0, 1.4, 0), "\u2639", BAD, 0.08f);
    }

    /** A line as wide as a rope, turned to whoever looks. */
    private static void ribbon(VertexConsumer to, PoseStack pose, Vec3 a, Vec3 b, Vec3 cam, int argb) {
        Vec3 side = b.subtract(a).cross(cam.subtract(a.lerp(b, 0.5)));
        side = side.lengthSqr() < 1e-6 ? new Vec3(0, 0.05, 0) : side.normalize().scale(0.05);
        for (Vec3 v : new Vec3[]{a.subtract(side), b.subtract(side), b.add(side), a.add(side)}) to.addVertex(pose.last(), (float) v.x, (float) v.y, (float) v.z).setColor(argb);
    }
}
