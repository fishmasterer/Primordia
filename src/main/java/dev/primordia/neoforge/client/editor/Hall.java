package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.Cloak;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Dress;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.KinWear;
import dev.primordia.core.look.Quirks;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopLook;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * A lamplit hall with a table between two leaders, seen from its side, as the background of the bargaining table. What is offered lies on
 * the table, brass scales stand in the middle of it, and the leader on the right leans in or back. Everything is in sixteenths of a block; the
 * light and the shadows of what stands still are worked out once, at each corner.
 */
public final class Hall {
    /** What can lie on a side of the table, in a place of its own. */
    public enum Kind { COINS, GOODS, WAR, PAPER }

    /**
     * @param item  the item the crates hold, for goods
     * @param many  how large the pile is, 1 to 3
     */
    public record Thing(Kind kind, String item, int many) {}

    /**
     * Somebody at the table.
     *
     * @param dress what they wear ({@link Dress#pack}): a ruler sits there in cloak and crown. 0 for a body as it is
     */
    public record Sitter(Genome body, long seed, int dress) {
        public Sitter(Genome body, long seed) { this(body, seed, 0); }
    }

    /** How many things have room on one side. */
    public static final int PLACES = 3;
    /** How high the table's top is, and half its length and its depth. */
    private static final float TOP = 15, LONG = 25, DEEP = 10;

    private static final Vec3 EYE = new Vec3(5, 37, 86), LOOK = new Vec3(3, 23.5, 0);
    private static final double SEEN = Math.tan(Math.toRadians(20)), WIDE = 16 / 9.0;
    private static final Vec3 LAMP = new Vec3(0, 51, 3), DOOR = new Vec3(-40, 70, 90);
    private static final int GOLD = 0xFFECB84A, BRASS = 0xFFC8924A, DARK = 0xFF46382F, PAPER = 0xFFE6D3A6, RED = 0xFF9C322C, NAVY = 0xFF385C96, INK = 0xFF5C3E28, STEEL = 0xFFC8CAD2;

    /** One corner of a side, its light worked out. */
    private record Corner(float x, float y, float z, float u, float v, int argb) {}

    /** A box that throws a shadow. */
    private record Solid(double x0, double y0, double z0, double x1, double y1, double z1) {}

    private List<Corner> room, table;
    private final List<Solid> standing = new ArrayList<>();
    private List<Solid> lying = List.of();
    private List<Thing> gives = List.of(), gets = List.of();
    private boolean laid;
    /** How many piles of coins lie across the whole table in place of the scales and what each side gives. */
    private int piles;
    private double tip, lean;
    private long last;
    private Sitter left, right;
    private Body one, two;

    /** Somebody's shape, with how large it is drawn and where it stands. */
    private static final class Body {
        private static final PartLookup PARTS = TroopParts.with(PartDataLoader.INSTANCE);

        final Genome genome;
        final TroopBody worn;
        final Dress dress;
        final long seed;
        final CreatureRig rig;
        /** A leader's cloak, or null; and it as it hangs now, with what holds it. */
        private Cloak cloak;
        List<Cloak.Sheet> cloth = List.of();
        List<OrientedBox> clasp = List.of();
        double x;

        Body(Sitter s, boolean right) {
            dress = Dress.unpack(s.dress(), s.body().paint().base());
            KinWear.Look on = dress.noble() ? KinWear.dressed(TroopLook.lord(s.body(), dress, PartDataLoader.INSTANCE), dress) : new KinWear.Look(s.body(), TroopBody.NONE);
            genome = on.genome();
            worn = on.body();
            seed = s.seed();
            rig = new CreatureRig(genome, PARTS);
            List<OrientedBox> as = boxes(FaceInput.NONE, 0, right, 1, 0);
            double high = 0, x0 = 1e9, x1 = -1e9;
            for (OrientedBox b : as) for (int i = 0; i < 8; i++) {
                Vec3 c = b.corner(i);
                high = Math.max(high, c.y());
                x0 = Math.min(x0, c.x());
                x1 = Math.max(x1, c.x());
            }
            k = Math.min(39 / Math.max(0.1, high), 48 / Math.max(0.1, x1 - x0));
            // Its front comes up to the table's end.
            x = right ? Math.clamp(LONG + 1 - x0 * k, 34, 54) : -Math.clamp(LONG + 1 + x1 * k, 34, 54);
            if (!dress.noble()) return;
            var rest = new CreatureRig.Motion(0, 0, 0, 0);
            var stands = rig.pose(rest, CreatureRig.FLAT);
            CreatureLook look = look().look();
            List<OrientedBox> plain = BodyMesher.build(genome, PARTS, rig, stands, rest, 0, look, FaceInput.NONE);
            cloak = Cloak.cut(stands, plain.subList(0, look.bodyBoxes()), plain, k / 16);
        }

