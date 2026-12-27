package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.Party;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The first half of {@code -Pshots=battle} in a world from the last release: its army on the march, an enemy army sighted and
 * met, the talk, and a few from each side fighting where they stand.
 */
final class MeetShots {
    private MeetShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int FIGHT = 520, EACH = 60, PICTURES = 8, MOST = 4000;
    private static int tick = -1;
    private static volatile boolean fighting = true;
    /** What the server was asked and has not done yet: making ground can take it seconds, and the next step waits. */
    private static final AtomicInteger ASKED = new AtomicInteger();
    private static UUID foes;

    /** One client tick. True once the fight is over. */
    static boolean tick(Minecraft mc) {
        if (ASKED.get() > 0) return false;
        tick++;
        switch (tick) {
            case 0 -> server(mc, p -> {
                p.server.getPlayerList().setAllowCommandsForAllPlayers(true);
                p.setGameMode(GameType.CREATIVE);
                p.serverLevel().setDayTime(5000);
                p.serverLevel().setWeatherParameters(12000, 0, false, false);
                say(p, "on arrival");
                CivShotsWorld.look(p, 0, 0, 3, 0, 1, 0);
            });
            case 60 -> server(mc, CivShotsWorld::openHall);
            case 80 -> press(mc, "People");
            case 95 -> press(mc, "Army");
            case 110 -> DevShots.shot(mc, "meet-1-army-page");
            case 115 -> mc.setScreen(null);
            case 120 -> server(mc, p -> {
                // One squad stays: with fewer than sixteen in all they fight where they stand.
                Town t = CivShotsWorld.town(p);
                List<dev.primordia.core.civ.war.Squad> squads = Armies.of(p).map(a -> a.roster().stacks()).orElse(List.of());
                dev.primordia.neoforge.civ.war.PartyOrders.settle(p, t, squads.subList(0, Math.max(0, squads.size() - 1)).stream().map(s -> new dev.primordia.core.civ.war.PartyDraft.Step(
                        dev.primordia.core.civ.war.PartyDraft.What.MOVE, true, s.species(), dev.primordia.core.civ.war.PartyDraft.kind(s), "", s.size())).toList());
                Vec3 to = open(p);
                view(p, to, to.add(0, 0, 10));
                Armies.of(p).flatMap(a -> Armies.bearer(a.id())).ifPresent(b -> b.teleportTo(to.x + 2, to.y, to.z + 7));
                say(p, "with one squad");
            });
            case 180 -> server(mc, p -> Armies.of(p).flatMap(a -> Armies.bearer(a.id())).ifPresent(b -> view(p, b.position().add(5, 1.5, -4), b.position().add(0, 1, 0))));
            case 200 -> DevShots.shot(mc, "meet-2-own-bearer");
            case 210 -> server(mc, p -> {
                Town t = CivShotsWorld.town(p);
                RivalCities.ensureRing(p.server, t);
                long day = WorldClock.day(p.server);
                RivalCityData.get(p.server).all().stream().filter(c -> c.roster().army().isEmpty()).max(Comparator.comparingInt(c -> c.roster().garrison().stream().mapToInt(s -> s.fit(day)).sum()))
                        .ifPresent(c -> foes = RivalArmies.forTestsSend(p.server, c.id(), t.id(), p.getX(), p.getZ() + 70));
                LOG.info("Shots: {} come", foes == null ? 0 : RivalArmies.number(p.server, foes));
            });
            case 250 -> DevShots.shot(mc, "meet-3-sighted");
            case 270 -> server(mc, p -> RivalArmies.forTestsMove(p.server, foes, p.getX(), p.getZ() + 22));
            case 300 -> server(mc, p -> RivalArmies.bearer(foes).ifPresent(b -> view(p, p.position(), b.position())));
            case 400 -> DevShots.shot(mc, "meet-4-talk");
            case 410 -> press(mc, "Fight");
            case 440 -> DevShots.shot(mc, "meet-5-stepping-out");
            default -> {}
        }
        if (tick < FIGHT) return false;
        int n = (tick - FIGHT) / EACH, since = (tick - FIGHT) % EACH;
        if (since == 0) server(mc, p -> {
            fighting = Meetings.forTestsFightsHere(p);
            LOG.info("Shots: they fight here {}, ours {}, theirs {}", fighting, Armies.of(p).map(a -> Armies.number(p.server, a)).orElse(0), RivalArmies.number(p.server, foes));
            if (n < PICTURES) beside(p);
        });
        if (n < PICTURES && since == 12) DevShots.shot(mc, "meet-6-fight-" + (n + 1));
        if (fighting && tick < MOST) return false;
        if (since != 30) return false;
        DevShots.shot(mc, "meet-7-after");
        server(mc, p -> say(p, "after the fight"));
        return true;
    }

