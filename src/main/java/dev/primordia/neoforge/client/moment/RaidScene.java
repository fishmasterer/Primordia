package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.RaidBeats;
import dev.primordia.core.moment.RaidBeats.Phase;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.Voids;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A Gloam raid at a colony, over play ({@link RaidBeats}): the player keeps the controls, and nothing in the world is changed. The lamps' dark is
 * only in this player's own light map ({@link #dark}), so it is gone with the level and brings no monsters.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RaidScene {
    private RaidScene() {}

    /** A lamp shines at least this bright. */
    private static final int LAMP = 8;
    /** Ticks the lamps stay out at most after a raid that got away: a planet's dawn can be far off. */
    private static final int OUT = 20 * 60 * 20;
    private static final int GOLD = 0xFFC84A, PALE = 0xFFF0B0;

    private static ClientLevel level;
    private static BlockPos at;
    private static Vec3 middle;
    private static LightRing ring;
    private static List<Vec3> lamps = List.of();
    private static int ticks, pulled, ended;
    /** WON or LOST once it is over, else null. */
    private static Phase end;
    private static long day;
    private static int raider, crates;
    private static ShipLayout ship;
    private static Vec3 fell;

    static void told(VoyageMomentPayload m) {
        Minecraft mc = Minecraft.getInstance();
        Phase phase = Phase.values()[Math.clamp(m.level(), 0, Phase.values().length - 1)];
        boolean here = level == mc.level && m.at().equals(at);
        if (phase == Phase.COMES) {
            if (!here || end != null) comes(mc, m);
            return;
        }
        if (!here || end != null) return;
        if (phase == Phase.PULLS) {
            raider = m.extra().getInt("Ship");
            crates = Math.clamp(m.extra().getInt("Crates"), 0, RaidBeats.CRATES);
            pulled = 0;
            if (crates > 0) VoyageMoment.sound(PrimordiaSounds.VOYAGE_RAIDER_PULL.get(), 0.8f);
            return;
        }
        end = phase;
        ended = 0;
        pulled = -1;
        day = level.getDayTime() / 24000;
        if (phase == Phase.LOST) {
            RingLight.flat(PrimordiaSounds.TOWN_BELL.get(), 0.7f, 0.5f);
            return;
        }
        ship = StarWonView.ship(m.extra().getString("Theirs")).orElse(null);
        if (ship == null) return;
        fell = new Vec3(m.extra().getDouble("X"), m.extra().getDouble("Y"), m.extra().getDouble("Z"));
        VoyageMoment.sound(PrimordiaSounds.VOYAGE_RAIDER_FALLS.get(), 0.9f);
    }

    private static void comes(Minecraft mc, VoyageMomentPayload m) {
        level = mc.level;
        at = m.at();
        middle = at.getBottomCenter();
        ring = new LightRing(middle.x, middle.y, middle.z, RaidBeats.FAR, LightRing.LEADS, LightRing.seconds(RaidBeats.FAR), true);
        lamps = find(level, at);
        ticks = 0;
        pulled = -1;
        end = null;
        ship = null;
        RingLight.run(level, ring, Light.GLOAM, -1);
        if (StagedMoments.first("gloam_raid"))
            MomentCard.show(new MomentCard(I18n.get("primordia.ui.voyage_moment.raid"), m.planet(), I18n.get("primordia.ui.voyage_moment.raid.line"), Light.GLOAM.hot));
    }

    private static void clear() {
        level = null;
        at = null;
        lamps = List.of();
    }

    /** What shines round here, the nearest to the middle first. */
    private static List<Vec3> find(ClientLevel level, BlockPos at) {
        int r = (int) RaidBeats.FAR;
        List<Vec3> out = new ArrayList<>();
        for (int cx = at.getX() - r >> 4; cx <= at.getX() + r >> 4; cx++) for (int cz = at.getZ() - r >> 4; cz <= at.getZ() + r >> 4; cz++) {
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            if (c == null) continue;
            for (int sy = SectionPos.blockToSectionCoord(at.getY() - 8); sy <= SectionPos.blockToSectionCoord(at.getY() + 24); sy++) {
                int i = c.getSectionIndexFromSectionY(sy);
                if (i < 0 || i >= c.getSectionsCount()) continue;
                LevelChunkSection s = c.getSection(i);
                if (s.hasOnlyAir() || !s.maybeHas(b -> b.getLightEmission() >= LAMP)) continue;
                for (int j = 0; j < 4096; j++) {
                    int x = j & 15, z = j >> 4 & 15, y = j >> 8;
                    if (s.getBlockState(x, y, z).getLightEmission() >= LAMP) out.add(new Vec3((cx << 4) + x + 0.5, (sy << 4) + y + 0.5, (cz << 4) + z + 0.5));
                }
            }
        }
        Vec3 middle = at.getCenter();
        return out.stream().filter(v -> v.subtract(middle).horizontalDistance() <= r).sorted(Comparator.comparingDouble(v -> v.distanceToSqr(middle))).limit(RaidBeats.LAMPS).toList();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (level == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        ticks++;
        if (pulled >= 0) pulled++;
        if (end == null) return;
        ended++;
        if (end == Phase.LOST && (level.getDayTime() / 24000 != day || ended > OUT)) {
            end = Phase.WON; // a new day: they come back as they do when it is beaten, and nothing falls
            ship = null;
            ended = 0;
        } else if (end == Phase.WON && ended > 20 * (Math.max(RaidBeats.BACK, RaidBeats.FALLS) + 1)) clear();
    }

    /** The share of the lamps' light that is gone where this player stands, for the light map. */
    public static float dark(ClientLevel in, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (level == null || in != level || mc.player == null) return 0;
        double k = end == Phase.WON ? RaidBeats.back(lamps.size(), (ended + partial) / 20) : RaidBeats.comes(ring, (ticks + partial) / 20);
        return (float) (k * (1 - RaidBeats.FLOOR) * RaidBeats.reach(mc.player.position().subtract(middle).horizontalDistance()));
    }

    // ---- what is drawn ------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (level == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || Minecraft.getInstance().level != level || MomentPlayer.holding()) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        if (cam.subtract(middle).horizontalDistance() > RaidBeats.FAR * 3) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        double t = (ticks + partial) / 20, over = (ended + partial) / 20;
        Vec3 down = null;
        if (end == Phase.WON && ship != null && over < RaidBeats.FALLS) {
            down = fallen(over);
            StarWonView.hover(ship, down.x - cam.x, down.y - cam.y, down.z - cam.z, yaw(), 40 * RaidBeats.falls(over), -1, buffers, LightTexture.FULL_BRIGHT);
        }
        GrantLight.begin(buffers, e.getCamera());
        lamps(cam, t, over);
        if (end != Phase.WON) eyes(cam, partial, RaidBeats.comes(ring, t));
        if (pulled >= 0) beam(cam, partial, (pulled + partial) / 20);
        if (down != null) for (int i = 0; i < 10; i++) { // fire behind it, all the way back to where it was hit
            Vec3 p = fallen(Math.max(0, over - i * 0.07)).subtract(cam);
            GrantLight.glow(p.add(0, 1.5, 0), 3.2 - i * 0.22, i < 3 ? Light.FORCE.hot : Light.GLOAM.hot, 0.6 * (1 - i / 10.0));
        } else if (end == Phase.WON && ship != null) GrantLight.glow(fallen(RaidBeats.FALLS).subtract(cam).add(0, 2, 0), 16, Light.GLOAM.hot, 0.8 * (1 - Ease.soft(0, 0.8, over - RaidBeats.FALLS)));
        GrantLight.end();
    }

    private static Vec3 away() {
        Vec3 d = fell.subtract(middle).multiply(1, 0, 1);
        return d.lengthSqr() < 1 ? new Vec3(1, 0, 0) : d.normalize();
    }

    private static double yaw() {
        Vec3 d = away();
        return Math.toDegrees(Mth.atan2(-d.x, d.z));
    }

    /** Where the raider is, on its way down to a place past the houses. */
    private static Vec3 fallen(double t) {
        double far = Math.max(RaidBeats.BEYOND, fell.subtract(middle).horizontalDistance() + 12), u = Math.clamp(t / RaidBeats.FALLS, 0, 1);
        Vec3 to = middle.add(away().scale(far)), over = fell.lerp(to, u);
        double ground = RingLight.top(level, ring, to.x, to.z);
        return new Vec3(over.x, Mth.lerp(RaidBeats.falls(t), fell.y, Math.min(fell.y, ground)), over.z);
    }

    /** Each lamp's last glow as the ring goes over it, and its first when it burns again. */
    private static void lamps(Vec3 cam, double t, double over) {
        for (int i = 0; i < lamps.size(); i++) {
            Vec3 p = lamps.get(i);
            double k = 0;
            if (end == Phase.WON) {
                double lit = RaidBeats.lit(i, lamps.size(), over);
                k = 4 * lit * (1 - lit);
            } else if (end == null && t < ring.starts() + ring.lasts() + 0.5) {
                double left = Math.hypot(p.x - ring.x(), p.z - ring.z()) - ring.radius(t); // blocks since the front went over it
                k = t < ring.starts() || left < 0 ? 0 : Math.max(0, 1 - left / 6);
            }
            if (k < 0.02) continue;
            GrantLight.glow(p.subtract(cam), 2.6, GOLD, 0.6 * k);
            GrantLight.spark(p.subtract(cam), 0.4, PALE, GOLD, 0.9 * k);
        }
    }

    private static List<Voids.CorsairEntity> raiders() { return level.getEntitiesOfClass(Voids.CorsairEntity.class, new AABB(at).inflate(RaidBeats.FAR * 2), Entity::isAlive); }

    /** Two red eyes on every raider, so that the dark never hides one. */
    private static void eyes(Vec3 cam, float partial, double k) {
        for (Voids.CorsairEntity c : raiders()) {
            double a = Math.toRadians(c.getViewYRot(partial)), s = Math.sin(a), f = Math.cos(a), ahead = c.getBbWidth() / 2 + 0.2, wide = c.getBbWidth() * 0.22;
            Vec3 o = c.getPosition(partial).subtract(cam).add(-s * ahead, c.getBbHeight() * 0.5, f * ahead);
            for (int e = -1; e <= 1; e += 2) {
                Vec3 p = o.add(f * wide * e, 0, s * wide * e);
                GrantLight.spark(p, 0.34, Light.GLOAM.hot, 0xFF1030, k);
                GrantLight.glow(p, 1.6, 0xFF1030, 0.6 * k);
            }
        }
    }

    /** A red beam from the store to the raider that hangs over it, with a crate for each part of what it takes. */
    private static void beam(Vec3 cam, float partial, double t) {
        if (!(level.getEntity(raider) instanceof Voids.CorsairEntity c) || !c.isAlive()) return;
        Vec3 from = middle.add(0, 1, 0), to = c.getPosition(partial);
        double k = Ease.soft(0, 0.4, t) * (1 - Ease.soft(9, 15, to.subtract(from).horizontalDistance())) * (0.88 + 0.12 * Math.sin(t * 11));
        if (k < 0.02) return;
        Vec3 a = from.subtract(cam), b = to.subtract(cam);
        GrantLight.line(a, b, 2.2, Light.GLOAM.hot, 0.22 * k);
        GrantLight.line(a, b, 0.7, Light.GLOAM.hot, 0.6 * k);
        GrantLight.glow(a, 4, Light.GLOAM.hot, 0.5 * k);
        for (int i = 0; i < crates; i++) {
            double u = RaidBeats.crate(i, t);
            if (u >= 0) GrantLight.pixel(a.lerp(b, u), 0.6 * Math.sin(t * 2 + i * 2.4), 0, 0.8, 0xC88A4A, k * Math.min(1, 6 * (1 - u)));
        }
    }
}
