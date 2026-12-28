package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import org.joml.Vector3f;

/**
 * What someone sees round them from their seat in first person. The module they sit in is left out of the ship and this is
 * drawn in its place: a frame with open glass, and at the helm and the engine station a dash with live screens. The rest of
 * the ship is drawn as ever, so its wings and nose are out there. One room does for every maker's cockpit and every body.
 */
final class ShipCockpit {
    private ShipCockpit() {}

    /** A cell is this many blocks across and along, and this is its middle. */
    private static final float CELL = (float) ShipLayout.ACROSS, MID = CELL / 2;

    private static final ResourceLocation WALL = texture("ship_console_side"), SIDE = texture("ship_dash_side"), TOP = texture("ship_dash_top");

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/block/" + name + ".png");
    }

    private static ShipLayout of;
    private static ShipLayout.Placed without;
    private static ShipMesh.Model rest;

    /** Where a viewer's eyes are on the ship. */
    static double[] eye(ShipEntity s, Entity viewer) {
        return ShipMesh.eye(s.design(), s.seatOf(viewer));
    }

    private static boolean station(ShipLayout.Placed p) {
        return p.variant().map(v -> v.kind() == ModuleKind.STATION).orElse(false);
    }

    /** What {@link #draw} drew of this ship last, straight after it. */
    static ShipMesh.Model drawn(ShipEntity s) {
        return s.design() == of && rest != null ? rest : s.laid();
    }

    /** Draws the ship round its viewer. The pose is the ship's. */
    static void draw(ShipEntity s, Entity viewer, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint) {
        ShipLayout.Placed room = ShipMesh.room(s.design(), Math.min(s.seatOf(viewer), s.model().seats().length - 1)).orElse(null);
        if (room == null) {
            ShipClient.ShipRenderer.draw(s.laid(), s.design(), pose, buffers, light, overlay, paint, s.gear(partial), s.ramp(partial));
            return;
        }
        if (s.design() != of || !room.equals(without)) {
            rest = ShipMesh.without(s.design(), room);
            of = s.design();
            without = room;
        }
        ShipClient.ShipRenderer.draw(rest, s.design(), pose, buffers, light, overlay, paint, s.gear(partial), s.ramp(partial));
        double[] c = ShipMesh.corner(s.design(), room);
        pose.pushPose();
        pose.translate(c[0], c[1], c[2]);
        // There are lamps under the dash: it is never quite dark in there.
        int lit = LightTexture.pack(Math.max(7, LightTexture.block(light)), LightTexture.sky(light));
        frame(room, pose, buffers, lit);
        if (ShipMesh.dash(room)) screens(s, partial, pose, buffers, lit, station(room));
        pose.popPose();
    }

    private static void frame(ShipLayout.Placed room, PoseStack pose, MultiBufferSource buffers, int light) {
        VertexConsumer wall = buffers.getBuffer(RenderType.entityCutoutNoCull(WALL));
        // The floor of all of the module, for none of it is drawn; the glass is round the cell the seats are in.
        ShipLayout.Placed heart = room.heart();
        for (ShipLayout.Cell c : room.cells()) if (c.y() == heart.y()) {
            float x = (c.x() - heart.x()) * CELL + MID, z = (c.z() - heart.z()) * CELL;
            beam(wall, pose, light, x, 0.06f, z, x, 0.06f, z + CELL, MID, 0.06f);
        }
        float front = CELL * 0.75f, back = 0.08f; // the brow is in sight from the seat, so that there is a cockpit round the picture
        for (int side = -1; side <= 1; side += 2) {
            float x = MID + side * (MID - 0.1f), in = MID + side * MID * 0.62f;
            beam(wall, pose, light, x, 0.5f, 0.05f, x, 0.5f, CELL - 0.05f, 0.1f, 0.42f); // the sill
            beam(wall, pose, light, x, 0.92f, CELL - 0.12f, in, 1.88f, front, 0.06f, 0.06f); // the pillar, leaning back
            beam(wall, pose, light, in, 1.88f, front + 0.04f, in, 1.88f, 0.05f, 0.06f, 0.06f); // along the roof
            beam(wall, pose, light, in, 1.88f, back, x, 0.9f, back, 0.06f, 0.06f); // down behind
        }
        float half = MID * 0.62f + 0.04f;
        beam(wall, pose, light, MID - half, 1.88f, front, MID + half, 1.88f, front, 0.06f, 0.06f);
        beam(wall, pose, light, MID - half, 1.88f, back, MID + half, 1.88f, back, 0.06f, 0.06f);
        beam(wall, pose, light, MID, 0.55f, MID - 0.63f, MID, 1.5f, MID - 0.75f, 0.34f, 0.07f); // the back of the seat
    }

    private static void screens(ShipEntity s, float partial, PoseStack pose, MultiBufferSource buffers, int light, boolean station) {
        VertexConsumer side = buffers.getBuffer(RenderType.entityCutoutNoCull(SIDE));
        // From sill to sill, with the two screens in the middle before the pilot.
        float along = (float) ShipMesh.dashAlong(), half = MID - 0.2f;
        beam(side, pose, light, MID - half, 0.42f, along + 0.26f, MID + half, 0.42f, along + 0.26f, 0.36f, 0.26f);
        VertexConsumer top = buffers.getBuffer(RenderType.entityCutoutNoCull(TOP));
        // The face of the dash, sloped up and away from the pilot.
        pose.pushPose();
        pose.translate(MID, 0.78f, along);
        pose.mulPose(Axis.XP.rotationDegrees(-32));
        for (float[] x : new float[][]{{-half, -0.8f}, {-0.8f, 0.8f}, {0.8f, half}})
            quad(top, pose, light, new float[][]{{x[0], 0, 0}, {x[1], 0, 0}, {x[1], 0, 0.56f}, {x[0], 0, 0.56f}}, 0, 1, 0, x[1] - x[0], 0.56f);
        VoyagePayloads.Ride r = ride(s, partial);
        RideRules.Place at = new RideRules.Place(r.x(), r.y(), r.z(), r.yaw());
        double speed = s.position().subtract(s.xo, s.yo, s.zo).length() * 20;
        for (int i = 0; i < 2; i++) {
            pose.pushPose();
            // Seen from behind the dash the ship's right is at the low x.
            pose.translate(i == 0 ? 0.74f : -0.06f, 0.004f, 0.5f);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            pose.scale(1 / 176f, -1 / 176f, 1 / 176f);
            PanelRenderer.dash(Minecraft.getInstance().font, i == 1 ? 2 : station ? 1 : 0, r, at, speed, s.thrust(), pose, buffers);
            pose.popPose();
        }
        pose.popPose();
    }

    /** The ship's own state, as the panels inside it are told it. */
    private static VoyagePayloads.Ride ride(ShipEntity s, float partial) {
        boolean deep = Deep.is(s.level());
        var at = s.getPosition(partial);
        int flags = (deep ? VoyagePayloads.Ride.SPACE : 0) | (s.onGround() ? VoyagePayloads.Ride.GROUND : 0) | (s.docked() != 0 ? VoyagePayloads.Ride.DOCKED : 0)
                | (s.getControllingPassenger() != null ? VoyagePayloads.Ride.PILOT : 0);
        return new VoyagePayloads.Ride(s.level().dimension().location(), at.x, at.y, at.z, Mth.rotLerp(partial, s.yRotO, s.getYRot()), (float) s.fullSpeed(deep), flags,
                0, 0, 0, s.getHealth() / s.getMaxHealth(), Math.min(1, s.energyShown() / 100f / Math.max(1, s.stats().tank())), "", 0, 0, 0, BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0, 0);
    }

    // ---- shapes -----------------------------------------------------------------------------------------------

    /** A bar from one point to another, this far from its middle to its sides: across the ship or up, and the other way. */
    private static void beam(VertexConsumer vc, PoseStack pose, int light, float x0, float y0, float z0, float x1, float y1, float z1, float wide, float high) {
        Vector3f a = new Vector3f(x0, y0, z0), b = new Vector3f(x1, y1, z1), along = new Vector3f(b).sub(a);
        float len = along.length();
        along.normalize();
        Vector3f across = Math.abs(along.x) > 0.9f ? new Vector3f(0, 0, 1) : new Vector3f(1, 0, 0);
        Vector3f up = new Vector3f(along).cross(across).normalize();
        across = new Vector3f(up).cross(along).normalize();
        Vector3f w = new Vector3f(across).mul(wide), h = new Vector3f(up).mul(high);
        Vector3f[] n = {across, up, new Vector3f(across).negate(), new Vector3f(up).negate()};
        Vector3f[][] edge = {{new Vector3f(w).add(h), new Vector3f(w).sub(h)}, {new Vector3f(h).sub(w), new Vector3f(h).add(w)},
                {new Vector3f(w).negate().sub(h), new Vector3f(w).negate().add(h)}, {new Vector3f(h).negate().add(w), new Vector3f(h).negate().sub(w)}};
        for (int i = 0; i < 4; i++) {
            Vector3f p = edge[i][0], q = edge[i][1];
            quad(vc, pose, light, new float[][]{at(a, p), at(b, p), at(b, q), at(a, q)}, n[i].x, n[i].y, n[i].z, len, (i % 2 == 0 ? high : wide) * 2);
        }
        for (int end = 0; end < 2; end++) {
            Vector3f o = end == 0 ? a : b;
            quad(vc, pose, light, new float[][]{at(o, edge[0][0]), at(o, edge[0][1]), at(o, edge[2][0]), at(o, edge[2][1])}, along.x * (end * 2 - 1), along.y * (end * 2 - 1), along.z * (end * 2 - 1), high * 2, wide * 2);
        }
    }

    private static float[] at(Vector3f a, Vector3f d) {
        return new float[]{a.x + d.x, a.y + d.y, a.z + d.z};
    }

    /** One face, its texture a block to a block. */
    private static void quad(VertexConsumer vc, PoseStack pose, int light, float[][] c, float nx, float ny, float nz, float u, float v) {
        var last = pose.last();
        float[][] uv = {{0, 0}, {u, 0}, {u, v}, {0, v}};
        for (int k = 0; k < 4; k++) vc.addVertex(last, c[k][0], c[k][1], c[k][2]).setColor(0xFFFFFFFF).setUv(Math.min(1, uv[k][0]), Math.min(1, uv[k][1]))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(last, nx, ny, nz);
    }
}
