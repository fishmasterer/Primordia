package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.civ.war.YardSearch;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * A view that moves through the real camp while a screen of the tribe is open (docs/tribe-screens.md): from one {@link CampShots.Shot} to
 * the next. It can stand creatures in places of their own for the picture, with the real ones left out meanwhile, and says where a
 * spot of the world is on the screen. The player stays where they are. It all ends with the screen ({@link Shown}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CampView {
    private CampView() {}

    /** A screen this view is open behind. */
    public interface Shown {}

    /** Somebody standing in the picture: whose body, where its feet are, which way it looks and how large it is. */
    public record Stands(CreatureEntity body, Vec3 at, float yaw, float scale, @Nullable Walk walk, @Nullable java.util.function.Supplier<Shows> shows) {
        public Stands(CreatureEntity body, Vec3 at, float yaw, float scale, @Nullable Walk walk) { this(body, at, yaw, scale, walk, null); }

        public Stands(CreatureEntity body, Vec3 at, float yaw, float scale) { this(body, at, yaw, scale, null); }

        Stands going(Walk walk) { return new Stands(body, at, yaw, scale, walk, shows); }

        /** The same, and it shows what it thinks. */
        Stands showing(java.util.function.Supplier<Shows> what) { return new Stands(body, at, yaw, scale, walk, what); }
    }

    /** What somebody shows with their body: how it is held, the eyes, and how far it has turned from where it looks, in degrees. */
    public record Shows(dev.primordia.core.anim.FightPose pose, dev.primordia.core.look.Quirks.Eye eyes, float turned) {}

    /** The eyes of the one who is drawn now, or null for their own. */
    @Nullable static dev.primordia.core.look.Quirks.Eye eyes;

    /** On the way to where it stands: from where, since when and for how long, in milliseconds. */
    public record Walk(Vec3 from, long since, long takes) {
        /** For somebody who goes at a brisk pace, but is never long about it. */
        static Walk now(Vec3 from, Vec3 to) { return new Walk(from, Util.getMillis(), (long) Mth.clamp(from.distanceTo(to) / PACE * 1000, 250, 2200)); }

        double gone() { return Mth.clamp((Util.getMillis() - since) / (double) takes, 0, 1); }
    }

    /** How fast somebody walks to another place in the picture, in blocks a second, and how many steps that is for a body one block large. */
    private static final double PACE = 6, STEPS = 1.1;

    /** Something more in the picture, drawn after those who stand in it. The pose is the camera's. */
    public interface More { void draw(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers); }

    /** How long the view takes from one place to the next, in milliseconds. */
    private static final long GLIDE = 750;
    /** A picture further off than this is cut to, and not flown to. */
    private static final double FAR = 128;

    @Nullable private static Vec3 eye, at, fromEye, fromAt;
    private static double fov, fromFov;
    private static long since;
    private static List<Stands> cast = List.of();
    private static Set<Integer> left = Set.of();
    private static List<GhostBlocks.Ghost> ghost = List.of();
    @Nullable private static More more;
    /** Whether the Totem's crossbeam is left out, for a page that is about the ground behind it. */
    private static boolean noBeam;

    /** Whether the view is in the camp. */
    public static boolean on() {
        return eye != null && Minecraft.getInstance().screen instanceof Shown;
    }

    /** Whether the view is a picture of a place: marks that lead a player through the world have no business in it, and its zoom makes them huge. */
    public static boolean picture() {
        return on() || WonField.on();
    }

    /** Where the view was when its screen closed, and when: one that opens in its place at once goes on from there. */
    @Nullable private static Vec3 lastEye, lastAt;
    private static double lastFov;
    private static long leftAt;

    public static void end() {
        if (eye != null) {
            double k = gone();
            lastEye = fromEye.lerp(eye, k);
            lastAt = fromAt.lerp(at, k);
            lastFov = Mth.lerp(k, fromFov, fov);
            leftAt = Util.getMillis();
        }
        eye = at = fromEye = fromAt = null;
        cast = List.of();
        left = Set.of();
        ghost = List.of();
        ghostTint = 0xFFFFFF;
        more = null;
        light = null;
        noBeam = noSmoke = false;
        pointed = null;
        HELD.clear();
        LIT.clear();
    }

    /** The view ends with the last screen of it. A screen is told that it closes while it is still the one shown, so it can't end the view itself. */
    @SubscribeEvent
    public static void over(ClientTickEvent.Post e) {
        if (eye != null && !(Minecraft.getInstance().screen instanceof Shown)) end();
    }

    /** Moves to a shot. The first one is reached from the player's own eyes. */
    public static void to(CampShots.Shot s) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 e = vec(s.eye()), a = vec(s.at());
        if (e.equals(eye) && a.equals(at)) return;
        if (on()) {
            double k = gone();
            fromEye = fromEye.lerp(eye, k);
            fromAt = fromAt.lerp(at, k);
            fromFov = Mth.lerp(k, fromFov, fov);
        } else if (lastEye != null && Util.getMillis() - leftAt < 400) {
            fromEye = lastEye;
            fromAt = lastAt;
            fromFov = lastFov;
        } else {
            Camera c = mc.gameRenderer.getMainCamera();
            fromEye = c.getPosition();
            fromAt = fromEye.add(new Vec3(c.getLookVector()).scale(e.distanceTo(a)));
            fromFov = mc.options.fov().get();
        }
        if (fromEye.distanceTo(e) > FAR) {
            jump(s);
            return;
        }
        eye = e;
        at = a;
        fov = s.fov();
        since = Util.getMillis();
    }

    /** Who stands in the picture, and the ids of the real creatures left out of it. */
    public static void cast(List<Stands> who, Set<Integer> without) {
        cast = List.copyOf(who);
        left = Set.copyOf(without);
        for (Stands s : who) HELD.remove(s.body()); // it stands somewhere else now
    }

    /** A building shown see-through. */
    public static void ghost(List<GhostBlocks.Ghost> blocks) { ghost(blocks, 0xFFFFFF); }

    /** A building shown see-through in a colour. */
    static void ghost(List<GhostBlocks.Ghost> blocks, int tint) {
        ghost = blocks;
        ghostTint = tint;
    }

    private static int ghostTint = 0xFFFFFF;

    /** Whether the smoke of campfires is left out, for a page that has people standing behind the fire. */
    private static boolean noSmoke;

    static void withoutSmoke(boolean on) { noSmoke = on; }

    /** For {@code CampSmokeMixin}. */
    public static boolean noSmoke() { return noSmoke && on(); }

    static void withoutBeam(boolean on) { noBeam = on; }

    static boolean noBeam() { return noBeam && on(); }

    /** Goes straight to a shot, as while the ground is dragged. */
    static void jump(CampShots.Shot s) {
        eye = fromEye = vec(s.eye());
        at = fromAt = vec(s.at());
        fov = fromFov = s.fov();
        since = 0;
    }

    public static void more(@Nullable More what) { more = what; }

    /** The light in a picture that has ground of its own, or null for that of the world. */
    @Nullable private static ToIntFunction<Vec3> light;

    static void light(@Nullable ToIntFunction<Vec3> of) { light = of; }

    private static int lit(Minecraft mc, Vec3 at) { return light != null ? light.applyAsInt(at) : LevelRenderer.getLightColor(mc.level, BlockPos.containing(at)); }

    /** Whether a real creature is left out of the picture. */
    static boolean without(Entity e) { return on() && (left.contains(e.getId()) || inTheWay(e) || e instanceof CreatureEntity c && HELD.containsKey(c)); }

    /** Whether somebody stands large between the viewer and what is looked at. */
    private static boolean inTheWay(Entity e) {
        double half = (e instanceof CreatureEntity c ? PlaceScreen.size(c) : Math.max(e.getBbHeight(), e.getBbWidth())) / 2;
        Vec3 m = e.getBoundingBox().getCenter();
        return CampShots.inTheWay(new double[]{eye.x, eye.y, eye.z}, new double[]{at.x, at.y, at.z}, fov, new double[]{m.x, m.y, m.z}, half);
    }

    /** Other players and animals too. The player's own body doesn't show at all ({@code CameraMixin}): a page that has them in it stands one there. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void player(RenderPlayerEvent.Pre e) {
        if (on() && (e.getEntity() == Minecraft.getInstance().player || inTheWay(e.getEntity()))) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void animal(RenderLivingEvent.Pre<?, ?> e) {
        if (without(e.getEntity())) e.setCanceled(true);
    }

    /** Whether somebody isn't in the picture at all, and not only drawn elsewhere. */
    static boolean hidden(CreatureEntity c) { return !HELD.containsKey(c) && without(c); }

    // ---- who is pointed at -----------------------------------------------------------------------------------------------

    /** Somebody out in the camp who stopped to look at the viewer: where, and since when it has been let go again, or 0. */
    private static final class Held {
        Vec3 at;
        float yaw;
        long let;
    }

    /** How fast somebody catches up with where they really are, in blocks a second, and the longest that takes, in milliseconds. */
    private static final double CATCH_UP = 6;
    private static final long LONGEST = 900;

    @Nullable private static CreatureEntity pointed;
    private static final Map<CreatureEntity, Held> HELD = new HashMap<>();
    /** How brightly each is lit for being pointed at, 0 to 1. */
    private static final Map<CreatureEntity, Double> LIT = new HashMap<>();
    private static long drawn;

    /**
     * Who the mouse is over, or null. They brighten, and somebody who was walking about stands still and looks at the viewer. That is only so in
     * this picture: the real one goes on with its work, and the picture catches up with it afterwards.
     */
    static void point(@Nullable CreatureEntity who) {
        if (who == pointed) return;
        Held was = pointed == null ? null : HELD.get(pointed);
        if (was != null) was.let = Util.getMillis();
        pointed = who;
        if (who == null) return;
        LIT.putIfAbsent(who, 0.0);
        if (left.contains(who.getId()) || cast.stream().anyMatch(s -> s.body() == who)) return; // it stands still already
        Vec3 now = where(who, partial());
        Held h = HELD.computeIfAbsent(who, z -> new Held());
        h.yaw = h.at == null ? who.yBodyRot : h.yaw;
        h.at = now;
        h.let = 0;
    }

    private static float partial() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    /** Where somebody is in the picture. */
    static Vec3 where(CreatureEntity c, float pt) {
        Held h = HELD.get(c);
        Vec3 real = c.getPosition(pt);
        return h == null ? real : h.let == 0 ? h.at : h.at.lerp(real, caughtUp(h, real));
    }

    private static double caughtUp(Held h, Vec3 real) {
        return Ease.soft(0, (long) Mth.clamp(h.at.distanceTo(real) / CATCH_UP * 1000, 150, LONGEST), Util.getMillis() - h.let);
    }

    private static void drawHeld(Minecraft mc, Vec3 cam, PoseStack pose, MultiBufferSource buffers) {
        long now = Util.getMillis(), gone = Math.min(100, now - drawn);
        drawn = now;
        LIT.replaceAll((c, lit) -> lit + ((c == pointed ? 1 : 0) - lit) * Math.min(1, gone / 90.0));
        LIT.entrySet().removeIf(e -> e.getKey() != pointed && e.getValue() < 0.01);
        HELD.keySet().removeIf(Entity::isRemoved);
        float pt = partial();
        for (var it = HELD.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            CreatureEntity c = e.getKey();
            Held h = e.getValue();
            Vec3 at = where(c, pt);
            float to = h.let != 0 ? Mth.rotLerp(pt, c.yBodyRotO, c.yBodyRot) : (float) CampShots.facing(new double[]{at.x, at.y, at.z}, new double[]{cam.x, cam.y, cam.z});
            h.yaw = Mth.rotLerp(Math.min(1, gone / 140f), h.yaw, to);
            TroopLooks.Look look = TroopLooks.of(c);
            float scale = c.getScale() * c.getAgeScale() * (look == null ? 1 : (float) look.body().size());
            stand(mc, new Stands(c, at, h.yaw, scale), h.let == 0 ? null : c.motion(pt), cam, pose, buffers);
            if (h.let != 0 && caughtUp(h, c.getPosition(pt)) >= 1) it.remove();
        }
    }

    /** The shot if nothing is in its way, or as much nearer as it must be; {@link #shows} says how good that is. */
    static CampShots.Shot fit(CampShots.Shot s) {
        Vec3 a = vec(s.at()), e = vec(s.eye());
        double share = Math.max(0.2, share(s));
        Vec3 in = share >= 1 ? e : a.add(e.subtract(a).scale(share));
        return new CampShots.Shot(new double[]{in.x, in.y, in.z}, s.at(), s.fov());
    }

    /** How much of what should be seen is, 0 to 1. Leaves and grass right before the viewer count against a shot. */
    static double shows(CampShots.Shot s, List<Vec3> what) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || what.isEmpty()) return 1;
        Vec3 e = vec(s.eye());
        int seen = 0;
        for (Vec3 w : what)
            if (mc.level.clip(new ClipContext(e, w, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS
                    && mc.level.getBlockState(BlockPos.containing(w)).getCollisionShape(mc.level, BlockPos.containing(w)).isEmpty()) seen++;
        double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        // At a Nest on the sea floor the rays go through water, which is nothing solid.
        return (double) seen / what.size() - 1.2 * near(s) - 0.5 * YardSearch.clutter(s, aspect, GROUND);
    }

    /** The world as {@link YardSearch} asks about it. */
    static final YardSearch.Ground GROUND = new YardSearch.Ground() {
        @Override
        public double floor(double[] at) { return CampView.floor(at).y; }

        @Override
        public boolean stands(double[] at) {
            var level = Minecraft.getInstance().level;
            BlockPos p = BlockPos.containing(at[0], at[1] + 0.6, at[2]);
            return floored(new Vec3(at[0], at[1], at[2])) && level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                    && (Minecraft.getInstance().player.isUnderWater() || !level.getFluidState(p).is(FluidTags.WATER) && !level.getFluidState(p.below()).is(FluidTags.WATER));
        }

        @Override
        public boolean open(double[] a, double[] b) { return clear(a, b); }
    };

    /** Whether nothing solid is between two spots. */
    static boolean clear(double[] a, double[] b) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level.clip(new ClipContext(vec(a), vec(b), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    /** How full it is right before the viewer of a shot, 0 to 1. */
    static double near(CampShots.Shot s) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 e = vec(s.eye()), ahead = vec(s.at()).subtract(e).normalize();
        // Spots spread over the picture, one to three blocks off.
        Vec3 right = ahead.cross(new Vec3(0, 1, 0)).normalize(), up = right.cross(ahead);
        boolean wet = mc.level.getFluidState(BlockPos.containing(vec(s.at()).add(0, 0.5, 0))).is(FluidTags.WATER);
        int near = 0, all = 0;
        for (int far = 1; far <= 3; far++) for (int x = -2; x <= 2; x++) for (int y = -1; y <= 1; y++) {
            all++;
            var there = mc.level.getBlockState(BlockPos.containing(e.add(ahead.add(right.scale(x * 0.38)).add(up.scale(y * 0.42)).scale(far))));
            // At a Nest on the sea floor there is water all round, and that is nothing in the way.
            if (!there.isAir() && !(wet && there.getBlock() instanceof LiquidBlock)) near++;
        }
        return (double) near / all;
    }

    /** How much of the way from what is looked at to the viewer is open, 0 to 1. */
    private static double share(CampShots.Shot s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return 1;
        Vec3 a = vec(s.at()).add(0, 0.6, 0), e = vec(s.eye());
        double all = a.distanceTo(e);
        // From the viewer's side: a hut or the Totem right at what is looked at is part of the picture, not in its way.
        Vec3 near = a.lerp(e, Math.min(0.5, 2.5 / all));
        HitResult hit = mc.level.clip(new ClipContext(near, e, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? 1 : Math.max(0, a.distanceTo(hit.getLocation()) - 0.4) / all;
    }

    // ---- what is there, and how light it is ------------------------------------------------------------------------------

    /**
     * Whether the land round a spot is here to be seen. The game's own {@code hasChunkAt} always says yes on this side, and a view of land
     * that was never sent shows nothing but the sky.
     */
    static boolean here(BlockPos at) {
        var chunks = Minecraft.getInstance().level.getChunkSource();
        int x = SectionPos.blockToSectionCoord(at.getX()), z = SectionPos.blockToSectionCoord(at.getZ());
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!chunks.hasChunk(x + dx, z + dz)) return false;
        return true;
    }

    /** How far down the ground is looked for under somebody in the air. */
    private static final int DROP = 96;

    /** The ground the player is over: right under their feet, or further down for somebody who flies, falls or swims. Their own place where there is none. */
    static BlockPos ground() { return BlockPos.containing(under().add(0, 0.2, 0)); }

    /** The same, to the point. */
    static Vec3 under() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 at = mc.player.position();
        // Whoever swims at the surface is at the water's surface, and whoever dives is over the sea floor.
        Vec3 down = mc.player.onGround() ? at : drop(new double[]{at.x, mc.player.isUnderWater() ? at.y : mc.player.getEyeY() - 0.5, at.z});
        return down == null ? at : down;
    }

    /** The first floor under a spot, however far down, or null where there is none: the water's surface from over it, and the sea floor from in it. */
    @Nullable
    static Vec3 drop(double[] at) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 from = new Vec3(at[0], at[1] + 0.5, at[2]);
        BlockHitResult hit = mc.level.clip(new ClipContext(from, from.subtract(0, DROP, 0), ClipContext.Block.COLLIDER,
                mc.level.getFluidState(BlockPos.containing(from)).isEmpty() ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? null : hit.getLocation();
    }

    /** How much of the way to full light the darkest picture is lifted. */
    private static final double LIFTED = 0.45;

    /** How much lighter than it is a dark place is shown, at night or underground, so that whoever stands in it can be made out; 0 by day ({@code PoolSightMixin}). */
    public static float sight() {
        Minecraft mc = Minecraft.getInstance();
        if (!on() || mc.level == null) return 0;
        BlockPos p = BlockPos.containing(at.add(0, 1, 0));
        double sky = mc.level.getBrightness(LightLayer.SKY, p) * Math.clamp((mc.level.getSkyDarken(1) - 0.2) / 0.8, 0, 1);
        double light = Math.max(sky, mc.level.getBrightness(LightLayer.BLOCK, p)) / 12;
        return (float) (LIFTED * gone() * Math.clamp(1 - light, 0, 1));
    }

    // ---- where there is room to stand -----------------------------------------------------------------------------------

    /** The floor at a spot, near the height it was laid out at. */
    static Vec3 floor(double[] at) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 up = new Vec3(at[0], at[1] + 2.6, at[2]);
        BlockHitResult hit = mc.level.clip(new ClipContext(up, up.subtract(0, 6, 0), ClipContext.Block.COLLIDER,
                mc.level.getFluidState(BlockPos.containing(vec(at).add(0, 0.5, 0))).isEmpty() ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, mc.player)); // the sea floor, not the sea
        return hit.getType() == HitResult.Type.MISS || hit.isInside() ? vec(at) : hit.getLocation();
    }

    /** The steps aside that somebody takes whose place is taken by a wall or a drum, to the side and to the back. */
    private static final double[][] ASIDE = {{0, 0}, {0.9, 0}, {-0.9, 0}, {0, 1.2}, {1.6, 0.6}, {-1.6, 0.6}, {0, 2.4}, {2.4, 0}, {-2.4, 0}};

    /** The floor at a spot, or at the first one beside it that has room to stand on. {@code dir} is the way to the viewer. */
    static Vec3 free(double[] at, double[] dir) {
        for (double[] by : ASIDE) {
            Vec3 to = floor(new double[]{at[0] + dir[1] * by[0] - dir[0] * by[1], at[1], at[2] - dir[0] * by[0] - dir[1] * by[1]});
            if (to.y - at[1] <= 1.6 && at[1] - to.y <= 3.2 && held(to) && open(to.add(0, 0.5, 0)) && open(to.add(0, 1.3, 0))) return to;
        }
        // On a slope the ground can be further up or down than that.
        for (int by : new int[]{2, -3, 4, -6}) for (double[] aside : ASIDE) {
            Vec3 to = floor(new double[]{at[0] + dir[1] * aside[0] - dir[0] * aside[1], at[1] + by, at[2] - dir[0] * aside[0] - dir[1] * aside[1]});
            if (floored(to) && open(to.add(0, 0.5, 0)) && open(to.add(0, 1.3, 0))) return to;
        }
        Vec3 to = floor(at), down = held(to) ? to : drop(at); // beside a roof or a cliff there is nothing near that height
        return down == null ? to : down;
    }

    /** Whether there is ground right under a spot. */
    private static boolean floored(Vec3 at) { return !open(at.subtract(0, 0.1, 0)); }

    /** Whether there is ground or the water's surface right under a spot. */
    private static boolean held(Vec3 at) { return floored(at) || !Minecraft.getInstance().level.getFluidState(BlockPos.containing(at.subtract(0, 0.1, 0))).isEmpty(); }

    private static boolean open(Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos p = BlockPos.containing(at);
        return mc.level.getBlockState(p).getCollisionShape(mc.level, p).isEmpty();
    }

    // ---- between the world and the screen -------------------------------------------------------------------------------

    /** Where a spot is on the screen, 0 to 1 each way from the top left, or null when it is behind the viewer. */
    @Nullable
    public static double[] on(Vec3 spot) {
        if (eye == null) return null;
        Minecraft mc = Minecraft.getInstance();
        double k = gone(), yaw = Math.toRadians(yaw(k)), pitch = Math.toRadians(pitch(k));
        Vec3 v = spot.subtract(fromEye.lerp(eye, k));
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double flat = -sy * v.x + cy * v.z, ahead = flat * cp - v.y * sp, up = flat * sp + v.y * cp, right = -cy * v.x - sy * v.z;
        if (ahead < 0.05) return null;
        double tall = Math.tan(Math.toRadians(Mth.lerp(k, fromFov, fov)) / 2) * ahead, wide = tall * mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        return new double[]{(1 + right / wide) / 2, (1 - up / tall) / 2};
    }

    /** How much of the screen's height a block is at a spot, or 0 behind the viewer. */
    static double perBlock(Vec3 spot) {
        if (eye == null) return 0;
        double k = gone();
        Vec3 from = fromEye.lerp(eye, k), look = fromAt.lerp(at, k).subtract(from).normalize();
        double ahead = spot.subtract(from).dot(look);
        return ahead < 0.05 ? 0 : 1 / (2 * Math.tan(Math.toRadians(Mth.lerp(k, fromFov, fov)) / 2) * ahead);
    }

    /** How far the view has come to where it goes, 0 to 1. At once for players who turned the game's own screen effects off. */
    static double gone() {
        if (Minecraft.getInstance().options.screenEffectScale().get() <= 0) return 1;
        return Ease.soft(0, GLIDE, Util.getMillis() - since);
    }

    private static double yaw(double k) {
        Vec3 d = fromAt.lerp(at, k).subtract(fromEye.lerp(eye, k));
        return Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static double pitch(double k) {
        Vec3 d = fromAt.lerp(at, k).subtract(fromEye.lerp(eye, k));
        return -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
    }

    private static Vec3 vec(double[] v) { return new Vec3(v[0], v[1], v[2]); }

    // ---- the view -------------------------------------------------------------------------------------------------------

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place() { return on() ? fromEye.lerp(eye, gone()) : null; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!on()) return;
        double k = gone();
        e.setYaw((float) yaw(k));
        e.setPitch((float) pitch(k));
        e.setRoll(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (on() && e.usedConfiguredFov()) e.setFOV(Mth.lerp(gone(), fromFov, fov));
    }

    /** Before PlayerFormClient, which draws a creature's own limb in the hand's place. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hand(RenderHandEvent e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (on()) e.setCanceled(true);
    }

    /** Nothing but the camp and what the screen says. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hud(RenderGuiEvent.Pre e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !on() || mc.level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        drawHeld(mc, cam, pose, buffers);
        Runnable all = () -> {
            for (Stands s : cast) {
                if (s.walk() == null || s.walk().gone() >= 1) stand(mc, s, null, cam, pose, buffers);
                else walk(mc, s, cam, pose, buffers);
            }
        };
        if (light != null) CreatureRenderer.onFlat(all); // ground of its own: feet that felt for the world's would sink through it
        else all.run();
        if (more != null) more.draw(pose, cam, buffers);
        buffers.endBatch();
        if (!ghost.isEmpty()) GhostBlocks.render(pose, cam, ghost, 0.6f, ghostTint);
    }

    private static void walk(Minecraft mc, Stands s, Vec3 cam, PoseStack pose, MultiBufferSource buffers) {
        double k = s.walk().gone();
        Vec3 from = s.walk().from(), at = from.lerp(s.at(), k);
        float along = (float) CampShots.facing(new double[]{from.x, from.y, from.z}, new double[]{s.at().x, s.at().y, s.at().z});
        // It turns to the viewer over its last steps.
        float yaw = Mth.rotLerp((float) Mth.clamp((k - 0.8) / 0.2, 0, 1), along, s.yaw());
        double phase = from.distanceTo(at) * STEPS / Math.max(0.6, PlaceScreen.size(s.body()) * s.scale() / Math.max(0.1f, s.body().getScale()));
        stand(mc, new Stands(s.body(), at, yaw, s.scale()), new CreatureRig.Motion(phase, Util.getMillis() / 1000.0, 0, Mth.clamp((1 - k) * 6, 0, 1)), cam, pose, buffers);
    }

    /** @param moves how it moves, or null to stand and breathe */
    private static void stand(Minecraft mc, Stands s, @Nullable CreatureRig.Motion moves, Vec3 cam, PoseStack pose, MultiBufferSource buffers) {
        TroopLooks.Look look = TroopLooks.of(s.body());
        if (look == null || look.rig() == null) return;
        CreatureEntity c = s.body();
        double time = Util.getMillis() / 1000.0 + ((c.getUUID().hashCode() ^ s.at().hashCode()) & 1023) / 100.0; // not all in one breath
        if (s.shows() != null) {
            Shows show = s.shows().get();
            moves = new CreatureRig.Motion(0, time, 0, 0).withLife(dev.primordia.core.anim.Life.NONE.fighting(show.pose(), null));
            eyes = show.eyes();
            s = new Stands(c, s.at(), s.yaw() + show.turned(), s.scale());
        }
        // Its eyes go by its head, which is turned with the body for as long as it is drawn.
        float head = c.yHeadRot, headO = c.yHeadRotO, x = c.getXRot(), xO = c.xRotO;
        c.yHeadRot = c.yHeadRotO = s.yaw();
        c.setXRot(0);
        c.xRotO = 0;
        pose.pushPose();
        try {
            pose.translate(s.at().x - cam.x, s.at().y - cam.y, s.at().z - cam.z);
            float lit = LIT.getOrDefault(c, 0.0).floatValue(); // paler and a little larger under the mouse
            CreatureRenderer.renderBody(c, look.genome(), look.rig(), moves != null ? moves : new CreatureRig.Motion(0, time, 0, 0), 0, 0, s.yaw(), false, s.scale() * (1 + 0.04f * lit), s.at().x, s.at().y, s.at().z,
                    cam, false, pose, buffers, lit(mc, s.at().add(0, 0.5, 0)), OverlayTexture.pack(OverlayTexture.u(0.2f * lit), OverlayTexture.v(false)));
        } finally {
            eyes = null;
            pose.popPose();
            c.yHeadRot = head;
            c.yHeadRotO = headO;
            c.setXRot(x);
            c.xRotO = xO;
        }
    }
}
