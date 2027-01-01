package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.diorama.Setting;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.editor.EditorStage;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Objects;

/** The living picture behind the Journal: a country in its own light, or the stars, with one creature standing in it. */
final class JournalScene implements AutoCloseable {
    /**
     * Where it is.
     *
     * @param land  the country; null for the one round the player
     * @param afloat with no land given: a body that lives in water, so the sea floor
     * @param scene what is laid out there
     * @param stars open space, with no ground at all
     */
    record Place(Setting land, boolean afloat, Daylight hour, EditorStage.Scene scene, boolean stars) {
        static Place of(Setting land, Daylight hour) { return new Place(land, false, hour, land == Setting.SEA ? EditorStage.Scene.SHORE : EditorStage.Scene.WIDE, false); }

        static final Place SPACE = new Place(null, false, Daylight.NIGHT, EditorStage.Scene.SLICE, true);
    }

    /**
     * Who stands in it.
     *
     * @param body null for nobody
     * @param dark only a dark shape
     * @param part a part of the body to come close to, "" for all of it
     */
    record Who(Genome body, boolean dark, String part) {
        static final Who NOBODY = new Who(null, false, "");
    }

    private static final float PITCH = 10;
    private static final int NIGHT_TOP = 0xFF05060F, NIGHT_LOW = 0xFF1B1430;

    private EditorStage stage;
    private Place at;
    /** The look is brought to what is chosen a little at a time: how close, and how far the picture is moved for it. */
    private double close = 1, dx, dy, x = Double.NaN, high;
    private long last;
    /** Where parts of the creature are on the screen, in GUI pixels, as it was last drawn. */
    private Marks marks;

    /** The end of its tail, what it shoots with (or its back), its jaws, and its feet. */
    record Marks(double[] tail, double[] shoots, double[] jaws, double[] feet) {}

    Marks marks() { return marks; }

    /** Where each part it wears is, by the part's id: of a pair, the one nearer to whoever looks. */
    private final java.util.Map<String, double[]> worn = new java.util.HashMap<>();

    java.util.Map<String, double[]> worn() { return worn; }
    private Genome was;
    private CreatureRig rig;

    /** The light outside now. */
    static Daylight now() {
        var level = Minecraft.getInstance().level;
        if (level == null) return Daylight.DAY;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t > 13000 && t < 23000 ? Daylight.NIGHT : t > 11500 && t <= 13000 || t >= 23000 ? Daylight.DUSK : Daylight.DAY;
    }

    /**
     * Draws it over the whole screen.
     *
     * @param cx   the middle of the creature across, and {@code feet} the line it stands on
     * @param tall how large it is, in GUI pixels
     */
    void draw(GuiGraphics g, int w, int h, Place place, Who who, double cx, double feet, double tall, float yaw, FaceInput face) {
        long now = Util.getMillis();
        double k = last == 0 ? 1 : 1 - Math.exp(-Math.min(0.1, (now - last) / 1000.0) * 9);
        last = now;
        if (Double.isNaN(x)) { x = cx; high = tall; }
        x += (cx - x) * k;
        high += (tall - high) * k;
        Minecraft mc = Minecraft.getInstance();
        if (place.stars() || mc.level == null || mc.player == null) {
            stars(g, w, h);
            if (who.body() != null) dev.primordia.neoforge.client.ui.CreaturePortrait.draw(g, who.body(), (int) (x - high / 2), (int) (feet - high * 0.88), (int) (x + high / 2),
                    (int) (feet + high * 0.12), yaw, PITCH, true, face);
            RenderSystem.clear(256, Minecraft.ON_OSX);
            return;
        }
        if (stage == null || !place.equals(at)) {
            if (stage == null || !Objects.equals(at.land(), place.land()) || at.afloat() != place.afloat() || at.scene() != place.scene()) {
                close(); // the textures' names are fixed, so there can only be one
                stage = (place.land() != null ? new EditorStage(place.land()) : new EditorStage(mc.player, place.afloat())).scene(place.scene());
            }
            at = place;
        }
        Genome body = who.body() != null ? who.body() : ClientForms.self().map(f -> f.genome).orElse(null);
        if (body == null) body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(new java.util.UUID(0, 0));
        if (rig == null || !body.equals(was)) rig = new CreatureRig(was = body, PartDataLoader.INSTANCE);
        double size = rig.viewSize();
        double time = Util.getNanos() / 1e9;
        var motion = new CreatureRig.Motion(0, time, 0, 0);
        var look = CreatureLooks.get(body, rig);
        var pose = rig.pose(motion, CreatureRig.FLAT, look.lift());
        BodyMesher.Built built = BodyMesher.built(body, PartDataLoader.INSTANCE, rig, pose, motion, 0, look.look(), face);
        List<OrientedBox> boxes = who.body() == null ? List.of() : built.boxes();

        double toClose = 1, toX = 0, toY = 0;
        if (!who.part().isEmpty() && who.body() != null) {
            float[] seen = part(view(g, x, feet, (float) (high * 0.85 / size), yaw), body, built, who.part());
            if (seen != null) {
                toClose = 1.45;
                // The part moves to the middle of the open country, though never all the way, so the body is still told by.
                toX = (x - seen[0]) * 0.75 * toClose;
                toY = (h * 0.46 - (feet + (seen[1] - feet) * toClose)) * 0.8;
            }
        }
        close += (toClose - close) * k;
        dx += (toX - dx) * k;
        dy += (toY - dy) * k;
        float scale = (float) (high * 0.85 / size * close);
        stage.dark(who.dark());
        if (!boxes.isEmpty()) marks = marks(w, h, view(g, x + dx, feet + dy, scale, yaw), body, built, Math.max(1, look.look() == null ? boxes.size() : look.look().bodyBoxes()));
        if (!boxes.isEmpty()) worn(w, h, view(g, x + dx, feet + dy, scale, yaw), body, built);
        stage.draw(g, w, h, view(g, x + dx, feet + dy, scale, yaw), scale, yaw, PITCH, size, false, 0, 0, place.hour(), boxes, look, body, time, null);
        RenderSystem.clear(256, Minecraft.ON_OSX); // the country is as deep as it is wide: what is drawn over it starts from a clean slate
    }

