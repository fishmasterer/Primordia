package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** Empires' headquarters in the world (docs/headquarters.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class HeadquartersGameTests {
    private HeadquartersGameTests() {}

    /** A home star whose empire has a station, counted from the first. */
    private static Star star(MinecraftServer server, int which) {
        return EmpireRealms.realms(server).values().stream().map(r -> Galaxies.galaxy(server).star(r.home()).orElseThrow())
                .filter(s -> Stations.forTestsDue(server, s)).skip(which).findFirst().orElseThrow();
    }

    /** Every block of every model is one the game has, in a state it has. */
    @GameTest(template = "floor")
    public static void modelsAreMadeOfRealBlocks(GameTestHelper helper) {
        java.util.Set<String> all = new java.util.TreeSet<>();
        for (HqKind k : HqKind.values()) HqModels.plan(k, new HqModels.Dress("light_blue", 1)).blocks().forEach((x, y, z, b) -> all.add(b));
        for (String b : all) {
            var s = dev.primordia.neoforge.work.Building.stateOf(b);
            helper.assertTrue(s.isPresent(), "No such block: " + b);
            for (var named : dev.primordia.core.work.Blueprint.states(b).entrySet())
                helper.assertTrue(s.get().getProperties().stream().anyMatch(q -> q.getName().equals(named.getKey()) && value(s.get(), q).equals(named.getValue())), "No such state: " + b);
        }
        helper.succeed();
    }

    private static <T extends Comparable<T>> String value(net.minecraft.world.level.block.state.BlockState s, net.minecraft.world.level.block.state.properties.Property<T> p) {
        return p.getName(s.getValue(p));
    }

    /** What somebody built in space before there were stations stays, and the station stands elsewhere. */
    @GameTest(template = "floor", batch = "headquarters_old", timeoutTicks = 6000)
    public static void stationLeavesOldBuildsAlone(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        Star star = star(server, 0);
        List<BlockPos> sites = Stations.forTestsSites(server, star);
        BlockPos built = sites.get(0).offset(100, -60, -90);
        deep.setBlockAndUpdate(built, Blocks.OAK_PLANKS.defaultBlockState());
        helper.startSequence()
                .thenWaitUntil(() -> {
                    Stations.forTestsLook(server, star);
                    helper.assertTrue(Stations.of(server, star.address()).isPresent(), "Waiting for a place");
                })
                .thenExecute(() -> {
                    BlockPos at = Stations.of(server, star.address()).orElseThrow().at();
                    helper.assertTrue(sites.contains(at) && !at.equals(sites.get(0)), "It takes a later place: " + at);
                    helper.assertTrue(!Stations.held(deep, built) && deep.getBlockState(built).is(Blocks.OAK_PLANKS), "The build is its builder's still");
                    SystemLayout l = Deep.layout(server, star);
                    helper.assertTrue(l.bodies().stream().noneMatch(b -> b.holds(at.getX(), at.getY(), at.getZ())), "In no planet's air");
                    deep.setBlockAndUpdate(built, Blocks.AIR.defaultBlockState());
                    Stations.forTestsForget(server, star);
                }).thenSucceed();
    }

    /** A station is laid round whoever comes, can be walked and breathed in, and nobody takes it apart. */
    @GameTest(template = "floor", batch = "headquarters_station", timeoutTicks = 12000)
    public static void stationIsLaidAndWalkedIn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        Star star = star(server, 1);
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos first = Stations.forTestsSites(server, star).get(0);
        List<ChunkPos> held = new ArrayList<>();
        for (int x = first.getX() - 80 >> 4; x <= first.getX() + 80 >> 4; x++) for (int z = first.getZ() - 80 >> 4; z <= first.getZ() + 80 >> 4; z++) {
            held.add(new ChunkPos(x, z));
            deep.setChunkForced(x, z, true);
        }
        HqPlan.Spot[] leader = new HqPlan.Spot[1];
        p.teleportTo(deep, first.getX() + 0.5, first.getY() + 80, first.getZ() + 0.5, 0, 0); // over the room, which must be empty to be taken
        p.teleportTo(first.getX() + 0.5, first.getY() + 100, first.getZ() + 0.5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(Stations.of(server, star.address()).isPresent(), "Waiting for a place"))
                .thenWaitUntil(() -> {
                    HqPlan plan = Stations.forTestsPlan(server, Stations.of(server, star.address()).orElseThrow());
                    helper.assertTrue(plan != null, "Waiting for the model");
                    leader[0] = plan.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
                    helper.assertTrue(held.stream().allMatch(c -> deep.getChunkSource().getChunkNow(c.x, c.z) != null
                            && (Stations.forTestsLaid(deep.getChunk(c.x, c.z), -1) != 0 || edge(held, c))), "Waiting for it to be laid");
                })
                .thenExecute(() -> {
                    Stations.Station s = Stations.of(server, star.address()).orElseThrow();
                    helper.assertTrue(s.at().equals(first), "With nothing in the way, the first place");
                    BlockPos stand = s.at().offset((int) Math.floor(leader[0].x()), (int) leader[0].y(), (int) Math.floor(leader[0].z()));
                    helper.assertTrue(deep.getBlockState(stand).isAir() && !deep.getBlockState(stand.below()).isAir(), "There is a floor where the leader stands");
                    helper.assertTrue(p.getGravity() == 0 && !Planets.sheltered(p), "Outside there is no weight and no air");
                    p.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
                    Stations.forTestsTick(server);
                    helper.assertTrue(Math.abs(p.getGravity() - 0.08) < 0.001 && Planets.sheltered(p), "Inside there are both: " + p.getGravity());
                    p.setGameMode(GameType.SURVIVAL);
                    BlockPos floor = stand.below();
                    helper.assertTrue(NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(deep, floor, deep.getBlockState(floor), p)).isCanceled(), "Nobody breaks it");
                    // A new model is laid over an old one, and what only the old one had goes.
                    var chunk = deep.getChunkAt(stand);
                    BlockPos stray = stand.above(3);
                    deep.setBlockAndUpdate(stray, Blocks.GOLD_BLOCK.defaultBlockState());
                    Stations.forTestsLaid(chunk, 9999);
                    p.teleportTo(first.getX() + 0.5, first.getY() + 100, first.getZ() + 0.5);
                    Stations.forTestsTick(server);
                    helper.assertTrue(p.getGravity() == 0, "And none again outside");
                    helper.assertTrue(deep.getBlockState(stray).isAir() && !deep.getBlockState(floor).isAir() && Stations.forTestsLaid(chunk, -1) != 9999, "Laid again as the model has it");
                    // Its saved place lost in a crash, it is found again where it stands.
                    Stations.forTestsForget(server, star);
                })
                .thenWaitUntil(() -> helper.assertTrue(Stations.of(server, star.address()).isPresent(), "Waiting for a place again"))
                .thenExecute(() -> {
                    helper.assertTrue(Stations.of(server, star.address()).orElseThrow().at().equals(first), "The same one");
                    held.forEach(c -> deep.setChunkForced(c.x, c.z, false));
                }).thenSucceed();
    }

    /** A chunk at the rim of what the test holds is never laid: its neighbours aren't loaded. */
    private static boolean edge(List<ChunkPos> held, ChunkPos c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!held.contains(new ChunkPos(c.x + dx, c.z + dz))) return true;
        return false;
    }
}
