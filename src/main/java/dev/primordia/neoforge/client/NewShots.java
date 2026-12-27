package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/**
 * {@code -Pshots=new}: on flat land, the biggest body walked through a door and up a ladder with the game's own keys, then all of
 * {@code party}, {@code people} and {@code market}. {@code -Pshots=valley}: a new world as whoever made it first sees it. Both log
 * which of the mod's sounds were played, and how often.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class NewShots {
    private NewShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final TreeMap<String, Integer> HEARD = new TreeMap<>();
    private static final int Y = -60, HIGH = 5;
    private static int part, from;

    @SubscribeEvent
    static void heard(PlaySoundEvent e) {
        if (!DevShots.ENABLED || e.getSound() == null) return;
        var id = e.getSound().getLocation();
        if (id.getNamespace().equals(Primordia.MODID)) HEARD.merge(id.getPath(), 1, Integer::sum);
    }

    /** One client tick on flat land. */
    static void tick(Minecraft mc, int tick) {
        int t = tick - from;
        switch (part) {
            case 0 -> { if (doors(mc, t)) next(tick); }
            case 1 -> { if (PartyShots.run(mc, t)) next(tick); }
            case 2 -> {
                if (t == 0) {
                    mc.setScreen(null);
                    mc.getWindow().setWindowed(1708, 960);
                    mc.options.guiScale().set(4);
                    mc.resizeDisplay();
                }
                if (PeopleShots.run(mc, t)) next(tick);
            }
            default -> MarketShots.tick(mc, t); // stops the game at its end
        }
        if (t % 200 == 199) LOG.info("Shots: sounds so far {}", HEARD);
    }

    private static void next(int tick) {
        LOG.info("Shots: new, part {} done, sounds {}", part, HEARD);
        part++;
        from = tick + 1;
    }

    // ---- a door and a ladder -------------------------------------------------------------------------------------------

    private static boolean doors(Minecraft mc, int t) {
        var server = mc.getSingleplayerServer();
        if (server == null) return false;
        var me = mc.player.getUUID();
        if (t == 20) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.setGameMode(GameType.SURVIVAL);
            Forms.set(p, Optional.of(GenomeEdits.reshape(Presets.ALL.get("starter").apply(me), 2.6, 0.6).withParts(List.of(
                    new PartPlacement("primordia:leg_fast", 0.5, 90, Vec3.ZERO, 3, true)))));
            build(p.serverLevel());
            p.teleportTo(p.serverLevel(), 0.5, Y, 4.5, 180, 0);
        });
        if (t == 70) mc.options.keyUp.setDown(true);
        if (t == 76) DevShots.shot(mc, "door-1-in-it");
        if (t == 110) {
            mc.options.keyUp.setDown(false);
            LOG.info("Shots: door: {} at z {} (it stands at 0), {} high, {}", mc.player.getZ() < -1 ? "through" : "STUCK", mc.player.getZ(), mc.player.getBbHeight(), mc.player.getPose());
        }
        if (t == 115) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.teleportTo(p.serverLevel(), 10.5, Y, 1.5, 180, 0);
        });
        if (t == 135) mc.options.keyUp.setDown(true);
        if (t == 150) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if (t == 155) DevShots.shot(mc, "door-2-ladder");
        if (t == 158) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (t > 158 && mc.player.getY() >= Y + HIGH) mc.options.keyUp.setDown(false); // up: no further, or it walks off the far side
        if (t == 230) {
            mc.options.keyUp.setDown(false);
            LOG.info("Shots: ladder: {} at y {} (its top is at {}), z {}", mc.player.getY() >= Y + HIGH - 0.01 ? "up" : "STUCK", mc.player.getY(), Y + HIGH, mc.player.getZ());
            DevShots.shot(mc, "door-3-up");
        }
        if (t == 240) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.setGameMode(GameType.CREATIVE);
            Forms.set(p, Optional.empty());
            p.teleportTo(p.serverLevel(), 200.5, Y, 200.5, 180, 0);
        });
        return t >= 300;
    }

    /** A wall with an open door in it at 0, 0, and at 10, 0 a ladder up a shaft one block wide with an open trapdoor over it. */
    private static void build(ServerLevel level) {
        BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
        for (int x = -4; x <= 4; x++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(new BlockPos(x, Y + y, 0), stone);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.OPEN, true);
        level.setBlock(new BlockPos(0, Y, 0), door, 2 | 16);
        level.setBlock(new BlockPos(0, Y + 1, 0), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2 | 16);
        for (int x = 9; x <= 11; x++) for (int z = -2; z <= 0; z++) for (int y = 0; y < HIGH; y++) level.setBlockAndUpdate(new BlockPos(x, Y + y, z), stone);
        for (int y = 0; y < HIGH; y++) level.setBlockAndUpdate(new BlockPos(10, Y + y, -1), Blocks.AIR.defaultBlockState());
        for (int y = 0; y < 2; y++) level.setBlockAndUpdate(new BlockPos(10, Y + y, 0), Blocks.AIR.defaultBlockState());
        for (int y = 0; y < HIGH; y++) level.setBlockAndUpdate(new BlockPos(10, Y + y, -1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
    }

    // ---- a new world ---------------------------------------------------------------------------------------------------

    /** One client tick in a world just made. */
    static void valley(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        if (tick == 0) LOG.info("Shots: valley {}", dev.primordia.neoforge.start.StartWorld.valley(server.overworld()));
        if (tick == 40) DevShots.shot(mc, "valley-1-first-sight");
        if (tick == 200) DevShots.shot(mc, "valley-2-loaded");
        if (tick == 210) server.execute(() -> server.overworld().setDayTime(23500));
        if (tick == 260) DevShots.shot(mc, "valley-3-first-light");
        if (tick == 270) server.execute(() -> dev.primordia.neoforge.start.StartWorld.valley(server.overworld()).ifPresent(v -> {
            ServerPlayer p = server.getPlayerList().getPlayer(mc.player.getUUID());
            server.overworld().setDayTime(1500);
            CivShotsWorld.view(p, v.nest().x() + 0.5, v.nest().y() + 2, v.nest().z() + 0.5, v.beach().x(), v.beach().y(), v.beach().z());
        }));
        if (tick == 460) DevShots.shot(mc, "valley-4-beach-herd");
        if (tick == 470) server.execute(() -> dev.primordia.neoforge.start.StartWorld.valley(server.overworld()).ifPresent(v -> {
            ServerPlayer p = server.getPlayerList().getPlayer(mc.player.getUUID());
            CivShotsWorld.view(p, v.nest().x() + 0.5, v.nest().y() + 2, v.nest().z() + 0.5, v.site().x(), v.site().y() + 3, v.site().z());
        }));
        if (tick == 600) DevShots.shot(mc, "valley-5-bones");
        if (tick == 1200) { // long enough for the place's sound to come up
            LOG.info("Shots: valley sounds {}", HEARD);
            mc.stop();
        }
    }
}
