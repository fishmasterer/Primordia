package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Material;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.look.PartArtLoader;
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Draws a weapon by itself, held up from the side with the shoulder at the left, for the Shape view and wherever else one is on show. */
public final class WeaponDrawing {
    static final PartLookup PARTS = WeaponLook.with(PartDataLoader.INSTANCE);
    /** Looking at the creature's right arm from outside and a little above. */
    private static final double YAW = Math.toRadians(112), PITCH = Math.toRadians(10);
    private static final Vec3 INTO = new Vec3(Math.sin(YAW) * Math.cos(PITCH), -Math.sin(PITCH), Math.cos(YAW) * Math.cos(PITCH));
    private static final Vec3 RIGHT = INTO.cross(Vec3.UP).normalize(), UP = RIGHT.cross(INTO).normalize();
    /** A picture of a piece nobody has taught yet: what the drawing's colours are multiplied by. */
    private static final int CHARCOAL = 0xFF7A5E44, GLOW = 0x48FFD040;

    /** One arm with a weapon on, and which piece each box is of. */
    record Arm(Genome genome, CreatureRig rig, CreatureLooks.Entry look, List<OrientedBox> boxes, List<Slot> slots) {
        List<OrientedBox> only(Predicate<Slot> which) {
            List<OrientedBox> out = new ArrayList<>();
            for (int i = 0; i < boxes.size(); i++) if (which.test(slots.get(i))) out.add(boxes.get(i));
            return out;
        }

        /** The far end of a piece on the picture: {@code x} and {@code y} say which way is far. */
        Vec3 end(Slot slot, double x, double y) {
            Vec3 best = null;
            double most = -Double.MAX_VALUE;
            for (OrientedBox b : only(s -> s == slot)) {
                double far = b.center().dot(RIGHT) * x + b.center().dot(UP) * y;
                if (far > most) {
                    most = far;
                    best = b.center();
                }
            }
            return best;
        }
    }

    private final Pictures pictures = new Pictures();
    private final GlowMask glow = new GlowMask();

    private static String tr(String key, Object... args) { return Tidepool.tr("shape." + key, args); }

    public static String title(Design d) {
        return tr("name", tr("material." + Material.of(d.topTier()).name().toLowerCase(Locale.ROOT)), tr("piece." + d.blade().id()).toLowerCase(Locale.ROOT));
    }

    public static String title(Weapon w) { return title(w.design(), w.quality()); }

    public static String title(Design d, Quality q) { return q == Quality.PLAIN ? title(d) : tr("name", tr("quality." + q.id()), title(d).toLowerCase(Locale.ROOT)); }

    private static Genome plain;

    /** A body to draw weapons on: the first of these with arms, or else a plain one that has them. */
    public static Genome holder(Stream<Genome> bodies) {
        return bodies.filter(g -> WeaponLook.arms(g, PartDataLoader.INSTANCE) >= 0).findFirst().orElseGet(() -> {
            if (plain == null) plain = GenomeEdits.addPart(Presets.ALL.get("starter").apply(new UUID(0, 0)), PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow());
            return plain;
        });
    }

    static Arm arm(Genome body, Design d) {
        Genome g = WeaponLook.on(body, d, PartDataLoader.INSTANCE);
        CreatureRig rig = new CreatureRig(g, PARTS);
        var look = CreatureLooks.get(g, rig);
        CreatureRig.Motion still = new CreatureRig.Motion(0, 0, 0, 0);
        BodyMesher.Built all = BodyMesher.built(g, PARTS, rig, rig.pose(still, CreatureRig.FLAT), still, 0, look.look(), FaceInput.NONE);
        int arms = WeaponLook.arms(body, PartDataLoader.INSTANCE);
        List<OrientedBox> own = new ArrayList<>();
        for (int i = 0; i < all.boxes().size(); i++) if (all.owners().get(i) == arms && all.boxes().get(i).center().x() > 0) own.add(all.boxes().get(i));
        return new Arm(g, rig, look, own, look.look() == null ? java.util.Collections.nCopies(own.size(), null) : WeaponLook.slots(look.look(), g, own, PartArtLoader.INSTANCE.lookup()));
    }

