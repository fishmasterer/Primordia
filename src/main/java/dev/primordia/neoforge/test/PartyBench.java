package dev.primordia.neoforge.test;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.stage.StageSkip;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Development only: how many players one computer can host in the shared world (docs/shared-world.md, "The limit test"). A server started with
 * {@code -Dprimordia.partyBench=4} on a new world builds a city, then waits for a first real player, then a second, up to four. Each time it
 * takes everyone through the same two busy minutes: over the roofs of a city with its people out, then in one battle of 300 a side.
 * It writes what each took, and when, to {@code party-bench.jsonl}, so that what the games and the computer did can be laid beside it.
 * With {@code -Dprimordia.partyBench.standIns=true} the players are made up, to try the server's side by itself.
 */
public final class PartyBench {
    private PartyBench() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final String PROPERTY = "primordia.partyBench";
    private static final int SIDE = 300, MINUTE = 1200, PATIENCE = 20 * 60 * 15;
    /** The circle players fly over the city, in blocks, and how long once round it takes in ticks. */
    private static final double ROUND = 28;
    private static final int LAP = 900;
    /** How far from the middle of a battle they watch it. */
    private static final double WATCH = 26, CROWD = 16, REACH = 6;
    /** This many with a foe in {@link #REACH} is a battle joined. */
    private static final int CLASH = 30;
    /** With fewer troops than this on somebody's screen, on average, a battle says nothing about what drawing one costs. */
    private static final int IN_VIEW = 30;

    private static final Deque<BooleanSupplier> steps = new ArrayDeque<>();
    private static final List<EmbeddedChannel> channels = new ArrayList<>();
    private static final List<ServerPlayer> made = new ArrayList<>();
    private static MinecraftServer server;
    private static RivalCity city;
    private static long began;
    private static double lastTick;
    private static boolean touring, watching;
    private static Vec3 fight, thick;
    private static final Map<String, Long> seen = new TreeMap<>();
    private static long looks, fought;
    private static boolean met;
    private static int fighting;

