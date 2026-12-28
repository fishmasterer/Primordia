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

/** The parts of {@code -Pshots=release} that look at money, sieges, boss fights and a ship's working rooms, and what is new in 0.34.0 ({@link DevShots} has the rest). */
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
    /** Set by the server's thread once every fight's ground is laid; the fights count from the client tick after. */
    private static volatile boolean laid;
    private static int start = -1;
    /** The rival tribe of the chief raid after the boss fights. */
    @Nullable private static volatile UUID rival;
    /** The player's tribe made for the raid, taken away after it so the later parts find a player with no tribe. */
    @Nullable private static volatile UUID tribe;
    private static final int RAID = 360;

    /** The purse, the town fund, the real market keeper of a rival city, and a siege camp. */
    static boolean screens(Minecraft mc, ClientPacketListener c, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        switch (tick) {
            case 5 -> server.execute(() -> dev.primordia.neoforge.money.Money.earn(server.getPlayerList().getPlayer(me), 6_000, "shots"));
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
            case 112 -> mc.setScreen(new SiegeCampScreen(SiegeShots.siege()));
            case 130 -> DevShots.shot(mc, "siege-camp");
            case 132 -> GateShots.bodies(mc);
            case 150 -> GateShots.open(mc, 4, "pack");
            case 175 -> DevShots.shot(mc, "apex-gate-four");
            case 177 -> GateShots.open(mc, 1, "know");
            case 200 -> DevShots.shot(mc, "apex-gate-alone");
            default -> { }
        }
        return tick >= 205;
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
                laid = true;
            });
        }
        // Making the ground can take longer than a few ticks: wait for it, then give the world a moment to arrive.
        if (!laid) return false;
        if (start < 0) start = tick + 40;
        int n = Math.floorDiv(tick - start, LENGTH), t = Math.floorMod(tick - start, LENGTH);
        if (n < 0) return false;
        if (n >= FIGHTS.size()) return raid(mc, c, tick - start - FIGHTS.size() * LENGTH);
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
                // Generate the land round the site first: a chunk never loaded has no height, so the arena came out at
                // the bottom of the world and the player fell out of it (0.31.0).
                for (int cx = (x - 64) >> 4; cx <= (x + 64) >> 4; cx++) for (int cz = (z - 64) >> 4; cz <= (z + 64) >> 4; cz++) level.getChunk(cx, cz);
                BlockPos site = LairSites.near(level, x, z, 40, 14);
                AT[i] = Arenas.build(level, site, f.lair);
                if (AT[i].getY() <= level.getMinBuildHeight() + 4) LOG.warn("Shots: {}'s arena is at the bottom of the world, {}", f.name, AT[i]);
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

    /**
     * A chief raid: a rival tribe's camp on the flat after the boss fights, its chief and guards out, then a blow that
     * makes the chief a champion, worn down to half health, where it calls its guards. A picture every 12 ticks.
     */
    private static boolean raid(Minecraft mc, ClientPacketListener c, int t) {
        MinecraftServer server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (t >= RAID) {
            server.execute(() -> {
                CreatureEntity b = boss;
                if (b != null) b.discard();
                boss = null;
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                if (p != null) p.setGameMode(GameType.CREATIVE);
                // In 0.32.0 the tribe stayed, so the hail and the city keeper later found a tribe's chief and no town.
                UUID made = tribe;
                if (made != null) dev.primordia.neoforge.tribe.TribeSavedData.get(server).remove(made);
                server.setDifficulty(Difficulty.PEACEFUL, true);
            });
            c.sendCommand("primordia test god");
            return true;
        }
        if (t == 0) server.execute(() -> camp(server, server.getPlayerList().getPlayer(me)));
        UUID r = rival;
        CreatureEntity chief = r == null ? null : dev.primordia.neoforge.tribe.RivalCamps.chief(server, r);
        if (chief != null && mc.level.getEntity(chief.getId()) instanceof CreatureEntity seen) {
            Vec3 to = seen.position().add(0, seen.getBbHeight() * 0.5, 0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
        }
        if (t == 60 && chief == null) LOG.warn("Shots: no rival chief came out for the raid");
        if (chief != null) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            if (p == null || !chief.isAlive()) return;
            if (t == 80 || t > 80 && t % 40 == 0) {
                chief.invulnerableTime = 0;
                chief.hurt(p.damageSources().playerAttack(p), 1);
            }
            if (t == 200) chief.setHealth(chief.getMaxHealth() * 0.45f);
            String now = "boss " + chief.fightsAsBoss() + ", phase " + chief.phase().now() + ", " + chief.brain().lastMove() + " for " + chief.brain().lastWhy();
            if (!now.equals(said)) LOG.info("Shots: chief at {}: {}", t, now);
            said = now;
        });
        if (t % 12 == 0 && t >= 36) DevShots.shot(mc, "raid-chief-" + String.format("%03d", t));
        return false;
    }

    /** Makes the player a tribe's chief and puts a rival camp in the middle of the last flat, the player 9 blocks off. */
    private static void camp(MinecraftServer server, @Nullable ServerPlayer p) {
        if (p == null) return;
        CreatureEntity last = boss;
        if (last != null) last.discard();
        boss = null;
        said = "";
        p.removeAllEffects();
        ServerLevel level = server.overworld();
        BlockPos at = new BlockPos(-1024 + FIGHTS.size() * 90, 141, 704);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-18, -1, -18), at.offset(18, -1, 18))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        var totem = new dev.primordia.core.tribe.Tribe.Totem(level.dimension().location().toString(), at.getX() - 12, at.getY(), at.getZ() + 12);
        var t = dev.primordia.core.tribe.Tribe.found(UUID.randomUUID(), p.getUUID(), "Shots Tribe", totem,
                new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        dev.primordia.neoforge.tribe.TribeSavedData.get(server).put(t);
        tribe = t.id();
        // Rivals come by a tribe's size, and this one has nobody yet: bring them all.
        var r = dev.primordia.neoforge.tribe.Rivals.appearAll(server, t).get(0);
        r = new dev.primordia.core.tribe.RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                new dev.primordia.core.tribe.Tribe.Totem(totem.dim(), at.getX(), at.getY(), at.getZ()), r.members(), r.size(), r.food(),
                true, 0, 0, null, null, null, null);
        dev.primordia.neoforge.tribe.RivalSavedData.get(server).put(r);
        level.setBlockAndUpdate(at, Primordia.RIVAL_TOTEM.get().defaultBlockState());
        rival = r.id();
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 9.5, 180, 5);
        LOG.info("Shots: the raid's camp is {} at {}", r.name(), at);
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

    /** How long the window's part lasts: a burn long enough for the engines to fall silent. */
    private static final int WINDOW_AT = 420, WINDOW_END = WINDOW_AT + 400;
    @Nullable private static volatile CreatureEntity target;
    /** Set by the server's thread once the shooting ground is laid and the player stands on it; the scene counts from a moment after. */
    private static volatile boolean ready;
    private static int readyAt = -1;

    /** Ranged mode with an automatic and a scatter part, being downed and seeing a downed friend, then a ship's window over a long burn in the Deep. */
    static boolean shooting(Minecraft mc, ClientPacketListener c, int now) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        BlockPos at = new BlockPos(-1024, 141, 900);
        if (now == 5) server.execute(() -> {
            layShooting(server, server.getPlayerList().getPlayer(me), at);
            ready = true;
        });
        // A fresh world is slow to make new land: count only once it is there and has reached the client.
        if (readyAt < 0) {
            if (!ready || mc.level.getBlockState(at.below()).isAir()) return false;
            readyAt = now - 25;
        }
        int tick = now - readyAt;
        if (tick >= WINDOW_AT) return window(mc, c, server, me, tick - WINDOW_AT);
        if (tick >= 60 && tick < 335) {
            mc.player.setYRot(180);
            mc.player.setXRot(tick < 240 ? -4 : 0); // the body's eyes are low, and the giant's middle is not
        }
        // Held from here to there: the beam fires by itself, runs hot and overheats; then it aims.
        mc.options.keyAttack.setDown(tick >= 80 && tick < 195);
        mc.options.keyUse.setDown(tick >= 150 && tick < 190);
        GiveUpClient.GIVE_UP.setDown(tick >= 342 && tick < 365);
        switch (tick) {
            case 65 -> net.minecraft.client.KeyMapping.click(PlayerFormClient.ABILITY[ShotClient.KEY].getKey());
            case 75 -> {
                DevShots.shot(mc, "new-1-ranged-on");
                LOG.info("Shots: ranged mode {} with {}", ShotClient.on(), ShotClient.mine());
            }
            case 100 -> DevShots.shot(mc, "new-2-beam-firing");
            case 140 -> DevShots.shot(mc, "new-3-beam-hot");
            case 175 -> DevShots.shot(mc, "new-4-beam-aimed");
            case 194 -> {
                DevShots.shot(mc, "new-5-beam-later");
                CreatureEntity k = target;
                LOG.info("Shots: heat {}, overheated {}, target at {}", ShotClient.strain.at(mc.level.getGameTime()), ShotClient.strain.overheated(), k == null ? "none" : k.getHealth() + " of " + k.getMaxHealth());
            }
            case 200 -> server.execute(() -> dev.primordia.neoforge.form.Forms.set(server.getPlayerList().getPlayer(me), java.util.Optional.of(DevShots.wearing("mouth_beak", "quill_back", "leg_fast"))));
            case 230 -> {
                if (!ShotClient.on()) net.minecraft.client.KeyMapping.click(PlayerFormClient.ABILITY[ShotClient.KEY].getKey());
            }
            case 236 -> net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey());
            case 239 -> {
                DevShots.shot(mc, "new-6-quills");
                LOG.info("Shots: ranged mode {} with {}", ShotClient.on(), ShotClient.mine());
            }
            case 250 -> server.execute(() -> {
                CreatureEntity k = target;
                if (k != null) k.discard();
                target = null;
            });
            // A friend down 28 blocks off, as the server would tell of one.
            case 260 -> ClientState.downed = new dev.primordia.neoforge.network.DownedAlliesPayload(List.of(
                    new dev.primordia.neoforge.network.DownedAlliesPayload.Marker(-1, "Friend", at.getX() + 0.5, at.getY(), at.getZ() - 27.5, 20, true)));
            case 275 -> DevShots.shot(mc, "new-7-friend-down");
            // A mod block with a card, under the goal line.
            case 276 -> server.execute(() -> server.overworld().setBlockAndUpdate(at.offset(0, 0, -3), dev.primordia.neoforge.voyage.Interiors.WINDOW.get().defaultBlockState()));
            case 304 -> DevShots.shot(mc, "new-7b-ship-window-card");
            case 280 -> ClientState.downed = dev.primordia.neoforge.network.DownedAlliesPayload.EMPTY;
            case 305 -> server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                dev.primordia.neoforge.form.Forms.knockDownForTest(p);
                dev.primordia.neoforge.form.Forms.forceSync(p);
            });
            case 335 -> DevShots.shot(mc, "new-8-downed");
            case 360 -> DevShots.shot(mc, "new-9-giving-up"); // let go before the two seconds are up
            case 370 -> LOG.info("Shots: let go of give up, health {}, dead {}", mc.player.getHealth(), mc.player.isDeadOrDying());
            case 372 -> server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.setGameMode(GameType.CREATIVE);
                dev.primordia.neoforge.form.Forms.revive(p, p);
            });
            default -> { }
        }
        return false;
    }

    private static void layShooting(MinecraftServer server, ServerPlayer p, BlockPos at) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-18, -1, -40), at.offset(18, -1, 18))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        dev.primordia.neoforge.entity.NestBlock.hatch(p);
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(DevShots.wearing("mouth_beak", "beam_organ", "leg_fast")));
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().clearContent(); // a journal in the hand opens on the aim key
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 4);
        CreatureEntity k = Giants.spawnAt(level, at.offset(0, 0, -16));
        if (k != null) k.setNoAi(true);
        target = k;
    }

    /** In the cockpit: the ship goes ahead in the Deep at full speed, then turns and leans. */
    private static boolean window(Minecraft mc, ClientPacketListener c, MinecraftServer server, UUID me, int t) {
        var ship = working(0);
        int plot = PLOT;
        if (t == 0) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            dev.primordia.neoforge.voyage.Interiors.forTestsRoom(p, plot, ship);
            dev.primordia.neoforge.voyage.space.Deep.show(p, dev.primordia.neoforge.voyage.Galaxies.galaxy(server).home());
        });
        // In the cockpit, by its glass, looking ahead.
        if (t == 20) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            var corner = dev.primordia.core.voyage.ship.Rooms.corner(plot);
            p.teleportTo(p.serverLevel(), corner.x() + 3 * 5 + 4.3, corner.y() + 4 + 1, corner.z() + 7 * 5 + 1.3, 16, 6);
        });
        if (t >= 25) {
            // Ahead at its full speed; from 350 on it turns.
            int turn = Math.max(0, t - 350);
            RideClient.ride(new dev.primordia.neoforge.voyage.VoyagePayloads.Ride(net.minecraft.world.level.Level.OVERWORLD.location(), 0, 150, t * 1.5, turn * 2, 1.5f,
                    dev.primordia.neoforge.voyage.VoyagePayloads.Ride.SPACE | dev.primordia.neoforge.voyage.VoyagePayloads.Ride.PILOT, 0, 0, 0, 0.72f, 0.45f, "Tau Mirel", 0, 0, 0,
                    net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0x78A7FF, 0xC0D8FF));
        }
        // The same view three times, ten ticks apart, to see the near stars go by faster than the far ones.
        if (t == 80 || t == 90 || t == 100) DevShots.shot(mc, "new-10-stars-" + t);
        if (t == 60 || t == 200 || t == 250 || t == 330) LOG.info("Shots: {} ticks into the burn the engines are heard at {}", t - 25, RideClient.heardForShots());
        if (t == 390) DevShots.shot(mc, "new-11-window-banking");
        if (t < WINDOW_END - WINDOW_AT - 1) return false;
        c.sendCommand("execute in minecraft:overworld run tp @s 0 150 0");
        return true;
    }

    /** The pieces with a screen in the working rooms, and the ship each is in: a hull with three rooms holds three of them. */
    private record Panel(dev.primordia.core.voyage.ship.Rooms.Piece piece, int ship) {}

    private static final List<Panel> PANELS = List.of(new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.CHART_TABLE, 0), new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.STUDY_BENCH, 0),
            new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.MEDIC, 0), new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.GUN_DESK, 1),
            new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.ENGINE_BOARD, 1), new Panel(dev.primordia.core.voyage.ship.Rooms.Piece.LARDER, 1));
    /** The plot of the first of the two ships, after the one {@code rooms} uses. */
    private static final int PLOT = 2;

    /** The working rooms: each one's screen close by and from across the room, then the galaxy map as the chart table opens it. */
    static boolean panels(Minecraft mc, ClientPacketListener c, int tick) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return false;
        UUID me = mc.player.getUUID();
        mc.getToasts().clear();
        int n = Math.floorDiv(tick - 20, 60), t = Math.floorMod(tick - 20, 60);
        if (n < 0) return false;
        if (n < PANELS.size()) {
            Panel panel = PANELS.get(n);
            var ship = working(panel.ship);
            int plot = PLOT + panel.ship;
            if (t == 0 && (n == 0 || PANELS.get(n - 1).ship != panel.ship))
                server.execute(() -> dev.primordia.neoforge.voyage.Interiors.forTestsRoom(server.getPlayerList().getPlayer(me), plot, ship));
            if (t == 10 || t == 35) {
                var shell = dev.primordia.core.voyage.ship.Rooms.of(ship);
                var at = shell.all(panel.piece).stream().findFirst().orElse(null);
                if (at == null) {
                    LOG.warn("Shots: no {} in its ship", panel.piece);
                    return false;
                }
                var corner = dev.primordia.core.voyage.ship.Rooms.corner(plot);
                BlockPos block = new BlockPos(corner.x() + at.x(), corner.y() + at.y(), corner.z() + at.z());
                boolean near = t == 10;
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayer(me);
                    var state = p.serverLevel().getBlockState(block);
                    if (!state.hasProperty(dev.primordia.neoforge.voyage.Interiors.PanelBlock.FACING)) {
                        LOG.warn("Shots: {} is {} at {}", panel.piece, state, block);
                        return;
                    }
                    // Its screen looks back at whoever faces the way it does.
                    var way = state.getValue(dev.primordia.neoforge.voyage.Interiors.PanelBlock.FACING);
                    double off = near ? 1.1 : 2.2;
                    p.teleportTo(p.serverLevel(), block.getX() + 0.5 - way.getStepX() * off, block.getY(), block.getZ() + 0.5 - way.getStepZ() * off, way.toYRot(), near ? 38 : 18);
                    LOG.info("Shots: {} at {} facing {}", panel.piece, block, way);
                });
            }
            // In flight over the home world, so the screens that need a flying ship have one to show.
            if (t >= 12) { // each tick, as it is forgotten when the news stops
                RideClient.ride(new dev.primordia.neoforge.voyage.VoyagePayloads.Ride(net.minecraft.world.level.Level.OVERWORLD.location(), 0, 150, 0, 30, 1,
                        dev.primordia.neoforge.voyage.VoyagePayloads.Ride.PILOT, 0, 0, 0, 0.72f, 0.45f, "", 0, 0, 3000,
                        net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0x78A7FF, 0xC0D8FF));
                RideClient.larder(dev.primordia.core.voyage.ship.LarderShelf.of(List.of("minecraft:bread", "minecraft:cooked_beef", "minecraft:apple", "", "", ""), List.of(24, 12, 5, 0, 0, 0)));
            }
            mc.options.hideGui = t < 35;
            if (t == 32) DevShots.shot(mc, "working-" + (n + 1) + "-" + panel.piece.name().toLowerCase(java.util.Locale.ROOT));
            if (t == 57) DevShots.shot(mc, "working-" + (n + 1) + "-" + panel.piece.name().toLowerCase(java.util.Locale.ROOT) + "-room");
            return false;
        }
        if (n == PANELS.size()) {
            if (t == 0) server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                // A ship that is never put in the world, so the later parts find a player with none.
                var ship = dev.primordia.neoforge.voyage.Voyage.SHIP.get().create(server.overworld());
                var chart = dev.primordia.neoforge.voyage.Jumps.chart(p, ship);
                chart.putBoolean("ReadOnly", true);
                dev.primordia.neoforge.network.Net.send(p, new dev.primordia.neoforge.voyage.VoyagePayloads.Chart(chart));
            });
            if (t == 50) {
                DevShots.shot(mc, "working-7-chart-open");
                if (!(mc.screen instanceof GalaxyMapScreen)) LOG.warn("Shots: no galaxy map from the chart table but {}", mc.screen);
            }
            return false;
        }
        c.sendCommand("execute in minecraft:overworld run tp @s 0 150 0");
        c.sendCommand("gamemode creative");
        return true;
    }

    /** The Long Table of {@code rooms} with working rooms where its cabins are. */
    private static dev.primordia.core.voyage.ship.ShipLayout working(int which) {
        String rooms = which == 0 ? "chart_room=114;lab=214;sick_bay=215;" : "gunnery=114;engine_room=214;galley=215;";
        return dev.primordia.core.voyage.ship.ShipLayout.decode("m1|Working Table|-,-|ward_shield|landing_gear=201,205;far_drive=210;gale_engine=111,311,221;twin_reactor=211;truss=112,312,113,213;tank=212;"
                + "wing=0134,413;hold=313;" + rooms + "bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
    }
}
