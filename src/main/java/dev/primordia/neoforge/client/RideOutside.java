package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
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
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The land below and the ships near the one the player is inside, drawn behind the rooms at their real places. The land is
 * the server's coarse model ({@link Land}) in flat squares, fading into the haze. {@link RideSky} draws it after its sky.
 */
public final class RideOutside {
    private RideOutside() {}

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    /** A tile of the land and its squares on the graphics card. */
    private static final class Patch {
        Land.Tile tile;
        @Nullable VertexBuffer buffer;
        boolean stale = true, empty;

        void close() {
            if (buffer != null) buffer.close();
            buffer = null;
        }
    }

    private record Hull(ShipLayout design, int paint) {}

    /** A ship outside, on its way from where it was last seen to where it is. */
    private record Other(RideTrack track, boolean down) {}

    private static final Map<Land.Spot, Patch> land = new HashMap<>();
    @Nullable private static ResourceLocation over;
    private static final Map<Integer, Hull> hulls = new HashMap<>();
    private static Map<Integer, Other> others = Map.of();
    private static int own, docked, age;
    /** What the server was told last: whether the player wants to see out. */
    private static boolean asked;

    // ---- what the server says ---------------------------------------------------------------------------------

    public static void land(VoyagePayloads.LandSeen msg) {
        Land.Tile tile;
        try {
            tile = Land.Tile.decode(msg.tile());
        } catch (IllegalArgumentException e) {
            return;
        }
        if (!msg.dim().equals(over)) {
            bare();
            over = msg.dim();
        }
        Land.Spot at = new Land.Spot(msg.ring(), msg.x(), msg.z());
        Patch p = land.get(at);
        if (p == null) {
            land.put(at, p = new Patch());
            changed(at);
        }
        p.tile = tile;
        p.stale = true;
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

    /** The squares of the coarser tile under this one, which make way for it, are to be laid out again. */
    private static void changed(Land.Spot at) {
        if (at.ring() + 1 >= Land.RINGS) return;
        int wide = Land.wide(at.ring() + 1);
        Patch under = land.get(new Land.Spot(at.ring() + 1, Math.floorDiv(at.x0(), wide), Math.floorDiv(at.z0(), wide)));
        if (under != null) under.stale = true;
    }

    /** The colour of the land at a place, or -1 where none is known. */
    static int groundAt(double x, double z) {
        for (int ring = 0; ring < Land.RINGS; ring++) {
            int step = Land.step(ring), wide = Land.wide(ring);
            Land.Spot at = new Land.Spot(ring, Mth.floor(x / wide), Mth.floor(z / wide));
            Patch p = land.get(at);
            if (p == null) continue;
            int i = Mth.clamp(Mth.floor((x - at.x0()) / step), 0, Land.SIDE - 1), k = Mth.clamp(Mth.floor((z - at.z0()) / step), 0, Land.SIDE - 1);
            if (p.tile.high(i, k) != Land.NOTHING) return p.tile.rgb(i, k);
        }
        return -1;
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
        if (r != null && age % 20 == 0) for (Land.Spot at : new HashSet<>(land.keySet())) if (!at.near(r.x(), r.z(), 1)) {
            land.remove(at).close();
            changed(at);
        }
    }

    /** The player is no longer inside. */
    static void forget() {
        if (!asked && land.isEmpty()) return;
        asked = false;
        bare();
    }

    private static void bare() {
        land.values().forEach(Patch::close);
        land.clear();
        hulls.clear();
        others = Map.of();
        over = null;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /**
     * Draws it all behind the rooms, before anything of theirs is drawn.
     *
     * @param view turns the world outside the camera's way
     */
    static void draw(ClientLevel level, Matrix4f view, Matrix4f projection, RideRules.Place at, float partial, boolean deep) {
        boolean ground = !deep && !land.isEmpty() && RideClient.now() != null && RideClient.now().dim().equals(over);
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
        if (ground) ground(level, view, eye, partial);
        if (!others.isEmpty() || hulls.get(own) != null) ships(view, eye, at, partial, deep ? LightTexture.FULL_BRIGHT : LightTexture.pack(0, 15));
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.restoreProjectionMatrix();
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
    private static Matrix4f reaching(Matrix4f projection) {
        float near = 0.2f, far = Land.END * 2, a = (far + near) / (far - near), b = -2 * far * near / (far - near);
        Matrix4f m = new Matrix4f(projection);
        return m.m02(-a * -m.m03()).m12(-a * -m.m13()).m22(-a * -m.m23()).m32(-a * -m.m33() + b);
    }

    private static void ground(ClientLevel level, Matrix4f view, Vec3 eye, float partial) {
        float day = Mth.clamp((level.getSkyDarken(partial) - 0.2f) / 0.8f, 0, 1);
        RenderSystem.setShader(GameRenderer::getRendertypeCloudsShader);
        RenderSystem.setShaderTexture(0, WHITE);
        RenderSystem.setShaderColor(Mth.lerp(day, 0.13f, 1), Mth.lerp(day, 0.15f, 1), Mth.lerp(day, 0.24f, 1), 1);
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        for (Map.Entry<Land.Spot, Patch> e : land.entrySet()) {
            Patch p = e.getValue();
            if (p.stale) lay(e.getKey(), p);
            if (p.empty) continue;
            Matrix4f m = new Matrix4f(view).translate((float) (e.getKey().x0() - eye.x), (float) -eye.y, (float) (e.getKey().z0() - eye.z));
            p.buffer.bind();
            p.buffer.drawWithShader(m, projection, RenderSystem.getShader());
        }
        VertexBuffer.unbind();
    }

    /** Whether a corner of a square has no land. */
    private static boolean open(Land.Tile t, int i, int k) {
        return Math.min(Math.min(t.high(i, k), t.high(i + 1, k)), Math.min(t.high(i, k + 1), t.high(i + 1, k + 1))) == Land.NOTHING;
    }

    /** Whether a finer tile lies over a square of this one. */
    private static boolean under(Land.Spot at, int i, int k) {
        if (at.ring() == 0) return false;
        int step = Land.step(at.ring()), wide = Land.wide(at.ring() - 1);
        return land.containsKey(new Land.Spot(at.ring() - 1, Math.floorDiv(at.x0() + i * step, wide), Math.floorDiv(at.z0() + k * step, wide)));
    }

    /**
     * Puts a tile's squares on the graphics card, each one colour and lit by its slope. Where a tile ends, or makes way for
     * a finer one, a wall hangs down from its edge, so that no gap shows between two that don't quite meet.
     */
    private static void lay(Land.Spot at, Patch p) {
        p.stale = false;
        int step = Land.step(at.ring()), n = Land.SIDE;
        boolean[] gone = new boolean[n * n];
        for (int k = 0; k < n; k++) for (int i = 0; i < n; i++) gone[k * n + i] = under(at, i, k) || open(p.tile, i, k);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
        for (int k = 0; k < n; k++) for (int i = 0; i < n; i++) {
            if (gone[k * n + i]) continue;
            float x0 = i * step, z0 = k * step, x1 = x0 + step, z1 = z0 + step;
            float a = p.tile.high(i, k), c = p.tile.high(i + 1, k), d = p.tile.high(i + 1, k + 1), e = p.tile.high(i, k + 1);
            int rgb = lit(p.tile.rgb(i, k), (c + d - a - e) / 2 / step, (d + e - a - c) / 2 / step, at.x0() + i * step, at.z0() + k * step);
            corner(b, x0, a, z0, rgb);
            corner(b, x0, e, z1, rgb);
            corner(b, x1, d, z1, rgb);
            corner(b, x1, c, z0, rgb);
            float down = step * 2 + 6;
            if (k == 0 || gone[(k - 1) * n + i]) wall(b, x1, c, z0, x0, a, z0, down, rgb);
            if (k == n - 1 || gone[(k + 1) * n + i]) wall(b, x0, e, z1, x1, d, z1, down, rgb);
            if (i == 0 || gone[k * n + i - 1]) wall(b, x0, a, z0, x0, e, z1, down, rgb);
            if (i == n - 1 || gone[k * n + i + 1]) wall(b, x1, d, z1, x1, c, z0, down, rgb);
        }
        MeshData mesh = b.build();
        p.empty = mesh == null;
        if (p.empty) return;
        if (p.buffer == null) p.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        p.buffer.bind();
        p.buffer.upload(mesh);
        VertexBuffer.unbind();
    }

    private static void wall(BufferBuilder b, float x, float y, float z, float x2, float y2, float z2, float down, int rgb) {
        corner(b, x, y, z, rgb);
        corner(b, x, y - down, z, rgb);
        corner(b, x2, y2 - down, z2, rgb);
        corner(b, x2, y2, z2, rgb);
    }

    private static void corner(BufferBuilder b, float x, float y, float z, int rgb) {
        b.addVertex(x, y, z).setUv(0.5f, 0.5f).setColor(0xFF000000 | rgb).setNormal(0, 1, 0);
    }

    /** A square's colour with light from high in the north-west, and a little of its own so that plains aren't one sheet. */
    private static int lit(int rgb, float dx, float dz, int x, int z) {
        // Muted, as things far off are; water most of all.
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255, grey = (r * 3 + g * 5 + b) / 9;
        double calm = b > r + 40 && b > g ? 0.35 : 0.2;
        rgb = (int) Mth.lerp(calm, r, grey) << 16 | (int) Mth.lerp(calm, g, grey * 1.1) << 8 | (int) Mth.lerp(calm, b, grey);
        double len = Math.sqrt(dx * dx + dz * dz + 1), k = 0.42 + 0.62 * (1 + 0.55 * dx + 0.4 * dz) / (len * 1.05);
        k *= 0.975 + 0.05 * ((x * 73856093 ^ z * 19349663) >>> 9 & 7) / 7;
        k = Mth.clamp(k, 0.35, 1.05);
        return Math.min(255, (int) ((rgb >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((rgb >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((rgb & 255) * k));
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
                Optional<double[][]> here = ShipMesh.collar(mine.design), there = ShipMesh.collar(h.design);
                if (here.isPresent() && there.isPresent())
                    ShipClient.ShipRenderer.gangway(pose, buffers, on(at, here.get()[0]).subtract(eye), on(p, there.get()[0]).subtract(eye), light, OverlayTexture.NO_OVERLAY);
            }
        }
        buffers.endBatch();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }
}