    public static void registerIfAsked() {
        String asked = System.getProperty(PROPERTY);
        if (asked == null) return;
        int most = Math.clamp(Integer.parseInt(asked.trim()), 1, 8);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
            server = e.getServer();
            plan(most);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (ServerTickEvent.Pre e) -> {
            answer();
            if (touring) tour();
            if (watching) watch();
            began = System.nanoTime();
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ServerTickEvent.Post e) -> {
            lastTick = (System.nanoTime() - began) / 1e6;
            if (!steps.isEmpty()) try {
                if (steps.peek().getAsBoolean()) steps.poll();
            } catch (RuntimeException x) {
                LOG.error("PartyBench: a step failed", x);
                note("failed", x.toString(), null);
                steps.poll();
            }
        });
    }

    // ---- the plan ----------------------------------------------------------------------------------------------------

    private static void plan(int most) {
        then(() -> {
            server.overworld().setDayTime(1000);
            server.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server); // the same light, and people out, for everyone
            Town town = new Town(UUID.randomUUID(), UUID.randomUUID(), "Bench", new Town.Hall(server.overworld().dimension().location().toString(), -9000, 64, -9000), TownStyle.MERCANTILE, 14, 0);
            TownSavedData.get(server).put(town);
            List<RivalCity> whole = WarBench.wholeCities(server, town, 1);
            if (whole.isEmpty()) {
                LOG.error("PartyBench: no city stands in this world, try another seed");
                note("failed", "no city stands in this world, try another seed", null);
                server.halt(false);
                return;
            }
            city = whole.getFirst();
        });
        for (int i = 1; i <= most; i++) {
            int n = i;
            int[] waited = {0};
            then(() -> {
                note("waiting", "for player " + n, null);
                if (Boolean.getBoolean(PROPERTY + ".standIns")) join();
            });
            steps.add(() -> {
                if (players().size() >= n) return true;
                if (++waited[0] < PATIENCE) return false;
                note("done", "nobody else came", null);
                steps.clear();
                steps.add(() -> true);
                then(() -> server.halt(false));
                return true;
            });
            rest(100);
            then(() -> players().forEach(PartyBench::ready));
            then(() -> touring = true);
            rest(900); // the city's land and people come in, and the game draws them the first time
            measure("city", MINUTE);
            battle();
        }
        then(() -> {
            note("done", "all", null);
            server.halt(false);
        });
    }

    private static void then(Runnable r) {
        steps.add(() -> {
            r.run();
            return true;
        });
    }

    private static void rest(int ticks) {
        for (int i = 0; i < ticks; i++) steps.add(() -> true);
    }

    private static void battle() {
        then(() -> {
            touring = false;
            for (ServerPlayer p : players()) {
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                p.setNoGravity(false);
                p.teleportTo(server.overworld(), city.x() + 4.5, city.y() + 1, city.z() + 4.5, 0, 0);
                p.setOnGround(true);
            }
            var plains = server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
            Genome a = WildSpawns.designFor(20261226L, "minecraft:plains", plains, 0), b = WildSpawns.designFor(20261226L, "minecraft:plains", plains, 1);
            LOG.info("PartyBench: a battle of {} a side: {}", SIDE, Fields.forTestsTogether(players(), FieldLand.MEADOW,
                    FieldForce.sample(a, 0x3060ff, Plan.Nature.player(), SIDE, 2), FieldForce.sample(b, 0xff4040, Plan.Nature.player(), SIDE, 2)));
        });
        int[] waited = {0};
        steps.add(() -> players().stream().allMatch(p -> p.level() instanceof FieldLevel) || ++waited[0] > MINUTE);
        rest(200);
        then(() -> {
            LOG.info("PartyBench: the horn: {}", Fields.soundHorn(players().getFirst()));
            fight = null;
            fighting = 0;
            watching = true;
        });
        // They start far apart, and march for a minute or more before a blow falls.
        int[] marched = {0};
        steps.add(() -> {
            if (fighting < CLASH && ++marched[0] < 3 * MINUTE) return false;
            met = fighting >= CLASH;
            LOG.info("PartyBench: {} troops have a foe in reach after {} ticks", fighting, marched[0]);
            return true;
        });
        rest(100);
        measure("battle", MINUTE);
        then(() -> {
            watching = false;
            players().forEach(Fields::leave);
        });
        rest(100);
    }

    private static void measure(String what, int ticks) {
        List<Double> took = new ArrayList<>();
        long[] from = {0};
        steps.add(() -> {
            from[0] = System.currentTimeMillis();
            seen.clear();
            looks = fought = 0;
            note("measuring", what, null);
            return true;
        });
        steps.add(() -> {
            took.add(lastTick);
            if (took.size() < ticks) return false;
            List<Double> s = new ArrayList<>(took);
            s.sort(null);
            JsonObject o = new JsonObject();
            o.addProperty("from", from[0]);
            o.addProperty("to", System.currentTimeMillis());
            o.addProperty("meanMs", WarBench.round(s.stream().mapToDouble(x -> x).average().orElse(0)));
            o.addProperty("p95Ms", WarBench.round(WarBench.at(s, 0.95)));
            o.addProperty("p99Ms", WarBench.round(WarBench.at(s, 0.99)));
            o.addProperty("longestMs", WarBench.round(s.getLast()));
            o.addProperty("over50", s.stream().filter(x -> x > 50).count());
            o.addProperty("ticks", s.size());
            o.addProperty("ticksPerSecond", WarBench.round(ticks * 1000.0 / Math.max(1, System.currentTimeMillis() - from[0])));
            Runtime r = Runtime.getRuntime();
            o.addProperty("memoryMb", (r.totalMemory() - r.freeMemory()) >> 20);
            int near = 0;
            for (var e : players().getFirst().serverLevel().getAllEntities()) near++;
            o.addProperty("entities", near);
            String wrong = null;
            if (what.equals("battle")) {
                JsonObject each = new JsonObject();
                long least = players().stream().mapToLong(p -> seen.getOrDefault(p.getGameProfile().getName(), 0L) / Math.max(1, looks)).min().orElse(0);
                seen.forEach((name, n) -> each.addProperty(name, n / Math.max(1, looks)));
                o.add("troopsInView", each);
                o.addProperty("troopsFighting", fought / Math.max(1, looks));
                if (!met) wrong = "the armies never met";
                else if (least < IN_VIEW) wrong = "somebody had only " + least + " troops in view";
            }
            if (wrong != null) o.addProperty("wrong", wrong);
            note(wrong == null ? "measured" : "failed", what, o);
            return true;
        });
    }

    // ---- players -----------------------------------------------------------------------------------------------------

    private static List<ServerPlayer> players() {
        return List.copyOf(server.getPlayerList().getPlayers());
    }

    /** A creature of their own to be seen in, that nothing can hurt. */
    private static void ready(ServerPlayer p) {
        p.setGameMode(GameType.CREATIVE);
        p.setInvulnerable(true);
        if (!dev.primordia.neoforge.form.Forms.isEvolved(p)) StageSkip.run(p, Stage.CREATURE);
    }

    /** Everyone goes round over the city's roofs, spread out on the circle, looking in: a new picture for their game every tick. */
    private static void tour() {
        List<ServerPlayer> all = players();
        for (int i = 0; i < all.size(); i++) {
            ServerPlayer p = all.get(i);
            double turn = 2 * Math.PI * (server.getTickCount() % LAP / (double) LAP + i / (double) all.size());
            double x = city.x() + ROUND * Math.cos(turn), z = city.z() + ROUND * Math.sin(turn);
            if (!p.getAbilities().flying) {
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
            }
            p.teleportTo(server.overworld(), x, city.y() + 14, z, (float) Math.toDegrees(turn) + 90, 25);
        }
    }

    /** Where most troops are within {@link #CROWD} blocks. */
    private static Vec3 thickest(List<Vec3> troops) {
        return troops.stream().max(Comparator.comparingLong(t -> round(troops, t))).orElseThrow();
    }

    private static long round(List<Vec3> troops, Vec3 at) {
        return troops.stream().filter(t -> t.distanceToSqr(at) < CROWD * CROWD).count();
    }

    /** Everyone goes slowly round the thick of the battle, above the heads, looking into it from their own side of it. */
    private static void watch() {
        List<ServerPlayer> all = players();
        if (!(all.getFirst().level() instanceof FieldLevel level)) return;
        List<CreatureEntity> bodies = new ArrayList<>();
        for (var e : level.getAllEntities()) if (e instanceof CreatureEntity c && c.isAlive()) bodies.add(c);
        if (bodies.isEmpty()) return;
        List<Vec3> troops = bodies.stream().map(CreatureEntity::position).toList();
        if (fight == null || server.getTickCount() % 20 == 0) {
            List<Vec3> close = bodies.stream().filter(a -> bodies.stream().anyMatch(b -> a.distanceToSqr(b) < REACH * REACH && Fields.foes(a, b).orElse(false))).map(CreatureEntity::position).toList();
            fighting = close.size();
            thick = thickest(fighting >= CLASH / 2 ? close : troops);
        }
        fight = fight == null ? thick : fight.lerp(thick, 0.03);
        for (int i = 0; i < all.size(); i++) {
            ServerPlayer p = all.get(i);
            if (p.level() != level) continue;
            double turn = 2 * Math.PI * (server.getTickCount() % (2 * LAP) / (2.0 * LAP) + i / (double) all.size());
            if (!p.getAbilities().flying) {
                p.getAbilities().flying = true;
                p.onUpdateAbilities();
            }
            p.teleportTo(level, fight.x + WATCH * Math.cos(turn), fight.y + 10, fight.z + WATCH * Math.sin(turn), (float) Math.toDegrees(turn) + 90, 20);
            long in = 0;
            Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
            // Within 30 degrees of where they look is on the screen whatever its shape.
            for (Vec3 t : troops) if (t.subtract(eye).normalize().dot(look) > 0.866 && t.distanceToSqr(eye) < 64 * 64) in++;
            seen.merge(p.getGameProfile().getName(), in, Long::sum);
        }
        looks++;
        fought += fighting;
    }

    private static void join() {
        CommonListenerCookie cookie = new CommonListenerCookie(new GameProfile(UUID.randomUUID(), "standin" + made.size()), 0,
                new ClientInformation("en_us", server.getPlayerList().getViewDistance(), ChatVisiblity.FULL, true, 0, HumanoidArm.RIGHT, false, false), false);
        ServerPlayer p = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(connection));
        made.add(p);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        server.getConnection().getConnections().add(connection);
    }

    /** What a stand-in's game would tell the server, so that it goes on sending. */
    private static void answer() {
        for (int i = 0; i < channels.size(); i++) {
            ServerPlayer p = made.get(i);
            for (Object o : channels.get(i).outboundMessages()) if (o instanceof ClientboundKeepAlivePacket k) p.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
            channels.get(i).releaseOutbound();
            p.connection.chunkSender.onChunkBatchReceivedByClient(64);
            p.serverLevel().getChunkSource().move(p);
        }
    }

    // ---- what it says ------------------------------------------------------------------------------------------------

    private static void note(String state, String what, JsonObject figures) {
        JsonObject o = new JsonObject();
        o.addProperty("at", System.currentTimeMillis());
        o.addProperty("state", state);
        o.addProperty("what", what);
        o.addProperty("players", server.getPlayerCount());
        if (figures != null) figures.entrySet().forEach(e -> o.add(e.getKey(), e.getValue()));
        LOG.info("PartyBench: {}", o);
        try {
            Files.writeString(Path.of("party-bench.jsonl"), o + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException x) {
            LOG.error("PartyBench: can't write", x);
        }
    }
}
