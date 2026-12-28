package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ground.ShaderPack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The world's bodies, kept as the game hands them over one by one and drawn together once it has handed over the last
 * (after the entities). A town at 35 frames a second (spark, Dec 2026) spent a quarter of each frame building
 * poses one after another and a twentieth sending a few boxes to the graphics card three times for each body. Here the poses that
 * have to be built are built on several threads at once, and then every body's plain boxes are sent together, then the boxes of each
 * skin, and so on.
 *
 * <p>Only bodies of the world's own picture wait: those that come between its blocks and the end of its entities, into the buffers the
 * game draws its entities from. A body in a menu, a picture, an outline or a shader pack's passes is drawn at once as it always was,
 * and so is every body if {@code bodyQueue} is off or the end of the entities was once not told to us.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BodyQueue {
    private BodyQueue() {}

    /**
     * Before anybody else is told that the entities are done: what others draw then goes over the bodies, or under them
     * ({@code Grounding}'s shadows and coats), and must find them drawn.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) open = true;
        else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) flush();
    }

    /** Fewer poses than this are built one after another: handing them out costs more than it saves. */
    static final int WORTH_SHARING = 4;

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final List<CreatureRenderer.Body> BODIES = new ArrayList<>();
    private static final List<Runnable> AFTER = new ArrayList<>();
    private static boolean open, broken;
    private static ExecutorService helpers;
    private static int helperCount, failed;

    /** A frame begins. Bodies still here were never drawn: whoever draws the world doesn't tell us where its entities end, so none waits again. */
    static void frame() {
        open = false;
        if (BODIES.isEmpty() && AFTER.isEmpty()) return;
        BODIES.clear();
        AFTER.clear();
        if (!broken) LOG.warn("Creatures waited to be drawn and the end of the world's entities never came: they are drawn one by one from now on.");
        broken = true;
    }

    static boolean takes(CreatureRenderer.Body b) {
        return b.given == null && waits(b.buffers);
    }

    /** Whether what is drawn into these buffers now is of the world's own picture, whose bodies wait. */
    private static boolean waits(MultiBufferSource buffers) {
        return open && !broken && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
                && PrimordiaConfig.get(PrimordiaClientConfig.BODY_QUEUE) && !ShaderPack.on();
    }

    static void add(CreatureRenderer.Body b) { BODIES.add(b); }

    /**
     * Draws what goes over a body after it: its wish, a player's name. If bodies wait, it waits behind them, so that it is still
     * drawn after the body it belongs to; else it is drawn now. The stack is as it was when this was called.
     */
    static void after(PoseStack stack, MultiBufferSource buffers, Consumer<PoseStack> draw) {
        if (!waits(buffers)) {
            draw.accept(stack);
            return;
        }
        PoseStack own = new PoseStack();
        own.mulPose(stack.last().pose());
        own.last().normal().set(stack.last().normal());
        AFTER.add(() -> draw.accept(own));
    }

    /** The world's entities have all come: the bodies that waited are drawn. */
    static void flush() {
        open = false; // whatever draws a body from here on, or from within these, is drawn at once
        if (BODIES.isEmpty() && AFTER.isEmpty()) return;
        List<CreatureRenderer.Body> all = new ArrayList<>(BODIES);
        BODIES.clear();
        build(all);
        for (CreatureRenderer.Body b : all) b.place();
        for (CreatureRenderer.Body b : all) b.items();
        for (CreatureRenderer.Body b : all) b.plain();
        // Bodies of one skin together, in the order the skins first came.
        Map<ResourceLocation, List<CreatureRenderer.Body>> skins = new LinkedHashMap<>();
        for (CreatureRenderer.Body b : all) skins.computeIfAbsent(b.look == null ? null : b.look.atlas(), k -> new ArrayList<>()).add(b);
        for (List<CreatureRenderer.Body> alike : skins.values()) for (CreatureRenderer.Body b : alike) b.skinned();
        for (List<CreatureRenderer.Body> alike : skins.values()) for (CreatureRenderer.Body b : alike) b.glow();
        for (CreatureRenderer.Body b : all) b.rest();
        List<Runnable> after = new ArrayList<>(AFTER);
        AFTER.clear();
        for (Runnable r : after) r.run();
        Minecraft.getInstance().renderBuffers().bufferSource().endLastBatch(); // as it was when the last body had been drawn: nothing of them still waits in the buffer
    }

    /** Builds the poses that have to be built, on this thread and its helpers at once. This thread goes on only when all are done. */
    private static void build(List<CreatureRenderer.Body> all) {
        List<CreatureRenderer.Body> need = new ArrayList<>();
        for (CreatureRenderer.Body b : all) if (b.posed == null) need.add(b);
        int n = need.size(), threads = Math.min(helpers(), n / 2);
        if (n < WORTH_SHARING || threads < 1 || failed >= 3 || !PrimordiaConfig.get(PrimordiaClientConfig.BODY_THREADS)) {
            for (CreatureRenderer.Body b : need) b.posed = b.build();
            return;
        }
        MeshLod.Posed[] built = new MeshLod.Posed[n];
        AtomicInteger next = new AtomicInteger(), wrong = new AtomicInteger();
        Runnable work = () -> {
            for (int i = next.getAndIncrement(); i < n; i = next.getAndIncrement()) {
                try {
                    built[i] = need.get(i).build();
                } catch (Throwable e) { // an Error too: the pose is built again where it can be seen to fail
                    if (wrong.getAndIncrement() == 0) LOG.warn("A creature's pose could not be built beside the others, and is built again by itself", e);
                }
            }
        };
        CountDownLatch done = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) helpers.execute(() -> {
            try {
                work.run();
            } finally {
                done.countDown();
            }
        });
        work.run();
        boolean waited = false;
        while (true) {
            try {
                done.await();
                break;
            } catch (InterruptedException e) {
                waited = true;
            }
        }
        if (waited) Thread.currentThread().interrupt();
        if (wrong.get() > 0 && ++failed == 3) LOG.warn("Creatures' poses failed beside one another in three frames: they are built one after another from now on.");
        for (int i = 0; i < n; i++) need.get(i).posed = built[i] != null ? built[i] : need.get(i).build();
    }

    /** How many threads help this one, and that they are there. */
    private static int helpers() {
        if (helpers == null) {
            helperCount = Math.max(0, Math.min(5, Runtime.getRuntime().availableProcessors() - 3));
            if (helperCount > 0) {
                AtomicInteger named = new AtomicInteger();
                helpers = Executors.newFixedThreadPool(helperCount, r -> {
                    Thread t = new Thread(r, "Primordia body " + named.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                });
            }
        }
        return helperCount;
    }
}
