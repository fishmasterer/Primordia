package dev.primordia.neoforge.client;

import dev.primordia.core.sight.WallSight;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ground.ShaderPack;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Which creatures of the world are wholly behind walls or hills from the camera, so that their bodies need not be posed and drawn
 * ({@link WallSight}; town at 35 frames a second, Dec 2026). Their names and what is over their heads are drawn as ever.
 *
 * <p>It leaves alone whatever could be missed: a body near the camera or far from it, one in the air, a very large one, one that glows
 * through walls or lights the ground about it, and every body while a shader pack draws the sun's shadows. A body is hidden only after it
 * was found behind walls twice, some ticks apart, and is asked about again in every frame in which it or the camera moved, so it is
 * there in the frame its first corner could be seen.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class BodySight {
    private BodySight() {}

    /** Nearer than this a body is always drawn: it is seldom hidden, and would be missed at once. */
    static final double NEAR = 8;
    /** Further than this too: there bodies cost little, and the lines to them are long. */
    static final double FAR = 64;
    /** A box wider or higher than this has its points too far apart to trust. */
    static final double LARGEST = 4.5;
    /** Blocks that lines may be walked through in one frame, about a quarter of a millisecond. What is over is asked in a later frame. */
    static final int STEPS = 6000;

    private static final class Seen {
        final WallSight.Memory memory = new WallSight.Memory();
        boolean hidden;
        int behind;
        long asked = Long.MIN_VALUE;
        double cx, cy, cz, ex, ey, ez;
    }

    private static final Map<Entity, Seen> SEEN = new WeakHashMap<>();
    private static final WallSight.Spend SPEND = new WallSight.Spend(STEPS);
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) SPEND.steps = STEPS;
    }

    /** Whether this creature's body is behind walls now and can be left out. */
    static boolean hides(CreatureEntity e, Vec3 cam, MultiBufferSource buffers) {
        Minecraft mc = Minecraft.getInstance();
        if (buffers != mc.renderBuffers().bufferSource() || e.level() != mc.level || e.noCulling) return false;
        if (!e.onGround() && !e.isInWater() && !e.isPassenger()) return false;
        double d = e.distanceToSqr(cam);
        if (d < NEAR * NEAR || d > FAR * FAR) return false;
        if (mc.shouldEntityAppearGlowing(e) || !PrimordiaConfig.get(PrimordiaClientConfig.HIDE_BEHIND_WALLS) || ShaderPack.on()) return false;
        AABB box = e.getBoundingBoxForCulling();
        // The body reaches out of its box (a tail, a wing, what it carries), goes on a little between two ticks, and its shadow lies beside it.
        double side = Math.max(0.75, 0.5 * box.getYsize());
        double x0 = box.minX - side, x1 = box.maxX + side, z0 = box.minZ - side, z1 = box.maxZ + side, y0 = box.minY + 0.1, y1 = box.maxY + 0.5;
        if (x1 - x0 > LARGEST || y1 - y0 > LARGEST || z1 - z0 > LARGEST) return false;
        Seen s = SEEN.computeIfAbsent(e, k -> new Seen());
        Level level = e.level();
        long now = level.getGameTime();
        boolean moved = Math.abs(cam.x - s.cx) + Math.abs(cam.y - s.cy) + Math.abs(cam.z - s.cz) > 0.02
                || Math.abs(e.getX() - s.ex) + Math.abs(e.getY() - s.ey) + Math.abs(e.getZ() - s.ez) > 0.02;
        long since = now - s.asked;
        if (since >= 0) { // (the clock can be set back)
            if (s.hidden && !moved && since < 2) return true;
            if (!s.hidden && since < 3 + (e.getId() & 1)) return false;
        }
        boolean behind = WallSight.hidden((x, y, z) -> {
            var state = level.getBlockState(AT.set(x, y, z));
            return state.canOcclude() && state.isSolidRender(level, AT);
        }, cam.x, cam.y, cam.z, x0, y0, z0, x1, y1, z1, s.memory, SPEND);
        s.asked = now;
        s.cx = cam.x;
        s.cy = cam.y;
        s.cz = cam.z;
        s.ex = e.getX();
        s.ey = e.getY();
        s.ez = e.getZ();
        if (!behind) {
            s.hidden = false;
            s.behind = 0;
        } else if (!s.hidden && ++s.behind >= 2) s.hidden = true;
        return s.hidden;
    }
}
