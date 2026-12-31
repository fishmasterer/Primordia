package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import dev.primordia.neoforge.client.ground.PackPicture;
import dev.primordia.neoforge.client.ground.PackSky;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.RideRules;
import dev.primordia.core.voyage.ship.RideTrack;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The land below ({@link FarLand}) and the ships near the one the player is inside, drawn behind the rooms at their real
 * places. {@link RideSky} draws it after its sky.
 */
public final class RideOutside {
    private RideOutside() {}

    private record Hull(ShipLayout design, int paint) {}

    /** A ship outside, on its way from where it was last seen to where it is. */
    private record Other(RideTrack track, boolean down) {}

    private static final Map<Integer, Hull> hulls = new HashMap<>();
    private static Map<Integer, Other> others = Map.of();
    private static int own, docked, age;
    /** What the server was told last: whether the player wants to see out. */
    private static boolean asked;

    // ---- what the server says ---------------------------------------------------------------------------------

    public static void land(VoyagePayloads.LandSeen msg) {
        FarLand.told(msg);
    }

    public static void hull(VoyagePayloads.HullSeen msg) {
        ShipLayout.decode(msg.design()).ifPresent(l -> hulls.put(msg.id(), new Hull(l, msg.paint())));
    }

    public static void ships(VoyagePayloads.ShipsSeen msg) {
        Map<Integer, Other> next = new HashMap<>();
        for (VoyagePayloads.ShipSeen s : msg.ships()) {
            RideRules.Place to = new RideRules.Place(s.x(), s.y(), s.z(), s.yaw());
            Other was = others.get(s.id());
            RideTrack track = was == null ? new RideTrack(to) : was.track;
            if (was != null) track.tell(to);
            next.put(s.id(), new Other(track, s.down()));
        }
        others = next;
        own = msg.own();
        docked = msg.docked();
        age = 0;
    }

    /** The colour of the land at a place, or -1 where none is known. */
    static int groundAt(double x, double z) {
        return FarLand.colourAt(x, z);
    }

    /** Where the ships near this one are. */
    static java.util.List<RideRules.Place> near() {
        return others.values().stream().map(o -> o.track.told()).toList();
    }

    /** Each tick inside. */
    static void tick() {
        boolean want = PrimordiaConfig.get(PrimordiaClientConfig.SHIP_OUTLOOK);
        VoyagePayloads.Ride r = RideClient.now();
        if (want != asked && r != null) {
            asked = want;
            PacketDistributor.sendToServer(new VoyagePayloads.SeeOut(want));
            if (!want) bare();
        }
        if (++age > RideRules.STALE) others = Map.of();
        others.values().forEach(o -> o.track.tick());
        if (r != null && age % 20 == 0) FarLand.keepNear(r.x(), r.z());
    }

    /** The player is no longer inside. */
    static void forget() {
        if (!asked && FarLand.over() == null) return;
        asked = false;
        bare();
    }

