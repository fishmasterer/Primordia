package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.wild.FarHerds;
import dev.primordia.neoforge.client.CreatureMeshes;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.network.FarHerdsPayload;
import dev.primordia.neoforge.species.ClientGenomes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws the herds far off ({@link FarHerds}) from the poses that far bodies share ({@link MeshLod}). Each pose of a design is put on the
 * graphics card once, so that a figure costs one draw and nothing is built again.
 */
public final class FarHerdsClient {
    private FarHerdsClient() {}

    private static List<FarHerdsPayload.Herd> herds = List.of();

    /** One design's poses on the graphics card, for as long as its picture stays the same one, and how tall it stands. */
    private record Figure(CreatureLooks.Entry look, VertexBuffer[] poses, double tall) {
        void close() { for (VertexBuffer b : poses) if (b != null) b.close(); }
    }

    private static final Map<Long, Figure> FIGURES = new HashMap<>();
    private static int drawn;
    /** The ground under them, by column, looked up again every so often: it is wanted every frame. */
    private static final it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap GROUND = new it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap();
    private static final int GROUND_LASTS = 40;
    private static long grounded;

    public static void accept(FarHerdsPayload msg) {
        herds = msg.herds();
        FIGURES.entrySet().removeIf(f -> {
            boolean gone = herds.stream().noneMatch(h -> h.key() == f.getKey());
            if (gone) f.getValue().close();
            return gone;
        });
    }

    static void clear() {
        herds = List.of();
        GROUND.clear();
        FIGURES.values().forEach(Figure::close);
        FIGURES.clear();
    }

    /** How many figures the last frame had. */
    public static int drawn() { return drawn; }

    static void draw(ClientLevel level, Vec3 cam, Frustum sees, Matrix4f view, Matrix4f projection, float partial) {
        drawn = 0;
        if (herds.isEmpty() || !Air.home(level)) return;
        long now = level.getGameTime();
        double time = now + partial;
        if (now < grounded || now - grounded > GROUND_LASTS) {
            GROUND.clear();
            grounded = now;
        }
        float fogFrom = RenderSystem.getShaderFogStart(), fogTo = RenderSystem.getShaderFogEnd();
        for (FarHerdsPayload.Herd h : herds) {
            FarHerds.Spot s = h.spot();
            if (Math.hypot(s.x() - cam.x, s.z() - cam.z) < FarHerds.NEAREST - 30) continue;
            Genome g = ClientGenomes.get(h.key());
            if (g == null) continue;
            var species = CreatureMeshes.get(h.key(), g, ClientGenomes.rig(h.key(), g));
            var look = species.look();
            if (look.look() == null) continue;
            Figure f = FIGURES.get(h.key());
            if (f == null || f.look != look) {
                if (f != null) f.close();
                FIGURES.put(h.key(), f = new Figure(look, new VertexBuffer[MeshLod.WALK_FRAMES + 1], tall(species.pose(MeshLod.WALK_FRAMES).boxes())));
            }
            RenderType type = RenderType.entityCutoutNoCull(look.atlas());
            boolean ready = false;
            for (int i = 0; i < s.count() && drawn < FarHerds.FIGURES; i++) {
                FarHerds.Place at = FarHerds.place(s, i, time);
                double size = FarHerds.size(Math.hypot(at.x() - cam.x, at.z() - cam.z));
                int bx = Mth.floor(at.x()), bz = Mth.floor(at.z());
                if (size < 0.05 || Math.hypot(at.x() - cam.x, at.z() - cam.z) >= fogTo || !level.hasChunk(bx >> 4, bz >> 4)) continue;
                double y = GROUND.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(bx, bz), k -> ground(level, bx, bz, s.slot() == FarHerds.SHOAL));
                double top = y; // of the land or the water
                if (s.slot() == FarHerds.SHOAL) y += FarHerds.overWater(s, i, time, f.tall) * size;
                if (Double.isNaN(y) || !sees.isVisible(new AABB(at.x() - 2, y, at.z() - 2, at.x() + 2, y + 4, at.z() + 2))
                        || !Minecraft.getInstance().levelRenderer.isSectionCompiled(BlockPos.containing(at.x(), top - 1, at.z()))) continue; // no figure over land that isn't drawn yet
                if (!ready) {
                    type.setupRenderState();
                    ready = true;
                }
                int frame = at.step() < 0 ? MeshLod.WALK_FRAMES : (int) (at.step() * MeshLod.WALK_FRAMES) % MeshLod.WALK_FRAMES;
                if (f.poses[frame] == null) f.poses[frame] = build(species.pose(frame).boxes(), look);
                if (f.poses[frame] == null) continue;
                Matrix4f m = new Matrix4f(view).translate((float) (at.x() - cam.x), (float) (y - cam.y), (float) (at.z() - cam.z))
                        .rotateY((float) Math.toRadians(-at.yaw())).scale((float) -size, (float) size, (float) size);
                // The shader takes the haze from where a corner lies in its own buffer, which here is the figure's: so the haze comes nearer
                // by as far as the figure is off, or it would stand out whole before a hill that can't be seen.
                double off = Math.hypot(at.x() - cam.x, at.z() - cam.z);
                RenderSystem.setShaderFogStart((float) (fogFrom - off));
                RenderSystem.setShaderFogEnd((float) (fogTo - off));
                f.poses[frame].bind();
                f.poses[frame].drawWithShader(m, projection, RenderSystem.getShader());
                drawn++;
            }
            if (ready) {
                VertexBuffer.unbind();
                type.clearRenderState();
                RenderSystem.setShaderFogStart(fogFrom);
                RenderSystem.setShaderFogEnd(fogTo);
            }
        }
    }

    /** The top of the ground in a column, below any leaves, or NaN: water. For a shoal the top of the water, or NaN: land. */
    private static double ground(ClientLevel level, int x, int z, boolean sea) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        for (int k = 0; k < 24; k++, at.move(0, -1, 0)) {
            var s = level.getBlockState(at);
            if (!s.getFluidState().isEmpty()) return sea ? at.getY() + 0.9 : Double.NaN;
            if (sea && !s.isAir()) return Double.NaN;
            if (s.isCollisionShapeFullBlock(level, at) && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS)) return at.getY() + 1;
        }
        return Double.NaN;
    }

    /** How high a body's highest corner is. */
    private static double tall(List<OrientedBox> boxes) {
        double y = 0;
        for (OrientedBox box : boxes) for (int k = 0; k < 8; k++) y = Math.max(y, box.corner(k).y());
        return y;
    }

    private static VertexBuffer build(List<OrientedBox> boxes, CreatureLooks.Entry look) {
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 16)) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            var pose = new PoseStack().last();
            for (OrientedBox box : boxes)
                if (box.skin() != null) CreatureRenderer.drawSkinned(b, pose, box, look.width(), look.height(), LightTexture.pack(0, 15), OverlayTexture.NO_OVERLAY);
            MeshData mesh = b.build();
            if (mesh == null) return null;
            VertexBuffer out = new VertexBuffer(VertexBuffer.Usage.STATIC);
            out.bind();
            out.upload(mesh);
            VertexBuffer.unbind();
            return out;
        }
    }
}
