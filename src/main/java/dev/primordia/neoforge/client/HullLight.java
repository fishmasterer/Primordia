package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.neoforge.voyage.ShipEntity;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The light round a ship's hull, for shader packs: the game lights a thing by the one place where its eyes are, and a pack makes much of
 * that, so one lamp or roof there lights or darkens a whole ship. Looked up again only now and then. Render thread only.
 */
final class HullLight {
    private HullLight() {}

    /** The light at each corner of each face, by the list of faces it is for. */
    record Round(List<ShipMesh.Face> faces, int[] light) {}

    private static final class Known {
        List<ShipMesh.Face> faces;
        Vec3 at;
        float yaw;
        int when, light;
        Round round;
    }

    /** How long what was looked up is kept, in ticks. */
    private static final int KEPT = 10;
    /** How many corners are looked at to see whether the light is the same all round. */
    private static final int TRIED = 24;
    private static final Map<ShipEntity, Known> KNOWN = new WeakHashMap<>();

    /** The light round a ship, or null when it is the same everywhere. {@code pose} is as the ship is about to be drawn. */
    static Round of(ShipEntity s, List<ShipMesh.Face> faces, PoseStack pose, int light) {
        Known k = KNOWN.computeIfAbsent(s, x -> new Known());
        boolean stood = k.at != null && k.at.distanceToSqr(s.position()) < 0.01 && Math.abs(k.yaw - s.getYRot()) < 1;
        if (k.faces == faces && k.light == light && Math.abs(s.tickCount - k.when) < (stood ? KEPT * 2 : KEPT)) return k.round;
        k.faces = faces;
        k.at = s.position();
        k.yaw = s.getYRot();
        k.when = s.tickCount;
        k.light = light;
        k.round = look(s, faces, pose.last().pose(), light);
        return k.round;
    }

    private static Round look(ShipEntity s, List<ShipMesh.Face> faces, Matrix4f pose, int light) {
        if (faces.isEmpty()) return null;
        // A pose is told from the eye.
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Long2IntOpenHashMap seen = new Long2IntOpenHashMap();
        seen.defaultReturnValue(-1);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Vector3f v = new Vector3f();
        boolean same = true;
        for (int i = 0; i < TRIED && same; i++) same = at(s, faces.get((int) ((long) i * faces.size() / TRIED)), i % 4, pose, eye, light, seen, at, v) == light;
        if (same) return null;
        int[] out = new int[faces.size() * 4];
        for (int i = 0; i < faces.size(); i++) for (int k = 0; k < 4; k++) out[i * 4 + k] = at(s, faces.get(i), k, pose, eye, light, seen, at, v);
        return new Round(faces, out);
    }

    /** The light half a block out from a corner of a face, or the ship's own where that is inside a block. */
    private static int at(ShipEntity s, ShipMesh.Face f, int corner, Matrix4f pose, Vec3 eye, int light, Long2IntOpenHashMap seen, BlockPos.MutableBlockPos at, Vector3f v) {
        float[] c = f.corners()[corner], n = ShipClient.ShipRenderer.normal(f.side());
        pose.transformPosition(v.set(c[0] / 16f + n[0] / 2, c[1] / 16f + n[1] / 2, c[2] / 16f + n[2] / 2));
        at.set(v.x + eye.x, v.y + eye.y, v.z + eye.z);
        long key = at.asLong();
        int known = seen.get(key);
        if (known != -1) return known;
        int found = s.level().getBlockState(at).isSolidRender(s.level(), at) ? light : LevelRenderer.getLightColor(s.level(), at);
        seen.put(key, found);
        return found;
    }
}
