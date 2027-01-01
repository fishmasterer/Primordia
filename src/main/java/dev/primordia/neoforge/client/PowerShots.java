package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.mobpower.MobPowers;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** {@code -Pshots=powers}, and a part of the release ones: each of the mobs' powers ({@link MobPower}) used once on a meadow in the sky, then their ring, then a blow through wheat. */
final class PowerShots {
    private PowerShots() {}

    private static final int X = -3000, Y = 200, Z = 3000, EACH = 130, START = 220;
    /** When each is pictured, in ticks from the press, in the order of {@link MobPower}. */
    private static final int[][] AT = {{12, 28, 34, 44}, {6, 14}, {20, 40, 52}, {14, 40}, {6, 50, 92}, {8, 20, 30}};
    private static CreatureEntity foe;

    /** One client tick in the world. True once all of it is taken. */
    static boolean run(Minecraft mc, int now) {
        var server = mc.getSingleplayerServer();
        if (server == null) return false;
        mc.getToasts().clear();
        UUID me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Shots: powers at tick {}", now, e);
            }
        });
        if (now == 5) onServer.accept(PowerShots::lay);
        if (now == 10) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        int i = Math.floorDiv(now - START, EACH), t = Math.floorMod(now - START, EACH);
        MobPower[] all = MobPower.values();
        if (i < 0) return false;
        if (i < all.length) {
            MobPower m = all[i];
            if (t == 0) onServer.accept(p -> ready(p, m));
            if (t == 15) onServer.accept(p -> {
                LogUtils.getLogger().info("Shots: power {} ready {} begun {}", m, MobPowers.ready(p), MobPowers.press(p));
                if (m == MobPower.WHIRL) shoot(p);
            });
            if (m == MobPower.FUSE && t == 15 + 31) onServer.accept(MobPowers::release);
            if (m == MobPower.ROD_RING && (t == 15 + 38 || t == 15 + 50)) onServer.accept(MobPowers::press);
            for (int n = 0; n < AT[i].length; n++) if (t == 15 + AT[i][n]) DevShots.shot(mc, "power-" + (i + 1) + "-" + m.id() + "-" + n);
            return false;
        }
        if (i == all.length) {
            if (t == 5) mc.setScreen(new MobPowerScreen(false));
            if (t == 20) DevShots.shot(mc, "power-7-ring");
            if (t == 25) mc.setScreen(null);
            return false;
        }
        if (i == all.length + 1) {
            if (t == 0) onServer.accept(PowerShots::wheat);
            if (t == 5) mc.options.setCameraType(CameraType.FIRST_PERSON);
            if (t >= 20 && t < 40) {
                mc.player.setYRot(0);
                mc.player.setXRot(0);
            }
            // Pressed and held: the press strikes, and holding on doesn't cut the wheat.
            if (t == 30) KeyMapping.click(mc.options.keyAttack.getKey());
            mc.options.keyAttack.setDown(t >= 30 && t < 38);
            if (t == 32) DevShots.shot(mc, "power-8-through-wheat");
            if (t == 45) onServer.accept(p -> LogUtils.getLogger().info("Shots: a blow through wheat: foe at {} of {}, wheat stands {}",
                    foe.getHealth(), foe.getMaxHealth(), p.serverLevel().getBlockState(new BlockPos(X, Y, Z + 1)).is(Blocks.WHEAT)));
            if (t == 50) onServer.accept(p -> {
                MobPowers.rested(p);
                p.setGameMode(GameType.CREATIVE);
                Forms.set(p, Optional.empty());
                p.teleportTo(p.server.overworld(), 0.5, 150, 0.5, 0, 0);
            });
            return t > 60;
        }
        return true;
    }

    private static void lay(ServerPlayer p) {
        var level = p.serverLevel();
        for (BlockPos b : BlockPos.betweenClosed(X - 12, Y - 1, Z - 12, X + 12, Y - 1, Z + 18)) level.setBlockAndUpdate(b, Blocks.GRASS_BLOCK.defaultBlockState());
        level.setDayTime(3000);
        p.setGameMode(GameType.SURVIVAL);
        p.setData(Primordia.FORM, Forms.get(p).withStage(dev.primordia.core.stage.Stage.CREATURE));
        var g = Presets.ALL.get("starter").apply(p.getUUID());
        for (MobPower m : MobPower.values()) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get(m.part).orElseThrow());
        Forms.set(p, Optional.of(g));
        p.teleportTo(level, X + 0.5, Y, Z + 0.5, 0, 15);
    }

    /** A foe behind wheat as high as the player's eyes. */
    private static void wheat(ServerPlayer p) {
        ready(p, MobPower.FUSE);
        foe.moveTo(X + 0.5, Y, Z + 2.6, 180, 0);
        foe.setAggressive(true);
        for (BlockPos b : BlockPos.betweenClosed(X - 2, Y, Z + 1, X + 2, Y, Z + 1))
            p.serverLevel().setBlock(b, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void ready(ServerPlayer p, MobPower m) {
        var level = p.serverLevel();
        List<net.minecraft.world.entity.Entity> gone = new ArrayList<>(level.getEntities(p, p.getBoundingBox().inflate(40), e -> !(e instanceof ServerPlayer)));
        gone.forEach(net.minecraft.world.entity.Entity::discard);
        MobPowers.rested(p, m.name());
        p.setHealth(Math.max(1, p.getMaxHealth() - 8));
        p.teleportTo(level, X + 0.5, Y, Z + 0.5, 0, 15);
        foe = Primordia.CREATURE.get().create(level);
        foe.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        foe.moveTo(X + (m == MobPower.SWAP ? 0.5 : 3.5), Y, Z + (m == MobPower.SWAP ? 8 : m == MobPower.SHED || m == MobPower.PLAY_DEAD ? 6 : 3), 180, 0);
        boolean thinks = m == MobPower.SHED || m == MobPower.PLAY_DEAD;
        foe.setNoAi(!thinks);
        level.addFreshEntity(foe);
        if (thinks) foe.setTarget(p);
    }

    /** Three arrows from somebody in front of them. */
    private static void shoot(ServerPlayer p) {
        var level = p.serverLevel();
        var archer = EntityType.SKELETON.create(level);
        archer.setNoAi(true);
        archer.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        archer.moveTo(X + 0.5, Y, Z + 14.5, 180, 0);
        level.addFreshEntity(archer);
        for (int i = 0; i < 3; i++) {
            Arrow a = new Arrow(level, archer, new ItemStack(Items.ARROW), null);
            a.setPos(X + 0.5, Y + 1.4, Z + 13.5 + i * 3);
            a.shoot(0, 0.06, -1, 1.1f, 0);
            level.addFreshEntity(a);
        }
    }
}
