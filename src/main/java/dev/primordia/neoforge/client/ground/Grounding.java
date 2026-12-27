package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ground.BodyMarks;
import dev.primordia.core.ground.FootStamp;
import dev.primordia.core.ground.ShadowMask;
import dev.primordia.core.ground.SunSlant;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.CameraShake;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * What ties a creature's body to the place it is in (docs/creature-graphics.md): a shadow of its own shape, prints and dust under its
 * feet, rings on water, what it carries on its hide, and its glow on the ground. {@code CreatureRenderer} hands each body over
 * as it is drawn; the shadows, prints and light are then drawn together once all bodies are. Everything is worked out on
 * this client from where a body is now, so nothing is sent or saved.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class Grounding {
    private Grounding() {}

    /** Shadows go this far from the camera (more for big bodies), and fade over the last third. */
    static final double SHADOW_FAR = 48;
    /** How far under a body in the air its shadow is still looked for. */
    static final int AIR_DOWN = 8;
    /** Bodies this near have their shadow made anew every frame. */
    static final double CLOSE = 6;
    /** Shadows made anew in one frame, but for those and any body's first. The rest keep the one they have a frame longer. */
    static final int CASTS = 6;
    /** From this far a shadow's pixels are twice as big, which can't be told from there, and hides carry no dust or scratches. */
    static final double COARSE = 14;
    /** A body this wide shakes the ground. */
    static final double GIANT = 2.2;
    /** Eyes shine at night up to this far off. */
    static final double SHINE_FAR = 40;
    /** Glowing bodies that light the ground at once. */
    static final int POOLS = 8;

    private static final Int2ObjectOpenHashMap<Touch> TOUCHES = new Int2ObjectOpenHashMap<>();
    private static final ShadowMask MASK = new ShadowMask();
    private static final List<Touch> SHADOWS = new ArrayList<>();
    private static final List<double[]> LIGHTS = new ArrayList<>();
    private static ClientLevel world;
    private static boolean was = true;
    private static int casts;
    /** Ticks a shadow has to be kept before it is made anew: more while there are too many to make, so that each body gets its turn. */
    private static double patience;
    /** Nanoseconds this took in the frame now drawn, and eased over the last ones, for {@link #cost}. */
    private static final long[] spent = new long[4];
    private static final double[] cost = new double[4];

    /** Microseconds a frame this takes on the processor, lately: coats, shadows and feet, plants, and drawing the rest. */
    public static int[] cost() { return java.util.Arrays.stream(cost).mapToInt(c -> (int) (c / 1000)).toArray(); }

    /** Whether any of this is drawn: the {@code creatureGraphics} setting. */
    public static boolean on() {
        return PrimordiaConfig.get(PrimordiaClientConfig.CREATURE_GRAPHICS) == PrimordiaClientConfig.CreatureGraphics.RICH;
    }

    /** Whether bodies have these shadows in place of the game's: not under a shader pack, which has its own. */
    public static boolean shadows() { return on() && !ShaderPack.on(); }

    /** The creature a player is, or null. */
    @Nullable
    static Genome form(Entity e) { return e instanceof Player p ? ClientForms.get(p).map(f -> f.genome).orElse(null) : null; }

    /** The design a creature or a player has, or null. */
    @Nullable
    static Genome design(Entity e) { return e instanceof CreatureEntity c ? c.genome().orElse(null) : form(e); }

    /** A body this player can't see mustn't give itself away. */
    static boolean hidden(Entity e) {
        Player me = Minecraft.getInstance().player;
        return e.isSpectator() || e != me && me != null && e.isInvisibleTo(me);
    }

    static Touch touch(Entity e) {
        Touch t = TOUCHES.get(e.getId());
        if (t == null) TOUCHES.put(e.getId(), t = new Touch());
        return t;
    }

    /** What a body is drawn with: a tint over it all from what it carries, how bright its glow is (0xAARRGGBB, greys), and the way to the light, or null. */
    public record Wear(int tint, int glow, @Nullable Vector3f light) {
        public static final Wear NONE = new Wear(-1, -1, null);
    }

    public static Wear wear(Entity e, float partial) {
        if (!on() || !(e instanceof LivingEntity)) return Wear.NONE;
        Touch t = TOUCHES.get(e.getId());
        int k = t == null ? 255 : (int) (255 * (1 - 0.36 * Math.min(1, t.marks.wet() * 1.4)));
        return new Wear(0xFF000000 | k << 16 | Math.min(255, k + (255 - k) / 8) << 8 | Math.min(255, k + (255 - k) / 4), grey(breath(e, partial)), sun(e.level()));
    }

    /** The way to the sun, or to the moon at night. */
    private static Vector3f sun(Level level) {
        double a = level.getSunAngle(1), up = Math.cos(a), k = up < 0 ? -1 : 1;
        return new Vector3f((float) (-Math.sin(a) * k), (float) (up * k), (float) SunSlant.TILT);
    }

    /** How light it is at a body, from 0 to 1. The level's own reckoning for this isn't kept up on a client. */
    private static double lit(Level level, BlockPos at) {
        double sky = level instanceof ClientLevel c ? Mth.clamp((c.getSkyDarken(1) - 0.2) / 0.8, 0, 1) : 1;
        return Math.max(level.getBrightness(LightLayer.BLOCK, at) / 15.0, level.getBrightness(LightLayer.SKY, at) / 15.0 * sky);
    }

    /** Whether it is dark enough here for wide pupils. */
    public static boolean dark(LivingEntity e) { return on() && lit(e.level(), BlockPos.containing(e.getX(), e.getEyeY(), e.getZ())) < 0.35; }

    /** At night an open eye that looks this way throws light back. */
    private static void shine(LivingEntity e, List<OrientedBox> boxes, LivingSkin skin, PoseStack.Pose last, double far) {
        double strength = 0.75 * Mth.clamp((far - 3) / 4, 0, 1) * Mth.clamp((SHINE_FAR - far) / 8, 0, 1);
        if (strength < 0.03 || !dark(e)) return;
        // All the eyes that can be seen shine alike, as brightly as the one that looks this way the most.
        List<OrientedBox> seen = new ArrayList<>();
        double most = 0;
        for (OrientedBox b : boxes) {
            if (skin.pupil(b).isEmpty()) continue;
            Vector3f at = last.pose().transformPosition(new Vector3f((float) (b.center().x() + b.az().x() * b.hz()), (float) (b.center().y() + b.az().y() * b.hz()), (float) (b.center().z() + b.az().z() * b.hz()))),
                    out = last.pose().transformDirection(new Vector3f((float) b.az().x(), (float) b.az().y(), (float) b.az().z())).normalize();
            double facing = -at.dot(out) / Math.max(0.01, at.length());
            if (facing <= 0) continue;
            seen.add(b);
            most = Math.max(most, facing);
        }
        double k = strength * Mth.clamp((most - 0.35) / 0.35, 0, 1);
        if (k < 0.03) return;
        for (OrientedBox b : seen) Coat.shine(b, skin.pupil(b), last, 0xFF000000 | (int) (190 * k) << 16 | (int) (240 * k) << 8 | (int) (150 * k));
    }

    /** A glow swells and sinks slowly, each body in its own time, and flares while it is hurt or strikes. */
    private static double breath(Entity e, float partial) {
        double t = (e.tickCount + partial) / 20 + (e.getId() * 0.618 % 1) * 7;
        boolean stirred = e instanceof LivingEntity l && (l.hurtTime > 0 || l.swinging);
        return stirred ? 1 : 0.78 + 0.22 * Math.sin(t * 1.5);
    }

    private static int grey(double k) {
        int v = (int) (255 * Mth.clamp(k, 0, 1));
        return 0xFF000000 | v << 16 | v << 8 | v;
    }

    /**
     * A body as it was just drawn.
     *
     * @param last      where its boxes were drawn, x mirrored, from the camera
     * @param bodyBoxes how many of the boxes, from the first, are its trunk, or less than 1 if that isn't known
     */
    public static void body(Entity e, Genome genome, CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> boxes, int bodyBoxes, MeshLod.Tier tier,
                            CreatureLooks.Entry look, PoseStack.Pose last, MultiBufferSource buffers, int light, int overlay, float scale, float bodyYaw,
                            double x, double y, double z, net.minecraft.world.phys.Vec3 cam) {
        if (!(e instanceof LivingEntity l) || e instanceof ArmorStand || ShaderPack.shadowPass() || !(e.level() instanceof ClientLevel level) || !on()) return;
        Matrix4f m = last.pose();
        // A picture of a body in a menu is drawn by the same code, but not at its place in the world.
        if (Math.abs(m.m30() - (x - cam.x)) + Math.abs(m.m31() - (y - cam.y)) + Math.abs(m.m32() - (z - cam.z)) > 6 + 2 * scale) return;
        long began = System.nanoTime();
        Touch t = touch(e);
        long now = level.getGameTime();
        t.drawn = t.seen = now;
        t.feet(genome, PartDataLoader.INSTANCE, pose, boxes);
        boolean rides = e.isPassenger(), swims = swims(e);
        if (tier != MeshLod.Tier.KEYFRAME) coat(l, t, cam.distanceToSqr(x, y, z) < COARSE * COARSE * Math.max(1, scale), rig, boxes, bodyBoxes, last, light, overlay);
        if (look != null && look.skin() != null && !e.isInvisible()) shine(l, boxes, look.skin(), last, Math.sqrt(cam.distanceToSqr(x, y, z)));
        long coated = System.nanoTime();
        if (look != null && look.look() != null && look.glow() != null) glow(e, t, look, level, x, y, z, scale, cam);
        if (!rides && !swims) {
            shadow(e, t, tier, boxes, m, scale, x, y, z, cam, now);
            if (!l.isDeadOrDying()) feet(e, t, pose, m, scale, bodyYaw, cam, level, now);
        }
        spent[0] += coated - began;
        spent[1] += System.nanoTime() - coated;
    }

    /** In water with nothing under its feet. */
    static boolean swims(Entity e) { return e.isInWater() && !e.onGround(); }

    // ---- on the body ---------------------------------------------------------------------------------------------

    private static void coat(LivingEntity e, Touch t, boolean near, CreatureRig rig, List<OrientedBox> boxes, int bodyBoxes, PoseStack.Pose last, int light, int overlay) {
        BodyMarks k = t.marks;
        double hips = rig.bodyHeight(), hurt = e.getMaxHealth() <= 0 ? 0 : 1 - e.getHealth() / e.getMaxHealth();
        if (near && k.dust() > 0.05) Coat.draw(boxes, boxes.size(), last, GroundTypes.grime(), t.dust, light, overlay, Coat.below(hips * (0.5 + 0.6 * k.dust()), 0.55 * k.dust()));
        if (near && hurt > 0.25 && !e.isDeadOrDying())
            Coat.draw(boxes, bodyBoxes > 0 ? Math.min(bodyBoxes, boxes.size()) : boxes.size(), last, GroundTypes.scratches(), Coat.CUT, light, overlay,
                    (y, up, boxY) -> (float) Math.min(0.85, (hurt - 0.25) * 1.3));
        // To the knees, which are half way up to the hips.
        if (k.mud() > 0.05) Coat.draw(boxes, boxes.size(), last, GroundTypes.grime(), Coat.MUD, light, overlay, Coat.below(hips * 0.62 * k.mud(), 0.95));
        if (k.snow() > 0.05) Coat.draw(boxes, boxes.size(), last, GroundTypes.grime(), Coat.SNOW, light, overlay, Coat.above(hips * 0.7, 0.92 * Math.min(1, k.snow() * 1.3)));
    }

    /** What lies around a body now, for {@link BodyMarks}. */
    private static BodyMarks.Around around(ClientLevel level, LivingEntity e, Touch t) {
        BlockPos at = e.blockPosition();
        BlockPos.MutableBlockPos under = new BlockPos.MutableBlockPos();
        BlockState ground = e.onGround() && !Double.isNaN(Surface.top(level, under, at.getX(), e.getY(), at.getZ(), 0)) ? level.getBlockState(under) : null;
        Biome biome = level.getBiome(at).value();
        boolean falls = level.isRaining() && level.canSeeSky(at.above());
        Biome.Precipitation kind = falls ? biome.getPrecipitationAt(at) : Biome.Precipitation.NONE;
        boolean wet = e.isInWater(), soft = ground != null && (Surface.Kind.of(ground, kind == Biome.Precipitation.RAIN) == Surface.Kind.MUD
                || ground.is(BlockTags.DIRT) && level.getBiome(at).is(BiomeTags.HAS_CLOSER_WATER_FOG) && level.canSeeSky(at.above())), sand = ground != null && ground.is(BlockTags.SAND);
        if (sand) t.dust = ground.is(net.minecraft.world.level.block.Blocks.RED_SAND) ? 0xC0703A : 0xDCC594;
        double moved = Mth.lengthSquared(e.getX() - e.xo, e.getZ() - e.zo);
        return new BodyMarks.Around(wet, kind == Biome.Precipitation.RAIN, kind == Biome.Precipitation.SNOW, soft, ground != null && ground.is(BlockTags.SNOW), sand,
                biome.getBaseTemperature() > 1.4f, e.onGround() && moved > 4e-4);
    }

    // ---- shadow --------------------------------------------------------------------------------------------------

    private static void shadow(Entity e, Touch t, MeshLod.Tier tier, List<OrientedBox> boxes, Matrix4f m, float scale,
                               double x, double y, double z, net.minecraft.world.phys.Vec3 cam, long now) {
        double far = SHADOW_FAR * Math.max(1, Math.min(3, scale)), d = Math.sqrt(cam.distanceToSqr(x, y, z));
        if (d >= far || e.isInvisible() || !shadows() || !Minecraft.getInstance().options.entityShadows().get()) return;
        // Made anew each frame only right by the camera; else once in a few ticks, and only some bodies' in the same frame.
        double every = d < CLOSE * Math.max(1, scale) ? 0 : tier == MeshLod.Tier.FULL ? 2 : tier == MeshLod.Tier.REDUCED ? 4 : 8;
        double time = now + partial();
        if (every == 0 || time < t.made || t.made < 0 || time - t.made >= Math.max(every, patience) && casts < CASTS) {
            if (every > 0) casts++;
            t.made = time;
            t.atX = x;
            t.atY = y;
            t.atZ = z;
            t.count = 0;
            cast(e, t, boxes, m, x, y, z, cam, d < COARSE * Math.max(1, scale) ? 16 : 8);
        }
        if (t.count == 0) return;
        t.atX = x; // between two times it is made, it goes along with the body
        t.atZ = z;
        t.fade = (float) Math.min(1, (far - d) / (far / 3));
        SHADOWS.add(t);
    }

    private static void cast(Entity e, Touch t, List<OrientedBox> boxes, Matrix4f m, double x, double y, double z, net.minecraft.world.phys.Vec3 cam, int finest) {
        ClientLevel level = (ClientLevel) e.level();
        SunSlant sun = SunSlant.of(level.getSunAngle(1), Math.max(0, t.open));
        double ox = x - cam.x, oy = y - cam.y, oz = z - cam.z;
        int bx = Mth.floor(x), bz = Mth.floor(z);
        boolean cast = MASK.cast(boxes, (px, py, pz, out) -> {
            out[0] = m.m00() * px + m.m10() * py + m.m20() * pz + m.m30() - ox;
            out[1] = m.m01() * px + m.m11() * py + m.m21() * pz + m.m31() - oy;
            out[2] = m.m02() * px + m.m12() * py + m.m22() * pz + m.m32() - oz;
        }, x - bx, z - bz, 0, sun, finest);
        if (!cast) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int down = e.onGround() ? 2 : AIR_DOWN;
        for (int cz = Mth.floor(MASK.north()) - 1; cz <= Mth.floor(MASK.south()) + 1; cz++)
            for (int cx = Mth.floor(MASK.west()) - 1; cx <= Mth.floor(MASK.east()) + 1; cx++) {
                double top = Surface.top(level, at, bx + cx, y, bz + cz, down);
                if (Double.isNaN(top)) continue;
                double up = top - y, dark = sun.alpha() * Mth.clamp(1 + up / (AIR_DOWN + 1), 0, 1);
                MASK.column(cx, cz, up, (x0, z0, x1, z1) -> t.rect(bx + x0 - x, bz + z0 - z, bx + x1 - x, bz + z1 - z, top, dark));
            }
    }

    private static float partial() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    // ---- feet ----------------------------------------------------------------------------------------------------

    private static void feet(Entity e, Touch t, CreatureRig.Pose pose, Matrix4f m, float scale, float bodyYaw, net.minecraft.world.phys.Vec3 cam, ClientLevel level, long now) {
        List<CreatureRig.LegPose> legs = pose.legs();
        if (legs.size() != t.planted.length) return;
        boolean moves = Mth.lengthSquared(e.getX() - e.xo, e.getZ() - e.zo) > 1e-4;
        for (int i = 0; i < legs.size(); i++) {
            boolean down = legs.get(i).planted() && e.onGround();
            if (down && !t.planted[i] && t.known && moves) {
                Vec3 f = legs.get(i).foot();
                double fx = m.m00() * f.x() + m.m10() * f.y() + m.m20() * f.z() + m.m30() + cam.x, fz = m.m02() * f.x() + m.m12() * f.y() + m.m22() * f.z() + m.m32() + cam.z;
                step(level, e, t.kinds[i], fx, e.getY(), fz, bodyYaw, t.lengths[i] * scale, now);
            }
            t.planted[i] = down;
        }
        t.known = true;
        t.printX = e.getX();
        t.printZ = e.getZ();
    }

    /** A foot comes down: what it leaves, and what it raises. */
    private static void step(ClientLevel level, Entity e, FootStamp.Kind foot, double x, double y, double z, double yaw, double length, long now) {
        RandomSource r = level.random;
        double wide = e.getBbWidth(), dx = e.getX() - e.xo, dz = e.getZ() - e.zo, speed = Math.sqrt(dx * dx + dz * dz);
        BlockPos in = BlockPos.containing(x, y + 0.1, z);
        if (level.getFluidState(in).is(FluidTags.WATER)) {
            double top = in.getY() + level.getFluidState(in).getHeight(level, in);
            if (level.getFluidState(in.above()).is(FluidTags.WATER)) { // on the bed: silt
                for (int i = 0; i < Math.min(5, 1 + wide); i++) MoteParticle.add(Motes.SILT, x, y + 0.1, z, r.nextGaussian() * 0.02, 0.01 + r.nextDouble() * 0.02, r.nextGaussian() * 0.02, 0xA58F68);
                return;
            }
            Prints.ring(x, top, z, 0.6 + length, now);
            for (int i = 0; i < Math.min(12, 2 + wide * 3 + speed * 14); i++)
                level.addParticle(ParticleTypes.SPLASH, x + r.nextGaussian() * length * 0.4, top, z + r.nextGaussian() * length * 0.4, dx * 2, 0.1, dz * 2);
            return;
        }
        BlockPos.MutableBlockPos on = new BlockPos.MutableBlockPos();
        double top = Surface.top(level, on, Mth.floor(x), y, Mth.floor(z), 1);
        if (Double.isNaN(top)) return;
        BlockState ground = level.getBlockState(on);
        boolean rain = Surface.rains(level, on);
        Surface.Kind kind = Surface.Kind.of(ground, rain);
        if (kind != Surface.Kind.NONE) Prints.foot(level, on, ground, kind, foot, x, top, z, yaw, length, now);
        raise(level, r, ground, kind, on, x, top, z, dx, dz, wide, speed, length, rain);
        if (wide >= GIANT) quake(level, r, x, top, z, wide);
    }

    private static void raise(ClientLevel level, RandomSource r, BlockState ground, Surface.Kind kind, BlockPos on, double x, double y, double z,
                              double dx, double dz, double wide, double speed, double length, boolean rain) {
        // A small body has to run to raise anything; a big one does it at a walk.
        double force = wide * 0.55 + speed * 5 - 0.75;
        if (force <= 0) return;
        int n = (int) Math.min(10, 1 + force * 2.2);
        Motes mote = switch (kind) {
            case SNOW -> Motes.SNOW_PUFF;
            case MUD, WET_EARTH -> Motes.MUD;
            default -> null;
        };
        if (mote == null) {
            boolean dry = !rain && (kind == Surface.Kind.SAND || ground.is(BlockTags.DIRT) || ground.is(net.minecraft.world.level.block.Blocks.GRAVEL) || ground.is(BlockTags.TERRACOTTA));
            if (!dry) {
                if (!ground.is(BlockTags.BASE_STONE_OVERWORLD) && !ground.is(BlockTags.BASE_STONE_NETHER)) return;
                mote = Motes.GRIT;
            } else {
                mote = Motes.DUST;
                if (ground.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)) n = (n + 1) / 2;
            }
        }
        int rgb = mote == Motes.DUST ? soil(level, ground, on) : -1;
        boolean dust = mote == Motes.DUST;
        for (int i = 0; i < n; i++) {
            double way = r.nextDouble() * Math.PI * 2, out = (dust ? 0.02 : 0.05) + r.nextDouble() * 0.03 * Math.min(3, wide);
            MoteParticle.add(mote, x + Math.cos(way) * length * 0.4, y + 0.06, z + Math.sin(way) * length * 0.4,
                    Math.cos(way) * out - dx * 0.25, (dust ? 0.012 : 0.09) + r.nextDouble() * (dust ? 0.02 : 0.08), Math.sin(way) * out - dz * 0.25, rgb);
        }
    }

    /** Dust in the ground's own colour, a little lighter. Grass has earth under it. */
    private static int soil(ClientLevel level, BlockState ground, BlockPos on) {
        int c = ground.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) || ground.is(net.minecraft.world.level.block.Blocks.PODZOL) ? 0x9A7A56 : ground.getMapColor(level, on).col;
        return lighter(c >> 16 & 255) << 16 | lighter(c >> 8 & 255) << 8 | lighter(c & 255);
    }

    private static int lighter(int v) { return v + (255 - v) / 4; }

    /** A giant's step: the view shakes a little near it, and leaves come down. */
    private static void quake(ClientLevel level, RandomSource r, double x, double y, double z, double wide) {
        var me = Minecraft.getInstance().player;
        if (me != null) {
            double near = 1 - Math.sqrt(me.distanceToSqr(x, y, z)) / (10 + wide * 4);
            if (near > 0) CameraShake.start(0.28 * near);
        }
        int reach = 5 + (int) wide;
        for (int i = 0; i < 24; i++) {
            BlockPos at = BlockPos.containing(x + r.nextInt(-reach, reach + 1), y + 2 + r.nextInt(10), z + r.nextInt(-reach, reach + 1));
            BlockState s = level.getBlockState(at);
            if (s.is(BlockTags.LEAVES) && level.getBlockState(at.below()).isAir())
                for (int k = 0; k < 3; k++) level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, s), at.getX() + r.nextDouble(), at.getY() - 0.05, at.getZ() + r.nextDouble(), 0, -0.05, 0);
        }
    }

    // ---- light ---------------------------------------------------------------------------------------------------

    private static void glow(Entity e, Touch t, CreatureLooks.Entry look, ClientLevel level, double x, double y, double z, float scale, net.minecraft.world.phys.Vec3 cam) {
        if (t.glowOf != look) {
            t.glowOf = look;
            t.glow = glowColour(look.look().glow());
        }
        if (t.glow == 0 || cam.distanceToSqr(x, y, z) > 32 * 32) return;
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(x, y + 0.5, z));
        double lit = Math.max(LightTexture.block(light) / 15.0, LightTexture.sky(light) / 15.0 * Mth.clamp((level.getSkyDarken(1) - 0.2) / 0.8, 0, 1));
        double a = 0.5 * Mth.clamp(1 - lit * 1.5, 0, 1) * (t.glow >>> 24) / 255.0 * breath(e, 0);
        if (a > 0.03) LIGHTS.add(new double[]{x, y, z, 1.4 + 1.5 * Math.min(4, scale), t.glow & 0xFFFFFF, a, cam.distanceToSqr(x, y, z), e.onGround() ? 2 : 4});
    }

    /** A glow picture's own colour, with how much of it there is (as alpha): a few lit pixels light little. */
    static int glowColour(Img glow) {
        if (glow == null) return 0;
        long r = 0, g = 0, b = 0, n = 0;
        for (int c : glow.argb()) {
            if (c >>> 24 < 128) continue;
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
            n++;
        }
        if (n == 0) return 0;
        long most = Math.max(1, Math.max(r, Math.max(g, b)) / n);
        int a = (int) Math.min(255, 90 + n * 2);
        return a << 24 | (int) (r / n * 255 / most) << 16 | (int) (g / n * 255 / most) << 8 | (int) (b / n * 255 / most);
    }

    // ---- drawing it all ------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS && on() && Minecraft.getInstance().level != null)
            Flocks.shoals(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera().getPosition(), e.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        patience = Mth.clamp(patience + (casts >= CASTS ? 0.5 : -0.1), 0, 20);
        casts = 0;
        if (!on()) {
            Coat.flush();
            SHADOWS.clear();
            LIGHTS.clear();
            return;
        }
        long began = System.nanoTime();
        var buffers = mc.renderBuffers().bufferSource();
        var cam = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        buffers.endBatch(); // the bodies, which the coats lie on
        Coat.flush();
        LivePlants.draw(mc, buffers, cam, partial);
        FarHerdsClient.draw(mc.level, cam, e.getFrustum(), e.getModelViewMatrix(), e.getProjectionMatrix(), partial);
        spent[2] = System.nanoTime() - began;
        WornLand.draw(mc.level, buffers, cam);
        RenderType prints = RenderType.entityShadow(GroundTypes.prints());
        Prints.draw(mc.level, buffers.getBuffer(prints), cam, partial);
        buffers.endBatch(prints);
        if (!SHADOWS.isEmpty()) {
            RenderType type = RenderType.entityShadow(GroundTypes.plain());
            VertexConsumer vc = buffers.getBuffer(type);
            for (Touch t : SHADOWS) {
                double x = t.atX - cam.x, z = t.atZ - cam.z;
                for (int i = 0; i < t.count * 6; i += 6) {
                    int a = (int) (255 * t.rects[i + 5] * t.fade);
                    if (a > 0) Prints.quad(vc, x + t.rects[i], z + t.rects[i + 1], x + t.rects[i + 2], z + t.rects[i + 3], t.rects[i + 4] - cam.y + 0.006, 0, 0, 1, 1, a << 24);
                }
            }
            buffers.endBatch(type);
            SHADOWS.clear();
        }
        BodyEffects.marks(mc.level, buffers, cam, partial);
        Flocks.draw(mc.level, buffers, cam, e.getFrustum(), partial);
        if (!LIGHTS.isEmpty()) {
            LIGHTS.sort(java.util.Comparator.comparingDouble(l -> l[6]));
            RenderType type = GroundTypes.LIGHT.apply(GroundTypes.pool());
            VertexConsumer vc = buffers.getBuffer(type);
            for (double[] l : LIGHTS.subList(0, Math.min(POOLS, LIGHTS.size()))) pool(mc.level, vc, l, cam);
            buffers.endBatch(type);
            LIGHTS.clear();
        }
        spent[3] = System.nanoTime() - began - spent[2];
        for (int i = 0; i < spent.length; i++) {
            cost[i] += (spent[i] - cost[i]) * 0.02;
            spent[i] = 0;
        }
    }

    private static void pool(ClientLevel level, VertexConsumer vc, double[] l, net.minecraft.world.phys.Vec3 cam) {
        double x = l[0], y = l[1], z = l[2], r = l[3];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int bx = Mth.floor(x - r); bx <= Mth.floor(x + r); bx++) for (int bz = Mth.floor(z - r); bz <= Mth.floor(z + r); bz++) {
            double top = Surface.top(level, at, bx, y, bz, (int) l[7]);
            if (Double.isNaN(top)) continue;
            double x0 = Math.max(bx, x - r), x1 = Math.min(bx + 1, x + r), z0 = Math.max(bz, z - r), z1 = Math.min(bz + 1, z + r);
            float u0 = (float) ((x0 - x + r) / (2 * r)), u1 = (float) ((x1 - x + r) / (2 * r)), v0 = (float) ((z0 - z + r) / (2 * r)), v1 = (float) ((z1 - z + r) / (2 * r));
            double a = l[5] * Mth.clamp(1 - Math.abs(top - y) / 4, 0, 1);
            Prints.quad(vc, x0 - cam.x, z0 - cam.z, x1 - cam.x, z1 - cam.z, top - cam.y + 0.005, u0, v0, u1, v1, (int) (a * 255) << 24 | (int) l[4]);
        }
    }

    /** For pictures ({@code AirShots}): puts groups of birds or fish before the player. Answers how many groups there are. */
    public static int showFlocks(ClientLevel level, Player me, boolean fish) { return Flocks.show(level, me, fish); }

    // ---- every tick ----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) {
            leave(); // the herds may be this world's already: they go as the old one unloads
            world = mc.level;
        }
        if (was != on()) { // skins are painted for one of the two
            was = on();
            CreatureLooks.clear();
        }
        if (mc.level == null || mc.player == null) return;
        if (!on()) {
            LivePlants.letGo(mc);
            Flocks.clear();
            return;
        }
        if (mc.isPaused()) return;
        MoteParticle.counted();
        ClientLevel level = mc.level;
        long now = level.getGameTime();
        Prints.tick(level, now);
        var eye = mc.gameRenderer.getMainCamera().getPosition();
        WornLand.tick(level, eye, now);
        for (Entity body : level.entitiesForRendering()) {
            if (!(body instanceof LivingEntity l) || !(body instanceof CreatureEntity) && !TOUCHES.containsKey(body.getId()) && form(body) == null || hidden(body)) continue;
            double d = l.distanceToSqr(eye);
            if (d > 64 * 64) continue;
            Touch t = touch(l);
            t.seen = now;
            if (t.open < 0 || (now + l.getId()) % 10 == 0) {
                BlockPos head = BlockPos.containing(l.getX(), l.getY() + l.getBbHeight() + 0.2, l.getZ());
                t.wantOpen = !level.dimensionType().hasSkyLight() || !level.canSeeSky(head) ? 0 : 1 - 0.85 * level.getRainLevel(1);
                if (t.open < 0) t.open = t.wantOpen;
            }
            t.open += (t.wantOpen - t.open) * 0.12;
            if ((now + l.getId()) % 4 == 0) t.marks.step(around(level, l, t), 0.2);
            if (t.marks.wet() > 0.25 && !l.isInWater() && d < 24 * 24 && level.random.nextFloat() < t.marks.wet() * 0.35 * Math.min(2, l.getBbWidth()))
                MoteParticle.add(Motes.DRIP, l.getRandomX(0.5), l.getY() + l.getBbHeight() * (0.3 + 0.3 * level.random.nextDouble()), l.getRandomZ(0.5), 0, 0, 0, -1);
            if (now - t.drawn > 5) unseen(level, l, t, now);
            if (d < 24 * 24) BodyEffects.tick(level, l, now);
        }
        LivePlants.tick(mc, level, eye);
        BodyEffects.dna(mc.player);
        Air.tick(level, eye, now);
        SmallLife.tick(level, eye);
        if (Air.home(level)) Flocks.tick(level, eye, now);
        if (now % 100 == 0) TOUCHES.values().removeIf(t -> now - t.seen > 200);
    }

    /** A herd leaves its trail behind the player's back too: a print each stride, from side to side. */
    private static void unseen(ClientLevel level, LivingEntity e, Touch t, long now) {
        if (!e.onGround()) return;
        if (t.kinds.length == 0) {
            Genome g = design(e);
            if (g != null) t.guessFeet(g, PartDataLoader.INSTANCE, e.getBbWidth() / (e.getScale() * e.getAgeScale()));
            if (t.kinds.length == 0) return;
        }
        if (Double.isNaN(t.printX)) {
            t.printX = e.getX();
            t.printZ = e.getZ();
            return;
        }
        double wide = e.getBbWidth(), dx = e.getX() - t.printX, dz = e.getZ() - t.printZ;
        t.known = false;
        if (dx * dx + dz * dz < wide * wide * 0.36) return;
        t.printX = e.getX();
        t.printZ = e.getZ();
        t.left = !t.left;
        double yaw = Math.toRadians(e.yBodyRot), side = (t.left ? 0.3 : -0.3) * wide, x = e.getX() + Math.cos(yaw) * side, z = e.getZ() + Math.sin(yaw) * side;
        BlockPos.MutableBlockPos on = new BlockPos.MutableBlockPos();
        double top = Surface.top(level, on, Mth.floor(x), e.getY(), Mth.floor(z), 1);
        if (Double.isNaN(top) || e.isInWater()) return;
        BlockState ground = level.getBlockState(on);
        Surface.Kind kind = Surface.Kind.of(ground, Surface.rains(level, on));
        if (kind != Surface.Kind.NONE) Prints.foot(level, on, ground, kind, t.kinds[0], x, top, z, e.yBodyRot, t.lengths[0] * e.getScale() * e.getAgeScale(), now);
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) { forget(); }

    /** New chunks of the next world must not leave out this one's plants. */
    @SubscribeEvent
    public static void unloaded(LevelEvent.Unload e) { if (e.getLevel().isClientSide()) forget(); }

    private static void forget() {
        leave();
        FarHerdsClient.clear();
    }

    private static void leave() {
        TOUCHES.clear();
        SHADOWS.clear();
        LIGHTS.clear();
        Prints.clear();
        WornLand.clear();
        LivePlants.clear();
        BodyEffects.forget();
        Air.forget();
        Flocks.clear();
    }
}
