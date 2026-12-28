package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.ChartGlow;
import dev.primordia.core.galaxy.deep.MapBodies;
import dev.primordia.core.galaxy.deep.Pen;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.voyage.ship.ChartShots;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/**
 * A screen of light hanging in a ship's room: the room itself, seen from before one of its pieces ({@link CampView}) with its lamps down, and
 * over the piece whatever the screen puts there. It hangs before everything in the room, so a small room never cuts it off. Small words
 * over it and no panel.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
abstract class LitScreen extends Screen implements CampView.Shown {
    static final int EDGE = 9, WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;
    /** Below this width the button stands beside the name of what is chosen, clear of its facts. */
    static final int NARROW = 420;

    /** Where it hangs, and the view of it: empty where nobody could stand before the piece. */
    Optional<ChartShots.Look> look = Optional.empty();
    final List<Rooms.Spot> floor;
    @Nullable final Rooms.Spot piece;
    private final ChartShots.Stand from;
    private final double dusk;
    final DeepSky.Brush brush = new DeepSky.Brush();
    final MapBodies bodies = new MapBodies(Util.backgroundExecutor());
    private final long opened = Util.getMillis();
    double w, h, mx, my;

    /** @param table where the piece is and the floor before it, as {@code Interiors.table} says, and {@code dusk} how far the lamps go down */
    LitScreen(String title, CompoundTag table, ChartShots.Stand from, double dusk) {
        super(Component.literal(title));
        floor = Arrays.stream(table.getLongArray("Floor")).mapToObj(LitScreen::spot).toList();
        piece = table.contains("At") ? spot(table.getLong("At")) : null;
        this.from = from;
        this.dusk = dusk;
    }

    private static Rooms.Spot spot(long at) {
        return new Rooms.Spot(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at));
    }

    // ---- what the server told ---------------------------------------------------------------------------------------------

    /** A world as a ball ({@code Globes.face}); plain grey for one nobody has been near. */
    static MapBodies.Looks ball(CompoundTag face) {
        BallLook l = BallLook.unpack(face.getIntArray("Look")).orElse(MapBodies.UNREAD).on(BallMap.unpack(face.getByteArray("Ground")).orElse(null));
        int[] water = face.getIntArray("Water");
        return MapBodies.Looks.planet(water.length == 2 ? l.watered(water[0], water[1]) : l, face.getLong("Seed"));
    }

    /** A creature to draw, from its genome as the server wrote it, or null. */
    @Nullable
    static CreatureEntity body(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        Genome g = GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.get("Body")).result().orElse(null);
        CreatureEntity c = g == null || mc.level == null ? null : Primordia.CREATURE.get().create(mc.level);
        if (c == null) return null;
        c.setGenome(g);
        c.setId(-7500 - g.id().hashCode() % 400);
        if (mc.player != null) c.setPos(mc.player.position());
        return c;
    }

    // ---- the picture ------------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        if (look.isEmpty() && piece != null) look = from(new HashSet<>(floor));
        look.ifPresent(l -> CampView.to(new CampShots.Shot(l.eye(), l.at(), l.fov())));
    }

    /** Where the view stands, with this floor before the piece. */
    Optional<ChartShots.Look> from(java.util.Set<Rooms.Spot> floor) {
        return ChartShots.look(floor, piece, from);
    }

    /** Seconds since it was opened. */
    double seconds() {
        return (Util.getMillis() - opened) / 1000.0;
    }

    /** What hangs there. Everything is laid out from the eye; {@link #hang} says where a place in the light is. */
    abstract void light(Pen pen, Matrix4f view, ChartShots.Look l, double k);

    /** What stands in the light that the game draws itself: creatures and blocks. */
    abstract void solids(PoseStack pose, MultiBufferSource.BufferSource buffers, ChartShots.Look l);

    /** What is lit in the dark room itself, hidden by its walls as anything is. */
    void room(PoseStack pose, MultiBufferSource.BufferSource buffers, Matrix4f view, ChartShots.Look l) {}

    static double[] hang(ChartShots.Look l, Vec3 cam, double on, double right, double up) {
        double[] p = l.place(on, right, up);
        return new double[]{p[0] - cam.x, p[1] - cam.y, p[2] - cam.z};
    }

    /** The way light falls on the balls: from over the viewer's left shoulder. */
    static double[] lamp(ChartShots.Look l) {
        double[] a = l.ahead();
        return new double[]{-0.62 * a[0] + 0.38 * a[1], 0.68, -0.62 * a[1] - 0.38 * a[0]};
    }

    /** From where the viewer stands now. */
    Vec3 cam = Vec3.ZERO;

    /** After all of the room, its glass too, and before the hand. */
    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !(Minecraft.getInstance().screen instanceof LitScreen s) || s.look.isEmpty() || !CampView.on()) return;
        ChartShots.Look l = s.look.get();
        s.cam = e.getCamera().getPosition();
        double k = Math.min(1, s.seconds() / 0.9); // the lamps go down as the view comes over
        k = k * k * (3 - 2 * k);
        RenderSystem.getModelViewStack().pushMatrix().set(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Matrix4f view = new Matrix4f();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        try {
            s.brush.begin(view);
            ChartGlow.dusk(s.brush, s.dusk * k);
            s.brush.rest();
            s.room(new PoseStack(), buffers, view, l);
            buffers.endBatch();
            s.brush.begin(view);
            s.brush.fresh();
            double[] on = {e.getCamera().getLookVector().x, e.getCamera().getLookVector().y, e.getCamera().getLookVector().z};
            s.bodies.begin(s.brush, on, s.seconds());
            s.light(s.brush, view, l, k);
            s.brush.rest();
            s.solids(new PoseStack(), buffers, l);
            buffers.endBatch();
        } finally {
            RenderSystem.enableCull();
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        }
    }

    /** A world or a star in the light, with what goes round it and a soft light behind it. */
    void globe(Pen pen, String key, @Nullable MapBodies.Looks looks, @Nullable CompoundTag face, Star.Kind star, double[] at, double r, double[] lamp, boolean large) {
        int seed = key.hashCode();
        if (looks == null) {
            bodies.star(star, at[0], at[1], at[2], r * 0.75, seed);
            return;
        }
        pen.glow(at[0], at[1], at[2], r * 2.3, Math.max(0, looks.look() == null ? 0 : looks.look().air() >= 0 ? looks.look().air() : 0x6FA0FF), 0.35);
        bodies.planet(key, looks, at[0], at[1], at[2], r, lamp, 0xFFF4E4, !large);
        if (face != null && face.contains("Heavens")) bodies.round(PlanetHeavens.unpack(face.getIntArray("Heavens")), at[0], at[1], at[2], r, lamp, 0xFFF4E4, seed);
    }

    /** A creature so many blocks high, its feet at a place from the eye. One not found yet is only its shadow, in blue light. */
    void creature(PoseStack pose, MultiBufferSource.BufferSource buffers, CreatureEntity c, double[] at, double high, float yaw, boolean known) {
        creature(pose, buffers, c, at, high, yaw, known ? 1 : 0);
    }

    /** {@code lit}: how brightly, or 0 for only its shadow. */
    void creature(PoseStack pose, MultiBufferSource.BufferSource buffers, CreatureEntity c, double[] at, double high, float yaw, float lit) {
        TroopLooks.Look b = TroopLooks.of(c);
        if (b == null || b.rig() == null) return;
        float scale = (float) (high / Math.max(0.2, c.getBbHeight() / Math.max(0.05, c.getScale())));
        buffers.endBatch();
        if (lit == 0) RenderSystem.setShaderColor(0.16f, 0.5f, 0.58f, 1);
        else RenderSystem.setShaderColor(lit, lit, lit, 1);
        float head = c.yHeadRot, headO = c.yHeadRotO;
        c.yHeadRot = c.yHeadRotO = yaw;
        pose.pushPose();
        try {
            pose.translate(at[0], at[1], at[2]);
            double t = Util.getMillis() / 1000.0 + (c.getId() & 63) / 7.0;
            CreatureRenderer.renderBody(c, b.genome(), b.rig(), new dev.primordia.core.anim.CreatureRig.Motion(0, t, 0, 0), 0, 0, yaw, false, scale, at[0] + cam.x, at[1] + cam.y, at[2] + cam.z,
                    cam, false, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            buffers.endBatch();
        } finally {
            pose.popPose();
            c.yHeadRot = head;
            c.yHeadRotO = headO;
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }

    /** The way somebody at a place from the eye looks at the viewer. */
    static float facing(double[] at) {
        return (float) Math.toDegrees(Math.atan2(at[0], -at[2]));
    }

    // ---- the words --------------------------------------------------------------------------------------------------------

    double factsY() {
        return h - 65;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float pt) {}

    void line(Fine f, String text, double y, int colour) {
        f.say(Component.literal(Tidepool.fit(font, text, (int) Math.max(20, w - 2 * EDGE))), EDGE, y, colour, 0);
    }

    /** A name over something in the light, and a line about it. */
    record Tag(double x, double y, double w, int which) {
        boolean has(double px, double py) { return px >= x && px < x + w && py >= y && py < y + 22; }
    }

    final List<Tag> tags = new ArrayList<>();

    /** Lays a name over a place from the eye, clear of those already laid. */
    void tag(Fine f, int which, String name, String under, double[] at, boolean on, int colour) {
        double[] p = CampView.on(new Vec3(at[0] + cam.x, at[1] + cam.y, at[2] + cam.z));
        if (p == null) return;
        double wide = Math.max(font.width(name), font.width(under)) + 8, left = Math.clamp(p[0] * w - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide)), top = Math.max(38, p[1] * h - 25);
        for (int again = 0; again < 4; again++) for (Tag t : tags) if (left < t.x + t.w + 2 && t.x < left + wide + 2 && top < t.y + 23 && t.y < top + 23) top = t.y - 25 >= 38 ? t.y - 25 : t.y + 25;
        Tag t = new Tag(left, top, wide, which);
        tags.add(t);
        boolean hot = which >= 0 && t.has(mx, my);
        f.box(left, top, wide, 22, hot ? 0xC0281A12 : 0x96160F0B);
        if (on) f.box(left, top + 22, wide, 1, GOLD);
        f.say(Component.literal(name), left + wide / 2, top + 2, on || hot ? GOLD : WHITE, 0.5);
        f.say(Component.literal(under), left + wide / 2, top + 12, colour, 0.5);
    }

    // ---- what is pressed --------------------------------------------------------------------------------------------------

    /** The next thing there is to choose, or the one before. */
    abstract void step(int by);

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy == 0) return false;
        step(dy < 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        int by = key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT ? 1 : key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT ? -1 : 0;
        if (by != 0) {
            step(by);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        brush.close();
        if (!(minecraft.screen instanceof CampView.Shown)) CampView.end();
    }

    /** Hurt, the player is back in their own eyes at once. */
    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.hurtTime > 0 || !minecraft.player.isAlive()) onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** A block standing at a place from the eye, this large, turned so many degrees. */
    static void block(PoseStack pose, MultiBufferSource buffers, net.minecraft.world.level.block.state.BlockState s, double[] at, double size, float turn) {
        pose.pushPose();
        pose.translate(at[0], at[1], at[2]);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        pose.scale((float) size, (float) size, (float) size);
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
