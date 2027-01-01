package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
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
 * {@code -Pshots=new}: on flat land, a parked ship and its ramp, the biggest body walked through a door and up a ladder with the game's own keys, the ring of apex moves and the trophies, then all of
 * {@code party}, {@code people} and {@code market}. {@code -Pshots=valley}: a new world as whoever made it first sees it. Both log
 * which of the mod's sounds were played, and how often.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class NewShots {
    private NewShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final TreeMap<String, Integer> HEARD = new TreeMap<>();
    private static final int Y = -60, HIGH = 5;
    /** {@code SHOT_ONLY=ramp}: only the parked ship; {@code moves}: only the keys and the Moves page. */
    private static final boolean ONLY_RAMP = "ramp".equals(System.getenv("SHOT_ONLY")), ONLY_MOVES = "moves".equals(System.getenv("SHOT_ONLY"));
    private static int part = ONLY_MOVES ? 2 : 0, from;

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
            case 0 -> { if (ramp(mc, t)) { if (ONLY_RAMP) mc.stop(); next(tick); } }
            case 1 -> { if (doors(mc, t)) next(tick); }
            case 2 -> { if (moves(mc, t)) { if (ONLY_MOVES) mc.stop(); next(tick); } }
            case 3 -> { if (PartyShots.run(mc, t)) next(tick); }
            case 4 -> {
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

    // ---- the apexes' moves ---------------------------------------------------------------------------------------------

    /** A body with many moves, its keys beside the hotbar, the Moves page with each set, and the Trophies page. */
    private static boolean moves(Minecraft mc, int t) {
        var server = mc.getSingleplayerServer();
        if (server == null) return false;
        var me = mc.player.getUUID();
        mc.getToasts().clear();
        if (t == 5) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(me);
            for (String part : List.of("primordia:mouth_crusher", "primordia:detail_frill", "primordia:horns_ram", "primordia:acid_sac", "primordia:creeper_pods", "primordia:breeze_coil"))
                body = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(part).isEmpty() ? body : dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(part).get());
            dev.primordia.neoforge.form.Forms.set(p, Optional.of(body));
            p.setData(Primordia.FORM, dev.primordia.neoforge.form.Forms.get(p).withStage(dev.primordia.core.stage.Stage.TRIBE));
            var hunts = dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts.NONE;
            for (var l : dev.primordia.core.crown.Crown.Land.values()) hunts = hunts.withDealt(l.name(), l.ordinal() % 2 == 0);
            var d = dev.primordia.neoforge.data.Evolution.get(p);
            dev.primordia.neoforge.data.Evolution.set(p, d.withGoals(d.goals().withApexDealt().withHunts(hunts)));
        });
        if (t == 50) LOG.info("Shots: moves: on keys {}, of the body {}, learnt {}", Moves.keys, Moves.body(), Moves.learnt());
        if (t == 60) Moves.press(mc, 3, false);
        if (t == 66) DevShots.shot(mc, "moves-1-hud");
        if (t == 70) Moves.put(dev.primordia.core.companion.MoveKeys.EXPLORE, 0, Moves.learnt().isEmpty() ? "" : Moves.learnt().getLast());
        if (t == 80) Moves.open();
        if (t == 95) for (int i = 0; i < 2; i++) mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0);
        if (t == 105) DevShots.shot(mc, "moves-2-page");
        if (t == 110) mc.setScreen(null);
        if (t == 112) Moves.next();
        if (t == 116) Moves.open();
        if (t == 130) DevShots.shot(mc, "moves-3-explore");
        if (t == 133) mc.setScreen(null);
        if (t == 135) Moves.next();
        if (t == 142) DevShots.shot(mc, "moves-4-social-hud");
        if (t == 145) Moves.open();
        if (t == 158) DevShots.shot(mc, "moves-5-social");
        if (t == 160) mc.setScreen(new TrophiesScreen(null));
        if (t == 175) DevShots.shot(mc, "moves-6-trophies");
        if (t == 178) {
            mc.setScreen(null);
            Moves.next();
        }
        return t > 185;
    }

    // ---- a parked ship -------------------------------------------------------------------------------------------------

    private static ShipEntity ship;
    private static net.minecraft.world.phys.Vec3 stood;
    private static float ramp;
    private static int moved, opened, shut;

    /** A ship comes down and stands. The log says whether it stirs and how often its ramp turns round, and then the player walks up it. */
    private static boolean ramp(Minecraft mc, int t) {
        var server = mc.getSingleplayerServer();
        if (server == null) return false;
        var me = mc.player.getUUID();
        if (t == 20) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            ShipTools.forTestsShip(p, p.serverLevel(), new BlockPos(100, Y + 4, 100), ShipLayout.starter(Hull.DART));
            CivShotsWorld.view(p, 112, Y + 4, 112, 100, Y + 1, 100);
        });
        if (t == 100) for (var e : mc.level.entitiesForRendering()) if (e instanceof ShipEntity s) {
            ship = s;
            stood = s.position();
            ramp = s.ramp(1);
        }
        if (ship == null) {
            if (t == 101) LOG.warn("Shots: ramp: no ship");
            return t > 101;
        }
        if (t > 100 && t <= 300) {
            if (!ship.position().equals(stood)) moved++;
            float now = ship.ramp(1);
            if (now < ramp) opened++;
            if (now > ramp) shut++;
            stood = ship.position();
            ramp = now;
        }
        if (t == 200) DevShots.shot(mc, "ramp-1-parked");
        if (t == 300) {
            LOG.info("Shots: parked ship: stirred on {} of 200 ticks, its ramp opened on {} and shut on {}, now {} (0 is down), landed {}, {}", moved, opened, shut, ramp, ship.landed(), ship.lies());
            var r = ship.model().ramps().getFirst();
            double far = ship.lies().getFirst().reach() + 2;
            double[] foot = r.spot(far, 0.5);
            net.minecraft.world.phys.Vec3 at = ship.position().add(foot[0], 0, foot[2]);
            float yaw = (float) Math.toDegrees(Math.atan2(r.out()[0], -r.out()[2]));
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.setGameMode(GameType.SURVIVAL);
                p.teleportTo(p.serverLevel(), at.x, at.y, at.z, yaw, 10);
            });
        }
        if (t == 330) DevShots.shot(mc, "ramp-2-before-it");
        if (t == 335) mc.options.keyUp.setDown(true);
        if (t > 335 && t < 380 && t % 5 == 0) LOG.info("Shots: on the ramp: {} over the ground, {} from the ship", mc.player.getY() - Y, mc.player.position().distanceTo(ship.position()));
        if (t == 347) DevShots.shot(mc, "ramp-3-on-it");
        if (t == 380) {
            mc.options.keyUp.setDown(false);
            DevShots.shot(mc, "ramp-4-up");
        }
        if (t == 390) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.serverLevel().getAllEntities().forEach(e -> { if (e instanceof ShipEntity) e.discard(); });
        });
        return t >= 400;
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
