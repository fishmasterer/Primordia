package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws a live, idling creature in a GUI rectangle: the species card portrait and the HUD pack roster. */
public final class CreaturePortrait {
    private CreaturePortrait() {}

    private static final Map<Genome, CreatureRig> RIGS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, CreatureRig> e) {
            return size() > 40; // the journal's grids show up to 17 bodies at once
        }
    };

    static CreatureRig rig(Genome genome) {
        return RIGS.computeIfAbsent(genome, g -> new CreatureRig(g, PartDataLoader.INSTANCE));
    }

    /** The yaw for a three-quarter front view, head to the right: the same angle the editor opens at. */
    public static final float FRONT = 210;

    /**
     * Draws {@code genome} standing in the box, turned {@code yaw} degrees (same convention as the editor preview;
     * use {@link #FRONT} for portraits), tipped {@code pitch} degrees down, with a floor disc under its feet when {@code floor} is set.
     */
    public static void draw(GuiGraphics g, Genome genome, int x0, int y0, int x1, int y1, float yaw, float pitch,
                            boolean floor, FaceInput face) {
        draw(g, genome, rig(genome), TroopBody.NONE, x0, y0, x1, y1, yaw, pitch, floor, face);
    }

    private static final PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(TroopParts.with(PartDataLoader.INSTANCE));

    /** The same for a body drawn as a troop's is. */
    public static void draw(GuiGraphics g, Genome genome, CreatureRig rig, TroopBody body, int x0, int y0, int x1, int y1, float yaw, float pitch,
                            boolean floor, FaceInput face) {
        draw(g, genome, rig, body, x0, y0, x1, y1, yaw, pitch, floor, face, false, true);
    }

    /** The same from the {@link #FRONT}, its head and shoulders as large as the box lets them be: for the small pictures in lists, where its tail may be cut off. */
    public static void fill(GuiGraphics g, Genome genome, CreatureRig rig, TroopBody body, int x0, int y0, int x1, int y1, FaceInput face) {
        draw(g, genome, rig, body, x0, y0, x1, y1, FRONT, 10, false, face, true, true);
    }

    /** A creature's head and shoulders in a box, as {@link #fill} has them. */
    public static void bust(GuiGraphics g, Genome genome, int x0, int y0, int x1, int y1) {
        fill(g, genome, rig(genome), TroopBody.NONE, x0, y0, x1, y1, new FaceInput(0, 0, genome.id().hashCode(), false, true));
    }

    /** The same over the whole of a picture of its own, which cuts it off by itself ({@link FaceStills}). */
    static void still(GuiGraphics g, FaceStills.Who who, int size) {
        draw(g, who.genome(), who.rig(), who.body(), 0, 0, size, size, FRONT, 10, false, new FaceInput(0, 0, 0, false, true), true, false);
    }

    /** The same in a square centred on (cx, cy) of a picture that is cut off by whoever makes it ({@link Pictures}). */
    public static void face(GuiGraphics g, Genome genome, int cx, int cy, int size) {
        draw(g, genome, rig(genome), TroopBody.NONE, cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2, FRONT, 10, false, new FaceInput(0, 0, 0, false, true), true, false);
    }

    /** The whole of a body in a picture of its own ({@link BodyStills}), as large as fits. */
    static void whole(GuiGraphics g, Genome genome, int wide, int high) {
        CreatureRig rig = rig(genome);
        CreatureRig.Motion motion = new CreatureRig.Motion(0, 0, 0, 0);
        var look = CreatureLooks.get(genome, rig, TroopBody.NONE);
        List<OrientedBox> boxes = BodyMesher.build(genome, PARTS, rig, rig.pose(motion, CreatureRig.FLAT, look.lift()), motion, 0, look.look(), new FaceInput(0, 0, 0, false, true));
        Reach all = reach(boxes, FRONT, 10, 1);
        float scale = Math.min(wide * 0.9f / all.w(), high * 0.8f / all.h()), feet = high * 0.93f;
        int dw = (int) Math.min(wide * 0.96f, all.w() * scale * 0.9f), dh = Math.max(4, dw / 5);
        g.blitSprite(Tidepool.sprite("floor_disc"), (wide - dw) / 2, (int) (feet - dh * 0.62f), dw, dh);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(wide / 2f - all.x() * scale, feet - (all.y() + all.h() / 2) * scale, 1500); // far in front of the land, or a long tail would reach through it
        turn(ps, scale, FRONT, 10);
        Lighting.setupForEntityInInventory();
        CreatureRenderer.drawLook(boxes, genome, look, ps.last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }

    /** How far the front of a body reaches on a picture: its middle, its width and height, and how high its face is, in blocks. */
    private record Reach(float x, float y, float w, float h, float face) {
        /** How much of a body's length counts as its front. */
        static final float FRONT_PART = 0.6f;
        /** How much of it is taken for the face. */
        static final float FACE_PART = 0.2f;
    }

    /** Kept, so that a body that breathes doesn't make its picture grow and shrink. */
    private static final Map<CreatureRig, Reach> REACHES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CreatureRig, Reach> e) {
            return size() > 128;
        }
    };

    private static Reach reach(List<OrientedBox> all, float yaw, float pitch, float part) {
        PoseStack ps = new PoseStack();
        turn(ps, 1, yaw, pitch);
        // The head is to the right, so its front is whatever is right of the rest.
        java.util.function.ToDoubleFunction<OrientedBox> across = b -> ps.last().pose().transformPosition(new org.joml.Vector3f((float) b.center().x(), (float) b.center().y(), (float) b.center().z())).x;
        double from = all.stream().mapToDouble(across).min().orElse(0), to = all.stream().mapToDouble(across).max().orElse(0), cut = to - (to - from) * part;
        List<OrientedBox> boxes = all.stream().filter(b -> across.applyAsDouble(b) >= cut).toList();
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (OrientedBox b : boxes) for (int i = 0; i < 8; i++) {
            var c = b.corner(i);
            var at = ps.last().pose().transformPosition(new org.joml.Vector3f((float) c.x(), (float) c.y(), (float) c.z()));
            left = Math.min(left, at.x);
            right = Math.max(right, at.x);
            top = Math.min(top, at.y);
            bottom = Math.max(bottom, at.y);
        }
        double nose = to - (to - from) * Reach.FACE_PART;
        float face = (float) boxes.stream().filter(b -> across.applyAsDouble(b) >= nose)
                .mapToDouble(b -> ps.last().pose().transformPosition(new org.joml.Vector3f((float) b.center().x(), (float) b.center().y(), (float) b.center().z())).y).average().orElse(0);
        return boxes.isEmpty() ? new Reach(0, 0, 1, 1, 0) : new Reach((left + right) / 2, (top + bottom) / 2, Math.max(0.1f, right - left), Math.max(0.1f, bottom - top), face);
    }

    /** Pictures no bigger than this many pixels keep a pose for {@link #SMALL_EVERY} seconds: breathing moves less than a pixel of them in that time. */
    private static final int SMALL = 24;
    private static final double SMALL_EVERY = 0.1;

    private record Small(CreatureRig rig, TroopBody body, FaceInput face) {
        @Override public boolean equals(Object o) { return o instanceof Small s && s.rig == rig && s.body.equals(body) && s.face.equals(face); }
        @Override public int hashCode() { return System.identityHashCode(rig) * 31 + face.hashCode(); }
    }

    private record Posed(List<OrientedBox> boxes, CreatureLooks.Entry look, double at) {}

    private static final Map<Small, Posed> SMALLS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Small, Posed> e) {
            return size() > 64;
        }
    };

    private static void turn(PoseStack ps, float scale, float yaw, float pitch) {
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
    }

    private static void draw(GuiGraphics g, Genome genome, CreatureRig rig, TroopBody body, int x0, int y0, int x1, int y1, float yaw, float pitch,
                             boolean floor, FaceInput face, boolean fill, boolean cut) {
        double time = Util.getNanos() / 1e9;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, time, 0, 0);
        var look = CreatureLooks.get(genome, rig, body);
        // A small picture is posed ten times a second and not every frame: the party's faces on the HUD cost an eighth of a frame in a town.
        boolean small = Math.min(x1 - x0, y1 - y0) <= SMALL;
        Small key = small ? new Small(rig, body, face) : null;
        Posed kept = small ? SMALLS.get(key) : null;
        if (kept == null || time < kept.at() || time - kept.at() >= SMALL_EVERY) {
            CreatureRig.Pose pose = rig.pose(motion, CreatureRig.FLAT, look.lift());
            kept = new Posed(BodyMesher.build(genome, PARTS, rig, pose, motion, 0, look.look(), face), look, time);
            if (small) SMALLS.put(key, kept);
        } else if (kept.look() != look) { // its skin was painted anew
            SMALLS.remove(key);
            draw(g, genome, rig, body, x0, y0, x1, y1, yaw, pitch, floor, face, fill, cut);
            return;
        }
        List<OrientedBox> boxes = kept.boxes();

        double size = rig.viewSize();
        float scale = (float) (Math.min(x1 - x0, y1 - y0) * 0.85 / size);
        float cx = (x0 + x1) / 2;
        // Stand the feet a little above the bottom edge so the floor disc shows.
        float feetY = y1 - (y1 - y0) * 0.12f;
        if (fill) {
            Reach front = REACHES.computeIfAbsent(rig, k -> reach(boxes, yaw, pitch, Reach.FRONT_PART));
            scale = Math.min((x1 - x0) / front.w(), (y1 - y0) / front.h()) * 0.96f;
            cx = (x0 + x1) / 2f - front.x() * scale;
            feetY = (y0 + y1) / 2f - front.y() * scale;
            if (!cut) { // a picture of its own is small, so it stands closer: the face stays in, and chest and feet run off the edge
                scale = (x1 - x0) * 0.94f * 2 / (front.w() + front.h());
                boolean tall = front.h() > front.w();
                cx = tall ? (x0 + x1) / 2f - front.x() * scale : x1 - (x1 - x0) * 0.04f - (front.x() + front.w() / 2) * scale;
                if (tall) { // the face in the middle, but no empty room above the body or below it
                    float edge = (y1 - y0) * 0.04f, highest = y1 - edge - (front.y() + front.h() / 2) * scale, lowest = y0 + edge - (front.y() - front.h() / 2) * scale;
                    feetY = Math.clamp((y0 + y1) / 2f - front.face() * scale, highest, lowest);
                }
            }
        }
        if (floor) {
            int dw = Math.min(x1 - x0 - 4, (int) (scale * genome.spineLength() * 1.1 + 12));
            int dh = Math.max(4, dw / 4);
            g.blitSprite(Tidepool.sprite("floor_disc"), (int) cx - dw / 2, (int) feetY - dh / 2, dw, dh);
        }

        if (cut) g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, feetY, 150);
        turn(ps, scale, yaw, pitch);
        Lighting.setupForEntityInInventory();
        var buffers = g.bufferSource();
        CreatureRenderer.drawLook(boxes, genome, look, ps.last(), buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
        if (cut) g.disableScissor();
    }
}