        CreatureLooks.Entry look() { return CreatureLooks.get(genome, rig, worn); }

        private double k = 1;

        List<OrientedBox> boxes(FaceInput face, double lean, boolean right) {
            return boxes(face, lean, right, k, x);
        }

        /** Its boxes in the hall, leaning toward the table by an angle. */
        private List<OrientedBox> boxes(FaceInput face, double lean, boolean right, double k, double at) {
            var motion = new CreatureRig.Motion(0, Util.getNanos() / 1e9 + (right ? 7 : 0), 0, 0);
            var pose = rig.pose(motion, CreatureRig.FLAT);
            if (cloak != null) {
                double turn = turn(right), c = Math.cos(lean), s = Math.sin(lean);
                Vec3 to = new Vec3(at, 0, -1);
                cloth = cloak.cloth(pose, motion, k / 16, false).stream().map(b -> b.moved(p -> BodyMesher.rotate(nod(p, c, s).scale(k), Vec3.UP, turn).add(to))).toList();
                clasp = seated(cloak.clasp(pose, k / 16), lean, right, k, at);
            }
            return seated(BodyMesher.build(genome, PARTS, rig, pose, motion, 0, look().look(), face), lean, right, k, at);
        }

        /** Boxes of a body where it sits. */
        private static List<OrientedBox> seated(List<OrientedBox> boxes, double lean, boolean right, double k, double at) {
            List<OrientedBox> out = new ArrayList<>();
            double turn = turn(right), c = Math.cos(lean), s = Math.sin(lean);
            for (OrientedBox b : boxes) {
                OrientedBox n = new OrientedBox(nod(b.center(), c, s).scale(k), nod(b.ax(), c, s), nod(b.ay(), c, s), nod(b.az(), c, s), b.hx() * k, b.hy() * k, b.hz() * k, b.paint(), b.skin()).turned(turn, 0);
                out.add(new OrientedBox(n.center().add(new Vec3(at, 0, -1)), n.ax(), n.ay(), n.az(), n.hx(), n.hy(), n.hz(), n.paint(), n.skin()));
            }
            return out;
        }

        private static double turn(boolean right) { return Math.toRadians(right ? -62 : 64); }

        private static Vec3 nod(Vec3 v, double c, double s) { return new Vec3(v.x(), v.y() * c - v.z() * s, v.z() * c + v.y() * s); }
    }

    /** Who sits left and right. Nobody is drawn for null. */
    public void seat(Sitter left, Sitter right) {
        if (java.util.Objects.equals(left, this.left) && java.util.Objects.equals(right, this.right) && room != null) return;
        this.left = left;
        this.right = right;
        one = left == null ? null : new Body(left, false);
        two = right == null ? null : new Body(right, true);
        room = null;
    }

    /** What lies on each side, at most {@link #PLACES} things. */
    public void lay(List<Thing> gives, List<Thing> gets) {
        if (gives.equals(this.gives) && gets.equals(this.gets)) return;
        this.gives = List.copyOf(gives);
        this.gets = List.copyOf(gets);
        laid = false;
    }

    /**
     * The piles of a table where a sum is offered: where each stands along it, and its stacks as {right, back, how many coins}. Each is
     * larger than the one before.
     */
    private static final double[] PILES = {-20.5, -12.5, -3.5, 6.5, 18};
    private static final double[][][] STACKS = {
            {{-1.4, 0, 3}, {1.7, 1, 1}},
            {{-1.5, 0.6, 3}, {1.5, 0, 5}, {0.2, 3.2, 2}},
            {{-1.5, 0, 6}, {1.5, 0.4, 5}, {-1.2, -3, 8}, {1.9, 3.3, 3}},
            {{-2.8, 0.6, 5}, {0.2, 0, 7}, {3.1, 0.8, 6}, {-1.4, -3.1, 11}, {1.6, -3.3, 10}, {-0.6, 3.4, 3}},
            {{-3.4, 1, 9}, {-0.4, 0.2, 8}, {2.6, 0.7, 11}, {-4.4, -2.4, 17}, {-1.4, -3, 13}, {1.7, -2.9, 14}, {4.6, -2, 12}, {0.6, 3.5, 4}}};