    private static void bare() {
        FarLand.clear();
        hulls.clear();
        others = Map.of();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /**
     * Draws it all behind the rooms, before anything of theirs is drawn.
     *
     * @param view turns the world outside the camera's way
     */
    static void draw(ClientLevel level, Matrix4f view, Matrix4f projection, RideRules.Place at, float partial, boolean deep) {
        boolean ground = !deep && RideClient.now() != null && RideClient.now().dim().equals(FarLand.over());
        if (!ground && others.isEmpty() && hulls.get(own) == null) return;
        Vec3 eye = eye(at);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(reaching(projection), VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Land.HAZE);
        RenderSystem.setShaderFogEnd(Land.END);
        if (ground) FarLand.draw(level, view, RenderSystem.getProjectionMatrix(), eye, partial, null);
        if (!others.isEmpty() || hulls.get(own) != null) ships(view, eye, at, partial, deep ? LightTexture.FULL_BRIGHT : LightTexture.pack(0, 15));
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.restoreProjectionMatrix();
        if (PackSky.painting()) PackPicture.firm();
        // The rooms are nearer than all of it.
        RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /** Where in the world outside the player looks out from: their place in the rooms, on the ship that flies. */
    private static Vec3 eye(RideRules.Place at) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        int plot = Rooms.plotAt(Mth.floor(cam.x), Mth.floor(cam.z));
        Hull mine = hulls.get(own);
        double[] on = {0, 2, 0};
        if (mine != null && plot > 0 && !mine.design.modules().isEmpty()) {
            Rooms.Corner c = Rooms.corner(plot);
            ShipLayout.Placed p = mine.design.modules().get(0);
            on = Land.Frame.of(p, ShipMesh.middle(mine.design, p)).at(cam.x - c.x(), cam.y - c.y(), cam.z - c.z());
        }
        return on(at, on);
    }

    /** A place on a ship, in blocks from its foot, as one in the world. */
    private static Vec3 on(RideRules.Place ship, double[] at) {
        return new Vec3(at[0], at[1], at[2]).yRot(-ship.yaw() * Mth.DEG_TO_RAD).add(ship.x(), ship.y(), ship.z());
    }

    /** The same view, from a hand's breadth to past the haze. */
    static Matrix4f reaching(Matrix4f projection) {
        float near = 0.2f, far = Land.END * 2, a = (far + near) / (far - near), b = -2 * far * near / (far - near);
        Matrix4f m = new Matrix4f(projection);
        return m.m02(-a * -m.m03()).m12(-a * -m.m13()).m22(-a * -m.m23()).m32(-a * -m.m33() + b);
    }

    /** The ship round the player without the room they look out of, and what that was worked out from. */
    @Nullable private static ShipMesh.Model rest;
    @Nullable private static ShipLayout restOf;
    @Nullable private static ShipLayout.Placed restRoom;

    /** Their own ship, painted as it is, as far as it can be seen from the window: wings, engines and whatever else sticks out. */
    private static void ownHull(Vec3 eye, RideRules.Place at, PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        Hull mine = hulls.get(own);
        if (mine == null || mine.design.modules().isEmpty()) return;
        Vec3 on = eye.subtract(at.x(), at.y(), at.z()).yRot(at.yaw() * Mth.DEG_TO_RAD);
        ShipLayout.Placed room = null;
        double near = 1e9;
        for (ShipLayout.Placed p : mine.design.modules()) {
            double[] m = ShipMesh.middle(mine.design, p);
            double d = on.distanceToSqr(m[0], m[1], m[2]);
            if (d < near) {
                near = d;
                room = p;
            }
        }
        if (rest == null || restOf != mine.design || !room.equals(restRoom)) {
            List<ShipLayout.Placed> all = ShipMesh.oneRoom(mine.design, room);
            ShipMesh.Model m = ShipMesh.without(mine.design, all);
            List<ShipMesh.Face> faces = new ArrayList<>(m.faces());
            faces.addAll(ShipMesh.windows(mine.design, all));
            rest = new ShipMesh.Model(faces, m.tools(), m.frame(), m.seats(), m.origin(), m.jets(), m.ramps());
            restOf = mine.design;
            restRoom = room;
        }
        boolean down = RideClient.now() != null && RideClient.now().is(dev.primordia.neoforge.voyage.VoyagePayloads.Ride.GROUND);
        pose.pushPose();
        // The view tips as the ship leans, for the land and the sky. The hull is part of the rooms, which don't tip: it
        // takes RideSky.turned back, or its window frames would swing away from the rooms' walls in every turn and climb.
        RideRules.Lean lean = RideClient.lean();
        pose.mulPose(Axis.YP.rotationDegrees(-at.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees((float) -lean.nose()));
        pose.mulPose(Axis.ZP.rotationDegrees((float) lean.bank()));
        pose.translate(-on.x, -on.y, -on.z);
        ShipClient.ShipRenderer.draw(rest, mine.design, pose, buffers, light, OverlayTexture.NO_OVERLAY, mine.paint, down ? 0 : 1, down ? 0 : 1);
        pose.popPose();
    }

    private static void ships(Matrix4f view, Vec3 eye, RideRules.Place at, float partial, int light) {
        // The view goes where the game has it when it draws ships, so that their light comes from the same side.
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.mul(view);
        RenderSystem.applyModelViewMatrix();
        Lighting.setupLevel();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        ownHull(eye, at, pose, buffers, light);
        for (Map.Entry<Integer, Other> e : others.entrySet()) {
            Hull h = hulls.get(e.getKey());
            if (h == null) continue;
            Other o = e.getValue();
            RideRules.Place p = o.track.place(partial), a = o.track.was(), b = o.track.is();
            double along = Math.hypot(b.x() - a.x(), b.z() - a.z()) * RideRules.EVERY, up = (b.y() - a.y()) * RideRules.EVERY;
            float nose = (float) Math.toDegrees(Math.atan2(up, Math.max(0.2, along))) * 0.5f, middle = (float) ShipMesh.model(h.design).frame().high() / 2;
            pose.pushPose();
            pose.translate(p.x() - eye.x, p.y() - eye.y, p.z() - eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(-p.yaw()));
            pose.translate(0, middle, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-nose));
            pose.translate(0, -middle, 0);
            ShipClient.ShipRenderer.draw(h.design, pose, buffers, light, OverlayTexture.NO_OVERLAY, h.paint, o.down ? 0 : 1, o.down ? 0 : 1);
            pose.popPose();
            Hull mine = hulls.get(own);
            if (e.getKey() == docked && mine != null) {
                Optional<double[][]> here = ShipMesh.collar(mine.design), there = ShipMesh.collar(h.design).or(() -> ShipMesh.opening(h.design, dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR));
                if (here.isPresent() && there.isPresent())
                    ShipClient.ShipRenderer.gangway(pose, buffers, on(at, here.get()[0]).subtract(eye), on(p, there.get()[0]).subtract(eye), 0.9f, light, OverlayTexture.NO_OVERLAY);
            }
        }
        buffers.endBatch();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }
}