    /** The view that shows {@code boxes} as big as fits a box of the screen, at {@code most} pixels a block or fewer. */
    static Matrix4f view(List<OrientedBox> boxes, float cx, float cy, float w, float h, float most) {
        double x0 = Double.MAX_VALUE, x1 = -x0, y0 = x0, y1 = -x0, z0 = x0, z1 = -x0;
        for (OrientedBox b : boxes) for (int i = 0; i < 8; i++) {
            Vec3 c = b.corner(i);
            double x = c.dot(RIGHT), y = c.dot(UP);
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y);
            z0 = Math.min(z0, c.dot(INTO));
            z1 = Math.max(z1, c.dot(INTO));
        }
        if (boxes.isEmpty()) return new Matrix4f();
        float s = (float) Math.min(most, Math.min(w / Math.max(.05, x1 - x0), h / Math.max(.05, y1 - y0)));
        return new Matrix4f(
                (float) RIGHT.x() * s, (float) -UP.x() * s, (float) -INTO.x() * s, 0,
                (float) RIGHT.y() * s, (float) -UP.y() * s, (float) -INTO.y() * s, 0,
                (float) RIGHT.z() * s, (float) -UP.z() * s, (float) -INTO.z() * s, 0,
                cx - s * (float) (x0 + x1) / 2, cy + s * (float) (y0 + y1) / 2, 150 + s * (float) (z0 + z1) / 2, 1);
    }

    static float[] at(Matrix4f view, Vec3 p) {
        Vector3f v = view.transformPosition(new Vector3f((float) p.x(), (float) p.y(), (float) p.z()));
        return new float[]{v.x, v.y};
    }

    /** Once a frame, before any picture. */
    public void frame(GuiGraphics g, Genome body) { pictures.frame(g, body); }

    /** One piece in a square of {@code px}; what isn't known of it yet, from the left, is only a dark drawing. */
    void piece(GuiGraphics g, Genome body, Piece p, double known, int cx, int cy, int px) {
        if (known < 1) pictures.draw(g, p.id() + " unknown", cx, cy, px, (to, x, y, size) -> paint(to, body, Design.FIRST.with(p), p.slot, x, y, size, CHARCOAL));
        if (known <= 0) return;
        if (known < 1) g.enableScissor(cx - px / 2, cy - px / 2, cx - px / 2 + (int) Math.round(px * known), cy + px / 2);
        pictures.draw(g, p.id(), cx, cy, px, (to, x, y, size) -> paint(to, body, Design.FIRST.with(p), p.slot, x, y, size, -1));
        g.flush();
        if (known < 1) g.disableScissor();
    }

    /** A whole weapon in a square. */
    public void whole(GuiGraphics g, Genome body, Design d, int cx, int cy, int px) {
        pictures.draw(g, d.code(), cx, cy, px, (to, x, y, size) -> paint(to, body, d, null, x, y, size, -1));
    }

    private static void paint(GuiGraphics g, Genome body, Design d, Slot only, int cx, int cy, int px, int tint) {
        Arm a = arm(body, d);
        List<OrientedBox> boxes = a.only(s -> only == null ? s != null : s == only);
        if (boxes.isEmpty()) return;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.mulPose(view(boxes, cx, cy, px, px, 10_000));
        Lighting.setupForEntityInInventory();
        CreatureRenderer.drawLook(boxes, a.genome(), a.look(), ps.last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }

    /** Lights up one piece of an arm that is drawn. */
    void light(GuiGraphics g, Arm a, Slot slot, Matrix4f view) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.mulPose(view);
        VertexConsumer skin = g.bufferSource().getBuffer(RenderType.entityTranslucent(glow.of(a.look())));
        for (OrientedBox b : a.only(s -> s == slot)) if (b.skin() != null)
            CreatureRenderer.drawSkinned(skin, ps.last(), new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + .004, b.hy() + .004, b.hz() + .004, OrientedBox.Paint.WHITE, b.skin()),
                    a.look().width(), a.look().height(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, GLOW);
        g.flush();
        ps.popPose();
    }

    public void close() {
        pictures.close();
        glow.close();
    }
}
