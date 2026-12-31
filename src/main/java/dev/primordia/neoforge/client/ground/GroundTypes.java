package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.primordia.core.ground.FootStamp;
import dev.primordia.neoforge.Primordia;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.Random;
import java.util.function.Function;
import java.util.function.IntBinaryOperator;

/** How marks on the ground and on bodies are drawn, all with the game's own shaders, and the small pictures they use, made once. */
final class GroundTypes extends RenderType {
    private GroundTypes(String name, VertexFormat format, VertexFormat.Mode mode, int size, boolean crumbles, boolean sorts, Runnable on, Runnable off) {
        super(name, format, mode, size, crumbles, sorts, on, off);
    }

    /** Rows of the print sheet's rings under the feet: {@link #RINGS} rings of growing size, for ripples. */
    static final int RINGS = 16, SHEET_H = FootStamp.SHEET_H + FootStamp.CELL;
    /** The pictures on bodies repeat after this many pixels. */
    static final int REPEAT = 64;

    private static ResourceLocation plain, prints, grime, scratches, worn, things;

    /** One white pixel: a shadow's pieces are cut to the pixel already. */
    static ResourceLocation plain() {
        return plain != null ? plain : (plain = picture("ground_plain", 1, 1, (x, y) -> -1));
    }

    static ResourceLocation prints() {
        return prints != null ? prints : (prints = picture("ground_prints", FootStamp.SHEET_W, SHEET_H, (x, y) -> {
            if (y >= FootStamp.SHEET_H) {
                double r = 1 + (x / FootStamp.CELL) * 0.42, d = Math.hypot(x % FootStamp.CELL - 7.5, y % FootStamp.CELL - 7.5);
                return Math.abs(d - r) < 0.55 ? -1 : 0;
            }
            int depth = FootStamp.depth(x, y);
            return depth == 0 ? 0 : depth == 1 ? 0x8CFFFFFF : -1;
        }));
    }

    /** Worn ground, over 4 by 4 blocks and then again; each step of wear, one under the other, leaves less of what grew there. */
    static ResourceLocation worn() {
        if (worn != null) return worn;
        Random r = new Random(23);
        double[] rough = new double[REPEAT * REPEAT / 16], fine = new double[REPEAT * REPEAT];
        for (int i = 0; i < rough.length; i++) rough[i] = r.nextDouble();
        for (int i = 0; i < fine.length; i++) fine[i] = r.nextDouble();
        double[] keep = {0.3, 0.45, 0.62, 0.86};
        return worn = picture("ground_worn", REPEAT, REPEAT * keep.length, (x, y) -> {
            int row = y % REPEAT, at = row * REPEAT + x;
            if (0.55 * rough[row / 4 * (REPEAT / 4) + x / 4] + 0.45 * fine[row / 2 * 2 * REPEAT + x / 2 * 2] > keep[y / REPEAT]) return 0;
            int grey = 200 + (int) (fine[at] * 4) * 18;
            return 0xFF000000 | grey << 16 | grey << 8 | grey;
        });
    }

    /** What lies on or is cut in one block's face: pictures side by side. */
    static final int CLAWS = 0, BONES = 1, BONE_KINDS = 3, THINGS = BONES + BONE_KINDS;

    private static final String[][] THING = {
            {"................", "..#.............", "..#...#.........", "..##..#....#....", "...#..##...#....", "...#...#...##...", "...##..#....#...", "....#..##...#...",
                    "....#...#...##..", "....##..#....#..", ".....#..##...#..", ".....#...#...##.", "......#..#....#.", ".........##...#.", "..........#.....", "................"},
            {"................", "................", ".....####.......", "....######......", "....#.##.#......", "....######..#...", ".....#++#..#+#..", "......##....#...",
                    ".....#..#...+...", "....+####+..#...", "......##....+...", "....+####+.#+#..", "......##....#...", ".....+##+.......", "................", "................"},
            {"................", "..##............", "..+#+...........", "....+#..#..#....", ".....+##+##+#...", "......+#..#..#..", ".....#.+##+##+..", ".....#..#+#..#..",
                    "......#.#.+##...", "........#..#+#..", "...........#.+#.", "..............##", "...##...........", "..#++##.........", "...##.+##.......", "................"},
            {"................", "................", "...........##...", "..........+##...", ".........+#+....", "........+#......", ".......+#.......", "...##.+#........",
                    "...##+#....###..", "....#+....#####.", ".........#.#.##.", ".........#####..", "..........#+#...", "...#+#+#........", "................", "................"}};

    static ResourceLocation things() {
        return things != null ? things : (things = picture("ground_things", 16 * THINGS, 16, (x, y) -> switch (THING[x / 16][y].charAt(x % 16)) {
            case '#' -> -1;
            case '+' -> 0xFFB4B4B4;
            default -> 0;
        }));
    }