    /** Lays {@code n} piles across the table, from small to large. */
    public void offers(int n) {
        n = Math.clamp(n, 0, PILES.length);
        if (n == piles) return;
        piles = n;
        room = null;
    }

    /** On a screen of this size: the table's edge before a pile {x, y}, how high the pile stands over that, and half its width. */
    public static double[] pile(double w, double h, int i) {
        double x = PILES[Math.clamp(i, 0, PILES.length - 1)], high = 0;
        for (double[] s : STACKS[Math.clamp(i, 0, PILES.length - 1)]) high = Math.max(high, s[2]);
        double[] at = at(w, h, x, 13, DEEP), top = at(w, h, x, TOP + high * 0.8, -3), side = at(w, h, x + 5, 13, DEEP);
        return new double[]{at[0], at[1], at[1] - top[1], side[0] - at[0]};
    }

    // ---- drawing --------------------------------------------------------------------------------------------------------

    private static Matrix4f lens(double aspect) {
        double tall = SEEN * Math.max(1, WIDE / aspect);
        return new Matrix4f().perspective((float) (2 * Math.atan(tall)), (float) aspect, 4, 700);
    }

    private static Matrix4f view() {
        return new Matrix4f().lookAt((float) EYE.x(), (float) EYE.y(), (float) EYE.z(), (float) LOOK.x(), (float) LOOK.y(), (float) LOOK.z(), 0, 1, 0);
    }

    /** Where a place in the hall is on a screen of this size. */
    private static double[] at(double w, double h, double x, double y, double z) {
        Vector4f p = lens(w / h).mul(view()).transform(new Vector4f((float) x, (float) y, (float) z, 1));
        return new double[]{(p.x / p.w + 1) / 2 * w, (1 - p.y / p.w) / 2 * h};
    }

    /** The middle of the front edge of a side of the table on a screen of this size: where the names of what lies there go. */
    public static double[] edge(double w, double h, boolean right) {
        return at(w, h, right ? 14 : -14, 13, DEEP);
    }

    /**
     * Draws it over the whole screen.
     *
     * @param balance how the deal looks to the ruler, -1 far too little to 1 generous
     */
    public void draw(GuiGraphics g, int w, int h, double balance) {
        g.flush();
        long now = Util.getMillis();
        double dt = last == 0 ? 10 : Math.min(0.1, (now - last) / 1000.0), k = 1 - Math.exp(-dt * 5);
        last = now;
        tip += (Math.clamp(-balance * 1.6, -1, 1) * Math.toRadians(11) - tip) * k;
        lean += (Math.clamp(balance < 0 ? balance * 1.5 : 0.5 + balance, -1, 1) - lean) * k;
        FaceInput me = new FaceInput(0, 0.05, one == null ? 0 : one.seed, false, false);
        FaceInput them = new FaceInput(0.12 * lean, lean < 0 ? -0.22 * lean : 0.05, two == null ? 0 : two.seed, false, balance > 0.12)
                .withEyes(balance < -0.4 ? Quirks.Eye.ANGRY : balance < -0.02 ? Quirks.Eye.HALF : balance > 0.12 ? Quirks.Eye.HAPPY : null);
        List<OrientedBox> a = one == null ? List.of() : one.boxes(me, 0, false), b = two == null ? List.of() : two.boxes(them, Math.toRadians(lean * 6), true);
        if (room == null) build(a, b);
        if (!laid) set();

        Matrix4f view = view();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.clear(256, Minecraft.ON_OSX);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(lens(w / (double) h), VertexSorting.DISTANCE_TO_ORIGIN);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(new Matrix4f());
        RenderSystem.applyModelViewMatrix();

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        BufferBuilder out = EditorStage.begin();
        for (Corner c : room) put(out, view, c);
        for (Corner c : table) put(out, view, c);
        if (piles == 0) for (Corner c : scales()) put(out, view, c);
        EditorStage.end(out);
        if (one != null) creature(view, a, one);
        if (two != null) creature(view, b, two);
        halo(view, new Vec3(0, 58.5, 0), 17, 0x90FFB45A);
        halo(view, new Vec3(-34, 43, -58), 26, 0x305A78C8);
        halo(view, new Vec3(26, 43, -58), 26, 0x305A78C8);

        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.clear(256, Minecraft.ON_OSX); // depths through the lens mean nothing to what is drawn next
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
    }

