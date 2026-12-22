package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Shaken;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Arenas;
import dev.primordia.neoforge.progress.Giants;
import dev.primordia.neoforge.progress.LairSites;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** The parts of {@code -Pshots=release} that look at money, sieges and boss fights ({@link DevShots} has the rest). */
final class ReleaseShots {
    private ReleaseShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** Each fight, with the kind of lair it is in, or none for open ground. */
    private record Fight(String name, @Nullable ApexDesigns.Lair lair, @Nullable net.minecraft.resources.ResourceLocation design) {}

    private static final List<Fight> FIGHTS = List.of(
            new Fight("ravager", ApexDesigns.Lair.BADLANDS, ApexDesigns.BADLANDS), new Fight("stalker", ApexDesigns.Lair.JUNGLE, ApexDesigns.JUNGLE),
            new Fight("colossus", ApexDesigns.Lair.SNOWY, ApexDesigns.SNOWY), new Fight("giant", null, null),
            new Fight("highwing", null, ApexDesigns.LOFT), new Fight("undertow", null, ApexDesigns.SELKE));
    private static final int LENGTH = 420;

    /** The first free block over the middle of each fight's ground, and the boss of the one running. Written by the server's thread. */
    private static final BlockPos[] AT = new BlockPos[FIGHTS.size()];
    @Nullable private static volatile CreatureEntity boss;
    private static String said = "";

    /** The purse, the town fund, the real market keeper of a rival city, and a siege camp. */
    static boolean screens(Minecraft mc, ClientPacketListener c, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        switch (tick) {
            case 5 -> server.execute(() -> dev.primordia.neoforge.money.Money.earn(server.getPlayerList().getPlayer(me), 120, "shots"));
            case 15 -> DevShots.shot(mc, "money-hud");
            case 20 -> MoneyScreen.ask(null);
            case 45 -> DevShots.shot(mc, "money-purse");
            case 46 -> MoneyScreen.askFund(null);
            case 70 -> DevShots.shot(mc, "money-fund");
            case 72 -> {
                mc.setScreen(null);
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(me);
                    if (!CityTalk.forTestsKeeper(p, p)) LOG.warn("Shots: no rival city's keeper to talk to");
                });
            }
            case 110 -> {
                DevShots.shot(mc, "money-keeper");
                if (!(mc.screen instanceof CityTalkScreen)) LOG.warn("Shots: no keeper's screen but {}", mc.screen);
            }
            case 112 -> mc.setScreen(new SiegeCampScreen(new SiegeCamp.Open(BlockPos.ZERO, "Harrowgate", List.of("Ram", "Catapult"), List.of("Siege tower"), List.of(600), 1, 2, List.of())));
            case 130 -> DevShots.shot(mc, "siege-camp");
            default -> { }
        }
        return tick >= 135;
    }

    /** Each boss in turn: a picture every 12 ticks as it fights a player nothing hurts, through its phases. */
    static boolean fights(Minecraft mc, ClientPacketListener c, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        if (tick == 5) {
            c.sendCommand("primordia test god");
            server.execute(() -> {
                server.setDifficulty(Difficulty.NORMAL, true);
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.setGameMode(GameType.SURVIVAL);
                ground(server.overworld());
                p.teleportTo(server.overworld(), AT[0].getX() + 0.5, AT[0].getY(), AT[0].getZ() + 10.5, 180, 5);
            });
        }
        int n = Math.floorDiv(tick - 60, LENGTH), t = Math.floorMod(tick - 60, LENGTH);
        if (n < 0) return false;
        if (n >= FIGHTS.size()) return true;
        Fight f = FIGHTS.get(n);
        if (t == 0) server.execute(() -> begin(server, server.getPlayerList().getPlayer(me), n));
        CreatureEntity b = boss;
        if (t < 45 || b == null) {
            if (t == 44) LOG.warn("Shots: no boss for {}", f.name);
            return false;
        }
        if (mc.level.getEntity(b.getId()) instanceof CreatureEntity seen) {
            Vec3 to = seen.position().add(0, seen.getBbHeight() * 0.5, 0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
        }
        // A brace now and then, to see the stamina bar and the pose.
        EvadeClient.EVADE.setDown(t > 90 && t < 115);
        server.execute(() -> fight(server.getPlayerList().getPlayer(me), f, b, t));
        if (t % 12 == 0) DevShots.shot(mc, "fight-" + f.name + "-" + String.format("%03d", t));
        return false;
    }

    /** Lays every fight's ground: the three arenas on natural land, and a flat for the rest. */
    private static void ground(ServerLevel level) {
        for (int i = 0; i < FIGHTS.size(); i++) {
            Fight f = FIGHTS.get(i);
            int x = -1024 + i * 90, z = 704;
            if (f.lair != null) {
                BlockPos site = LairSites.near(level, x, z, 40, 14);
                AT[i] = Arenas.build(level, site, f.lair);
            } else {
                AT[i] = new BlockPos(x, 141, z);
                for (BlockPos at : BlockPos.betweenClosed(AT[i].offset(-18, -1, -18), AT[i].offset(18, -1, 18))) level.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            }
            LOG.info("Shots: {} is fought at {}", f.name, AT[i]);
        }
    }

    private static void begin(MinecraftServer server, ServerPlayer p, int n) {
        ServerLevel level = server.overworld();
        CreatureEntity last = boss;
        if (last != null) last.discard();
        boss = null;
        said = "";
        Fight f = FIGHTS.get(n);
        BlockPos at = AT[n];
        p.removeAllEffects();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 9.5, 180, 5);
        CreatureEntity b;
        if (f.design == null) b = Giants.spawnAt(level, at);
        else {
            b = Primordia.CREATURE.get().create(level);
            b.setGenome(ApexDesigns.load(level, f.design));
            b.setRank(StageGoals.Rank.APEX);
            b.moveTo(at.getX() + 0.5, at.getY(), at.getZ() - 1.5, 0, 0);
            level.addFreshEntity(b);
            if (f.lair != null) LairSites.settle(level, b, at, at, at, 14);
        }
        boss = b;
    }

    private static void fight(@Nullable ServerPlayer p, Fight f, CreatureEntity b, int t) {
        if (p == null || !b.isAlive()) return;
        // Blows are exchanged, so its brain runs; then it is worn down to each later phase.
        if (t == 45 || t % 40 == 0) b.hurt(p.damageSources().playerAttack(p), 1);
        if (t == 150) b.setHealth(b.getMaxHealth() * 0.6f);
        if (t == 270) b.setHealth(b.getMaxHealth() * 0.3f);
        if (t == 200) Shaken.shake(p, b);
        // The giant's last part: up a column, where its hide closes and it shakes the ground.
        if (f.design == null && t == 290) {
            BlockPos at = p.blockPosition();
            for (int y = 0; y < 5; y++) p.serverLevel().setBlockAndUpdate(at.above(y), Blocks.STONE.defaultBlockState());
            p.teleportTo(at.getX() + 0.5, at.getY() + 5, at.getZ() + 0.5);
        }
        if (f.design == null && t > 290 && t % 15 == 0) b.hurt(p.damageSources().playerAttack(p), 1);
        String now = "phase " + b.phase().now() + ", " + b.brain().lastMove() + " for " + b.brain().lastWhy() + " (move " + b.brain().made() + ")";
        if (!now.equals(said)) LOG.info("Shots: {} at {}: {}", f.name, t, now);
        said = now;
    }
}