    /** Mud, snow and dust: blotches, thick and thin. */
    static ResourceLocation grime() {
        if (grime != null) return grime;
        Random r = new Random(41);
        double[] rough = new double[256], fine = new double[REPEAT * REPEAT];
        for (int i = 0; i < rough.length; i++) rough[i] = r.nextDouble();
        for (int i = 0; i < fine.length; i++) fine[i] = r.nextDouble();
        return grime = picture("body_grime", REPEAT, REPEAT, (x, y) -> {
            double v = 0.6 * rough[(y / 4) * 16 + x / 4] + 0.4 * fine[y * REPEAT + x];
            return v < 0.22 ? 0 : (int) (255 * Mth.clamp(0.45 + v * 0.75, 0, 1)) << 24 | 0xFFFFFF;
        });
    }

    private static final java.util.Map<Integer, ResourceLocation> WARNINGS = new java.util.HashMap<>();
    /** A warning's picture reaches this much further than the blow, so that its corners stay on it when it is turned. */
    static final double WARN_ROOM = 1.45;

    /**
     * The ground a blow will hit, as a piece of a round of {@code angle} degrees about straight up in the picture.
     *
     * @param full filled in, or else only its edge
     */
    static ResourceLocation warning(int angle, boolean full) {
        return WARNINGS.computeIfAbsent(angle * 2 + (full ? 1 : 0), k -> picture("ground_warning_" + k, 64, 64, (x, y) -> {
            double dx = (x - 31.5) / 32 * WARN_ROOM, dy = (31.5 - y) / 32 * WARN_ROOM, r = Math.hypot(dx, dy), px = WARN_ROOM / 32;
            double off = Math.toDegrees(Math.abs(Math.atan2(dx, dy))) - angle / 2.0;
            if (r > 1 || angle < 360 && off > 0) return 0;
            if (full) return -1;
            boolean rim = r > 1 - 1.6 * px, side = angle < 360 && Math.toRadians(-off) * r < 1.6 * px;
            return rim || side ? -1 : 0;
        }));
    }

    @org.jetbrains.annotations.Nullable private static ResourceLocation soft;

    /** A round light that fades to nothing at its edge, for what adds its colour to what is behind it: black where there is none. */
    static ResourceLocation soft() {
        if (soft != null) return soft;
        return soft = picture("soft_light", 64, 64, (x, y) -> {
            double k = Math.max(0, 1 - Math.hypot(x - 31.5, y - 31.5) / 31.5);
            int v = (int) (255 * k * k * (3 - 2 * k));
            return 0xFF000000 | v << 16 | v << 8 | v;
        });
    }

    /** Short slanting cuts. */
    static ResourceLocation scratches() {
        if (scratches != null) return scratches;
        int[] at = new int[REPEAT * REPEAT];
        Random r = new Random(7);
        for (int n = 0; n < 34; n++) {
            int x = r.nextInt(REPEAT), y = r.nextInt(REPEAT), len = 3 + r.nextInt(4), way = r.nextInt(4) == 0 ? -1 : 1;
            for (int i = 0; i < len; i++) at[Math.floorMod(y + i, REPEAT) * REPEAT + Math.floorMod(x + way * (i + 1) / 2, REPEAT)] = i == 0 || i == len - 1 ? 0x90FFFFFF : -1;
        }
        return scratches = picture("body_scratches", REPEAT, REPEAT, (x, y) -> at[y * REPEAT + x]);
    }

    private static ResourceLocation picture(String name, int w, int h, IntBinaryOperator argb) {
        NativeImage n = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) n.setPixelRGBA(x, y, argb.applyAsInt(x, y)); // white with alpha: the byte order doesn't matter
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "made/" + name);
        Minecraft.getInstance().getTextureManager().register(at, new DynamicTexture(n));
        return at;
    }

    /**
     * A second coat over a body that was just drawn: the same shader as the body's, so the same depth to the last bit, and only
     * where the body itself was drawn.
     */
    /**
     * Plants that are seen through ({@code LivePlants.clearView}): the land's own pictures, mixed with what is behind them. Nothing of them is
     * written to the depth: the game's own translucent type writes even their empty pixels there, and a chest, a sign or water drawn after
     * them was then hidden behind grass that was hardly to be seen.
     */
    static final RenderType THINNED = create("primordia_thinned_plants", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 4096, false, true,
            CompositeState.builder().setShaderState(RENDERTYPE_TRANSLUCENT_SHADER).setTextureState(BLOCK_SHEET_MIPPED).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(LIGHTMAP).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    static final Function<ResourceLocation, RenderType> COAT = Util.memoize(t -> create("primordia_body_coat", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, false,
            CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER).setTextureState(new TextureStateShard(t, false, false)).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).setWriteMaskState(COLOR_WRITE).setDepthTestState(EQUAL_DEPTH_TEST)
                    .createCompositeState(false)));
}
