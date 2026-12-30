package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.genome.Genome;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pictures of whole creatures standing in the land they come from, each drawn once and kept. A few are made each frame, so that a full box opens at once and fills. */
public final class BodyStills {
    private BodyStills() {}

    private record Key(Genome genome, String land, int wide, int high) {}

    private static final int MOST = 80, EACH_FRAME = 3, FINER = 2, WIDEST = 512;

    private static final Map<Key, TextureTarget> KEPT = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, TextureTarget> e) {
            if (size() <= MOST) return false;
            e.getValue().destroyBuffers();
            return true;
        }
    };

    /** The frame pictures were last made in, by its time, and how many. */
    private static long frame;
    private static int made;

    /** Called once by a screen before it draws its pictures. */
    public static void frame() {
        frame = Util.getMillis();
        made = 0;
    }

    /** Sky at the top and over the ground, and the ground there and in front. */
    static int[] colours(String land) {
        return switch (land) {
            case "forest" -> new int[] {0xFF8DB4C4, 0xFFC5D6B8, 0xFF55803F, 0xFF3E6130};
            case "savanna" -> new int[] {0xFFD9B684, 0xFFF0DFB4, 0xFFB9A04E, 0xFF8F7838};
            case "jungle" -> new int[] {0xFF7DBFAF, 0xFFC4E0B0, 0xFF4C9440, 0xFF33702F};
            case "swamp" -> new int[] {0xFF7E9A92, 0xFFB4BE9A, 0xFF5E6B3C, 0xFF444F2E};
            case "peaks" -> new int[] {0xFF93A9C8, 0xFFD4DAE0, 0xFF8A978A, 0xFF69756C};
            case "desert" -> new int[] {0xFF9CC0DC, 0xFFF1E3BE, 0xFFD9C184, 0xFFB79C5F};
            case "badlands" -> new int[] {0xFFA9B6CC, 0xFFEFCFA6, 0xFFC0703C, 0xFF94512B};
            case "snow" -> new int[] {0xFFA6BFD8, 0xFFE8EEF2, 0xFFDDE6EC, 0xFFAFC2D0};
            case "sea" -> new int[] {0xFF4F9FC4, 0xFF2F7DA8, 0xFFC9B987, 0xFF97895F};
            case "caves" -> new int[] {0xFF2E3038, 0xFF4A4D56, 0xFF5B5D63, 0xFF3C3E45};
            case "nether" -> new int[] {0xFF4A1414, 0xFF8E3420, 0xFF6B2A2A, 0xFF431818};
            case "end" -> new int[] {0xFF17121F, 0xFF3A2E4C, 0xFFD8D9A2, 0xFFA3A470};
            default -> new int[] {0xFF9CC3E4, 0xFFD6E4D2, 0xFF7FA652, 0xFF5F8540};
        };
    }

    /** Draws one in the pose's own space; {@code dots}: how many of the screen's lie on one unit there. False while it isn't made yet: only the land shows. */
    static boolean draw(GuiGraphics g, Genome genome, String land, double x, double y, double wide, double high, double dots, float alpha) {
        double k = Math.min(FINER * dots, WIDEST / wide);
        Key key = new Key(genome, land, Math.max(16, (int) Math.round(wide * k)), Math.max(16, (int) Math.round(high * k)));
        TextureTarget it = KEPT.get(key);
        if (it == null) {
            if (made >= EACH_FRAME && Util.getMillis() - frame < 200) return false;
            made++;
            KEPT.put(key, it = FaceStills.paint(key.wide, key.high, p -> {
                land(p, land, 0, 0, key.wide, key.high);
                p.flush();
                CreaturePortrait.whole(p, genome, key.wide, key.high);
            }));
        }
        g.flush();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, it.getColorTextureId());
        RenderSystem.setShaderColor(alpha, alpha, alpha, 1); // the picture has no see-through of its own: paler is darker here
        var pose = g.pose().last().pose();
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        float x0 = (float) x, y0 = (float) y, x1 = (float) (x + wide), y1 = (float) (y + high);
        b.addVertex(pose, x0, y0, 0).setUv(0, 1);
        b.addVertex(pose, x0, y1, 0).setUv(0, 0);
        b.addVertex(pose, x1, y1, 0).setUv(1, 0);
        b.addVertex(pose, x1, y0, 0).setUv(1, 1);
        BufferUploader.drawWithShader(b.buildOrThrow());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        return true;
    }

    static void land(GuiGraphics g, String land, int x, int y, int wide, int high) {
        int[] c = colours(land);
        int line = y + (int) (high * 0.7);
        g.fillGradient(x, y, x + wide, line, c[0], c[1]);
        g.fillGradient(x, line, x + wide, y + high, c[2], c[3]);
    }

    public static void clear() {
        KEPT.values().forEach(TextureTarget::destroyBuffers);
        KEPT.clear();
    }
}
