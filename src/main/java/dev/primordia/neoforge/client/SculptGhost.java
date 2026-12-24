package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.voyage.Ranks;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.road.RoadBlocks;
import dev.primordia.neoforge.network.ShapeSitePayload;
import dev.primordia.neoforge.voyage.Sculpting;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The ground as the Shaper or the River line in hand would leave it, and the land the Tinter reaches, or as a Shaper's Hall's crew would leave a marked site, drawn see-through over the ground as it is: blue-green for ground
 * that rises, orange for ground that goes, blue for water, and red for a river that can't be. It goes by the same rules as
 * the server ({@link Sculpt}), but doesn't know whose land it is: what may not be touched is the server's to say.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SculptGhost {
    private SculptGhost() {}

    /** Ticks between two looks at the ground. */
    private static final int EVERY = 4;

    private record Box(AABB at, float r, float g, float b, float a) {}

    private static List<Box> boxes = List.of();
    private static long madeAt = Long.MIN_VALUE;
    private static ShipPart madeFor;
    private static BlockPos from;
    private static Level fromIn;
    private static int sea;
    private static ShapeSitePayload site;
    private static Level siteIn;
    private static List<Box> siteBoxes = List.of();
    private static long siteAt = Long.MIN_VALUE;

    /** The server's word of the river's first point. */
    public static void from(VoyagePayloads.RiverFrom msg) {
        from = msg.set() ? new BlockPos(msg.x(), 0, msg.z()) : null;
        sea = msg.sea();
        fromIn = Minecraft.getInstance().level;
        madeAt = Long.MIN_VALUE;
    }

    /** The server's word of the site this player's Shaper's Stake has marked. */
    public static void site(ShapeSitePayload msg) {
        site = msg.corners() == 0 ? null : msg;
        siteIn = Minecraft.getInstance().level;
        siteAt = Long.MIN_VALUE;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (site != null && siteIn == mc.level && mc.player.isHolding(RoadBlocks.SHAPER_STAKE.get())) {
            long now = mc.level.getGameTime();
            if (now < siteAt || now - siteAt >= EVERY) {
                siteAt = now;
                siteBoxes = marked(mc, mc.level);
            }
            draw(e, siteBoxes);
        }
        ShipEntity ship = BeltClient.working();
        ShipPart part = BeltClient.inHand();
        if (ship == null || part != ShipPart.SHAPER && part != ShipPart.RIVER_LINE && part != ShipPart.TINTER) return;
        long now = mc.level.getGameTime();
        if (part != madeFor || now < madeAt || now - madeAt >= EVERY) {
            madeFor = part;
            madeAt = now;
            int rank = Ranks.rank(ShipClient.deeds().points());
            boxes = part == ShipPart.TINTER ? cells(mc.level, ship.blockPosition(), Sculpt.radius(rank)) : part == ShipPart.SHAPER ? disc(mc.level, ship.blockPosition(), Sculpt.radius(rank)) : river(mc.level, ship.blockPosition(), rank);
        }
        draw(e, boxes);
    }

    private static void draw(RenderLevelStageEvent e, List<Box> boxes) {
        if (boxes.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer fill = buffers.getBuffer(RenderType.debugFilledBox());
        for (Box b : boxes) LevelRenderer.addChainedFilledBoxVertices(pose, fill, b.at.minX, b.at.minY, b.at.minZ, b.at.maxX, b.at.maxY, b.at.maxZ, b.r, b.g, b.b, b.a);
        buffers.endBatch(RenderType.debugFilledBox());
        pose.popPose();
    }

    /** What the next pass does to each column: a block where one comes, a thin sheet over one that goes or stays. */
    private static List<Box> disc(Level level, BlockPos under, int radius) {
        Sculpt.Ground ground = (dx, dz) -> Sculpting.ground(level, under.getX() + dx, under.getZ() + dz);
        int middle = ground.at(0, 0);
        List<Box> out = new ArrayList<>();
        for (int[] c : Sculpt.disc(radius)) {
            int y = ground.at(c[0], c[1]);
            if (y == Sculpt.NONE) continue;
            int by = Sculpt.change(BeltClient.mode(), c[0], c[1], radius, 0, middle, ground);
            BlockPos top = new BlockPos(under.getX() + c[0], y, under.getZ() + c[1]);
            if (by > 0) out.add(new Box(new AABB(top.above()).deflate(0.02), 0.35f, 0.95f, 0.85f, 0.35f));
            else if (by < 0) out.add(new Box(new AABB(top).inflate(0.01), 1f, 0.55f, 0.25f, 0.35f));
            else out.add(new Box(sheet(top), 0.9f, 0.95f, 1f, 0.18f));
        }
        return out;
    }

    /** The marked site as the crew would leave it; with one corner set, out to the block looked at. */
    private static List<Box> marked(Minecraft mc, Level level) {
        ShapeRules.Site s = site.site();
        List<Box> out = new ArrayList<>();
        Sculpt.Ground ground = (x, z) -> Sculpting.ground(level, x, z);
        if (site.corners() == 1) {
            BlockPos to = mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : new BlockPos(s.x0(), s.y(), s.z0());
            s = new ShapeRules.Site(s.x0(), s.z0(), to.getX(), to.getZ(), s.y());
            if (s.tooBig()) {
                mark(ground, new BlockPos(s.x0(), 0, s.z0()), 0, out, 1f, 0.3f, 0.25f);
                mark(ground, to, 0, out, 1f, 0.3f, 0.25f);
                return out;
            }
        }
        int[] targets = ShapeRules.targets(ShapeRules.Choice.of(site.choice()), s, ground);
        for (int i = 0; i < targets.length; i++) {
            int x = s.x(i), z = s.z(i), y = ground.at(x, z), to = targets[i];
            if (y == Sculpt.NONE) continue;
            if (to > y) out.add(new Box(new AABB(x, y + 1, z, x + 1, to + 1, z + 1).deflate(0.02), 0.35f, 0.95f, 0.85f, 0.35f));
            else if (to < y) out.add(new Box(new AABB(x, to + 1, z, x + 1, y + 1, z + 1).inflate(0.01), 1f, 0.55f, 0.25f, 0.35f));
            else out.add(new Box(sheet(new BlockPos(x, y, z)), 0.9f, 0.95f, 1f, 0.18f));
        }
        return out;
    }

    /** The land the Tinter reaches, in the squares it paints. */
    private static List<Box> cells(Level level, BlockPos under, int radius) {
        List<Box> out = new ArrayList<>();
        int size = dev.primordia.neoforge.voyage.Tinting.CELL;
        for (int[] c : Sculpt.cells(under.getX(), under.getZ(), radius, size))
            for (int x = c[0]; x < c[0] + size; x++) for (int z = c[1]; z < c[1] + size; z++) {
                int y = Sculpting.ground(level, x, z);
                if (y != Sculpt.NONE) out.add(new Box(sheet(new BlockPos(x, y, z)), 1f, 0.6f, 0.95f, 0.3f));
            }
        return out;
    }

    /** The channel to the spot under the ship, or a mark there while there is no first point yet. */
    private static List<Box> river(Level level, BlockPos under, int rank) {
        int half = Sculpt.riverHalf(rank);
        List<Box> out = new ArrayList<>();
        Sculpt.Ground ground = (x, z) -> Sculpting.ground(level, x, z);
        if (from != null && fromIn == level) {
            Sculpt.River r = Sculpt.river(from.getX(), from.getZ(), under.getX(), under.getZ(), half, sea, ground);
            for (Sculpt.Cut c : r.cuts()) out.add(new Box(new AABB(c.x(), c.water(), c.z(), c.x() + 1, c.water() + 1.02, c.z() + 1).inflate(0.01), 0.3f, 0.6f, 1f, 0.4f));
            if (r.no().isEmpty()) return out;
            mark(ground, from, half, out, 1f, 0.3f, 0.25f);
            mark(ground, under, half, out, 1f, 0.3f, 0.25f);
            return out;
        }
        mark(ground, under, half, out, 0.3f, 0.6f, 1f);
        return out;
    }

    private static void mark(Sculpt.Ground ground, BlockPos at, int half, List<Box> out, float r, float g, float b) {
        for (int[] c : Sculpt.disc(half)) {
            int y = ground.at(at.getX() + c[0], at.getZ() + c[1]);
            if (y != Sculpt.NONE) out.add(new Box(sheet(new BlockPos(at.getX() + c[0], y, at.getZ() + c[1])), r, g, b, 0.45f));
        }
    }

    private static AABB sheet(BlockPos top) {
        return new AABB(top.getX(), top.getY() + 1.01, top.getZ(), top.getX() + 1, top.getY() + 1.05, top.getZ() + 1);
    }
}
