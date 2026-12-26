package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.field.FieldLand;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.slf4j.Logger;

import java.util.UUID;

/** {@code -Pshots=battle}: two armies of 32 form up, the leader's order screen, and their battle from the side, close by and after. */
final class BattleShots {
    private BattleShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int HORN = 200;
    private static int there;

    /** Where to look from and at, beside the field's middle, when, and the picture's name. */
    private record View(int at, double x, double up, double z, double tx, double tz, String name) {}

    private static final View[] VIEWS = {new View(20, 0, 3, -84, 0, 0, "battle-1-forming"), new View(90, 0, 4, -80, 0, -50, "battle-2-orders"), new View(HORN + 700, 34, 14, 0, 0, 0, "battle-3-closing"),
            new View(HORN + 1000, 22, 8, 0, 0, 0, "battle-4-meeting"), new View(HORN + 1250, 12, 5, 4, 0, 0, "battle-5-close"), new View(HORN + 1450, 26, 12, 6, 0, 0, "battle-6-breaking"),
            new View(HORN + 2100, 10, 7, 8, 0, 0, "battle-7-after")};

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        UUID who = mc.player.getUUID();
        if (tick == 20) mc.options.renderDistance().set(12);
        if (tick == 40) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(who);
            p.setGameMode(GameType.CREATIVE);
            LOG.info("Shots: {}", Fields.fight(p, FieldLand.MEADOW, FieldForce.sample(Presets.ALL.get("hexapod").apply(UUID.randomUUID()), 0x3F6FD8, Plan.Nature.city(3, 0.8), 32, 3),
                    FieldForce.sample(Presets.ALL.get("starter").apply(UUID.randomUUID()), 0xC83A32, Plan.Nature.city(3, 0.8), 32, 3)));
        });
        if (!FieldLevel.is(mc.level.dimension())) {
            if (there > 0 || tick > 3000) mc.stop();
            return;
        }
        there++;
        PlayerFormClient.ORDERS.setDown(there > 60 && there < 140);
        for (View v : VIEWS) {
            if (there == v.at) server.execute(() -> look(server.getPlayerList().getPlayer(who), v));
            if (there == v.at + 40) {
                LOG.info("Shots: {} at {} frames a second", v.name, mc.getFps());
                Screenshot.grab(mc.gameDirectory, v.name + ".png", mc.getMainRenderTarget(), m -> {});
            }
        }
        if (there == HORN) server.execute(() -> Fields.soundHorn(server.getPlayerList().getPlayer(who)));
        if (there > VIEWS[VIEWS.length - 1].at + 60) mc.stop();
    }

    private static void look(ServerPlayer p, View v) {
        if (!(p.level() instanceof FieldLevel field)) return;
        double mx = Fields.forTestsMiddle(p);
        double y = field.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) (mx + v.x), (int) v.z) + v.up;
        double ty = field.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) (mx + v.tx), (int) v.tz) + 1;
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        CivShotsWorld.view(p, mx + v.x, y, v.z, mx + v.tx, ty, v.tz);
    }
}