    private static Matrix4f view(GuiGraphics g, double x, double feet, float scale, float yaw) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, feet, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-PITCH));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Matrix4f m = new Matrix4f(ps.last().pose());
        ps.popPose();
        return m;
    }

    /** The middle of a worn part on the screen, or null when it isn't worn or can't be told from the body. */
    private static float[] part(Matrix4f view, Genome body, BodyMesher.Built built, String part) {
        float sx = 0, sy = 0;
        int n = 0;
        for (int i = 0; i < built.boxes().size() && i < built.owners().size(); i++) {
            int owner = built.owners().get(i);
            if (owner < 0 || owner >= body.parts().size() || !body.parts().get(owner).partId().equals(part)) continue;
            var c = built.boxes().get(i).center();
            Vector3f p = view.transformPosition(new Vector3f((float) c.x(), (float) c.y(), (float) c.z()));
            sx += p.x;
            sy += p.y;
            n++;
        }
        return n == 0 ? null : new float[]{sx / n, sy / n};
    }

    private void worn(int w, int h, Matrix4f view, Genome body, BodyMesher.Built built) {
        double[][] sum = new double[body.parts().size()][4];
        for (int i = 0; i < built.boxes().size() && i < built.owners().size(); i++) {
            int owner = built.owners().get(i);
            if (owner < 0 || owner >= sum.length) continue;
            var c = built.boxes().get(i).center();
            double[] s = sum[owner];
            s[0] += c.x();
            s[1] += c.y();
            s[2] += c.z();
            s[3]++;
        }
        worn.clear();
        java.util.Map<String, Float> near = new java.util.HashMap<>();
        for (int i = 0; i < sum.length; i++) {
            double[] s = sum[i];
            if (s[3] == 0) continue;
            float z = view.transformPosition(new Vector3f((float) (s[0] / s[3]), (float) (s[1] / s[3]), (float) (s[2] / s[3]))).z;
            String id = body.parts().get(i).partId();
            if (near.containsKey(id) && near.get(id) >= z) continue;
            near.put(id, z);
            worn.put(id, on(w, h, view, new double[]{s[0] / s[3], s[1] / s[3], s[2] / s[3]}));
        }
    }

    private static Marks marks(int w, int h, Matrix4f view, Genome body, BodyMesher.Built built, int bodyBoxes) {
        double[] tail = null, jaws = null, top = null, low = null, shoots = new double[3];
        List<OrientedBox> boxes = built.boxes();
        double mid = 0;
        int n = Math.min(bodyBoxes, boxes.size());
        for (int i = 0; i < n; i++) mid += boxes.get(i).center().z() / n;
        for (int i = 0; i < boxes.size(); i++) {
            var c = boxes.get(i).center();
            double[] at = {c.x(), c.y(), c.z()};
            int owner = i < built.owners().size() ? built.owners().get(i) : -1;
            if (owner >= 0 && owner < body.parts().size()) {
                var def = PartDataLoader.INSTANCE.get(body.parts().get(owner).partId());
                if (def.isPresent() && dev.primordia.core.companion.Shot.isRanged(def.get().abilities())) for (int k = 0; k < 3; k++) shoots[k] = shoots[k] == 0 ? at[k] : (shoots[k] + at[k]) / 2;
            }
            if (tail == null || at[2] < tail[2]) tail = at;
            if (jaws == null || at[2] > jaws[2]) jaws = at;
            // Of all feet, the one nearest the middle.
            if (low == null || at[1] < low[1] - 0.12 || at[1] < low[1] + 0.12 && Math.abs(at[2]) < Math.abs(low[2])) low = at;
            if (i >= n) continue;
            if (top == null || at[1] - Math.abs(at[2] - mid) > top[1] - Math.abs(top[2] - mid)) top = at;
        }
        return new Marks(on(w, h, view, tail), on(w, h, view, shoots[0] == 0 && shoots[1] == 0 ? top : shoots), on(w, h, view, jaws), on(w, h, view, low));
    }

    private static double[] on(int w, int h, Matrix4f view, double[] at) {
        double[] p = at == null ? null : EditorStage.on(w, h, view, at[0], at[1], at[2]);
        return p == null ? new double[]{w / 2.0, h / 2.0} : new double[]{p[0] * w, p[1] * h};
    }

    private static void stars(GuiGraphics g, int w, int h) {
        g.fillGradient(0, 0, w, h, NIGHT_TOP, NIGHT_LOW);
        java.util.Random r = new java.util.Random(7);
        for (int i = 0; i < 150; i++) {
            int x = (int) (r.nextDouble() * w), y = (int) (r.nextDouble() * h), a = 60 + r.nextInt(170), big = r.nextInt(14) == 0 ? 2 : 1;
            g.fill(x, y, x + big, y + big, a << 24 | (r.nextInt(3) == 0 ? 0xFFE6C0 : 0xDDE8FF));
        }
        g.flush();
    }

    /** Lets go of the country's textures; drawn again, it starts over. */
    @Override
    public void close() {
        if (stage != null) stage.close();
        stage = null;
    }
}
