package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.home.HomeFinds.Kind;
import dev.primordia.core.home.HomeFinds.Layer;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.home.HomeFindsWorld;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=below}: life in the sea and the caves as a player meets it, in a world made the ordinary way: each find
 * that lies there, looked for on the grids and not put down, then the Drifting Giant, the Tidecrown Elder, the Burrowing
 * Giant and Nightbellow awake, and a sidestep taken while swimming.
 */
final class BelowShots {
    private BelowShots() {}

    private static final int EACH = 300, FIGHT = 900, EVERY = 60;
    private static final Kind[] FINDS = {Kind.SUNKEN_RIBS, Kind.SHELL_FIELD, Kind.CHIMNEY_RING, Kind.CRYSTAL_CHAMBER, Kind.BONE_PIT, Kind.PAINTED_WALL};
    private static final String[] FIGHTS = {"giant-sea", "reef", "giant-cave", "caves"};
    private static final Map<Kind, HomeFindsWorld.Placed> at = new EnumMap<>(Kind.class);
    private static Vec3 from;
    private static volatile boolean looked;
    private static int waited;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        var me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Shots: below at tick {}", mc.player.tickCount, e);
            }
        });
        if (tick == 20) onServer.accept(BelowShots::ready);
        if (!looked) waited = tick; // going over the grids holds the server up for a while
        tick -= waited;
        if (tick < 60) return;
        int n = (tick - 60) / EACH, t = (tick - 60) % EACH;
        if (n < FINDS.length) {
            Kind kind = FINDS[n];
            if (t == 0) onServer.accept(p -> look(p, kind));
            if (t == EACH - 90) DevShots.shot(mc, "below-" + (n + 1) + "-" + kind.id());
            if (t == EACH - 80) onServer.accept(p -> { // as they would see it, with their own eyes
                p.removeAllEffects();
                HomeFindsWorld.Placed f = at.get(kind);
                if (f != null) dev.primordia.neoforge.home.HomeFindWork.forTestsSecond(p);
            });
            if (t == EACH - 40) DevShots.shot(mc, "below-" + (n + 1) + "-" + kind.id() + "-found");
            return;
        }
        int s = tick - 60 - FINDS.length * EACH, i = s / FIGHT, u = s % FIGHT;
        if (i >= FIGHTS.length) {
            mc.stop();
            return;
        }
        String fight = FIGHTS[i];
        if (u == 0) onServer.accept(p -> stand(p, fight));
        if (u == 60) mc.player.connection.sendCommand("primordia test boss " + (fight.startsWith("giant") ? "giant" : fight));
        if (u == 80) onServer.accept(p -> {
            for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(48), c -> c.isGiant() || c.isApex())) {
                c.setTarget(p);
                LogUtils.getLogger().info("Shots: {} is {} at {}, {} from the player", fight, c.getName().getString(), c.blockPosition(), c.distanceTo(p));
            }
        });
        if (fight.equals("reef") && u >= 200 && u < 260) {
            mc.options.keyUp.setDown(false);
            mc.options.keyRight.setDown(true);
            if (u == 205) from = mc.player.position();
            if (u == 206) net.minecraft.client.KeyMapping.click(EvadeClient.EVADE.getKey());
            if (u == 220) LogUtils.getLogger().info("Shots: a sidestep in the water went {} blocks in 14 ticks, in water {}", from.distanceTo(mc.player.position()), mc.player.isInWater());
        } else mc.options.keyRight.setDown(false);
        CreatureEntity boss = mc.level.getEntitiesOfClass(CreatureEntity.class, mc.player.getBoundingBox().inflate(64), c -> c.isGiant() || c.isApex()).stream().findFirst().orElse(null);
        if (boss != null) mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, boss.position().add(0, boss.getBbHeight() * 0.5, 0));
        if (u >= 90 && u % EVERY == 0) {
            DevShots.shot(mc, "below-fight-" + fight + "-" + u / EVERY);
            LogUtils.getLogger().info("Shots: {} {}: boss {}, player at {} health {} in water {}", fight, u, boss == null ? "none" : boss.position() + " health " + boss.getHealth(), mc.player.position(), mc.player.getHealth(), mc.player.isInWater());
        }
    }

    private static void ready(ServerPlayer p) {
        var g = Presets.ALL.get("starter").apply(new UUID(7, 7));
        for (String part : List.of("gill_slits", "fin_side", "eyes_lidded")) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.setGameMode(GameType.SURVIVAL);
        ServerLevel level = p.serverLevel();
        level.setDayTime(6000);
        p.server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        long began = System.nanoTime();
        var near = HomeFindsWorld.near(level, p.getBlockX(), p.getBlockZ(), 3000);
        int[] n = new int[3];
        for (var f : near) {
            n[f.kind().layer.ordinal()]++;
            if (!at.containsKey(f.kind()) || at.get(f.kind()).distance(p.getX(), p.getZ()) > f.distance(p.getX(), p.getZ())) at.put(f.kind(), f);
        }
        LogUtils.getLogger().info("Shots: {} finds within 3000 blocks (land {}, sea {}, caves {}) in {} ms", near.size(), n[0], n[1], n[2], (System.nanoTime() - began) / 1_000_000);
        looked = true;
    }

    /** Beside a find where it was made, looking at its middle. */
    private static void look(ServerPlayer p, Kind kind) {
        HomeFindsWorld.Placed f = at.get(kind);
        if (f == null) {
            LogUtils.getLogger().error("Shots: no {} within 3000 blocks", kind);
            return;
        }
        ServerLevel level = p.serverLevel();
        PlayerElements.bear(p, kind.layer == Layer.SEA ? Dwelling.WATER : Dwelling.UNDERGROUND);
        p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 2000, 0, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20000, 4, false, false));
        double[] by = switch (kind) {
            case SUNKEN_RIBS -> new double[]{4, 5, 11, -4, 1, 0};
            case SHELL_FIELD, CHIMNEY_RING -> new double[]{7, 5, 7, 0, 0, 0};
            case BONE_PIT -> new double[]{1, 0.1, 8, -8, 2, 0};
            case PAINTED_WALL -> new double[]{-4, 0.1, -1, 6, 3, 0};
            default -> new double[]{-1, 0.1, 1, 6, 2, 2};
        };
        int[] a = dev.primordia.core.home.HomeFindShapes.turned((int) Math.round(by[0]), (int) Math.round(by[2]), f.turn());
        int[] b = dev.primordia.core.home.HomeFindShapes.turned((int) by[3], (int) by[5], f.turn());
        level.getChunk(f.x() >> 4, f.z() >> 4);
        CivShotsWorld.view(p, f.x() + a[0] + 0.5, f.y() + by[1], f.z() + a[1] + 0.5, f.x() + b[0] + 0.5, f.y() + by[4], f.z() + b[1] + 0.5);
        int works = 0;
        for (var w : HomeFindsWorld.works(f)) for (int y = -9; y <= 9; y++)
            if (level.getBlockState(new BlockPos(w.x(), f.y() + y, w.z())).is(dev.primordia.neoforge.home.HomeFindsSetup.HOME_FIND.get())) works++;
        LogUtils.getLogger().info("Shots: {} at {} {} {}, {} of {} working blocks stand", kind, f.x(), f.y(), f.z(), works, HomeFindsWorld.works(f).size());
    }

    /** Where a fight is had: in the open sea over a find's floor, or in a hall of the caves. */
    private static void stand(ServerPlayer p, String fight) {
        ServerLevel level = p.serverLevel();
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, new AABB(p.blockPosition()).inflate(96), c -> c.isGiant() || c.isApex())) c.discard();
        p.removeAllEffects();
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 20000, 4, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20000, 4, false, false));
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        if (fight.endsWith("sea") || fight.equals("reef")) {
            var f = at.getOrDefault(Kind.SUNKEN_RIBS, at.get(Kind.SHELL_FIELD));
            if (f == null) return;
            PlayerElements.bear(p, Dwelling.WATER);
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, f.x(), f.z());
            p.teleportTo(level, f.x() + 0.5, Math.max(f.y() + 3, top - 6), f.z() + (fight.equals("reef") ? 60.5 : -59.5), 0, 0);
            return;
        }
        PlayerElements.bear(p, Dwelling.UNDERGROUND);
        var f = at.get(Kind.BONE_PIT);
        BlockPos floor = new BlockPos(f.x() + (fight.equals("caves") ? 100 : 0), -30, f.z() + 60);
        BlockPos hall = dev.primordia.neoforge.progress.Arenas.forTestsHall(level, floor);
        p.teleportTo(level, hall.getX() + 0.5, hall.getY() + 1, hall.getZ() - 10.5, 0, 0);
    }
}
