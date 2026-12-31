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
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.headquarters.Capital;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import dev.primordia.neoforge.voyage.headquarters.Stations;
import dev.primordia.neoforge.voyage.people.Capitals;
import dev.primordia.neoforge.voyage.HqFights;
import dev.primordia.neoforge.voyage.people.EmpireCities;
import dev.primordia.neoforge.voyage.people.PlanetCities;
import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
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
        p.getAbilities().flying = true; // or they are fetched home as one left behind, before the model is made
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(Stations.of(server, star.address()).isPresent(), "Waiting for a place"))
                .thenWaitUntil(() -> {
                    HqPlan plan = Stations.forTestsPlan(server, Stations.of(server, star.address()).orElseThrow());
                    helper.assertTrue(plan != null, "Waiting for the model");
                    leader[0] = plan.all(HqPlan.Use.LEADER).findFirst().orElseThrow();
                    helper.assertTrue(held.stream().allMatch(c -> deep.getChunkSource().getChunkNow(c.x, c.z) != null
                            && (Stations.forTestsLaid(deep.getChunk(c.x, c.z), -1) != 0 || edge(held, c))), "Waiting for it to be laid");
                    // Laid by an earlier test and read back, its chunks come before who is in them, and until then none is laid again.
                    BlockPos stand = Stations.of(server, star.address()).orElseThrow().at().offset((int) Math.floor(leader[0].x()), 0, (int) Math.floor(leader[0].z()));
                    helper.assertTrue(deep.areEntitiesLoaded(ChunkPos.asLong(stand)), "Waiting for who is there");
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

    /** Ships of many shapes, each with its collar at a station's doorway: as they are sold, and with a hull that reaches out past the collar. */
    private static List<dev.primordia.core.voyage.ship.ShipLayout> shapes() {
        List<dev.primordia.core.voyage.ship.ShipLayout> out = new ArrayList<>();
        for (var h : dev.primordia.core.voyage.Hull.values()) out.add(dev.primordia.core.voyage.ship.ShipLayout.starter(h));
        for (int past : new int[]{1, 3}) {
            var l = InteriorGameTests.collared();
            for (int x = 3; x <= 3 + past; x++) for (int z = 5; z < 9; z++) l = l.place(new dev.primordia.core.voyage.ship.ShipLayout.Placed("truss", x, 1, z, 0, false));
            out.add(l.withName("Past " + past));
        }
        return out;
    }

    /**
     * Whatever its shape, a ship at a berth has a closed way in: its collar lies straight before the doorway, as near as its hull
     * can come, with a sleeve as long as what is left. It stays docked and its hatch open when its pilot gets up at once and
     * nobody is left outside. One key for docking and boosting does the right one of the two.
     */
    @GameTest(template = "floor", batch = "headquarters_berths", timeoutTicks = 60000)
    public static void shipsLieAtTheBerths(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        Star star = star(server, 1);
        ServerPlayer p = TestPlayers.mock(helper), walker = TestPlayers.survival(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Moorling").orElseThrow();
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        BlockPos first = Stations.forTestsSites(server, star).get(0);
        HqPlan.Box round = new HqPlan.Box(-108, 0, -96, 108, 0, 96).moved(first.getX(), 0, first.getZ());
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = (round.x0() >> 4) - 1; x <= (round.x1() >> 4) + 1; x++) for (int z = (round.z0() >> 4) - 1; z <= (round.z1() >> 4) + 1; z++) deep.setChunkForced(x, z, on);
        };
        hold.accept(true);
        p.teleportTo(deep, first.getX() + 0.5, first.getY() + 100, first.getZ() + 0.5, 0, 0);
        p.getAbilities().flying = true; // or they are fetched home as one left behind, before the model is made
        HqPlan[] plan = new HqPlan[1];
        dev.primordia.neoforge.voyage.ShipEntity[] left = new dev.primordia.neoforge.voyage.ShipEntity[1];
        java.util.UUID[] ship = new java.util.UUID[1];
        int[] plot = new int[1], since = new int[1];
        java.util.function.BiFunction<HqPlan.Spot, dev.primordia.core.voyage.ship.ShipLayout, dev.primordia.neoforge.voyage.ShipEntity> before = (b, l) -> {
            double a = Math.toRadians(b.yaw());
            var c = dev.primordia.core.voyage.ShipMesh.collar(l).orElseThrow()[0];
            var s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, deep, BlockPos.containing(first.getX() + b.x() - Math.sin(a) * 16 - c[0], first.getY() + b.y() + 1.3 - c[1], first.getZ() + b.z() + Math.cos(a) * 16 - c[2]), l);
            helper.assertTrue(p.startRiding(s, true), "At the helm of " + l.name());
            return s;
        };
        java.util.function.Consumer<dev.primordia.neoforge.voyage.ShipEntity> away = s -> {
            p.stopRiding();
            dev.primordia.neoforge.voyage.Docking.apart(s);
            s.discard();
        };
        helper.startSequence()
                .thenWaitUntil(() -> {
                    plan[0] = Stations.of(server, star.address()).map(x -> Stations.forTestsPlan(server, x)).orElse(null);
                    helper.assertTrue(plan[0] != null, "Waiting for the model");
                    for (int x = round.x0() >> 4; x <= round.x1() >> 4; x++) for (int z = round.z0() >> 4; z <= round.z1() >> 4; z++)
                        helper.assertTrue(Stations.forTestsLaid(deep.getChunk(x, z), -1) != 0, "Waiting for it to be laid");
                })
                .thenExecute(() -> {
                    helper.assertTrue(Stations.of(server, star.address()).orElseThrow().at().equals(first), "At its first place");
                    for (HqPlan.Spot b : plan[0].all(HqPlan.Use.BERTH).toList()) for (var l : shapes()) {
                        double a = Math.toRadians(b.yaw());
                        Vec3 door = new Vec3(first.getX() + b.x(), first.getY() + b.y() + dev.primordia.core.voyage.ShipDoor.HIGH / 2, first.getZ() + b.z()), out = new Vec3(-Math.sin(a), 0, Math.cos(a));
                        var s = before.apply(b, l);
                        String what = l.name() + " at the berth that faces " + b.yaw();
                        dev.primordia.neoforge.voyage.Docking.press(p);
                        dev.primordia.neoforge.voyage.Docking.press(p); // pressed again on the way in, it goes on
                        helper.assertTrue(s.docked() == s.getId() && s.sleeve() == 0, "Docked, and on its way: " + what);
                        dev.primordia.neoforge.voyage.Docking.forTestsArrive(server);
                        Vec3[] c = s.collar().orElseThrow();
                        helper.assertTrue(s.sleeve() > 0 && c[0].distanceTo(door.add(out.scale(s.sleeve()))) < 0.01, "Its sleeve ends at the doorway: " + what + ", " + c[0] + " for " + door + " and " + s.sleeve());
                        helper.assertTrue(c[1].subtract(c[0]).normalize().distanceTo(out.reverse()) < 0.01, "Face to face: " + what);
                        helper.assertTrue(s.sleeve() <= (l.name().startsWith("Past") ? 12 : 0.5), "As near as it can: " + what + ", " + s.sleeve());
                        for (double[] h : dev.primordia.core.voyage.DockRules.hull(l, new dev.primordia.core.voyage.DockRules.Pose(s.getX(), s.getY(), s.getZ(), s.getYRot())))
                            helper.assertFalse(deep.getBlockCollisions(s, new net.minecraft.world.phys.AABB(h[0], h[1], h[2], h[3], h[4], h[5])).iterator().hasNext(), "Its hull is clear of the station: " + what);
                        away.accept(s);
                    }
                    // One key for both.
                    var b = plan[0].all(HqPlan.Use.BERTH).findFirst().orElseThrow();
                    var s = before.apply(b, InteriorGameTests.collared());
                    dev.primordia.neoforge.voyage.Docking.pressOrBoost(p);
                    dev.primordia.neoforge.voyage.Docking.pressOrBoost(p);
                    helper.assertTrue(s.docked() != 0 && !s.boosting(), "At a berth it docks, and a second press on the way in changes nothing");
                    dev.primordia.neoforge.voyage.Docking.forTestsArrive(server);
                    dev.primordia.neoforge.voyage.Docking.pressOrBoost(p);
                    helper.assertTrue(s.docked() == 0 && s.sleeve() == 0 && !s.boosting(), "Docked, it undocks");
                    s.setPos(s.getX(), first.getY() + 200, s.getZ());
                    dev.primordia.neoforge.voyage.Docking.pressOrBoost(p);
                    helper.assertTrue(s.docked() == 0 && s.boosting(), "Anywhere else it boosts");
                    away.accept(s);
                    // Whoever goes over an edge is fetched, and its people are nobody's to befriend.
                    double a = Math.toRadians(b.yaw());
                    Vec3 sill = new Vec3(first.getX() + b.x(), first.getY() + b.y(), first.getZ() + b.z()), out = new Vec3(-Math.sin(a), 0, Math.cos(a));
                    walker.teleportTo(deep, sill.x - out.x * 2, sill.y, sill.z - out.z * 2, 0, 0);
                    Stations.forTestsTick(server);
                    helper.assertTrue(walker.getGravity() > 0, "In its air");
                    var person = HqVisits.forTestsShown(walker, HqPlan.Use.KEEPER);
                    helper.assertTrue(person instanceof dev.primordia.neoforge.entity.CreatureEntity c && dev.primordia.neoforge.social.Belongs.toSomebody(c), "Its people belong to it");
                    walker.teleportTo(sill.x + out.x * 9, sill.y - 6, sill.z + out.z * 9);
                    for (int i = 0; i < 6; i++) Stations.forTestsTick(server);
                    helper.assertTrue(walker.getGravity() == 0, "Over the edge, and not fetched at once");
                    for (int i = 0; i < 12; i++) Stations.forTestsTick(server);
                    helper.assertTrue(walker.getGravity() > 0 && walker.position().distanceTo(sill) < 3, "Back in the dock: " + walker.position());
                    // The field: nobody walks out through it, anyone comes in, and a ship's hull doesn't feel it.
                    int[] tried = {0};
                    var there = Stations.of(server, star.address()).orElseThrow();
                    HqPlan built = HqModels.plan(there.kind(), Stations.dress(server, there.empire()));
                    built.blocks().forEach((x, y, z, id) -> {
                        if (tried[0] >= 20 || !id.startsWith("primordia:station_field") || !id.contains("seen=true")) return;
                        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                            int ix = x + side.getStepX(), iz = z + side.getStepZ(), fx = x - side.getStepX(), fz = z - side.getStepZ();
                            String above = built.blocks().get(x, y + 1, z);
                            if (!id.contains(side.getName() + "=true") || above == null || !above.startsWith("primordia:station_field") || !above.contains(side.getName() + "=true")
                                    || !built.open(ix, y, iz) || !built.open(ix, y + 1, iz) || !built.open(fx, y, fz) || !built.open(fx, y + 1, fz)) continue;
                            tried[0]++;
                            BlockPos at = first.offset(x, y, z);
                            helper.assertTrue(deep.getBlockState(at).equals(dev.primordia.neoforge.work.Building.stateOf(id).orElseThrow()), "The field stands at " + x + " " + y + " " + z + ": " + deep.getBlockState(at));
                            Vec3 inside = new Vec3(first.getX() + ix + 0.5, at.getY() + 0.1, first.getZ() + iz + 0.5), go = Vec3.atLowerCornerOf(side.getNormal());
                            walker.teleportTo(inside.x, inside.y, inside.z);
                            walker.move(net.minecraft.world.entity.MoverType.SELF, go.scale(-3));
                            helper.assertTrue(walker.position().subtract(inside).dot(go) > -0.3, "Held in at " + x + " " + y + " " + z + ": " + walker.position().subtract(inside));
                            helper.assertTrue(deep.noBlockCollision(p.getVehicle(), new net.minecraft.world.phys.AABB(at)), "And no ship feels it");
                            Vec3 outside = inside.subtract(go.scale(2));
                            walker.teleportTo(outside.x, outside.y, outside.z);
                            walker.move(net.minecraft.world.entity.MoverType.SELF, go.scale(2));
                            helper.assertTrue(walker.position().distanceTo(inside) < 0.3, "In from outside at " + x + " " + y + " " + z + ": " + walker.position().subtract(inside));
                        }
                    });
                    helper.assertTrue(tried[0] > 0, "Somewhere to try the field");
                    BlockPos o = helper.absolutePos(BlockPos.ZERO);
                    walker.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
                    // Its pilot gets up while it is still on its way in, and nobody is left out there.
                    left[0] = before.apply(b, InteriorGameTests.collared());
                    ship[0] = left[0].getUUID();
                    dev.primordia.neoforge.voyage.Docking.press(p);
                    dev.primordia.neoforge.voyage.Interiors.enter(p, left[0]);
                    helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.is(p.level()), "Inside");
                    hold.accept(false);
                    since[0] = server.getTickCount();
                })
                .thenWaitUntil(() -> helper.assertTrue(server.getTickCount() - since[0] > 400, "Waiting for the Deep to unload what nobody holds"))
                .thenExecute(() -> {
                    if (since[0] == 0) return; // failed already
                    helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.is(p.level()), "Still inside: " + p.level().dimension().location() + p.position() + " " + dev.primordia.neoforge.voyage.Jumps.find(server, ship[0]).isPresent());
                    helper.assertTrue(dev.primordia.neoforge.voyage.Docking.forTestsOpen(p), "The hatch leads to the station");
                    var s = dev.primordia.neoforge.voyage.Jumps.find(server, ship[0]).orElse(null);
                    helper.assertTrue(s != null && s.docked() != 0 && s.sleeve() == 0.5f, "Its ship is there, and drawn in");
                    p.setPos(p.getX(), p.getY(), p.getZ());
                    dev.primordia.neoforge.voyage.Interiors.forTestsUse(p, dev.primordia.core.voyage.ship.Rooms.Piece.HATCH);
                    helper.assertTrue(Deep.is(p.level()) && Stations.air(deep, p.position()), "And through it they are in the dock: " + p.position());
                    away.accept(s);
                }).thenSucceed();
    }

    /** In a station its people are at their places, a place that isn't open to a town can't be walked into, and the leader receives who is in good Standing. */
    @GameTest(template = "floor", batch = "headquarters_visit", timeoutTicks = 12000)
    public static void stationReceivesGuests(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        Star star = star(server, 2);
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Guestling").orElseThrow();
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        BlockPos first = Stations.forTestsSites(server, star).get(0);
        HqPlan.Box round = new HqPlan.Box(-90, 0, -90, 90, 0, 90).moved(first.getX(), 0, first.getZ());
        for (int x = round.x0() >> 4; x <= round.x1() >> 4; x++) for (int z = round.z0() >> 4; z <= round.z1() >> 4; z++) deep.setChunkForced(x, z, true);
        p.teleportTo(deep, first.getX() + 0.5, first.getY() + 100, first.getZ() + 0.5, 0, 0);
        p.getAbilities().flying = true; // or they are fetched home as one left behind, before the model is made
        HqPlan[] plan = new HqPlan[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    var s = Stations.of(server, star.address());
                    plan[0] = s.map(x -> Stations.forTestsPlan(server, x)).orElse(null);
                    helper.assertTrue(plan[0] != null, "Waiting for the model");
                    for (HqPlan.Spot x : plan[0].spots()) if (x.use().stands() || x.use() == HqPlan.Use.BERTH) helper.assertTrue(Stations.forTestsLaid(deep.getChunkAt(first.offset((int) Math.floor(x.x()), 0, (int) Math.floor(x.z()))), -1) != 0, "Waiting for it to be laid");
                })
                .thenExecute(() -> {
                    String empire = Stations.of(server, star.address()).orElseThrow().empire();
                    p.setGameMode(GameType.SURVIVAL);
                    java.util.function.BiConsumer<Integer, Stance> standing = (meter, stance) -> dev.primordia.neoforge.faction.Relations.restore(server, dev.primordia.core.faction.Side.town(town.id()),
                            dev.primordia.core.voyage.Empire.side(empire), new dev.primordia.core.faction.Relation(meter, stance, 0, 0, 0));
                    java.util.function.Function<HqPlan.Spot, Vec3> in = s -> new Vec3(first.getX() + s.x(), first.getY() + s.y(), first.getZ() + s.z());
                    java.util.function.Function<HqPlace, Vec3> at = place -> in.apply(plan[0].all(place == HqPlace.SEAT ? HqPlan.Use.LEADER : HqPlan.Use.KEEPER)
                            .filter(s -> plan[0].placeAt(s.x(), s.y(), s.z()).orElse(null) == place).findFirst().orElseThrow());
                    // Whether somebody who steps to a place from the dock is still there afterwards.
                    java.util.function.Predicate<HqPlace> gets = place -> {
                        var dock = at.apply(HqPlace.DOCK);
                        p.teleportTo(dock.x, dock.y, dock.z);
                        HqVisits.forTestsWalk(p);
                        var to = at.apply(place);
                        p.teleportTo(to.x, to.y, to.z);
                        HqVisits.forTestsWalk(p);
                        return p.position().distanceTo(to) < 0.5;
                    };
                    standing.accept(-5, Stance.NEUTRAL);
                    helper.assertTrue(gets.test(HqPlace.EXCHANGE) && !gets.test(HqPlace.SEAT) && !gets.test(HqPlace.YARD), "Below 0 the Exchange is open, and no more");
                    standing.accept(0, Stance.NEUTRAL);
                    helper.assertTrue(gets.test(HqPlace.ROW) && !gets.test(HqPlace.OWN), "From 0 the Row too, but not their own place");
                    helper.assertTrue(gets.test(HqPlace.SEAT), "And the leader's hall");
                    var leader = HqVisits.forTestsShown(p, HqPlan.Use.LEADER);
                    helper.assertTrue(leader != null && leader.distanceToSqr(at.apply(HqPlace.SEAT)) < 1, "The leader is there");
                    var dress = dev.primordia.core.look.Dress.unpack(((dev.primordia.neoforge.entity.CreatureEntity) leader).dress(), 0);
                    helper.assertTrue(dress.job() == dev.primordia.core.look.Dress.Job.REGENT && dress.skill() == HqVisits.here(p).orElseThrow().kind().ordinal() && ((dev.primordia.neoforge.entity.CreatureEntity) leader).getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.SCALE) >= 1.4 - 1e-6, "Dressed as who leads this kind, and tall: " + dress);
                    helper.assertTrue(!HqVisits.received(server, town.id(), empire), "They are strangers yet");
                    helper.assertTrue(p.interactOn(leader, net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction(), "The leader is spoken to");
                    helper.assertTrue(HqVisits.forTestsReceivedNow(server, town.id(), empire), "And has received the town");
                    var d = dev.primordia.neoforge.voyage.EmpireRealms.Data.get(server);
                    helper.assertTrue(d.contact(town.id(), empire).isPresent(), "Which has met the empire now");
                    // A commission is taken from the leader, done on the board, and paid by the leader.
                    var hq = dev.primordia.neoforge.voyage.headquarters.HeadquartersData.get(server);
                    standing.accept(0, Stance.NEUTRAL);
                    dev.primordia.neoforge.voyage.Jobs.forTestsPut(server, town.id(), empire, List.of());
                    helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsInPerson(server, town.id(), empire), "This empire asks in person");
                    helper.assertTrue(dev.primordia.neoforge.voyage.Jobs.forTestsOpen(server, town.id(), empire).stream().allMatch(j -> j.chain().isEmpty()), "So its board has none by itself");
                    dev.primordia.neoforge.voyage.Commissions.forTestsTake(p, leader);
                    helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsOn(server, town.id(), empire).isEmpty(), "None below 20 Standing");
                    standing.accept(30, Stance.NEUTRAL);
                    dev.primordia.neoforge.voyage.Galaxies.galaxy(server).stars().stream().filter(x -> x.role() != Star.Role.CENTRE && x.address() != star.address())
                            .limit(4).forEach(x -> dev.primordia.neoforge.voyage.Galaxies.chartStar(p, List.of(), x)); // somewhere to take the builder
                    hq.owe(town.id(), empire, "");
                    hq.paid(town.id(), empire, null); // one done, so that the second is next: its steps can always be asked
                    dev.primordia.neoforge.voyage.Commissions.forTestsTake(p, leader);
                    helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsOn(server, town.id(), empire).equals("primordia:builder_new_yard#0"), "Taken: " + dev.primordia.neoforge.voyage.Commissions.forTestsOn(server, town.id(), empire));
                    helper.assertTrue(dev.primordia.neoforge.voyage.Jobs.forTestsOpen(server, town.id(), empire).size() == 3, "In place of another job, not beside three");
                    for (int step = 0; step < 3; step++) {
                        helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsOn(server, town.id(), empire).endsWith("#" + step), "Step " + step + " is next");
                        helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsHandIn(p, town.id(), empire), "And handed in");
                    }
                    helper.assertTrue(hq.owed(town.id(), empire).isPresent() && hq.commissions(town.id(), empire) == 1, "Done, and not paid yet");
                    int had = dev.primordia.neoforge.money.Money.balance(p);
                    p.interactOn(leader, net.minecraft.world.InteractionHand.MAIN_HAND);
                    helper.assertTrue(hq.owed(town.id(), empire).isEmpty() && dev.primordia.neoforge.money.Money.balance(p) - had >= 4_500, "The leader pays");
                    helper.assertTrue(hq.commissions(town.id(), empire) == 2 && java.util.Arrays.stream(dev.primordia.core.voyage.headquarters.CommissionRules.Bar.values()).mapToInt(x -> hq.bar(town.id(), empire, x)).sum() == 25, "And it counts for the empire's home");
                    standing.accept(90, Stance.WAR);
                    helper.assertTrue(java.util.Arrays.stream(HqPlace.values()).noneMatch(x -> HqVisits.open(p, empire, x)), "At war nothing is open");
                    Vec3 outside = Vec3.atBottomCenterOf(first.above(85));
                    p.teleportTo(outside.x, outside.y, outside.z);
                    HqVisits.forTestsWalk(p);
                    p.teleportTo(at.apply(HqPlace.DOCK).x, at.apply(HqPlace.DOCK).y, at.apply(HqPlace.DOCK).z);
                    HqVisits.forTestsWalk(p);
                    helper.assertTrue(p.position().distanceTo(outside) < 0.5, "Nor by one long step from outside: " + p.position());
                    standing.accept(70, Stance.ALLIED);
                    helper.assertTrue(gets.test(HqPlace.OWN), "To an ally everything is");
                    // The board across the hall is read with the leader still in it.
                    gets.test(HqPlace.SEAT);
                    HqVisits.forTestsShown(p, HqPlan.Use.LEADER);
                    Vec3 board = in.apply(plan[0].all(HqPlan.Use.BOARD).findFirst().orElseThrow());
                    p.teleportTo(board.x, board.y, board.z);
                    helper.assertTrue(dev.primordia.neoforge.voyage.Harbour.forTestsRead(p), "The board is read");
                    // A ship docks at a berth, unless at war, and its hatch leads onto the Dock.
                    HqPlan.Spot berth = plan[0].all(HqPlan.Use.BERTH).findFirst().orElseThrow();
                    double way = Math.toRadians(berth.yaw());
                    Vec3 off = in.apply(berth).add(-Math.sin(way) * 14, 0, Math.cos(way) * 14);
                    p.teleportTo(off.x, off.y, off.z);
                    var ship = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, deep, BlockPos.containing(off), InteriorGameTests.collared().withName("Heron"));
                    try {
                        helper.assertTrue(p.startRiding(ship, true), "At the helm");
                        standing.accept(0, Stance.WAR);
                        dev.primordia.neoforge.voyage.Docking.press(p);
                        helper.assertTrue(ship.docked() == 0, "Not at war");
                        standing.accept(0, Stance.NEUTRAL);
                        dev.primordia.neoforge.voyage.Docking.press(p);
                        helper.assertTrue(ship.docked() != 0, "Docked at the berth");
                        dev.primordia.neoforge.voyage.Docking.forTestsArrive(server);
                        Vec3 collar = ship.collar().orElseThrow()[0];
                        helper.assertTrue(plan[0].all(HqPlan.Use.BERTH).anyMatch(b -> collar.distanceTo(in.apply(b).add(0, 1.3, 0)) < 1), "Its collar is at the nearest one's doorway: " + collar);
                        // Its hold is sold out at the Exchange, and an ally's ship is filled there.
                        var salt = dev.primordia.core.voyage.Spice.MOONSALT;
                        TestCargo.load(p, dev.primordia.neoforge.voyage.Empires.item(salt), 8);
                        p.stopRiding();
                        Vec3 stall = at.apply(HqPlace.EXCHANGE);
                        p.teleportTo(stall.x, stall.y, stall.z);
                        HqVisits.forTestsShown(p, HqPlan.Use.KEEPER);
                        var keeper = deep.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(1.5),
                                c -> HqVisits.keeps(HqVisits.here(p).orElseThrow(), c).filter(HqPlace.EXCHANGE::equals).isPresent()).get(0); // a guest may stand by the counter too
                        int purse = dev.primordia.neoforge.money.Money.balance(p);
                        dev.primordia.neoforge.voyage.HqMarket.forTestsSell(p, keeper, salt);
                        int two = dev.primordia.core.voyage.headquarters.ExchangeRules.pays(salt.base, 0, 2);
                        helper.assertTrue(dev.primordia.neoforge.voyage.Cargo.count(ship, dev.primordia.neoforge.voyage.Empires.item(salt)) == 0 && dev.primordia.neoforge.money.Money.balance(p) - purse >= two, "Both lots sold at their worth");
                        standing.accept(70, Stance.ALLIED);
                        helper.assertTrue(HqVisits.port(deep, ship).filter(empire::equals).isPresent(), "The ship lies at their headquarters");
                        // On the Row an envoy is a first meeting, and an ally opens an Embassy, with its own envoy in it.
                        Vec3 door = in.apply(plan[0].all(HqPlan.Use.ENVOY).findFirst().orElseThrow()), host = at.apply(HqPlace.ROW), room = in.apply(plan[0].all(HqPlan.Use.EMBASSY).findFirst().orElseThrow());
                        p.teleportTo(host.x, host.y, host.z);
                        HqVisits.forTestsShown(p, HqPlan.Use.ENVOY);
                        java.util.function.Function<Vec3, List<dev.primordia.neoforge.entity.CreatureEntity>> who = v -> deep.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, net.minecraft.world.phys.AABB.ofSize(v, 1.5, 3, 1.5));
                        String other = HqVisits.envoyAt(server, empire, 0);
                        helper.assertTrue(d.contact(town.id(), other).isEmpty() && who.apply(room).isEmpty(), "Strangers, and an empty room");
                        p.interactOn(who.apply(door).get(0), net.minecraft.world.InteractionHand.MAIN_HAND);
                        helper.assertTrue(d.contact(town.id(), other).isPresent(), "Met at their door");
                        dev.primordia.neoforge.money.Money.earn(p, 50_000, dev.primordia.core.money.MoneyRules.DEBUG);
                        int liked = dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), other).meter(), full = dev.primordia.neoforge.money.Money.balance(p);
                        dev.primordia.neoforge.voyage.EnvoysRow.forTestsGift(p, who.apply(door).get(0));
                        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) < full && dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), other).meter() >= liked, "Who takes a gift for their empire");
                        folk(helper, p, plan[0]);
                        p.teleportTo(host.x, host.y, host.z);
                        HqVisits.forTestsShown(p, HqPlan.Use.ENVOY);
                        dev.primordia.neoforge.money.Money.earn(p, 5_000, dev.primordia.core.money.MoneyRules.DEBUG);
                        dev.primordia.neoforge.voyage.EnvoysRow.forTestsPress(p, who.apply(host).get(0));
                        helper.assertTrue(dev.primordia.neoforge.voyage.Embassies.forTestsOpen(server, town.id(), empire), "An ally's embassy is open");
                        HqVisits.forTestsShown(p, HqPlan.Use.ENVOY);
                        helper.assertTrue(dev.primordia.neoforge.voyage.EnvoysRow.guest(server, empire).isEmpty() || who.apply(room).size() == 1, "With the town's envoy in it");
                        helper.assertTrue(dev.primordia.neoforge.voyage.Commissions.forTestsTable(server, empire).size() >= 2, "The war table has something on it");
                        // Once they have sold it a star and its Trade is full, the town signs a Partnership with the leader.
                        var trade = dev.primordia.core.voyage.headquarters.HomeRules.Bond.PARTNERSHIP;
                        var homes = dev.primordia.neoforge.voyage.EmpireRealms.realms(server).get(empire);
                        Vec3 hall = at.apply(HqPlace.SEAT);
                        p.teleportTo(hall.x, hall.y, hall.z + 1);
                        var chief = HqVisits.forTestsShown(p, HqPlan.Use.LEADER);
                        hq.fill(town.id(), empire, dev.primordia.core.voyage.headquarters.CommissionRules.Bar.TRADE, 100);
                        dev.primordia.neoforge.money.Money.earn(p, 100_000, dev.primordia.core.money.MoneyRules.DEBUG);
                        int bought = dev.primordia.neoforge.voyage.Homes.forTestsOther(server, empire);
                        if (bought >= 0) {
                            dev.primordia.neoforge.voyage.Homes.forTestsPress(p, chief, trade);
                            helper.assertTrue(hq.bond(town.id(), empire).isEmpty(), "Not before a star was bought, when they have one to sell");
                            dev.primordia.neoforge.voyage.Homes.forTestsBefore(server, town.id(), empire, bought, true);
                        }
                        {
                            int stars = dev.primordia.neoforge.voyage.SpaceGoals.stars(server, town.id()).size(), rich = dev.primordia.neoforge.money.Money.balance(p);
                            dev.primordia.neoforge.voyage.Homes.forTestsPress(p, chief, trade);
                            helper.assertTrue(hq.bond(town.id(), empire).filter(trade::equals).isPresent() && rich - dev.primordia.neoforge.money.Money.balance(p) == 80_000, "Signed and paid");
                            scene(helper, p, dev.primordia.core.moment.LightRing.Light.TRADE);
                            helper.assertTrue(dev.primordia.neoforge.voyage.Homes.forTestsStars(server, town.id()).equals(java.util.Set.of(homes.home())) && dev.primordia.neoforge.voyage.SpaceGoals.stars(server, town.id()).size() >= stars, "Their home counts as a star");
                            int sent = dev.primordia.neoforge.voyage.Voyage.Data.get(server).depot(town.id()).values().stream().mapToInt(Integer::intValue).sum();
                            dev.primordia.neoforge.voyage.Homes.forTestsDawn(server, town.id(), empire);
                            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.Data.get(server).depot(town.id()).values().stream().mapToInt(Integer::intValue).sum() - sent == 16, "And sends its share");
                            standing.accept(0, Stance.WAR);
                            helper.assertTrue(dev.primordia.neoforge.voyage.Homes.forTestsStars(server, town.id()).isEmpty(), "Not in a war");
                            standing.accept(70, Stance.ALLIED);
                        }
                        // The Yard rebuilds the ship where it lies, from what its pilot carries and what is in its hold.
                        Vec3 slip = at.apply(HqPlace.YARD);
                        p.teleportTo(slip.x, slip.y, slip.z);
                        var bigger = ShipyardGameTests.wayfarer();
                        helper.assertTrue(!dev.primordia.neoforge.voyage.YardTalk.forTestsBuild(p, bigger) && ship.docked() != 0, "Not without the parts");
                        var pay = dev.primordia.core.voyage.ship.ShipCost.refit(ship.design(), bigger).pay();
                        String some = pay.keySet().iterator().next();
                        var held = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(some));
                        pay.forEach((id, n) -> {
                            if (!id.equals(some)) TownGameTests.give(p, java.util.Map.of(id, n));
                        });
                        dev.primordia.neoforge.voyage.Cargo.put(ship, held, pay.get(some));
                        int own = p.getInventory().countItem(held);
                        helper.assertTrue(dev.primordia.neoforge.voyage.YardTalk.forTestsBuild(p, bigger) && ship.design().equals(bigger), "Rebuilt at once");
                        helper.assertTrue(ship.docked() != 0 && ship.work() == null && dev.primordia.neoforge.voyage.Cargo.count(ship, held) + p.getInventory().countItem(held) - own < pay.get(some), "Still docked, and paid for");
                        dev.primordia.neoforge.voyage.Docking.forTestsArrive(server);
                        Vec3 now = ship.collar().orElseThrow()[0];
                        helper.assertTrue(plan[0].all(HqPlan.Use.BERTH).anyMatch(b -> now.distanceTo(in.apply(b).add(0, 1.3, 0)) < 1), "With its collar at the doorway again: " + now);
                        var bare = bigger.withModules(bigger.modules().stream().filter(m -> !bigger.of(dev.primordia.core.voyage.ship.ModuleKind.COLLAR).contains(m)).toList());
                        helper.assertTrue(!dev.primordia.neoforge.voyage.YardTalk.forTestsBuild(p, bare), "But not without the collar it hangs by");
                        p.teleportTo(ship.getX(), ship.getY(), ship.getZ());
                        helper.assertTrue(dev.primordia.neoforge.voyage.Interiors.enter(p, ship), "Inside");
                        dev.primordia.neoforge.voyage.Interiors.forTestsUse(p, dev.primordia.core.voyage.ship.Rooms.Piece.HATCH);
                        helper.assertTrue(p.level() == deep && plan[0].placeAt(p.getX() - first.getX(), p.getY() - first.getY(), p.getZ() - first.getZ()).orElse(null) == HqPlace.DOCK, "Out on the Dock: " + p.position());
                        Stations.forTestsTick(server);
                        helper.assertTrue(Planets.sheltered(p), "Where there is air");
                    } finally {
                        p.stopRiding();
                        dev.primordia.neoforge.voyage.Docking.apart(ship);
                        ship.discard();
                    }
                    taken(helper, p, town.id(), empire, star, plan[0], in, standing);
                    BlockPos o = helper.absolutePos(BlockPos.ZERO);
                    p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
                    HqVisits.forTestsShown(p, HqPlan.Use.LEADER);
                    helper.assertTrue(leader.isRemoved(), "Nobody is left when nobody is there");
                    for (int x = round.x0() >> 4; x <= round.x1() >> 4; x++) for (int z = round.z0() >> 4; z <= round.z1() >> 4; z++) deep.setChunkForced(x, z, false);
                }).thenSucceed();
    }

    /** The people of a station have names and jobs: two keep shops that sell what they show, one sells the way to a star, and all have something to say. */
    private static void folk(GameTestHelper helper, ServerPlayer p, HqPlan plan) {
        MinecraftServer server = p.server;
        var jobs = new java.util.EnumMap<dev.primordia.core.voyage.headquarters.HqFolk.Job, Integer>(dev.primordia.core.voyage.headquarters.HqFolk.Job.class);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (int i = 0; i < plan.spots().size(); i++) {
            HqPlan.Spot s = plan.spots().get(i);
            if (s.use() != HqPlan.Use.PERSON) continue;
            HqVisits.Here h = HqVisits.here(p).orElseThrow();
            Vec3 at = new Vec3(h.at().getX() + s.x(), h.at().getY() + s.y(), h.at().getZ() + s.z());
            p.teleportTo(at.x, at.y, at.z);
            var e = (dev.primordia.neoforge.entity.CreatureEntity) HqVisits.forTestsAll(p, HqPlan.Use.PERSON).stream().min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(at))).orElseThrow();
            var job = dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsJob(p, e);
            jobs.merge(job, 1, Integer::sum);
            helper.assertTrue(e.getCustomName() != null && names.add(e.getCustomName().getString()), "Everyone has a name of their own: " + e.getCustomName());
            List<String> offers = dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsOffers(p, e);
            if (job == dev.primordia.core.voyage.headquarters.HqFolk.Job.SELLER) {
                helper.assertTrue(e.dress() != 0 && offers.size() >= 6, "Who keeps a shop looks it");
                for (String id : offers) {
                    p.getInventory().clearContent();
                    int had = dev.primordia.neoforge.money.Money.balance(p);
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, e.getId(), id);
                    helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) < had && (id.indexOf('#') < 0 || !p.getInventory().isEmpty()), "Bought: " + id); // spice goes into the hold
                }
            } else if (job == dev.primordia.core.voyage.headquarters.HqFolk.Job.PILOT && !offers.isEmpty()) {
                dev.primordia.neoforge.civ.rival.CityTalk.act(p, e.getId(), offers.get(0));
                helper.assertTrue(!dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsOffers(p, e).contains(offers.get(0)), "The way to a star, sold once");
            }
        }
        helper.assertTrue(jobs.getOrDefault(dev.primordia.core.voyage.headquarters.HqFolk.Job.SELLER, 0) == 2 && jobs.getOrDefault(dev.primordia.core.voyage.headquarters.HqFolk.Job.PILOT, 0) == 1, "Two shops and a pilot: " + jobs);
        for (HqKind k : HqKind.values()) for (var shop : dev.primordia.core.voyage.headquarters.HqShops.of(k)) for (var w : shop.wares()) {
            var s = dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.stack(server, w);
            helper.assertTrue(!s.isEmpty() && s.getCount() >= 1, "There is such a thing: " + w);
        }
        for (int n = 0; n < 40; n++) helper.assertTrue(!dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsNews(p, n).getString().contains("primordia.msg"), "News in words");
        p.getInventory().clearContent();
    }

    /** Whoever won it there is told of one scene, the whole of it, and not of a star's as well. */
    private static void scene(GameTestHelper helper, ServerPlayer p, dev.primordia.core.moment.LightRing.Light way) {
        var told = dev.primordia.neoforge.voyage.VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == dev.primordia.core.moment.VoyageBeats.Kind.STAR || m.what() == dev.primordia.core.moment.VoyageBeats.Kind.HOME)
                .filter(m -> m.level() == way.ordinal()).toList();
        helper.assertTrue(told.size() == 1 && told.get(0).what() == dev.primordia.core.moment.VoyageBeats.Kind.HOME && told.get(0).first() && told.get(0).takesView()
                && told.get(0).extra().getCompound("Home").getBoolean("Same") && !told.get(0).extra().getList("Heroes", 10).isEmpty(), "One scene for a home that is won: " + told.stream().map(m -> m.what() + " " + m.first()).toList());
    }

    /** At war its shield and its four guns are shot out, its guards beaten, and its leader's hall held: the home star is the town's, and the empire's others are nobody's. */
    private static void taken(GameTestHelper helper, ServerPlayer p, java.util.UUID town, String empire, Star star, HqPlan plan, java.util.function.Function<HqPlan.Spot, Vec3> in, java.util.function.BiConsumer<Integer, Stance> standing) {
        MinecraftServer server = helper.getLevel().getServer();
        var land = java.util.Map.copyOf(EmpireRealms.forTestsLand(server));
        java.util.function.Consumer<Vec3> go = v -> p.teleportTo(v.x, v.y, v.z);
        Vec3 gun = in.apply(plan.all(HqPlan.Use.GUN).findFirst().orElseThrow()), hall = in.apply(plan.all(HqPlan.Use.LEADER).findFirst().orElseThrow());
        try {
            java.util.function.Supplier<dev.primordia.neoforge.voyage.ShipShot> beam = () -> new dev.primordia.neoforge.voyage.ShipShot(p.damageSources().playerAttack(p), dev.primordia.core.voyage.ShipPart.BEAM);
            go.accept(gun.add(0, 20, 0));
            HqFights.forTestsSecond(server);
            helper.assertTrue(HqFights.forTestsGuns(empire).isEmpty(), "No guns are out for a friend");
            standing.accept(-60, Stance.WAR);
            HqFights.forTestsSecond(server);
            var guns = List.copyOf(HqFights.forTestsGuns(empire));
            helper.assertTrue(guns.size() == 4, "At war all four are: " + guns.size());
            helper.assertTrue(!guns.get(0).hurt(p.damageSources().playerAttack(p), 1000), "A sword does nothing to one");
            guns.get(0).hurt(beam.get(), 50);
            helper.assertTrue(HqFights.forTestsFight(empire).guard() < 1 && HqFights.forTestsFight(empire).gunsLeft() == 4, "The shield takes the first hit");
            for (var g : guns) for (int i = 0; i < 400 && !g.isRemoved(); i++) g.hurt(beam.get(), 100);
            helper.assertTrue(HqFights.flagged(empire, town) && guns.stream().allMatch(g -> g.isRemoved()), "All four out, it gives up its guns");
            helper.assertTrue(java.util.Arrays.stream(HqPlace.values()).allMatch(x -> HqVisits.open(p, empire, x)), "And no door is shut to them");
            go.accept(hall.add(0, 0, 1));
            HqVisits.forTestsShown(p, HqPlan.Use.LEADER);
            HqFights.forTestsSecond(server);
            helper.assertTrue(HqFights.forTestsFight(empire).hall() == 0, "Guards hold the hall");
            helper.assertTrue(HqVisits.forTestsShown(p, HqPlan.Use.KEEPER) == null, "Everyone else hides");
            for (int i = 0; i < 40; i++) {
                var guard = HqVisits.forTestsShown(p, HqPlan.Use.GUARD);
                if (guard == null) break;
                guard.kill();
            }
            helper.assertTrue(HqVisits.forTestsShown(p, HqPlan.Use.GUARD) == null, "Beaten guards stay beaten");
            for (int i = 0; i < 10; i++) HqFights.forTestsSecond(server);
            var now = EmpireRealms.forTestsLand(server);
            helper.assertTrue(now.getOrDefault(star.address(), "").equals(EmpireLand.TOWN + town), "Ten seconds in the hall win the star: " + now.get(star.address()));
            scene(helper, p, dev.primordia.core.moment.LightRing.Light.FORCE);
            helper.assertTrue(!now.containsValue(empire) && !HqFights.flagged(empire), "The empire is no more, and its other stars are nobody's");
            // Their leader is gone, and the Yard serves the town for half.
            helper.assertTrue(HqVisits.forTestsShown(p, HqPlan.Use.LEADER) == null && !HqVisits.open(p, empire, HqPlace.OWN) && HqVisits.open(p, empire, HqPlace.YARD), "The leader is gone, and their own place is dark");
            go.accept(in.apply(plan.all(HqPlan.Use.KEEPER).filter(s -> plan.placeAt(s.x(), s.y(), s.z()).orElse(null) == HqPlace.YARD).findFirst().orElseThrow()));
            HqVisits.forTestsShown(p, HqPlan.Use.KEEPER);
            var yard = p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, p.getBoundingBox().inflate(1.5)).get(0);
            dev.primordia.neoforge.money.Money.earn(p, 200_000, dev.primordia.core.money.MoneyRules.DEBUG);
            int purse = dev.primordia.neoforge.money.Money.balance(p), price = dev.primordia.neoforge.voyage.WonYard.forTestsBuy(p, yard);
            helper.assertTrue(price > 0 && purse - dev.primordia.neoforge.money.Money.balance(p) == price, "Its Yard sells to the town: " + price);
            Stations.forTestsPlan(server, Stations.of(server, star.address()).orElseThrow());
            helper.assertTrue(Stations.seen(server, star.address()).orElseThrow().getInt("State") == dev.primordia.core.voyage.headquarters.HqState.CONQUERED.ordinal(), "Everyone sees whose it is");
        } finally {
            HqFights.forTestsClear();
            EmpireRealms.Data.get(server).forTestsEnded().clear();
            EmpireRealms.forTestsLand(server).clear();
            EmpireRealms.forTestsLand(server).putAll(land);
            EmpireRealms.forTestsUnsettle(server, star.address(), StarPlanets.id(star.address(), EmpireLand.raisedPlanet(star)).dimension());
            standing.accept(0, Stance.NEUTRAL);
        }
    }

    /** Each kind's own place does for a town what its keeper says, and is paid once in a while. */
    @GameTest(template = "floor", batch = "headquarters_own", timeoutTicks = 400)
    public static void ownPlacesDoWhatTheySay(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        var town = dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Ownling").orElseThrow();
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        List<String> known = EmpireRealms.realms(server).keySet().stream().filter(id -> dev.primordia.neoforge.voyage.Empires.get(id).filter(e -> !e.core()).isPresent()).sorted().limit(3).toList();
        String host = known.get(0), foe = known.get(1), sore = known.get(2);
        java.util.function.BiConsumer<String, Stance> standing = (id, stance) -> dev.primordia.neoforge.faction.Relations.restore(server, dev.primordia.core.faction.Side.town(town.id()),
                dev.primordia.core.voyage.Empire.side(id), new dev.primordia.core.faction.Relation(stance == Stance.WAR ? -60 : 45, stance, 0, -1, 0));
        standing.accept(host, Stance.NEUTRAL);
        standing.accept(foe, Stance.WAR);
        standing.accept(sore, Stance.NEUTRAL);
        java.util.function.Function<HqKind, List<String>> has = k -> dev.primordia.neoforge.voyage.OwnPlaces.forTestsOffers(p, k, host);
        java.util.function.BiPredicate<HqKind, String> does = (k, id) -> dev.primordia.neoforge.voyage.OwnPlaces.forTestsDo(p, k, host, id);

        helper.assertTrue(has.apply(HqKind.BUILDER).size() == 6 && does.test(HqKind.BUILDER, "gloam_tank") && dev.primordia.neoforge.voyage.Voyage.found(p).contains("maker:gloam:tank")
                && has.apply(HqKind.BUILDER).size() == 5, "The Foundry sells what no yard does, each once: " + has.apply(HqKind.BUILDER));

        helper.assertTrue(has.apply(HqKind.ENVOY).equals(List.of(foe)) && does.test(HqKind.ENVOY, foe) && has.apply(HqKind.ENVOY).isEmpty(), "The Council ends the war: " + has.apply(HqKind.ENVOY));

        dev.primordia.neoforge.voyage.Standing.forTestsFeel(server, town.id(), sore, dev.primordia.core.voyage.EmpireDeeds.TRIBUTE_WITHHELD, 1);
        int before = dev.primordia.neoforge.voyage.Standing.forTestsTotal(server, town.id(), sore);
        helper.assertTrue(has.apply(HqKind.DEVOUT).contains(sore) && !has.apply(HqKind.DEVOUT).contains(host) && does.test(HqKind.DEVOUT, sore)
                && dev.primordia.neoforge.voyage.Standing.forTestsTotal(server, town.id(), sore) > before, "The Shrine has a grudge forgotten: " + has.apply(HqKind.DEVOUT));

        helper.assertTrue(does.test(HqKind.WARLIKE, "wing") && dev.primordia.neoforge.voyage.EmpireShips.forTestsFleet(p).contains(host), "The War Hall lends a ship");
        dev.primordia.neoforge.voyage.EmpireShips.forTestsSecond(p);
        helper.assertTrue(dev.primordia.neoforge.voyage.EmpireShips.forTestsFleet(p).contains(host) && has.apply(HqKind.WARLIKE).isEmpty(), "Which stays without an alliance, and one is enough");
        dev.primordia.neoforge.voyage.headquarters.HeadquartersData.get(server).hire(p.getUUID(), host, 0);
        dev.primordia.neoforge.voyage.EmpireShips.forTestsSecond(p);
        helper.assertTrue(!dev.primordia.neoforge.voyage.EmpireShips.forTestsFleet(p).contains(host), "Until its days are over");

        helper.assertTrue(does.test(HqKind.WARDEN, "set0") && p.getInventory().countItem(net.minecraft.world.item.Items.OAK_SAPLING) == 8, "The Garden gives a set of plants");
        helper.assertTrue(has.apply(HqKind.SCHOLAR).isEmpty() && has.apply(HqKind.MINSTREL).isEmpty(), "Without a ship there is nothing to chart for, and nobody to teach");
        var data = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        data.putShip(dev.primordia.core.voyage.ShipRecord.fresh(p.getUUID(), dev.primordia.core.voyage.Hull.DART));
        helper.assertTrue(has.apply(HqKind.SCHOLAR).equals(List.of("charts")) && does.test(HqKind.SCHOLAR, "charts") && has.apply(HqKind.SCHOLAR).isEmpty(), "The Archive charts the way, once: " + has.apply(HqKind.SCHOLAR));
        int centre = Galaxies.galaxy(server).centre().address();
        helper.assertTrue(!Galaxies.Data.get(server).charted(town.id()).contains(centre), "But for the Kiln's own star");
        helper.succeed();
    }

    /** The Test menu flies to a station and to a city, and the galaxy map marks the headquarters of empires the town has met and no other. */
    @GameTest(template = "floor", batch = "headquarters_find", timeoutTicks = 60000)
    public static void headquartersCanBeFound(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos o = helper.absolutePos(BlockPos.ZERO);
        String said = dev.primordia.neoforge.voyage.SpaceTests.headquarters(p, HqKind.Form.STATION);
        helper.assertTrue(!said.startsWith(dev.primordia.neoforge.voyage.SpaceTests.NO) && Deep.is(p.level()), "To a station: " + said);
        Star at = Galaxies.at(p);
        BlockPos site = Stations.of(server, at.address()).map(Stations.Station::at).orElseGet(() -> Stations.forTestsSites(server, at).get(0));
        helper.assertTrue(p.getX() > site.getX() + HqPlan.STATION.x1() && Math.hypot(p.getX() - site.getX(), p.getZ() - site.getZ()) < 250, "Off its east side: " + p.position() + " by " + site);
        marked(helper, p, at, "station");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.seating(p), "Waiting to be seated again"))
                .thenExecute(() -> {
                    String city = dev.primordia.neoforge.voyage.SpaceTests.headquarters(p, HqKind.Form.CITY);
                    helper.assertTrue(!city.startsWith(dev.primordia.neoforge.voyage.SpaceTests.NO) && p.level() instanceof PlanetLevel, "To a city: " + city);
                    City c = city(server, (PlanetLevel) p.level());
                    helper.assertTrue(Math.hypot(p.getX() - c.x(), p.getZ() - c.z()) < 250, "Near it: " + p.position());
                    marked(helper, p, Galaxies.at(p), "city");
                    dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
                    p.teleportTo(helper.getLevel(), o.getX(), o.getY() + 2, o.getZ(), 0, 0);
                }).thenSucceed();
    }

    /** One empire's home is this star, with its headquarters told, and nothing is told of any the town hasn't met. */
    private static void marked(GameTestHelper helper, ServerPlayer p, Star star, String form) {
        var all = dev.primordia.neoforge.voyage.Empires.chart(p).getCompound("Empires");
        var here = all.getAllKeys().stream().map(all::getCompound).filter(e -> e.contains("Home") && e.getInt("Home") == star.address()).toList();
        helper.assertTrue(here.size() == 1 && here.get(0).getString("Hq").equals(form) && here.get(0).getString("HqAt").startsWith(star.name()), "Marked as a " + form + ": " + here);
        helper.assertTrue(all.getAllKeys().stream().map(all::getCompound).noneMatch(e -> !e.getBoolean("Met") && (e.contains("Hq") || e.contains("Home"))), "Nothing of an empire not met");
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
                    java.util.Map<HqPlace, dev.primordia.neoforge.entity.CreatureEntity> keepers = new java.util.EnumMap<>(HqPlace.class);
                    for (HqPlace x : List.of(HqPlace.YARD, HqPlace.ROW, HqPlace.OWN, HqPlace.EXCHANGE)) { // a city is wide: they are there when somebody is near
                        HqPlan.Spot k = plan[0].all(HqPlan.Use.KEEPER).filter(o -> plan[0].placeAt(o.x(), o.y(), o.z()).filter(x::equals).isPresent()).findFirst().orElseThrow();
                        p.teleportTo(cap.at().getX() + k.x(), cap.at().getY() + k.y(), cap.at().getZ() + k.z() + 1);
                        PlanetPeoples.forTestsTick(server);
                        Capitals.forTestsShown(level, city(server, level)).stream().filter(m -> dev.primordia.neoforge.voyage.people.CityVisits.keeps(m).filter(x::equals).isPresent()).findFirst().ifPresent(m -> keepers.put(x, m));
                    }
                    helper.assertTrue(keepers.size() == 4, "So is who keeps the Exchange, the Yard, the Row and their own place: " + keepers.keySet());
                    var keeper = keepers.get(HqPlace.EXCHANGE);
                    var goods = dev.primordia.neoforge.voyage.headquarters.CapitalBlocks.goods(cap.kind());
                    TownGameTests.chief(helper, p);
                    dev.primordia.neoforge.stage.Stages.completeCurrent(p);
                    dev.primordia.neoforge.civ.Towns.found(p, TownGameTests.hall(helper, p), "Masonry").orElseThrow();
                    p.teleportTo(level, keeper.getX(), keeper.getY(), keeper.getZ() + 1, 0, 0);
                    dev.primordia.neoforge.money.Money.earn(p, 150, dev.primordia.core.money.MoneyRules.DEBUG);
                    int had = dev.primordia.neoforge.money.Money.balance(p);
                    for (int i = 0; i < 2; i++) dev.primordia.neoforge.voyage.HqMarket.forTestsBuy(p, keeper, goods.size() - 1);
                    int bought = p.getInventory().countItem(goods.get(goods.size() - 1));
                    helper.assertTrue(bought == 16 * Math.min(2, had / 100) && had - dev.primordia.neoforge.money.Money.balance(p) == bought / 16 * 100, "It sells the city's own blocks for what they cost: " + bought + " of " + had);
                    p.getInventory().clearContent();
                    besieged(helper, p, level, empire[0], cap, plan[0]);
                    end(server, level, p, helper, round);
                }).thenSucceed();
    }

    /** At war the capital gives up after its towns, by its wall and its guns; bombed on, nobody has it; held on foot, it is the town's. */
    private static void besieged(GameTestHelper helper, ServerPlayer p, PlanetLevel level, String empire, Capital cap, HqPlan plan) {
        MinecraftServer server = level.getServer();
        String planet = level.dimension().location().toString();
        int star = EmpireRealms.realms(server).get(empire).home();
        var land = java.util.Map.copyOf(EmpireRealms.forTestsLand(server));
        var town = dev.primordia.neoforge.civ.Towns.ledBy(p).orElseThrow();
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        dev.primordia.neoforge.faction.Relations.restore(server, dev.primordia.core.faction.Side.town(town.id()), dev.primordia.core.voyage.Empire.side(empire), new dev.primordia.core.faction.Relation(-60, Stance.WAR, 0, 0, 0));
        java.util.function.Function<HqPlan.Spot, Vec3> in = s -> new Vec3(cap.at().getX() + s.x(), cap.at().getY() + s.y(), cap.at().getZ() + s.z());
        List<Vec3> guns = plan.all(HqPlan.Use.GUN).map(in).toList();
        Vec3 hall = in.apply(plan.all(HqPlan.Use.LEADER).findFirst().orElseThrow());
        BlockPos flag = BlockPos.containing(in.apply(plan.all(HqPlan.Use.FLAG).findFirst().orElseThrow()));
        Runnable bombs = () -> { for (int i = 0; i < 60 && !HqFights.flagged(empire); i++) PlanetCities.struck(level, guns.get(i % 4).x, guns.get(i % 4).z, p); };
        try {
            p.teleportTo(level, hall.x, hall.y, hall.z + 1, 0, 0);
            PlanetPeoples.forTestsTick(server); // its people come as one comes near
            var chief = Capitals.forTestsShown(level, city(server, level)).stream().filter(dev.primordia.neoforge.voyage.people.CityVisits::leads).findFirst().orElseThrow();
            helper.assertTrue(dev.primordia.core.look.Dress.unpack(chief.dress(), 0).job() == dev.primordia.core.look.Dress.Job.REGENT, "A capital's leader is dressed as one too");
            HqPlan.Spot stall = java.util.stream.IntStream.range(0, plan.spots().size()).filter(i -> dev.primordia.core.voyage.headquarters.HqFolk.at(plan, i).filter(x -> x.job() == dev.primordia.core.voyage.headquarters.HqFolk.Job.SELLER).isPresent()).mapToObj(i -> plan.spots().get(i)).findFirst().orElseThrow();
            Vec3 shop = in.apply(stall);
            p.teleportTo(level, shop.x, shop.y, shop.z, 0, 0);
            PlanetPeoples.forTestsTick(server);
            var seller = Capitals.forTestsShown(level, city(server, level)).stream().min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(shop))).orElseThrow();
            helper.assertTrue(dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsJob(p, seller) == dev.primordia.core.voyage.headquarters.HqFolk.Job.SELLER
                    && dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.forTestsOffers(p, seller).size() == 6, "And its shops are open");
            p.teleportTo(level, hall.x, hall.y, hall.z + 1, 0, 0);
            PlanetPeoples.forTestsTick(server);
            bombs.run();
            helper.assertTrue(HqFights.forTestsFight(empire) == null, "It gives up last, after the towns");
            int cities = PlanetPeoples.of(server, planet).flatMap(PlanetPeople::cities).orElseThrow().cities().size();
            for (int i = 1; i < cities; i++) EmpireCities.forTestsTake(level, i, town.id());
            bombs.run();
            helper.assertTrue(HqFights.flagged(empire, town.id()) && level.getBlockState(flag).is(Blocks.WHITE_BANNER), "Its wall and guns gone, the flag goes up");
            helper.assertTrue(!Capitals.forTestsShown(level, city(server, level)).isEmpty(), "Its people are there");
            HqFights.forTestsSecond(server);
            helper.assertTrue(HqFights.forTestsFight(empire).hall() == 0, "Guards hold the hall");
            Capitals.forTestsShown(level, city(server, level)).stream().filter(HqVisits::guard).forEach(net.minecraft.world.entity.LivingEntity::kill);
            for (int i = 0; i < 10; i++) HqFights.forTestsSecond(server);
            helper.assertTrue(city(server, level).book().owner().isPresent() && EmpireRealms.forTestsLand(server).get(star).equals(EmpireLand.TOWN + town.id()), "Held, city and star are the town's");
            helper.assertTrue(EmpireRealms.Data.get(server).forTestsEnded().contains(star), "Ended for good");
            scene(helper, p, dev.primordia.core.moment.LightRing.Light.FORCE);
            helper.assertTrue(!EmpireRealms.forTestsLand(server).containsValue(empire) && !level.getBlockState(flag).is(Blocks.WHITE_BANNER), "The empire is no more, and the flag is down");
        } finally {
            HqFights.forTestsClear();
            EmpireRealms.Data.get(server).forTestsEnded().clear();
            EmpireRealms.forTestsLand(server).clear();
            EmpireRealms.forTestsLand(server).putAll(land);
        }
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