    private static void put(BufferBuilder b, Matrix4f view, Corner c) {
        b.addVertex(view, c.x, c.y, c.z).setUv(c.u, c.v).setColor(c.argb);
    }

    /** A body in the hall's light, and then what glows on it. */
    private void creature(Matrix4f view, List<OrientedBox> boxes, Body who) {
        CreatureLooks.Entry look = who.look();
        for (int pass = 0; pass < 2; pass++) {
            BufferBuilder b = EditorStage.begin();
            for (OrientedBox box : boxes) {
                if (box.skin() == null != (pass == 0)) continue;
                int tint = pass == 0 ? CreatureRenderer.colour(who.genome, box.paint()) | 0xFF000000 : -1;
                for (int f = 0; f < 6; f++) {
                    if (box.skin() != null && box.skin().bare(f)) continue;
                    int[] corners = OrientedBox.FACES.get(f);
                    for (int k = 0; k < 4; k++) EditorStage.corner(b, view, box, f, corners[k], k, look, lit(box.corner(corners[k]), box.faceNormal(f), tint, 1));
                }
            }
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, pass == 0 ? CreatureRenderer.SKIN : look.atlas());
            EditorStage.end(b);
        }
        if (who.cloak != null) {
            int tint = Cloak.tint(who.dress.cloth());
            RenderSystem.setShaderTexture(0, CreatureRenderer.CLOAK);
            BufferBuilder b = EditorStage.begin();
            for (Cloak.Sheet sheet : who.cloth) {
                boolean in = view.transformDirection(new org.joml.Vector3f((float) sheet.out().x(), (float) sheet.out().y(), (float) sheet.out().z())).z < 0; // seen from inside
                Vec3 faces = in ? sheet.out().scale(-1) : sheet.out();
                int paint = in ? net.minecraft.util.FastColor.ARGB32.multiply(tint, 0xFF000000 | (int) (255 * Cloak.Sheet.INSIDE) * 0x010101) : tint;
                for (int k = 0; k < 4; k++) {
                    Vec3 at = sheet.corners()[k];
                    b.addVertex(view, (float) at.x(), (float) at.y(), (float) at.z()).setUv(sheet.uv()[k * 2] / Cloak.TEXTURE, sheet.uv()[k * 2 + 1] / Cloak.TEXTURE).setColor(lit(at, faces, paint, 1));
                }
            }
            EditorStage.end(b);
            RenderSystem.setShaderTexture(0, CreatureRenderer.SKIN);
            b = EditorStage.begin();
            for (OrientedBox box : who.clasp) for (int f = 0; f < 6; f++) for (int k = 0; k < 4; k++) {
                int corner = OrientedBox.FACES.get(f)[k];
                EditorStage.corner(b, view, box, f, corner, k, 1, 1, lit(box.corner(corner), box.faceNormal(f), Cloak.colour(who.dress.cloth(), box.paint()), 1));
            }
            EditorStage.end(b);
        }
        if (look.glow() == null) return;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.setShaderTexture(0, look.glow());
        BufferBuilder b = EditorStage.begin();
        for (OrientedBox box : boxes) if (box.skin() != null && box.skin().glow())
            for (int f = 0; f < 6; f++) for (int k = 0; k < 4 && !box.skin().bare(f); k++) EditorStage.corner(b, view, box, f, OrientedBox.FACES.get(f)[k], k, look, -1);
        EditorStage.end(b);
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** A round soft light facing the viewer. */
    private static void halo(Matrix4f view, Vec3 at, float wide, int argb) {
        var c = view.transformPosition(new org.joml.Vector3f((float) at.x(), (float) at.y(), (float) at.z()));
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int n = 28;
        for (int ring = 0; ring < 3; ring++) for (int i = 0; i < n; i++) {
            double p = Math.PI * 2 * i / n, q = Math.PI * 2 * (i + 1) / n;
            float r0 = wide * ring / 3, r1 = wide * (ring + 1) / 3;
            int in = fade(argb, ring / 3.0), away = fade(argb, (ring + 1) / 3.0);
            double[][] v = {{r0, p}, {r1, p}, {r1, q}, {r0, p}, {r1, q}, {r0, q}};
            for (double[] x : v) b.addVertex(c.x + (float) (Math.cos(x[1]) * x[0]), c.y + (float) (Math.sin(x[1]) * x[0]), c.z + 4).setColor(x[0] == r1 ? away : in);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static int fade(int argb, double out) {
        return (int) ((argb >>> 24) * (1 - out) * (1 - out)) << 24 | argb & 0xFFFFFF;
    }

    // ---- light ----------------------------------------------------------------------------------------------------------

    /** A colour in the lamp's light and what comes in at the door; {@code lamp} is how much of the lamp reaches it. */
    private static int lit(Vec3 at, Vec3 n, int argb, double lamp) {
        double up = 0.82 + 0.18 * n.y(), a = shine(at, n, LAMP, 44) * lamp, d = shine(at, n, DOOR, 120);
        return argb & 0xFF000000 | part(argb >> 16, 0.30 * up + 1.5 * a + 0.36 * d) << 16 | part(argb >> 8, 0.29 * up + 1.02 * a + 0.36 * d) << 8 | part(argb, 0.36 * up + 0.6 * a + 0.44 * d);
    }

    private static double shine(Vec3 at, Vec3 n, Vec3 from, double reach) {
        Vec3 to = from.sub(at);
        double far = Math.max(1e-6, to.length());
        return (0.25 + 0.75 * Math.max(0, to.dot(n) / far)) / (1 + far / reach * (far / reach));
    }

    private static int part(int c, double by) {
        return (int) Math.min(255, (c & 255) * by);
    }

    /** How much of the lamp reaches a place past what stands and lies about: 0.15 in full shadow. */
    private double lamp(Vec3 at, Vec3 n) {
        Vec3 from = at.add(n.scale(0.4));
        int hit = 0;
        for (int i = 0; i < 4; i++) {
            Vec3 to = LAMP.add(new Vec3(i == 1 ? 3 : i == 2 ? -3 : 0, 0, i == 3 ? -3 : i == 0 ? 0 : 3));
            if (blocked(from, to, standing) || blocked(from, to, lying)) hit++;
        }
        return 1 - 0.85 * hit / 4;
    }

    private static boolean blocked(Vec3 a, Vec3 b, List<Solid> by) {
        double dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
        for (Solid s : by) {
            double x0 = (s.x0 - a.x()) / dx, x1 = (s.x1 - a.x()) / dx, y0 = (s.y0 - a.y()) / dy, y1 = (s.y1 - a.y()) / dy, z0 = (s.z0 - a.z()) / dz, z1 = (s.z1 - a.z()) / dz;
            double in = Math.max(Math.max(Math.min(x0, x1), Math.min(y0, y1)), Math.min(z0, z1)), out = Math.min(Math.min(Math.max(x0, x1), Math.max(y0, y1)), Math.max(z0, z1));
            if (out > Math.max(in, 0) && in < 0.97 && out > 0.004) return true;
        }
        return false;
    }

    // ---- building -------------------------------------------------------------------------------------------------------

    /** What a box is made of: a block's picture, tinted, and lit by itself or by the lamp. */
    private record Stuff(TextureAtlasSprite side, TextureAtlasSprite end, int tint, boolean glows) {}

    private static TextureAtlasSprite picture(String of) {
        ResourceLocation id = ResourceLocation.parse(of);
        return Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(id);
    }

    private static Stuff block(String name) { return new Stuff(picture("block/" + name), picture("block/" + name), -1, false); }

    private static Stuff block(String side, String end) { return new Stuff(picture("block/" + side), picture("block/" + end), -1, false); }

    private static Stuff tinted(String name, int tint) { return new Stuff(picture("block/" + name), picture("block/" + name), tint, false); }

    private static Stuff plain(int colour) { return tinted("white_concrete", colour); }

    private static Stuff glow(int colour) { return new Stuff(picture("block/white_concrete"), picture("block/white_concrete"), colour, true); }

    /** Collects boxes: their sides in pieces of at most {@code piece}, each corner lit, in shadow where it matters. */
    private final class Maker {
        final List<Corner> out = new ArrayList<>();
        final Matrix4f turn = new Matrix4f();
        boolean shaded;
        int piece = 16;

        void box(double x, double y, double z, double wx, double wy, double wz, Stuff of) {
            double[] o = {x, y, z}, w = {wx, wy, wz};
            for (int axis = 0; axis < 3; axis++) for (int sign = -1; sign <= 1; sign += 2) {
                int ua = axis == 0 ? 2 : 0, va = axis == 1 ? 2 : 1;
                double[] n = new double[3];
                n[axis] = sign;
                Vec3 normal = way(n);
                double[] mid = {x + wx / 2, y + wy / 2, z + wz / 2};
                mid[axis] = sign > 0 ? o[axis] + w[axis] : o[axis];
                if (EYE.sub(place(mid)).dot(normal) <= 0) continue; // never seen from where the viewer is
                TextureAtlasSprite t = axis == 1 ? of.end : of.side;
                for (double u = 0; u < w[ua]; u = next(u, w[ua])) for (double v = 0; v < w[va]; v = next(v, w[va])) {
                    double u1 = next(u, w[ua]), v1 = next(v, w[va]), bu = Math.floor(u / 16) * 16, bv = Math.floor(v / 16) * 16;
                    double[][] c = {{u, v}, {u1, v}, {u1, v1}, {u, v1}};
                    for (double[] p : c) {
                        double[] q = {x, y, z};
                        q[axis] = mid[axis];
                        q[ua] = o[ua] + p[0];
                        q[va] = o[va] + p[1];
                        Vec3 at = place(q);
                        int argb = of.glows ? of.tint : lit(at, normal, of.tint, shaded ? lamp(at, normal) : 1);
                        // A picture stands on its foot on a side, so v runs down.
                        out.add(new Corner((float) at.x(), (float) at.y(), (float) at.z(), t.getU((float) (p[0] - bu) / 16), t.getV(axis == 1 ? (float) (p[1] - bv) / 16 : 1 - (float) (p[1] - bv) / 16), argb));
                    }
                }
            }
        }

        private double next(double at, double end) {
            return Math.min(end, (Math.floor(at / piece + 1e-6) + 1) * piece);
        }

        /** A flat picture standing up and facing the viewer. */
        void stand(double x, double y, double z, double size, TextureAtlasSprite t) {
            double[][] c = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
            for (double[] p : c) {
                Vec3 at = new Vec3(x + p[0] * size, y + p[1] * size, z);
                out.add(new Corner((float) at.x(), (float) at.y(), (float) at.z(), t.getU((float) p[0]), t.getV(1 - (float) p[1]), lit(at, Vec3.UP, -1, 1)));
            }
        }

        private Vec3 place(double[] p) {
            var v = turn.transformPosition(new org.joml.Vector3f((float) p[0], (float) p[1], (float) p[2]));
            return new Vec3(v.x, v.y, v.z);
        }

        private Vec3 way(double[] p) {
            var v = turn.transformDirection(new org.joml.Vector3f((float) p[0], (float) p[1], (float) p[2]));
            return new Vec3(v.x, v.y, v.z);
        }

        void about(double x, double y, double z, double angle) {
            turn.identity().translate((float) x, (float) y, (float) z).rotateZ((float) angle).translate((float) -x, (float) -y, (float) -z);
        }
    }

    private void solid(double x, double y, double z, double wx, double wy, double wz) {
        standing.add(new Solid(x, y, z, x + wx, y + wy, z + wz));
    }

    /** The hall itself and the shadows of those in it as they sit. */
    private void build(List<OrientedBox> a, List<OrientedBox> b) {
        standing.clear();
        for (List<OrientedBox> who : List.of(a, b)) for (OrientedBox o : who) {
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (int i = 0; i < 8; i++) {
                Vec3 c = o.corner(i);
                lo = new double[]{Math.min(lo[0], c.x()), Math.min(lo[1], c.y()), Math.min(lo[2], c.z())};
                hi = new double[]{Math.max(hi[0], c.x()), Math.max(hi[1], c.y()), Math.max(hi[2], c.z())};
            }
            standing.add(new Solid(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]));
        }
        solid(-LONG, 13, -DEEP, LONG * 2, 2, DEEP * 2);
        for (int x : new int[]{-22, 18}) for (int z : new int[]{-8, 4}) solid(x, 0, z, 4, 11, 4);
        if (piles == 0) {
            solid(-0.6, 15, -0.6, 1.2, 14, 1.2);
            solid(-3, 15, -3, 6, 1, 6);
        }

        Maker m = new Maker();
        m.shaded = true;
        m.piece = 8;
        Stuff planks = block("dark_oak_planks"), post = block("stripped_dark_oak_log", "stripped_dark_oak_log_top"), rug = block("red_wool");
        m.box(-176, -4, -64, 352, 4, 192, block("spruce_planks"));
        m.box(-176, 0, -66, 352, 112, 6, tinted("stone_bricks", 0xFFDBCCBC));
        m.box(-46, 0, -26, 92, 0.6, 56, tinted("red_wool", 0xFFBFB2B2));
        m.box(-43, 0, -23, 86, 0.8, 50, rug);
        m.piece = 16;
        m.shaded = false;
        m.box(-176, 0, -60, 352, 6, 2, planks);
        m.box(-176, 78, -60, 352, 9, 8, planks);
        for (int x : new int[]{-112, -56, 48, 104}) m.box(x - 5, 0, -60, 10, 112, 6, post);
        for (int x : new int[]{-34, 26}) {
            m.box(x - 11, 26, -60, 22, 34, 1, planks);
            m.box(x - 9, 28, -59.4, 18, 30, 0.6, glow(0xFF7890D2));
            m.box(x - 1, 28, -59, 2, 30, 1, planks);
            m.box(x - 9, 42, -59, 18, 2, 1, planks);
        }
        banner(m, -84, NAVY);
        banner(m, 76, RED);
        m.box(-150, 0, -58, 32, 48, 14, block("bookshelf", "dark_oak_planks"));
        Stuff barrel = block("barrel_side", "barrel_top");
        m.box(112, 0, -58, 16, 16, 14, barrel);
        m.box(130, 0, -56, 16, 16, 14, barrel);
        m.box(119, 16, -57, 16, 16, 14, barrel);
        // The lantern over the table.
        Stuff dark = plain(DARK);
        m.box(-0.5, 64, -0.5, 1, 50, 1, dark);
        m.box(-3, 55, -3, 6, 7, 6, glow(0xFFFFCE7E));
        m.box(-3.6, 62, -3.6, 7.2, 1.4, 7.2, dark);
        m.box(-3.6, 54, -3.6, 7.2, 1, 7.2, dark);
        m.box(-1.4, 63, -1.4, 2.8, 1.6, 2.8, dark);
        // The table's frame; its top is laid with what lies on it.
        m.box(-24, 11, -9, 48, 2, 18, planks);
        for (int x : new int[]{-22, 18}) for (int z : new int[]{-8, 4}) m.box(x, 0, z, 4, 11, 4, post);
        m.box(-20, 3, -1, 40, 2, 2, planks);
        room = m.out;
        laid = false;
    }

    private static void banner(Maker m, double x, int colour) {
        Stuff cloth = tinted("white_wool", colour), gold = plain(GOLD);
        m.box(x - 8, 30, -58, 16, 34, 1, cloth);
        m.box(x - 8, 28, -58, 5, 2, 1, cloth);
        m.box(x + 3, 28, -58, 5, 2, 1, cloth);
        m.box(x - 9, 64, -59, 18, 2, 3, plain(BRASS));
        int[][] rows = {{52, 2}, {50, 6}, {48, 10}, {46, 10}, {44, 6}, {42, 2}};
        for (int[] r : rows) m.box(x - r[1] / 2.0, r[0], -57, r[1], 2, 0.4, gold);
    }

    /** The table's top and what lies on it. */
    private void set() {
        Maker m = new Maker();
        List<Solid> under = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            List<Thing> things = side == 0 ? gives : gets;
            for (int i = 0; i < Math.min(PLACES, things.size()); i++) {
                // The first lies nearest the middle and the viewer, the others behind it and toward the end.
                double[][] places = {{13, 3.5}, {20.5, -4.5}, {10.5, -5.5}};
                double x = (side == 0 ? -1 : 1) * places[i][0], z = places[i][1];
                thing(m, things.get(i), x, z, under);
            }
        }
        for (int i = 0; i < piles; i++) for (double[] s : STACKS[i]) stack(m, PILES[i] + s[0], s[1], (int) s[2], i, under);
        lying = under;
        m.shaded = true;
        m.piece = 2;
        m.box(-LONG, 13, -DEEP, LONG * 2, 2, DEEP * 2, tinted("spruce_planks", 0xFFFFF4E4));
        table = m.out;
        laid = true;
    }

