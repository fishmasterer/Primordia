package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import dev.primordia.core.tidepool.PoolLife;
import dev.primordia.core.tidepool.SeaFlora;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * The small lights in a Spawnling's and a creature's water ({@link PoolLife}): plankton, bubbles from the vents, the shine round glowing
 * flora, and by night a trail of sparks behind whatever swims. {@link PoolWater} draws them with its own light.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class PoolMotes {
    private PoolMotes() {}

    /** A glowing tuft: the middle of its shine, how wide that is, and its colour. */
    private record Lamp(double x, double y, double z, double high, double size, float[] rgb, int rank) {}

    /** A spark left in the water, the tick it was left, and whether it is this player's own. */
    private record Spark(double x, double y, double z, long born, boolean own) {}

    static final List<Lamp> LAMPS = new ArrayList<>();
    private static final ArrayDeque<Spark> SPARKS = new ArrayDeque<>();
    /** Ticks a spark lasts, the most there are at once, how fast something must swim to stir them, and how far off it is seen. */
    private static final int LASTS = 50, MOST = 360;
    private static final double STIRS = 0.02, SEEN = 14;
    private static final float[] OWN = {0.25f, 0.95f, 0.8f}, OTHER = {0.35f, 0.95f, 0.45f}, BUBBLE = {0.75f, 0.92f, 1f};

    private static ResourceLocation star, ring, halo;

    static void lamp(SeaFlora.Tuft t, BlockPos on) {
        if (t.kind() != SeaFlora.Kind.ANEMONE && t.kind() != SeaFlora.Kind.CORAL) return;
        LAMPS.add(new Lamp(on.getX() + t.dx(), on.getY() + 1, on.getZ() + t.dz(), t.height() * 0.85, 0.12 + t.height() * 0.9, rgb(t.rgb()), dev.primordia.core.tidepool.SeaZoom.rank(t)));
    }

    private static float[] rgb(int c) {
        return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
    }

    // ---- trails -----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        LocalPlayer p = PoolView.swimmer(mc);
        if (p == null || !PoolView.under() || !PoolWater.rich()) {
            SPARKS.clear();
            LAMPS.clear();
            return;
        }
        long now = p.level().getGameTime();
        while (!SPARKS.isEmpty() && (now - SPARKS.peekFirst().born > LASTS || now < SPARKS.peekFirst().born)) SPARKS.pollFirst();
        if (PoolView.glow() < 0.3) return;
        for (LivingEntity one : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(SEEN))) {
            if (one instanceof Player other && !Stages.isSpawnling(other) || !one.isInWater() || one.isInvisible()) continue;
            Vec3 went = new Vec3(one.getX() - one.xo, one.getY() - one.yo, one.getZ() - one.zo);
            double fast = went.length();
            // A jump is not a swim.
            if (fast < STIRS || fast > 2) continue;
            Vec3 tail = one.getBoundingBox().getCenter().subtract(went.scale(1 / fast * one.getBbWidth() * 0.6));
            double wide = Math.min(0.3, one.getBbHeight() * 0.35);
            for (int i = 0; i < 2; i++)
                SPARKS.addLast(new Spark(tail.x + p.getRandom().nextGaussian() * wide * 0.5, tail.y + p.getRandom().nextGaussian() * wide * 0.5, tail.z + p.getRandom().nextGaussian() * wide * 0.5, now, one == p));
        }
        while (SPARKS.size() > MOST) SPARKS.pollFirst();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    static void draw(PoolWater.Scene s, double glow) {
        Minecraft mc = Minecraft.getInstance();
        if (star == null) paint();
        PoolWater.adds();
        RenderSystem.enableDepthTest();
        // Which ways are right and up on the screen.
        Vec3 look = s.look(), right = new Vec3(-look.z, 0, look.x);
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize();

        BufferBuilder b = PoolWater.pictured(star);
        BlockPos eye = BlockPos.containing(s.cam());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = PoolLife.SPECK_RANGE;
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
            if (x * x + y * y + z * z > r * r || !s.ahead(x, y, z)) continue;
            PoolLife.Speck k = PoolLife.speck(eye.getX() + x, eye.getY() + y, eye.getZ() + z, s.seconds(), glow);
            if (k == null || !mc.level.getFluidState(m.setWithOffset(eye, x, y, z)).is(FluidTags.WATER)) continue;
            double far = Math.sqrt(s.cam().distanceToSqr(k.x(), k.y(), k.z()));
            double a = PoolLife.twinkle(k.x(), k.z(), s.seconds(), glow) * near(far) * Mth.clamp((r - far) / 1.5, 0, 1);
            // The picture is mostly shine, so the speck in its middle is an eighth of it.
            spot(b, s, right, up, k.x(), k.y(), k.z(), k.size() * (k.mote() ? 4 + 6 * glow : 4) * (PoolView.sea() ? 1.8 : 1), rgb(k.rgb()), a);
        }
        long now = mc.level.getGameTime();
        for (Spark k : SPARKS) {
            double age = (now - k.born) / (double) LASTS, a = glow * (1 - age) * Math.min(1, age * 10 + 0.3);
            spot(b, s, right, up, k.x, k.y + age * 0.05, k.z, 0.05 + 0.03 * age, k.own ? OWN : OTHER, a * near(Math.sqrt(s.cam().distanceToSqr(k.x, k.y, k.z))));
        }
        PoolWater.finish(b);

        b = PoolWater.pictured(ring);
        for (BlockPos v : SeaLifeClient.VENTS)
            for (int i = 0; i < PoolLife.BUBBLES; i++) {
                PoolLife.Bubble k = PoolLife.bubble(v.getX(), v.getY(), v.getZ(), i, s.seconds());
                if (!mc.level.getFluidState(m.set(Mth.floor(k.x()), Mth.floor(k.y() + 0.15), Mth.floor(k.z()))).is(FluidTags.WATER)) continue;
                spot(b, s, right, up, k.x(), k.y(), k.z(), k.size(), BUBBLE, k.bright() * (0.85 - 0.45 * glow) * near(Math.sqrt(s.cam().distanceToSqr(k.x(), k.y(), k.z()))));
            }
        PoolWater.finish(b);

        if (glow < 0.1) return;
        b = PoolWater.pictured(halo);
        double zoom = PoolView.zoom(1), share = dev.primordia.core.tidepool.SeaZoom.share(zoom);
        for (Lamp l : LAMPS) {
            double k = zoom * dev.primordia.core.tidepool.SeaZoom.grown(share, l.rank), y = l.y + l.high * k, far = Math.sqrt(s.cam().distanceToSqr(l.x, y, l.z));
            if (k > 0) spot(b, s, right, up, l.x, y, l.z, l.size * k, l.rgb, 0.4 * glow * near(far) * Mth.clamp((SeaFlora.RANGE - far) / 3, 0, 1));
        }
        PoolWater.finish(b);
    }

    /** What is right at the eyes fades out, or it would fill the view. */
    private static double near(double far) {
        return Mth.clamp((far - 0.25) / 0.5, 0, 1);
    }

    /** The pictures {@link PoolJoys} draws with too: a star, a bubble and a soft shine. */
    static ResourceLocation picture(int which) {
        if (star == null) paint();
        return which == 0 ? star : which == 1 ? ring : halo;
    }

    private static void spot(BufferBuilder b, PoolWater.Scene s, Vec3 right, Vec3 up, double x, double y, double z, double size, float[] c, double a) {
        spot(b, s.cam(), right, up, x, y, z, size, c, a);
    }

    static void spot(BufferBuilder b, Vec3 cam, Vec3 right, Vec3 up, double x, double y, double z, double size, float[] c, double a) {
        if (a < 0.02) return;
        double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
        for (int k = 0; k < 4; k++) {
            int u = k >> 1, v = k == 1 || k == 2 ? 1 : 0;
            double h = (u * 2 - 1) * size, w = (1 - v * 2) * size;
            PoolWater.corner(b, (float) (dx + right.x * h + up.x * w), (float) (dy + right.y * h + up.y * w), (float) (dz + right.z * h + up.z * w), u, v, c, a);
        }
    }

    private static void paint() {
        // A little cross of bright pixels in a soft shine.
        star = PoolWater.picture("pool_star", 24, 24, false, (x, y) -> {
            int dx = Math.min(Math.abs(x - 11), Math.abs(x - 12)), dy = Math.min(Math.abs(y - 11), Math.abs(y - 12));
            if (dx + dy == 0) return 255;
            if (dx + dy <= 2 && (dx == 0 || dy == 0)) return 200;
            double far = Math.hypot(x - 11.5, y - 11.5) / 12;
            return far >= 1 ? 0 : (int) (90 * Math.pow(1 - far, 2.2));
        });
        String[] drop = {
                "..####..",
                ".#....#.",
                "#.++...#",
                "#.+....#",
                "#......#",
                "#.....-#",
                ".#...-#.",
                "..####.."};
        ring = PoolWater.picture("pool_bubble", 8, 8, false, (x, y) -> switch (drop[y].charAt(x)) {
            case '#' -> 150;
            case '+' -> 255;
            case '-' -> 90;
            default -> 18;
        } * (drop[y].charAt(x) == '.' && (x == 0 || y == 0 || x == 7 || y == 7) ? 0 : 1));
        halo = PoolWater.picture("pool_halo", 32, 32, true, (x, y) -> {
            double far = Math.hypot(x - 15.5, y - 15.5) / 15.5;
            return far >= 1 ? 0 : (int) (255 * Math.pow(1 - far, 2));
        });
    }
}
