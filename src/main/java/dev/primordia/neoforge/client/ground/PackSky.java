package dev.primordia.neoforge.client.ground;

import dev.primordia.neoforge.Primordia;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod's own skies while a shader pack is on ({@link PackPicture}): space, and what hangs in a planet's sky. A pack takes each shape
 * drawn as sky for a piece of its own Overworld sky and paints it so, whatever its colour, which left planets as see-through discs. Whoever draws a sky asks
 * {@link #on} and gives what it would have drawn to {@link #paint} instead.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PackSky {
    private PackSky() {}

    /** How much of the pack's own sky is left. */
    public enum Over {
        /** All but what is drawn: the pack's clouds pass before it. */
        SKY,
        /** All but what is drawn, which is before the clouds too: the land under a ship. */
        CLOUDS,
        /** Nothing: there is no air. */
        ALL
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final PackPicture PICTURE = new PackPicture();
    private static final List<Runnable> WAITING = new ArrayList<>();
    private static Over over = Over.SKY;
    private static boolean painting, broken;

    /** Whether skies are to be given to {@link #paint}. */
    public static boolean on() {
        return !broken && ShaderPack.on();
    }

    /** Whether what is drawn now goes into the picture. */
    public static boolean painting() {
        return painting;
    }

    /** Draws this as soon as the game's own sky is done, after what was given before it. */
    public static void paint(Over how, Runnable what) {
        WAITING.add(what);
        if (how.ordinal() > over.ordinal()) over = how;
    }

    /** How far the pack leans the sun's path, in degrees: its light and shadows come from there. */
    public static float lean() {
        return ShaderPack.sunLean();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            PICTURE.drop();
            if (!WAITING.isEmpty()) safely(PackSky::draw);
        } else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL && PICTURE.drawn()) safely(PICTURE::add);
    }

    private static void draw() {
        List<Runnable> all = List.copyOf(WAITING);
        WAITING.clear();
        painting = true;
        try {
            PICTURE.begin();
            all.forEach(Runnable::run);
            if (over == Over.ALL) PackPicture.fill();
        } finally {
            painting = false;
            PICTURE.end();
        }
        if (over == Over.SKY) PICTURE.lay(PackPicture.FAR, false);
    }

    /** All that is solid is drawn and the pack has lit it and made its clouds: glass, water and flames come next ({@code PackSkyMixin}). */
    public static void solidDone() {
        if (PICTURE.drawn()) safely(() -> {
            if (over != Over.SKY) PICTURE.lay(PackPicture.FAR, false);
            PICTURE.hide(PackPicture.FAR, false);
        });
    }

    private static void safely(Runnable what) {
        try {
            what.run();
        } catch (RuntimeException x) {
            LOG.error("The sky could not be drawn beside the shader pack's; the pack draws it from now on", x);
            broken = true;
            PICTURE.close();
        }
        if (!PICTURE.drawn()) over = Over.SKY;
    }
}