    private static void thing(Maker m, Thing t, double x, double z, List<Solid> under) {
        switch (t.kind()) {
            case COINS -> {
                double[][] at = {{0, 0}, {3.1, 0.6}, {-2.9, 1.1}, {0.8, 3}, {3.6, 3.4}, {-2.2, -2.6}};
                int[] high = {5, 3, 4, 2, 1, 2};
                for (int i = 0; i < t.many() * 2; i++) stack(m, x + at[i][0], z + at[i][1], high[i], i, under);
            }
            case GOODS -> {
                Stuff crate = block("barrel_side", "barrel_top");
                double[][] at = {{0, 0, 0}, {-5.6, 0, -0.8}, {-2.6, 4.6, -0.4}};
                for (int i = 0; i < t.many(); i++) {
                    double cx = x + at[i][0] * (x < 0 ? 1 : -1) - 2.5, cy = TOP + at[i][1], cz = z - 2.5 + at[i][2];
                    m.box(cx, cy, cz, 5, 4.6, 5, crate);
                    under.add(new Solid(cx, cy, cz, cx + 5, cy + 4.6, cz + 5));
                }
                double top = TOP + (t.many() > 2 ? 9.2 : 4.6), dx = t.many() > 2 ? (x < 0 ? -2.6 : 2.6) : 0;
                m.stand(x + dx - 3.5, top - 0.6, z, 7, icon(t.item()));
            }
            case WAR -> {
                sheet(m, x, z);
                m.about(x + 1.4, TOP, z, Math.toRadians(-14));
                m.box(x + 1, TOP, z - 0.35, 0.9, 7, 0.4, plain(STEEL));
                m.box(x - 0.8, 22, z - 0.6, 4.4, 0.9, 1, plain(BRASS));
                m.box(x + 0.9, 22.9, z - 0.5, 1.1, 3, 0.8, plain(RED));
                m.box(x + 0.8, 25.9, z - 0.6, 1.3, 1, 1, plain(GOLD));
                m.turn.identity();
                under.add(new Solid(x + 1, TOP, z - 0.4, x + 2.4, 26, z + 0.1));
            }
            case PAPER -> {
                m.box(x - 5, TOP, z - 4, 10, 0.25, 8, plain(PAPER));
                for (int i = 0; i < 4; i++) m.box(x - 4, TOP + 0.26, z - 2.8 + i * 1.5, i == 3 ? 4 : 8, 0.05, 0.45, plain(INK));
                m.box(x + 1.6, TOP + 0.2, z + 1.4, 2.2, 0.6, 2.2, plain(RED));
            }
        }
    }