    private static void say(ServerPlayer p, String when) {
        MinecraftServer s = p.server;
        for (var q : Garrisons.of(s, CivShotsWorld.town(p).id()).roster().stacks()) LOG.info("Shots: {}: stack of {} with {}", when, q.size(), q.troop().map(t -> t.id()).orElse("no troop"));
        for (Party a : Armies.all(s)) LOG.info("Shots: {}: an army {}, {} strong", when, a.state(), Armies.number(s, a));
    }

    /** An open, level spot outside the town. */
    private static Vec3 open(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        BlockPos hall = CivShotsWorld.hall(p), best = hall;
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < 24; i++) {
            double turn = i * Math.PI / 6, far = i < 12 ? 130 : 170;
            BlockPos at = hall.offset((int) (Math.cos(turn) * far), 0, (int) (Math.sin(turn) * far));
            int low = 999, high = -999, bad = 0;
            for (int dx = -12; dx <= 12; dx += 6) for (int dz = -12; dz <= 36; dz += 6) {
                BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, level.getChunk(at.offset(dx, 0, dz)).getPos().getWorldPosition().offset(at.getX() + dx & 15, 0, at.getZ() + dz & 15));
                low = Math.min(low, g.getY());
                high = Math.max(high, g.getY());
                if (!level.getFluidState(g.below()).isEmpty()) bad += 10;
            }
            if (bad + high - low < least) {
                least = bad + high - low;
                best = at;
            }
        }
        BlockPos g = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, best);
        LOG.info("Shots: they meet at {}, uneven by {}", g, least);
        return Vec3.atBottomCenterOf(g);
    }

    private static void view(ServerPlayer p, Vec3 from, Vec3 at) {
        CivShotsWorld.view(p, from.x, from.y, from.z, at.x, at.y, at.z);
    }

    /** Beside the middle of those who fight. */
    private static void beside(ServerPlayer p) {
        List<CreatureEntity> all = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(60), CreatureEntity::isBattling);
        if (all.isEmpty()) return;
        Vec3 mid = all.stream().map(CreatureEntity::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / all.size());
        double y = Math.max(mid.y, p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(mid.x + 9), (int) Math.floor(mid.z))) + 4;
        view(p, new Vec3(mid.x + 9, y, mid.z), mid.add(0, 1, 0));
    }

    /** Presses the button of the open screen whose words start like this. */
    static void press(Minecraft mc, String words) {
        Screen s = mc.screen;
        if (s != null) for (var w : s.children())
            if (w instanceof AbstractWidget b && b.getMessage().getString().startsWith(words)) {
                b.mouseClicked(b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0, 0);
                return;
            }
        LOG.warn("Shots: no button {} on {}", words, s);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server == null) return;
        ASKED.incrementAndGet();
        server.execute(() -> {
            try {
                Optional.ofNullable(server.getPlayerList().getPlayer(me)).ifPresent(act);
            } catch (RuntimeException e) {
                LOG.error("Shots: the server's part failed", e);
            } finally {
                ASKED.decrementAndGet();
            }
        });
    }
}
