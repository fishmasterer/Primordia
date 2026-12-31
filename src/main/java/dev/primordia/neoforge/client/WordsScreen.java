package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.CityKit;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A place with something to decide in it: a talk, a siege camp, a taken city. What can be done is a row of words along the bottom, in as many
 * rows as it takes. Under them is what the chosen one does, with nothing cut off, and the gold button that does it.
 */
abstract class WordsScreen extends PlaceScreen {
    static final int LINE = 12, WORDS = 14;
    /** The colour of a word that can't be done now. */
    static final int DIM = 0xFF8A7258;

    record Said(String text, int colour) {}

    /** What the chosen word does, in lines that fit. */
    private List<Said> does = List.of();
    private int rows = 1;
    /** How many rows of words stand under what is said. */
    private int below;

    /** Room left of the gold button that what is said keeps clear of. */
    double keep;

    WordsScreen(Component title) { super(title); }

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    @Override
    double factsY() { return h - 13 - LINE * Math.max(below > 0 ? 1 : 2, does.size()) - WORDS * below; }

    @Override
    double wordsY() { return factsY() - 17 - WORDS * (rows - 1); }

    @Override
    double shadeY() { return wordsY() - 18; }

    List<String> lines(String text, double room) {
        return text.isEmpty() ? List.of() : font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(q -> q.getString().strip()).toList();
    }

    /**
     * Lays out the bottom of the screen.
     *
     * @param words what can be done, and {@code right} what stands at the end of the first row, the last furthest right
     * @param gold  the button that does it, or null
     * @param says  what the chosen one does, a text for each colour
     */
    void lay(List<FinePress> words, List<FinePress> right, @Nullable FinePress gold, List<Said> says) { lay(words, right, gold, says, List.of()); }

    /** @param more words that stand under what is said, such as where to do what is chosen */
    void lay(List<FinePress> words, List<FinePress> right, @Nullable FinePress gold, List<Said> says, List<FinePress> more) {
        double beside = w - EDGE - (gold == null ? 0 : gold.wide() + 14) - keep, until = w - EDGE;
        List<Said> all = new ArrayList<>();
        for (Said s : says) for (String l : lines(s.text(), beside - EDGE)) all.add(new Said(l, s.colour()));
        does = all;
        for (FinePress b : right) until -= b.wide() + 13;
        List<double[]> at = wrapped(words, until), under = wrapped(more, beside);
        rows = words.isEmpty() ? 1 : 1 + (int) at.getLast()[1];
        below = more.isEmpty() ? 0 : 1 + (int) under.getLast()[1];
        for (int i = 0; i < words.size(); i++) addRenderableWidget(words.get(i)).at(at.get(i)[0], wordsY() + WORDS * at.get(i)[1]);
        for (int i = 0; i < more.size(); i++) addRenderableWidget(more.get(i)).at(under.get(i)[0], factsY() + LINE * Math.max(1, does.size()) + 1 + WORDS * under.get(i)[1]);
        double end = w - EDGE;
        for (FinePress b : right.reversed()) {
            end -= b.wide();
            addRenderableWidget(b).at(end, wordsY());
            end -= 13;
        }
        if (gold != null) addRenderableWidget(gold).at(w - EDGE - gold.wide(), h - 26);
    }

    /** Where each word goes in as many rows as it takes: {how far right, in which row}. */
    private static List<double[]> wrapped(List<FinePress> words, double until) {
        List<double[]> at = new ArrayList<>();
        double x = EDGE;
        int row = 0;
        for (FinePress b : words) {
            if (x > EDGE && x + b.wide() > until) {
                x = EDGE;
                row++;
            }
            at.add(new double[]{x, row});
            x += b.wide() + 13;
        }
        return at;
    }

    void does(Fine f) { for (int i = 0; i < does.size(); i++) f.say(Component.literal(does.get(i).text()), EDGE, factsY() + i * LINE, does.get(i).colour(), 0); }

    /** Something said, on a shade in the middle over the words: {@code n} of its lines, from {@code first}. */
    void aloud(Fine f, List<Said> said, int first, int n) {
        double wide = said.stream().mapToInt(s -> font.width(s.text())).max().orElse(0) + 12, x = (w - wide) / 2, y = wordsY() - 10 - 11 * n;
        f.box(x, y - 3, wide, 11 * n + 5, 0x96160F0B);
        for (int i = 0; i < n; i++) f.say(Component.literal(said.get(first + i).text()), x + 6, y + 11 * i, said.get(first + i).colour(), 0);
        if (n == said.size()) return;
        double high = 11 * n + 5, part = high * n / said.size(); // how far it has been read, at the side
        f.box(x + wide - 2, y - 3 + (high - part) * first / (said.size() - n), 2, part, SOFT);
    }

    /** One of the player's banners, from the spot its foot is on, towards the viewer. */
    void banner(PoseStack pose, Vec3 cam, MultiBufferSource buffers, Vec3 at, double[] dir, int colour) {
        BlockState pole = Blocks.DARK_OAK_LOG.defaultBlockState(), cloth = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(CityKit.nearestColour(colour) + "_wool")).defaultBlockState(),
                sign = (cloth.is(Blocks.WHITE_WOOL) ? Blocks.GRAY_WOOL : Blocks.WHITE_WOOL).defaultBlockState();
        int light = begin(pose, cam, at, dir);
        block(pose, buffers, light, pole, -0.09, 0, -0.09, 0.18, 4, 0.18);
        block(pose, buffers, light, pole.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), -0.75, 3.7, 0.09, 1.5, 0.14, 0.14);
        block(pose, buffers, light, cloth, -0.65, 1.7, 0.13, 1.3, 2, 0.06);
        block(pose, buffers, light, sign, -0.3, 2.4, 0.19, 0.6, 0.6, 0.02);
        pose.popPose();
    }

    /** From here on x is to the right and z to the viewer, from that spot. The light there. */
    int begin(PoseStack pose, Vec3 cam, Vec3 at, double[] dir) {
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir[0], dir[1]))));
        return light(at.add(0, 1.2, 0));
    }

    /** The light at a spot of the picture. */
    int light(Vec3 at) { return LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at)); }

    /** Names keep off the lines at the top. */
    @Override
    boolean words(double x, double y, double wide) { return corners(x, y, wide); }
}
