package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.RivalLife;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code -Pshots=lords}: a lord and a ruler with troops behind them, standing, walking, from behind and from far off, then what the
 * cloaks of 40 of them cost a frame, and what eight parties far off cost the frame and the server.
 */
final class LordShots {
    private LordShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int Y = -60, HALF = 40, MANY = 40;
    private static final int[] SIDES = {0x3C6FB5, 0xB5483E, 0x3E8E5A, 0xB08A2E};
    private static final List<CreatureEntity> OUT = new ArrayList<>();
    /** Whether cloaks are left off, to compare. Read by the renderer; only these pictures set it. */
    static boolean bare;
    private static long nanos, from;
    private static int cloaks, drawn;

    /** The renderer says how long a cloak took to lay and hand over. */
    static void took(long ns) {
        nanos += ns;
        cloaks++;
    }

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        if (tick == 20) {
            mc.options.renderDistance().set(6);
            mc.options.hideGui = true;
            mc.options.framerateLimit().set(260);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) -> drawn++);
        }
        server.execute(() -> run(server.getPlayerList().getPlayer(mc.player.getUUID()), tick));
        switch (tick) {
            case 260 -> DevShots.shot(mc, "lords-1-front");
            case 300 -> DevShots.shot(mc, "lords-2-behind");
            case 338, 344, 350 -> DevShots.shot(mc, "lords-3-walking-" + tick);
            case 400 -> DevShots.shot(mc, "lords-4-far");
            case 620 -> DevShots.shot(mc, "lords-5-many");
            case 640 -> start();
            case 740 -> LOG.info("Shots: with cloaks {} ms a frame; {} microseconds a cloak, {} cloaks a frame", perFrame(), nanos / 1000 / Math.max(1, cloaks), cloaks / framesDrawn());
            case 741 -> bare = true;
            case 760 -> start();
            case 890 -> mc.options.renderDistance().set(10);
            case 860 -> LOG.info("Shots: without {} ms a frame", perFrame());
            case 1100 -> DevShots.shot(mc, "lords-6-parties-far");
            case 1120, 1420 -> start();
            case 1260 -> LOG.info("Shots: {} bodies of parties 66 to 110 blocks off, drawn: {} ms a frame, a server tick {} ms", OUT.size(), perFrame(), server.getAverageTickTimeNanos() / 10_000 / 100.0);
            case 1261 -> server.execute(() -> OUT.forEach(c -> c.setArmyFlag(0)));
            case 1560 -> LOG.info("Shots: not drawn past 64 blocks: {} ms a frame", perFrame());
            case 1561 -> server.execute(() -> OUT.forEach(CreatureEntity::discard));
            case 1720 -> LOG.info("Shots: without them a server tick {} ms", server.getAverageTickTimeNanos() / 10_000 / 100.0);
            case 1740 -> mc.stop();
            default -> { }
        }
    }

    private static void start() {
        from = System.nanoTime();
        drawn = cloaks = 0;
        nanos = 0;
    }

    private static int framesDrawn() { return Math.max(1, drawn); }

    private static double perFrame() { return Math.round((System.nanoTime() - from) / 1e4 / framesDrawn()) / 100.0; }

    private static void run(ServerPlayer p, int tick) {
        if (p == null) return;
        ServerLevel level = p.serverLevel();
        if (tick == 30) {
            p.setGameMode(GameType.SPECTATOR);
            CivShotsWorld.view(p, 0, Y + 3, 10, 0, Y, 0);
        }
        if (tick == 80) {
            for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) level.setBlock(new BlockPos(x, Y - 1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            level.setDayTime(3500);
        }
        if (tick == 100) {
            for (int i = 0; i < 4; i++) {
                CreatureEntity lord = body(level, i, i * 5 - 7.5, 0);
                if (lord == null) continue;
                RivalLife.cloak(lord, SIDES[i], i % 2 == 1, dev.primordia.core.look.Dress.leader(i));
                if (i == 0) lord.setArmyFlag(24);
                for (int k = 0; k < 2; k++) {
                    CreatureEntity troop = body(level, i, i * 5 - 8.5 + k * 2, -4);
                    if (troop != null) troop.setSquadMarks(SquadMarks.of(SIDES[i], false, Troop.all().get(k)));
                }
            }
        }
        if (tick == 200) CivShotsWorld.view(p, 3, Y + 3, 10, 0, Y + 0.6, -1);
        if (tick == 262) CivShotsWorld.view(p, 4, Y + 5, -11, 0, Y + 0.6, -1);
        if (tick == 302) CivShotsWorld.view(p, 12, Y + 3, 5, 0, Y + 0.6, 3);
        if (tick >= 310 && tick < 352) for (CreatureEntity c : OUT) {
            c.setNoAi(false);
            c.getNavigation().moveTo(c.getX(), c.getY(), 14, 1);
        }
        if (tick == 352) {
            OUT.forEach(c -> c.setNoAi(true));
            CivShotsWorld.view(p, 6, Y + 12, 44, 0, Y, 0);
        }
        if (tick == 900) parties(level, p);
        if (tick > 900 && tick < 1560 && tick % 40 == 0) for (CreatureEntity c : OUT) c.getNavigation().moveTo(c.getX() + (tick / 200 % 2 == 0 ? 10 : -10), c.getY(), c.getZ(), 1);
        if (tick == 402) {
            OUT.forEach(c -> c.discard());
            OUT.clear();
            for (int i = 0; i < MANY; i++) {
                CreatureEntity c = body(level, i % 4, i % 8 * 3 - 10.5, i / 8 * -3.2);
                if (c != null) RivalLife.cloak(c, SIDES[i % 4], i % 5 == 0, dev.primordia.core.look.Dress.leader(i));
            }
            CivShotsWorld.view(p, 0, Y + 6, 11, 0, Y, -4);
        }
    }

    /** Eight parties of five on the move, from 66 blocks off to 110, all in view. */
    private static void parties(ServerLevel level, ServerPlayer p) {
        OUT.forEach(CreatureEntity::discard);
        OUT.clear();
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(-28 + i * 8), far = 66 + i % 4 * 14.5;
            for (int k = 0; k < 5; k++) {
                CreatureEntity c = body(level, i % 4, Math.sin(a) * far + k * 1.8, 20 - Math.cos(a) * far);
                if (c == null) continue;
                c.setArmyFlag(k == 0 ? 60 : CreatureEntity.TRAVELS);
                c.setSquadMarks(SquadMarks.of(SIDES[i % 4], false, Troop.all().get(k % 2)));
                if (k == 0) RivalLife.cloak(c, SIDES[i % 4], false, dev.primordia.core.look.Dress.leader(i));
                c.setNoAi(false);
            }
        }
        CivShotsWorld.view(p, 0, Y + 2, 20, 0, Y + 1, -60);
    }

    private static CreatureEntity body(ServerLevel level, int kind, double x, double z) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace("savanna")));
        c.setGenome(WildSpawns.designFor(level, "minecraft:savanna", biome, kind));
        c.setNoAi(true);
        c.setInvulnerable(true);
        c.setPersistenceRequired();
        c.moveTo(x, Y, z, 0, 0);
        c.setYBodyRot(0);
        c.setYHeadRot(0);
        level.addFreshEntity(c);
        OUT.add(c);
        return c;
    }
}
