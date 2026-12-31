package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.PlanetFamily;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.people.City;
import dev.primordia.core.galaxy.people.CityRules;
import dev.primordia.core.galaxy.people.PlanetPeople;
import dev.primordia.core.planetgen.PlanetRoller;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.Livery;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.headquarters.Capital;
import dev.primordia.neoforge.voyage.headquarters.CapitalBlocks;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.people.Capitals;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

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

    /** Everything the capitals are drawn in is in the game with the states their plans name, and what a city's market sells is what it drops. */
    @GameTest(template = "floor", batch = "headquarters_blocks", timeoutTicks = 1200)
    public static void capitalsAreBuiltOfRealBlocks(GameTestHelper helper) {
        HqModels.Dress dress = new HqModels.Dress("red", 7);
        Set<String> wrong = new TreeSet<>(), seen = new HashSet<>();
        for (HqKind kind : Livery.SETS.keySet()) HqModels.plan(kind, dress).blocks().forEach((x, y, z, b) -> {
            if (!seen.add(b)) return;
            try {
                BlockState s = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), b, false).blockState();
                BlockState round = s;
                for (int i = 0; i < 4; i++) round = round.rotate(Rotation.CLOCKWISE_90);
                if (round != s) wrong.add(b + " turned all the way round");
            } catch (CommandSyntaxException e) {
                wrong.add(b + ": " + e.getMessage());
            }
        });
        helper.assertTrue(wrong.isEmpty(), "Not blocks: " + wrong);
        for (HqKind kind : Livery.SETS.keySet()) {
            List<Item> goods = CapitalBlocks.goods(kind);
            helper.assertTrue(goods.size() == Livery.PIECES.size(), "All of " + kind + "'s blocks are for sale: " + goods);
            for (Item i : goods) {
                BlockState s = ((BlockItem) i).getBlock().defaultBlockState();
                List<ItemStack> drops = Block.getDrops(s, helper.getLevel(), helper.absolutePos(BlockPos.ZERO), null, null, new ItemStack(Items.IRON_PICKAXE));
                helper.assertTrue(drops.size() == 1 && drops.get(0).is(i), i + " drops itself, not " + drops);
            }
        }
        helper.succeed();
    }

    /** Every block of every model is one the game has, in a state it has. */
    @GameTest(template = "floor")
    public static void modelsAreMadeOfRealBlocks(GameTestHelper helper) {
        java.util.Set<String> all = new java.util.TreeSet<>();
        for (HqKind k : HqKind.values()) HqModels.plan(k, new HqModels.Dress("light_blue", 1)).blocks().forEach((x, y, z, b) -> all.add(b));
        for (HqKind k : HqKind.values()) for (var state : dev.primordia.core.voyage.headquarters.HqState.values())
            HqModels.plan(k, new HqModels.Dress("light_blue", 1), "lime", state, java.util.Set.of(0, 2)).blocks().forEach((x, y, z, b) -> all.add(b));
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

    // ---- cities -----------------------------------------------------------------------------------------------

    /** The home world of an empire whose headquarters is a city, level and wooded, with nobody on it yet. */
    private static PlanetLevel home(MinecraftServer server, int which, String[] empire) {
        Star star = EmpireRealms.realms(server).values().stream().map(r -> Galaxies.galaxy(server).star(r.home()).orElseThrow())
                .filter(s -> Stations.due(server, s.address(), HqKind.Form.CITY).isPresent() && EmpireLand.raisedPlanet(s) >= 0).skip(which).findFirst().orElseThrow();
        empire[0] = Stations.due(server, star.address(), HqKind.Form.CITY).orElseThrow().getKey();
        PlanetId id = StarPlanets.id(star.address(), EmpireLand.raisedPlanet(star));
        forget(server, star, id);
        for (int i = 0; i < PlanetRoller.looks(); i++) {
            var p = PlanetRoller.ofLook(i, 5);
            if (p.look().equals("Glow woods")) return (PlanetLevel) RuntimePlanets.make(server, p.recipe(id, "Hold", PlanetFamily.BARREN).withLife(PlanetRecipe.Life.NONE));
        }
        throw new IllegalStateException();
    }

    private static void forget(MinecraftServer server, Star star, PlanetId id) {
        EmpireCities.forTestsClear();
        PlanetPeoples.forTestsForget(server, id.dimension());
        Capitals.forTestsForget(server, id.dimension());
        EmpireRealms.forTestsUnsettle(server, star.address(), id.dimension());
    }

    private static City city(MinecraftServer server, PlanetLevel level) {
        return PlanetPeoples.of(server, level.dimension().location().toString()).flatMap(PlanetPeople::cities).orElseThrow().cities().get(0);
    }

    private static void force(PlanetLevel level, HqPlan.Box b, boolean on) {
        for (int x = b.x0() >> 4; x <= b.x1() >> 4; x++) for (int z = b.z0() >> 4; z <= b.z1() >> 4; z++) {
            if (on) level.getChunk(x, z);
            level.setChunkForced(x, z, on);
        }
    }

    private static void end(MinecraftServer server, PlanetLevel level, ServerPlayer p, GameTestHelper helper, HqPlan.Box b) {
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
        force(level, b, false);
        PlanetId id = PlanetId.ofDimension(level.dimension().location().toString()).orElseThrow();
        forget(server, Galaxies.galaxy(server).star(Integer.parseInt(id.star())).orElseThrow(), id);
        RuntimePlanets.drop(server, id);
    }

    /** On a world nobody has been to, the first city is laid as the headquarters: held, armed, with its leader in it. */
    @GameTest(template = "floor", batch = "headquarters_city", timeoutTicks = 60000)
    public static void capitalIsLaidOnANewWorld(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        String[] empire = new String[1];
        PlanetLevel level = home(server, 0, empire);
        String planet = level.dimension().location().toString();
        ServerPlayer p = TestPlayers.mock(helper);
        p.teleportTo(level, 0, 250, 0, 0, 0);
        p.setGameMode(GameType.SURVIVAL);
        PlanetPeoples.forTestsTick(server);
        City c = city(server, level);
        HqPlan.Box round = new HqPlan.Box(-190, 0, -190, 190, 0, 190).moved(c.x(), 0, c.z());
        force(level, round, true);
        p.getAbilities().flying = true;
        p.teleportTo(level, c.x() + 0.5, 300, c.z() + 0.5, 0, 0);
        HqPlan[] plan = new HqPlan[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    helper.assertTrue(Capitals.forTestsAt(server, planet).isPresent(), "Waiting for its ground to be looked at");
                })
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    plan[0] = Capitals.forTestsPlan(server, planet);
                    helper.assertTrue(plan[0] != null && Capitals.forTestsLeft(level) == 0, "Waiting for it to be laid: " + Capitals.forTestsLeft(level));
                })
                .thenExecute(() -> {
                    Capital cap = Capitals.forTestsAt(server, planet).orElseThrow();
                    helper.assertTrue(cap.grown() && cap.empire().equals(empire[0]) && city(server, level).built(), "It has its own ground");
                    HqPlan.Spot leader = plan[0].all(HqPlan.Use.LEADER).findFirst().orElseThrow();
                    BlockPos stand = cap.at().offset((int) Math.floor(leader.x()), (int) leader.y(), (int) Math.floor(leader.z()));
                    helper.assertTrue(level.getBlockState(stand).isAir() && !level.getBlockState(stand.below()).isAir(), "There is a floor where the leader stands");
                    HqPlan.Spot pad = plan[0].all(HqPlan.Use.PAD).findFirst().orElseThrow();
                    BlockPos field = cap.at().offset((int) Math.floor(pad.x()), 0, (int) Math.floor(pad.z()));
                    helper.assertTrue(PlanetCities.cityAt(level, field.getX(), field.getZ()).isPresent() && level.canSeeSky(field.above()), "Its landing field is its own, and open");
                    HqPlan.Box out = cap.room().moved(cap.at().getX(), 0, cap.at().getZ());
                    helper.assertTrue(PlanetCities.cityAt(level, out.x1() + 3, out.z1() + 3).isEmpty(), "Beyond it the land is anybody's");
                    p.getAbilities().flying = false;
                    p.teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 2.5);
                    PlanetPeoples.forTestsTick(server);
                    helper.assertTrue(Capitals.forTestsShown(level, city(server, level)).stream().anyMatch(m -> m.distanceToSqr(stand.getCenter()) < 4), "The leader is there");
                    end(server, level, p, helper, round);
                }).thenSucceed();
    }

    /** Where the common city stands already it grows, unless somebody has built on the ground that would take. */
    @GameTest(template = "floor", batch = "headquarters_old_city", timeoutTicks = 60000)
    public static void anOldCityGrowsOnlyOverFreeGround(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetLevel level = home(server, 1, new String[1]);
        String planet = level.dimension().location().toString();
        ServerPlayer p = TestPlayers.mock(helper);
        p.teleportTo(level, 0, 250, 0, 0, 0);
        PlanetPeoples.forTestsTick(server);
        City c = city(server, level);
        HqPlan.Box round = new HqPlan.Box(-190, 0, -190, 190, 0, 190).moved(c.x(), 0, c.z());
        force(level, round, true);
        PlanetCities.forTestsBuild(level, 0);
        City old = city(server, level);
        helper.assertTrue(old.built() && !old.book().ruin(), "The common city stands");
        // A chest on every side, just past the old city's ground, in chunks the city itself has changed.
        int out = CityRules.held(old) + 1;
        List<BlockPos> chests = new ArrayList<>(), hut = new ArrayList<>();
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> cellar = new java.util.HashMap<>();
        for (int[] d : new int[][]{{out, 0}, {-out, 0}, {0, out}, {0, -out}}) {
            BlockPos at = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(old.x() + d[0], 0, old.z() + d[1]));
            level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            chests.add(at);
        }
        p.getAbilities().flying = true;
        p.teleportTo(level, c.x() + 0.5, 300, c.z() + 0.5, 0, 0);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    helper.assertTrue(Capitals.forTestsAt(server, planet).isPresent(), "Waiting for its ground to be looked at");
                })
                .thenExecute(() -> {
                    helper.assertTrue(!Capitals.forTestsAt(server, planet).orElseThrow().grown() && chests.stream().allMatch(b -> level.getBlockState(b).is(Blocks.CHEST)), "It stays the size it was, and the chests stand");
                    helper.assertTrue(level.getBlockState(new BlockPos(old.x(), old.y() + 2, old.z())).is(Blocks.BELL), "With its bell");
                    chests.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
                    Capitals.forTestsForget(server, planet);
                    // A hut of nothing but dirt, three blocks wide, and nothing else.
                    for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++)
                        if (x != 1 || y == 2 || z != 1) hut.add(chests.get(0).offset(x, y, z));
                    hut.removeIf(b -> !level.getBlockState(b).canBeReplaced());
                    hut.forEach(b -> level.setBlockAndUpdate(b, Blocks.DIRT.defaultBlockState()));
                })
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    helper.assertTrue(Capitals.forTestsAt(server, planet).isPresent(), "Waiting for the ground with a hut on it to be looked at");
                })
                .thenExecute(() -> {
                    helper.assertTrue(hut.size() > 9 && !Capitals.forTestsAt(server, planet).orElseThrow().grown() && hut.stream().allMatch(b -> level.getBlockState(b).is(Blocks.DIRT)), "It stays the size it was for a hut of plain dirt");
                    hut.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
                    Capitals.forTestsForget(server, planet);
                    // A cellar dug in the ground, with its way in closed again.
                    for (int y = 3; y <= 4; y++) cellar.put(chests.get(1).below(y), level.getBlockState(chests.get(1).below(y)));
                    cellar.keySet().forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
                })
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    helper.assertTrue(Capitals.forTestsAt(server, planet).isPresent(), "Waiting for the ground with a cellar in it to be looked at");
                })
                .thenExecute(() -> {
                    helper.assertTrue(!Capitals.forTestsAt(server, planet).orElseThrow().grown(), "It stays the size it was for a cellar");
                    cellar.forEach(level::setBlockAndUpdate);
                    Capitals.forTestsForget(server, planet);
                })
                .thenWaitUntil(() -> {
                    p.teleportTo(c.x() + 0.5, 300, c.z() + 0.5);
                    helper.assertTrue(Capitals.forTestsAt(server, planet).isPresent() && Capitals.forTestsLeft(level) == 0, "Waiting for it to grow: " + Capitals.forTestsLeft(level));
                })
                .thenExecute(() -> {
                    Capital cap = Capitals.forTestsAt(server, planet).orElseThrow();
                    helper.assertTrue(cap.grown() && cap.at().getY() == old.y(), "With nothing in the way it grows, at the height it stood");
                    HqPlan plan = Capitals.forTestsPlan(server, planet);
                    HqPlan.Spot flag = plan.all(HqPlan.Use.FLAG).findFirst().orElseThrow();
                    int[] wrong = new int[1];
                    for (int x = -42; x <= 42; x += 2) for (int z = -42; z <= 42; z += 2) if (level.getBlockState(cap.at().offset(x, (int) flag.y() + 12, z)).isSolid()) wrong[0]++;
                    helper.assertTrue(wrong[0] == 0, "Nothing of the old towers hangs over it: " + wrong[0]);
                    end(server, level, p, helper, round);
                }).thenSucceed();
    }

    /** Ground made again on the side is the ground that stands, on worlds of every kind of life: a hut is told from it, and nothing else is taken for one. */
    @GameTest(template = "floor", batch = "headquarters_fresh_ground", timeoutTicks = 60000)
    public static void groundMadeAgainIsTheSame(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<String> wrong = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < PlanetRoller.looks() && seen.size() < 8; i++) {
            var look = PlanetRoller.ofLook(i, 5);
            if (i % Math.max(1, PlanetRoller.looks() / 8) != 0 || !seen.add(look.look())) continue;
            PlanetId id = new PlanetId("990" + i, 0);
            PlanetLevel level = (PlanetLevel) RuntimePlanets.make(server, look.recipe(id, "Again", PlanetFamily.BARREN));
            for (int cx = 12; cx < 15; cx++) for (int cz = 12; cz < 15; cz++) {
                var now = level.getChunk(cx, cz);
                var was = dev.primordia.neoforge.worldgen.FreshGround.make(level, now.getPos()).join();
                int n = 0;
                String first = "";
                for (BlockPos b : BlockPos.betweenClosed(cx << 4, level.getMinBuildHeight(), cz << 4, (cx << 4) + 15, level.getMaxBuildHeight() - 1, (cz << 4) + 15))
                    if (dev.primordia.neoforge.worldgen.FreshGround.somebodys(now.getBlockState(b), was.getBlockState(b)) && n++ == 0) first = b.toShortString() + " " + now.getBlockState(b) + " for " + was.getBlockState(b);
                if (n > 0) wrong.add(look.look() + ": " + n + " at " + first);
            }
            RuntimePlanets.drop(server, id);
        }
        helper.assertTrue(seen.size() >= 6 && wrong.isEmpty(), "Of " + seen + " these differ: " + wrong);
        helper.succeed();
    }

    /** A chunk at the rim of what the test holds is never laid: its neighbours aren't loaded. */
    private static boolean edge(List<ChunkPos> held, ChunkPos c) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!held.contains(new ChunkPos(c.x + dx, c.z + dz))) return true;
        return false;
    }
}