    /** Coins on top of each other, none quite over the one below. */
    private static void stack(Maker m, double x, double z, int high, int seed, List<Solid> under) {
        Stuff gold = plain(GOLD), edge = plain(0xFFCF9A38);
        for (int j = 0; j < high; j++) {
            double off = ((seed * 7 + j * 5) % 5 - 2) * 0.09;
            m.box(x - 1.3 + off, TOP + j * 0.8, z - 1.3 - off, 2.6, 0.72, 2.6, j % 2 == 0 ? gold : edge);
        }
        under.add(new Solid(x - 1.3, TOP, z - 1.3, x + 1.3, TOP + high * 0.8, z + 1.3));
    }

    private static void sheet(Maker m, double x, double z) {
        m.box(x - 5.5, TOP, z - 4.5, 11, 0.25, 9, plain(PAPER));
        double[][] roads = {{-4, -3, 3, 0.5}, {-1, -2, 0.5, 4}, {0, 2, 3, 0.5}, {2.5, -3, 0.5, 3}, {-3.5, 1.5, 1, 1}};
        for (double[] r : roads) m.box(x + r[0], TOP + 0.26, z + r[1], r[2], 0.05, r[3], plain(INK));
    }

    /** An item's own picture. */
    private static TextureAtlasSprite icon(String item) {
        var mc = Minecraft.getInstance();
        return mc.getItemRenderer().getItemModelShaper().getItemModel(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)))
                .getParticleIcon(net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
    }

    /** The scales as they hang now: the lower pan is on the side that weighs more. */
    private List<Corner> scales() {
        Maker m = new Maker();
        Stuff brass = plain(BRASS), gold = plain(GOLD);
        m.box(-3, TOP, -3, 6, 1, 6, brass);
        m.box(-0.6, TOP + 1, -0.6, 1.2, 13, 1.2, brass);
        m.box(-1, TOP + 14, -1, 2, 1.6, 2, gold);
        m.about(0, TOP + 13, 0, -tip);
        m.box(-8, TOP + 12.6, -0.5, 16, 1, 1, gold);
        m.turn.identity();
        for (int side = -1; side <= 1; side += 2) {
            double x = side * 7.5 * Math.cos(tip), y = TOP + 13 - side * 7.5 * Math.sin(tip);
            double[][] cords = {{-1.8, 0}, {1.8, 0}, {0, 1.6}};
            for (double[] c : cords) m.box(x + c[0] - 0.12, y - 7, c[1] - 0.12, 0.25, 7, 0.25, brass);
            m.box(x - 2.8, y - 7.6, -2.8, 5.6, 0.7, 5.6, gold);
        }
        return m.out;
    }
}
