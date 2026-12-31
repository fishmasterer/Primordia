package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.SystemEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Asteroids;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.DriveRange;
import java.util.Optional;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Meal;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Skyfall;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.voyage.Autopilot;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.Galleys;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.Globes;
import dev.primordia.neoforge.voyage.space.Warps;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Flying in the Deep (docs/the-deep.md): up from a planet, down to another, warps, and never being lost. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DeepGameTests {
    private DeepGameTests() {}

    /** A town with a pad, its pilot at the helm of a Dart, and everything to put away after. */
    private static final class Crew {
        final GameTestHelper helper;
        final ServerPlayer p;
        final Tribe tribe;
        final Town town;
        final BlockPos pad;
        BlockPos core;
        final List<Runnable> after = new ArrayList<>();

        Crew(GameTestHelper helper) {
            this.helper = helper;
            p = TestPlayers.mock(helper);
            tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            town = Towns.found(p, TownGameTests.hall(helper, p), "Oakmere").orElseThrow();
            dev.primordia.neoforge.voyage.Deeds.forTestsSettle(p, java.util.Collections.nCopies(4, dev.primordia.core.lineage.Path.NONE)); // no stage powers: the numbers here are a plain ship's
            pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
            ServerLevel level = helper.getLevel();
            int x = pad.getX() + 400, z = pad.getZ();
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++) for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) hold(level, cx, cz);
            core = Skyfall.forTestsLand(level, town.id(), level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below());
            Skyfall.forTestsUse(p, core);
            helper.assertTrue(Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            p.getInventory().clearContent();
            TownGameTests.give(p, Hull.DART.cost);
            Voyage.forTestsUsePad(p, level, pad);
            p.startRiding(ship(), true);
        }

        ShipEntity ship() {
            return Voyage.forTestsBody(p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The ship is there"));
        }

        void hold(ServerLevel level, int cx, int cz) {
            boolean had = level.getForcedChunks().contains(ChunkPos.asLong(cx, cz));
            level.setChunkForced(cx, cz, true);
            level.getChunk(cx, cz);
            if (!had) after.add(() -> level.setChunkForced(cx, cz, false));
        }

        /** Keeps a place loaded, as a real player's own view does and a mock one's doesn't. */
        void hold(ServerLevel level, double x, double z) {
            int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
            hold(level, cx, cz);
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) level.getChunk(cx + dx, cz + dz);
        }

        static boolean ready(ServerLevel level, double x, double z) {
            BlockPos at = BlockPos.containing(x, 0, z);
            return level.areEntitiesLoaded(ChunkPos.asLong(at)) && level.isPositionEntityTicking(at);
        }

        /** Moves the ship and all aboard within its level, as flying there would. */
        void fly(double x, double y, double z) {
            ship().teleportTo(x, y, z);
        }

        boolean seated() {
            return Voyage.forTestsBody(p).filter(s -> p.getVehicle() == s).isPresent();
        }

        /** A drive that reaches the neighbours, and this much fuel. */
        void refit(ShipPart drive, int fuel) {
            var v = Voyage.Data.get(p.server);
            var r = v.ship(p.getUUID()).orElseThrow();
            v.putShip(r.withDesign(r.design().with(drive)).withFuel(fuel));
        }

        void cleanUp() {
            p.stopRiding();
            Voyage.forTestsBody(p).ifPresent(s -> {
                List.copyOf(s.getPassengers()).stream().filter(e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
                s.discard();
            });
            Warps.forTestsKey(p, false);
            after.forEach(Runnable::run);
            helper.getLevel().setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
            if (core != null) helper.getLevel().setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
            Voyage.forTestsForget(p.server, town.id(), List.of(p.getUUID()));
            Galaxies.forTestsForget(p.server, List.of(town.id(), p.getUUID()), Star.Role.NEAR.ring);
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    private static <T extends net.neoforged.bus.api.Event> void listen(Crew c, Class<T> type, Consumer<T> to) {
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, type, to);
        c.after.add(() -> NeoForge.EVENT_BUS.unregister(to));
    }

    private static void check(GameTestHelper helper, boolean ok, String what) {
        helper.assertTrue(ok, what);
    }

    /** Runs a step, and puts everything away if it fails. */
    private static Runnable step(Crew c, Runnable r) {
        return () -> {
            try {
                r.run();
            } catch (RuntimeException e) {
                c.cleanUp();
                throw e;
            }
        };
    }

    /**
     * Up out of the home sky into the Deep, across to another planet of the star and down onto its land, with a
     * passenger and cargo, then up and home again. (The End is the planet: the test server has no datapack dimensions.)
     */
    @GameTest(template = "floor", batch = "deep_orbit", timeoutTicks = 60000)
    public static void aShipFliesFromOnePlanetToAnother(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server), end = p.server.getLevel(Level.END);
        Star home = Galaxies.galaxy(p.server).home();
        SystemLayout l = Deep.layout(p.server, home);
        SystemLayout.Body ours = l.body(SystemLayout.HOME).orElseThrow(), other = l.body("primordia:the_end").orElseThrow();
        List<String> heard = new ArrayList<>();
        step(c, () -> {
            listen(c, SystemEvent.Arrived.class, e -> { if (e.getEntity() == p) heard.add("arrived " + e.getStar()); });
            listen(c, SystemEvent.Left.class, e -> { if (e.getEntity() == p) heard.add("left " + e.getStar()); });
            Entity rider = EntityType.CHICKEN.create(helper.getLevel());
            rider.moveTo(c.ship().position());
            helper.getLevel().addFreshEntity(rider);
            check(helper, rider.startRiding(c.ship(), true), "A passenger sits behind");
            c.ship().bay().setItem(0, new ItemStack(Items.DIAMOND, 3));
            double[] up = l.above(ours, SystemLayout.up(0, 0, SystemLayout.HOME_HALF));
            c.hold(deep, up[0], up[2]);
            c.hold(end, 0, 0);
            c.after.add(() -> end.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(BlockPos.ZERO).inflate(64)).forEach(Entity::discard));
            check(helper, Warps.choose(p, "primordia:the_end") && Deep.courseOf(p).orElse("").equals("primordia:the_end"), "A planet of this star is a course, from the ground too");
            check(helper, p.level() == helper.getLevel(), "Which goes nowhere by itself");
            c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5); // clear of the test's own walls, where a passenger would choke while the way loads
        }).run();
        double[] over = l.above(ours, SystemLayout.up(0, 0, SystemLayout.HOME_HALF));
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, over[0], over[2]) && Crew.ready(end, 0, 0), "Waiting for the way to load"))
                .thenExecute(step(c, () -> c.fly(c.pad.getX() + 0.5, DeepRules.LEAVE - 5, c.pad.getZ() + 0.5)))
                .thenExecuteAfter(3, step(c, () -> {
                    check(helper, p.level() == helper.getLevel(), "Still in the sky below the top of it");
                    c.fly(c.pad.getX() + 0.5, DeepRules.LEAVE + 1, c.pad.getZ() + 0.5);
                }))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated() && c.ship().getPassengers().size() == 2, "Waiting for the ship to come out in the Deep"))
                .thenExecute(step(c, () -> {
                    ShipEntity s = c.ship();
                    check(helper, Math.abs(ours.distance(s.getX(), s.getY(), s.getZ()) - ours.air() - 45) < 4, "Beside the home world: " + s.position());
                    check(helper, s.getControllingPassenger() == p && s.bay().getItem(0).is(Items.DIAMOND), "The helm and the cargo came along");
                    check(helper, Deep.systemOf(p).orElseThrow().equals(home) && heard.equals(List.of("arrived " + home.address())), "At the home star: " + heard);
                    check(helper, p.getAttributeValue(Attributes.GRAVITY) == 0, "Nothing pulls out here");
                    check(helper, Deep.around(p).hazards().equals(List.of("no_air")) && !Deep.scorched(p), "No air, and no heat this far out");
                    // Down onto the middle of the other planet: its land's middle is where the ball faces east.
                    double x = other.x() + other.air() - 2;
                    c.hold(deep, x, other.z());
                }))
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, other.x() + other.air() - 2, other.z()), "Waiting for the other planet's side"))
                .thenExecute(step(c, () -> c.fly(other.x() + other.air() - 2, other.y(), other.z())))
                .thenWaitUntil(() -> check(helper, p.level() == end && c.seated() && c.ship().getPassengers().size() == 2, "Waiting for the landing: refused " + Jumps.diveRefusal(p, "primordia:the_end", dev.primordia.neoforge.voyage.Planets.get("primordia:the_end").orElse(null)) + ", " + p.level().dimension().location() + " " + p.position() + " in " + p.getVehicle() + ", ship " + Voyage.forTestsBody(p).map(b -> b + " " + b.getPassengers())))
                .thenExecute(step(c, () -> {
                    ShipEntity s = c.ship();
                    check(helper, s.getY() > DeepRules.ARRIVE - 20 && s.getY() <= DeepRules.ARRIVE + 2 && Math.hypot(s.getX(), s.getZ()) < 12, "High over the middle of its land: " + s.position());
                    check(helper, s.bay().getItem(0).is(Items.DIAMOND), "The cargo came down too");
                    var beacon = Voyage.Data.get(p.server).beacon(p.getUUID(), "minecraft:the_end");
                    check(helper, beacon.isPresent() && end.getBlockState(beacon.get()).is(Voyage.LANDING_BEACON.get()), "A Landing Beacon under it");
                    beacon.ifPresent(b -> c.after.add(() -> end.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState())));
                    check(helper, Voyage.Data.get(p.server).drives(p.getUUID()).contains(dev.primordia.core.voyage.PlanetRules.landedMark("primordia:the_end")), "It counts as a first landing");
                    check(helper, heard.equals(List.of("arrived " + home.address(), "left " + home.address())) && Deep.courseOf(p).isEmpty(), "Out of the Deep, and the course is done: " + heard);
                    c.hold(deep, l.above(other, SystemLayout.up(0, 0, 150))[0], l.above(other, SystemLayout.up(0, 0, 150))[2]);
                    c.fly(0, DeepRules.LEAVE + 1, 0);
                }))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated(), "Waiting to be up again"))
                .thenExecute(step(c, () -> {
                    check(helper, other.distance(p.getX(), p.getY(), p.getZ()) < other.air() + 60, "Beside the planet they left");
                    check(helper, Jumps.jump(p, "home") && p.level() == helper.getLevel(), "Home is one step from anywhere");
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated at home"))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /** A colony's Depot fills and mends a ship that holds still over its planet, once a dawn, for spice, and never with an enemy near. */
    @GameTest(template = "floor", batch = "deep_depot", timeoutTicks = 60000)
    public static void aDepotServesAShipFromOrbit(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        var server = p.server;
        ServerLevel deep = Deep.level(server);
        String id = "primordia:the_end";
        SystemLayout l = Deep.layout(server, Galaxies.galaxy(server).home());
        SystemLayout.Body ours = l.body(SystemLayout.HOME).orElseThrow(), other = l.body(id).orElseThrow();
        double[] over = l.above(ours, SystemLayout.up(0, 0, SystemLayout.HOME_HALF));
        double x = other.x() + other.air() + 30;
        var plot = dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS).get(0);
        java.util.function.Supplier<dev.primordia.core.voyage.Outpost> colony = () -> Voyage.Data.get(server).outposts(c.town.id()).get(id);
        java.util.function.Supplier<dev.primordia.core.voyage.DepotRules.State> state = () -> dev.primordia.neoforge.voyage.Depots.state(server, colony.get());
        step(c, () -> {
            Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(c.town.id(), id, "minecraft:the_end", 0, 100, 0, 1));
            c.after.add(() -> {
                dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, c.town.id());
                dev.primordia.neoforge.voyage.Climates.forTestsForget(server, id);
            });
            dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, id, 0);
            check(helper, !dev.primordia.neoforge.voyage.Depots.forTestsMayPlan(p, colony.get()), "Not on a Barren world");
            dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, id, 1);
            check(helper, dev.primordia.neoforge.voyage.Depots.forTestsMayPlan(p, colony.get()), "A Sheltered one has room for it");
            dev.primordia.neoforge.voyage.Outposts.add(server, colony.get(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.DEPOT, plot, java.util.UUID.randomUUID(), true));
            check(helper, !dev.primordia.neoforge.voyage.Depots.forTestsMayPlan(p, colony.get()), "One a colony");
            check(helper, state.get() == dev.primordia.core.voyage.DepotRules.State.OPEN, "It opens at once: " + state.get());
            dev.primordia.neoforge.voyage.Empires.forTestsStored(server, colony.get(), 3);
            dev.primordia.neoforge.voyage.Depots.forTestsDawn(server, colony.get());
            check(helper, dev.primordia.neoforge.voyage.Empires.stored(server, c.town.id(), id) == 1 && state.get() == dev.primordia.core.voyage.DepotRules.State.OPEN, "2 spice a dawn");
            dev.primordia.neoforge.voyage.Depots.forTestsDawn(server, colony.get());
            check(helper, dev.primordia.neoforge.voyage.Empires.stored(server, c.town.id(), id) == 1 && state.get() == dev.primordia.core.voyage.DepotRules.State.EMPTY, "Too little closes it and takes nothing");
            dev.primordia.neoforge.voyage.Empires.forTestsStored(server, colony.get(), 8);
            dev.primordia.neoforge.voyage.Depots.forTestsToggle(p, colony.get());
            dev.primordia.neoforge.voyage.Depots.forTestsDawn(server, colony.get());
            check(helper, dev.primordia.neoforge.voyage.Empires.stored(server, c.town.id(), id) == 8 && state.get() == dev.primordia.core.voyage.DepotRules.State.OFF, "Switched off, it burns nothing");
            dev.primordia.neoforge.voyage.Depots.forTestsToggle(p, colony.get());
            dev.primordia.neoforge.voyage.Depots.forTestsDawn(server, colony.get());
            check(helper, state.get() == dev.primordia.core.voyage.DepotRules.State.OPEN, "Fed again, it opens");
            int home = Galaxies.galaxy(server).home().address();
            check(helper, dev.primordia.neoforge.voyage.Depots.atStar(server, home, c.town.id()).isPresent() && dev.primordia.neoforge.voyage.Depots.atStar(server, home, java.util.UUID.randomUUID()).isEmpty(), "Its star has one, for its town alone");
            c.hold(deep, over[0], over[2]);
            c.hold(deep, x, other.z());
            c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5);
        }).run();
        var foe = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, over[0], over[2]) && Crew.ready(deep, x, other.z()), "Waiting for the way to load"))
                .thenExecute(step(c, () -> c.fly(c.pad.getX() + 0.5, DeepRules.LEAVE + 1, c.pad.getZ() + 0.5)))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated(), "Waiting for the ship to come out in the Deep"))
                .thenExecute(step(c, () -> {
                    c.fly(x, other.y(), other.z());
                    var s = c.ship();
                    Runnable low = () -> {
                        var v = Voyage.Data.get(server);
                        v.putShip(v.ship(p.getUUID()).orElseThrow().withFuel(1));
                        s.setHealth(s.getMaxHealth() / 4);
                    };
                    Runnable wait = () -> { for (int i = 0; i < 6; i++) dev.primordia.neoforge.voyage.Depots.forTestsSecond(deep, s); };
                    java.util.function.BooleanSupplier full = () -> s.getHealth() == s.getMaxHealth() && Voyage.Data.get(server).ship(p.getUUID()).orElseThrow().fuel() == s.stats().tank();
                    foe[0] = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(deep, s.blockPosition().offset(0, 0, Math.floorMod(s.getBlockZ(), 16) < 8 ? 8 : -8)); // in the ship's own chunk, which is held: one two chunks off isn't always found
                    c.after.add(foe[0]::discard);
                    low.run();
                    wait.run();
                    check(helper, !full.getAsBoolean(), "Not with a Corsair near");
                    foe[0].discard();
                    dev.primordia.neoforge.voyage.Depots.forTestsShut(server, colony.get());
                    wait.run();
                    check(helper, !full.getAsBoolean() && state.get() == dev.primordia.core.voyage.DepotRules.State.SHUT, "Nor on the day a raid shut it");
                    dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, c.town.id()); // its books go with the colony
                    Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(c.town.id(), id, "minecraft:the_end", 0, 100, 0, 1)
                            .add(new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.DEPOT, plot, java.util.UUID.randomUUID(), true)));
                    check(helper, state.get() == dev.primordia.core.voyage.DepotRules.State.OPEN, "A new one starts afresh: " + state.get());
                    var board = dev.primordia.neoforge.voyage.CrossingBoard.forTestsDepots(p);
                    check(helper, board.own().equals(java.util.Set.of(Galaxies.galaxy(server).home().address())) && board.lent().isEmpty(), "The Crossing board counts on it: " + board);
                    dev.primordia.neoforge.voyage.Depots.forTestsSecond(deep, s);
                    check(helper, !full.getAsBoolean(), "Not in passing");
                    wait.run();
                    check(helper, full.getAsBoolean(), "Holding still, it is filled and whole");
                    check(helper, dev.primordia.neoforge.voyage.CrossingBoard.forTestsDepots(p).own().isEmpty(), "The board counts on no Depot again today");
                    low.run();
                    wait.run();
                    check(helper, !full.getAsBoolean(), "Once a dawn");
                    dev.primordia.neoforge.voyage.Depots.forTestsNewDay(server, p.getUUID());
                    wait.run();
                    check(helper, full.getAsBoolean(), "And again the next");
                    // The colony gone, the star an empire's: it serves as an ally with the town's Embassy, and only then.
                    dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, c.town.id());
                    dev.primordia.neoforge.voyage.Depots.forTestsNewDay(server, p.getUUID());
                    var embassies = dev.primordia.neoforge.voyage.EmpireRealms.Data.get(server);
                    String ally = dev.primordia.neoforge.voyage.Empires.all().keySet().stream().filter(e -> dev.primordia.neoforge.voyage.Empires.core().filter(core -> core.getKey().equals(e)).isEmpty()).sorted().findFirst().orElseThrow();
                    int at = Galaxies.galaxy(server).home().address();
                    java.util.function.Consumer<dev.primordia.core.faction.Stance> stand = to -> dev.primordia.neoforge.faction.Relations.restore(server, dev.primordia.core.faction.Side.town(c.town.id()),
                            dev.primordia.core.voyage.Empire.side(ally), new dev.primordia.core.faction.Relation(60, to, dev.primordia.neoforge.clock.WorldClock.now(server), 0, 0));
                    java.util.function.BooleanSupplier counted = () -> dev.primordia.neoforge.voyage.CrossingBoard.forTestsDepots(p).lent().contains(at);
                    String had = embassies.forTestsLand().put(at, ally);
                    try {
                        stand.accept(dev.primordia.core.faction.Stance.ALLIED);
                        low.run();
                        wait.run();
                        check(helper, !full.getAsBoolean() && !counted.getAsBoolean(), "An ally does nothing without an Embassy");
                        dev.primordia.neoforge.voyage.EmpireRealms.forTestsEmbassy(server, c.town.id(), ally);
                        stand.accept(dev.primordia.core.faction.Stance.NEUTRAL);
                        wait.run();
                        check(helper, !full.getAsBoolean() && !counted.getAsBoolean(), "Nor an Embassy without the alliance");
                        stand.accept(dev.primordia.core.faction.Stance.ALLIED);
                        check(helper, counted.getAsBoolean(), "With both, the Crossing board counts on it");
                        foe[0] = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(deep, s.blockPosition().offset(0, 0, Math.floorMod(s.getBlockZ(), 16) < 8 ? 8 : -8));
                        c.after.add(foe[0]::discard);
                        wait.run();
                        check(helper, !full.getAsBoolean(), "Not with a Corsair near an ally's planet");
                        foe[0].discard();
                        wait.run();
                        check(helper, full.getAsBoolean() && !counted.getAsBoolean(), "The ally fills and mends it, and that was today's");
                        low.run();
                        wait.run();
                        check(helper, !full.getAsBoolean(), "Once a dawn at an ally's too");
                    } finally {
                        if (had == null) embassies.forTestsLand().remove(at);
                        else embassies.forTestsLand().put(at, had);
                        embassies.forTestsNoEmbassy(c.town.id(), ally);
                    }
                }))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /** Home and the story's planets are looked over from their own worlds for their globes, away from the server's thread. */
    @GameTest(template = "floor", batch = "deep_globes", timeoutTicks = 60000)
    public static void homeAndTheStorysPlanetsShowTheirRealLand(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        java.util.Map<String, java.util.concurrent.CompletableFuture<dev.primordia.core.galaxy.deep.BallMap>> maps = new java.util.LinkedHashMap<>();
        java.util.Map<String, double[][]> real = new java.util.HashMap<>();
        // The tests' server has a flat overworld and none of the story's, so each is made from its own file here.
        for (String id : List.of("home", "hush", "selke", "scald", "brumal", "fallow", "loft", "verdance", "the_end")) {
            net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator gen;
            var settings = access.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS);
            if (id.equals("the_end")) gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(
                    net.minecraft.world.level.biome.TheEndBiomeSource.create(access.lookupOrThrow(net.minecraft.core.registries.Registries.BIOME)),
                    settings.getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.END));
            else if (id.equals("home")) gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(
                    net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                            .getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD)),
                    settings.getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD));
            else try (var in = new java.io.InputStreamReader(java.util.Objects.requireNonNull(DeepGameTests.class.getResourceAsStream("/data/primordia/dimension/" + id + ".json")))) {
                gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) net.minecraft.world.level.chunk.ChunkGenerator.CODEC
                        .parse(access.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), com.google.gson.JsonParser.parseReader(in).getAsJsonObject().get("generator")).getOrThrow();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(), access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 20260701L);
            var shape = gen.generatorSettings().value().noiseSettings();
            var tall = net.minecraft.world.level.LevelHeightAccessor.create(shape.minY(), shape.height());
            double half = id.equals("home") ? SystemLayout.HOME_HALF : id.equals("the_end") ? 150 : SystemLayout.half(1500);
            long from = System.nanoTime();
            maps.put(id, Globes.forTestsLook(gen, random, tall, half));
            maps.get(id).thenRun(() -> com.mojang.logging.LogUtils.getLogger().info("Globes: {} looked over in {} ms", id, (System.nanoTime() - from) / 1_000_000));
            // Selke's and home's seas, at places of the test's own.
            if (id.equals("home") || id.equals("selke")) {
                double[][] at = new double[64][];
                for (int i = 0; i < at.length; i++) {
                    int x = (int) ((i % 8 - 3.5) / 4 * half * 0.8), z = (int) ((i / 8 - 3.5) / 4 * half * 0.7);
                    at[i] = new double[]{x, z, gen.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, tall, random) - gen.getSeaLevel(), half};
                }
                real.put(id, at);
            }
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    // The tests' ticks run as fast as they can, thousands a second, so on a busy machine they'd be used up before the workers are done.
                    boolean done = maps.values().stream().allMatch(java.util.concurrent.CompletableFuture::isDone);
                    if (!done) java.util.concurrent.locks.LockSupport.parkNanos(2_000_000);
                    check(helper, done, "Waiting for the worlds to be looked over");
                })
                .thenExecute(() -> {
                    maps.forEach((id, f) -> com.mojang.logging.LogUtils.getLogger().info("Globes: {} is {}% sea", id, Math.round(f.join().seaShare() * 100)));
                    for (String dry : List.of("hush", "fallow")) check(helper, maps.get(dry).join().seaShare() == 0, dry + " has no sea");
                    check(helper, maps.get("selke").join().seaShare() > 0.5, "Selke is mostly sea");
                    check(helper, !maps.get("the_end").join().wet(SystemLayout.up(0, 0, 150)) && maps.get("the_end").join().seaShare() > 0, "The End's island is in its middle, with open sky past it");
                    int right = 0, all = 0;
                    for (var e : real.entrySet()) for (double[] at : e.getValue()) {
                        if (Math.abs(at[2]) < 6) continue; // a shore
                        all++;
                        if (maps.get(e.getKey()).join().wet(SystemLayout.up(at[0], at[1], at[3])) == at[2] < 0) right++;
                    }
                    check(helper, all > 40 && right > all * 0.8, "Seas are where they are: " + right + " of " + all);
                })
                .thenSucceed();
    }

    /** A planet nobody wrote: it has its own name out in the Deep, and a ship that flies into it lands on it, then flies up again. */
    @GameTest(template = "floor", batch = "deep_ground", timeoutTicks = 60000)
    public static void aShipFliesDownToAnOrdinaryStarsPlanet(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server);
        Star star = Galaxies.forTestsEmptyStar(p);
        var rolled = Landings.prepare(p.server, star.address()).join();
        var recipe = rolled.stream().filter(dev.primordia.core.galaxy.PlanetRecipe::sea).findFirst().orElse(rolled.get(0));
        String id = recipe.id().dimension();
        SystemLayout l = Deep.layout(p.server, star);
        SystemLayout.Body ball = l.body(id).orElseThrow();
        // Over its sea, where it has one: the ship comes down where it was aimed all the same.
        double half = SystemLayout.half(dev.primordia.core.galaxy.PlanetRecipe.EDGE);
        var land = new dev.primordia.core.terrain.Ground(recipe.script());
        int[] spot = {0, 0};
        for (int gx = -600; gx <= 600 && recipe.sea() && spot[0] == 0; gx += 40) for (int gz = -300; gz <= 300; gz += 40)
            if (gx != 0 && land.height(gx, gz) < recipe.seaLevel() - 6) spot = new int[]{gx, gz};
        int[] aimed = spot;
        double[] way = SystemLayout.up(aimed[0], aimed[1], half);
        Vec3 beside = new Vec3(way[0], way[1], way[2]).scale(ball.air() + 30).add(ball.x(), ball.y(), ball.z()), inside = new Vec3(way[0], way[1], way[2]).scale(ball.air() - 2).add(ball.x(), ball.y(), ball.z());
        double[] above = l.above(ball, SystemLayout.up(0, 0, 150));
        step(c, () -> {
            c.after.add(() -> {
                PlanetLife.forTestsForget(p.server, p.getUUID(), id);
                Galaxies.forTestsForget(p.server, List.of(c.town.id(), p.getUUID()), star.address());
                RuntimePlanets.drop(p.server, recipe.id());
            });
            c.hold(deep, beside.x, beside.z);
            c.hold(deep, inside.x, inside.z);
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, beside.x, beside.z) && Crew.ready(deep, inside.x, inside.z), "Waiting for the way to load"))
                .thenExecute(step(c, () -> check(helper, Jumps.carry(p, c.ship(), deep, beside, 0, 0, 0).isPresent(), "To the planet's side")))
                .thenWaitUntil(() -> check(helper, c.seated() && Deep.systemOf(p).filter(star::equals).isPresent(), "Waiting to be seated there"))
                .thenWaitUntil(() -> check(helper, Deep.write(l, star, Galaxies.galaxy(p.server), p.server).getList("Bodies", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                        .map(t -> (net.minecraft.nbt.CompoundTag) t).filter(t -> t.getString("Id").equals(id))
                        .allMatch(t -> dev.primordia.core.galaxy.deep.BallMap.unpack(t.getByteArray("Ground")).isPresent()), "Waiting for its ground, for its globe"))
                .thenExecute(step(c, () -> {
                    var told = Deep.write(l, star, Galaxies.galaxy(p.server), p.server).getList("Bodies", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                            .map(t -> (net.minecraft.nbt.CompoundTag) t).filter(t -> t.getString("Id").equals(id)).findFirst().orElseThrow();
                    check(helper, told.getString("Name").equals(recipe.name()) && told.getInt("Air") == recipe.skyColor(), "Named and coloured as the map shows it: " + told);
                    check(helper, RuntimePlanets.recipe(p.server, id).isEmpty(), "And not kept for that");
                    c.fly(inside.x, inside.y, inside.z);
                }))
                .thenWaitUntil(() -> check(helper, p.level().dimension().location().toString().equals(id), "Waiting for the landing"))
                .thenExecute(step(c, () -> {
                    check(helper, Math.hypot(p.getX() - aimed[0], p.getZ() - aimed[1]) < 24, "Over the spot it was aimed at, " + aimed[0] + " " + aimed[1] + ": " + p.position());
                    c.hold(p.serverLevel(), p.getX(), p.getZ());
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated over its land"))
                .thenExecute(step(c, () -> {
                    check(helper, RuntimePlanets.recipe(p.server, id).filter(recipe::equals).isPresent(), "The planet they saw is the one that is kept");
                    var beacon = Voyage.Data.get(p.server).beacon(p.getUUID(), id);
                    check(helper, beacon.isPresent() && p.level().getBlockState(beacon.get()).is(Voyage.LANDING_BEACON.get()), "A Landing Beacon on it");
                    check(helper, Voyage.Data.get(p.server).drives(p.getUUID()).stream().noneMatch(d -> d.contains(id)), "It pays nothing and tunes no drive");
                    check(helper, Galaxies.forTestsAt(p).equals(star), "Still at its star");
                    c.hold(deep, above[0], above[2]);
                }))
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, above[0], above[2]), "Waiting for the way up"))
                .thenExecute(step(c, () -> c.fly(0, DeepRules.LEAVE + 1, 0)))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated(), "Waiting to be up again"))
                .thenExecute(step(c, () -> {
                    check(helper, ball.distance(p.getX(), p.getY(), p.getZ()) < ball.air() + 60, "Beside the planet they left");
                    check(helper, Jumps.jump(p, "home") && p.level() == helper.getLevel(), "And home");
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated at home"))
                .thenExecute(c::cleanUp)
                .thenWaitUntil(() -> check(helper, !RuntimePlanets.isOpen(recipe.id()) && !RuntimePlanets.isFiling(recipe.id()), "Waiting for the planet to go"))
                .thenSucceed();
    }

    /** A pilot who goes inside between the stars leaves the ship hanging where it is, whole, and comes back to its helm. */
    /** Sky built a ship and couldn't steer it, then flew one the server gave no pilot, and saw nothing at y 200. */
    @GameTest(template = "floor", batch = "deep_helm", timeoutTicks = 2000)
    public static void aNewPilotHasTheHelmAndIsToldTheWayUp(GameTestHelper helper) {
        List<dev.primordia.neoforge.network.SyncFormPayload> told = new ArrayList<>();
        var before = dev.primordia.neoforge.form.Forms.forTestsSent;
        dev.primordia.neoforge.form.Forms.forTestsSent = told::add;
        Crew c;
        try {
            c = new Crew(helper);
        } finally {
            dev.primordia.neoforge.form.Forms.forTestsSent = before;
        }
        ServerPlayer p = c.p;
        ServerPlayer friend = TestPlayers.mock(helper);
        step(c, () -> {
            check(helper, told.stream().anyMatch(m -> m.entityId() == p.getId() && m.stage().equals(dev.primordia.core.stage.Stage.VOYAGE)),
                    "The pilot's own game hears that Voyage began: " + told.stream().map(m -> m.stage()).toList());
            check(helper, c.ship().getControllingPassenger() == p && c.ship().toldAble(p), "The pilot steers, on the server and in their own game");
            check(helper, dev.primordia.neoforge.progress.LoopGoals.stage(p).map(g -> g.text().startsWith("Goal 1 of 5")).orElse(false), "No goal of the Tribe's is left on the screen: " + dev.primordia.neoforge.progress.LoopGoals.stage(p));
            check(helper, !Voyage.mayPilot(friend) && !c.ship().able(friend) && !c.ship().toldAble(friend), "Someone who hasn't finished Civilization may not");
            helper.getLevel().setBlockAndUpdate(c.pad, Blocks.AIR.defaultBlockState());
            check(helper, Voyage.Data.get(p.server).pad(c.town.id()).isEmpty(), "The pad is gone");
            c.fly(c.pad.getX() + 0.5, 150, c.pad.getZ() + 0.5);
        }).run();
        helper.startSequence()
                .thenExecuteAfter(25, step(c, () -> {
                    check(helper, Jumps.piloting(p).isPresent() && c.ship().toldAble(p), "Without a pad the pilot still has the helm");
                    check(helper, !Jumps.forTestsShown(p), "Nothing to say this low");
                    c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5);
                }))
                .thenExecuteAfter(25, step(c, () -> check(helper, Jumps.forTestsShown(p), "Above the clouds the pilot is told to keep climbing")))
                .thenExecute(c::cleanUp)
                .thenSucceed();
    }

    /**
     * The autopilot (docs/autopilot.md): out of the home sky and on to another planet while its pilot is inside, with nobody to
     * keep the way loaded; there it lets go. A hit ends it, and so does the pilot.
     */
    @GameTest(template = "floor", batch = "deep_autopilot", timeoutTicks = 60000)
    public static void aShipFliesItselfWhileItsPilotIsInside(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerPlayer friend = TestPlayers.mock(helper);
        ServerLevel deep = Deep.level(p.server);
        SystemLayout l = Deep.layout(p.server, Galaxies.galaxy(p.server).home());
        SystemLayout.Body other = l.body("primordia:the_end").orElseThrow();
        double far = Math.hypot(other.x() - l.sun().x(), other.z() - l.sun().z()), ox = (other.x() - l.sun().x()) / far, oz = (other.z() - l.sun().z()) / far;
        double off = other.air() + 260, x = other.x() + ox * off, z = other.z() + oz * off; // on the side away from the sun
        Vec3[] was = {null};
        step(c, () -> {
            check(helper, !Autopilot.press(p, true) && !c.ship().auto(), "Not on the ground");
            c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5);
        }).run();
        helper.startSequence()
                .thenExecuteAfter(5, step(c, () -> {
                    check(helper, !Autopilot.press(p, true), "Over land it needs a course");
                    check(helper, Warps.choose(p, "primordia:the_end") && !Autopilot.press(friend, true), "Nobody turns it on who isn't aboard");
                    check(helper, Autopilot.press(p, true) && c.ship().auto(), "On, with a course");
                }))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated(), "Waiting to have climbed out of the sky"))
                .thenExecute(step(c, () -> {
                    check(helper, c.ship().auto() && Autopilot.on(c.ship()), "It is still on up there");
                    check(helper, Interiors.enter(p, c.ship()) && p.level() != deep, "The pilot goes inside");
                    was[0] = c.ship().position();
                }))
                .thenWaitUntil(() -> check(helper, c.ship().position().distanceTo(was[0]) > 200, "Waiting for it to fly with nobody at the helm: " + was[0] + " to " + c.ship().position()))
                .thenExecute(step(c, () -> {
                    check(helper, c.ship().auto(), "By itself, still");
                    c.hold(deep, x, z);
                }))
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, x, z), "Waiting for the other planet's side"))
                .thenExecute(step(c, () -> {
                    c.fly(x, other.y(), z); // the long way there is the core tests' (DeepTests)
                }))
                .thenWaitUntil(() -> check(helper, !c.ship().auto(), "Waiting for it to get there: " + c.ship().position()))
                .thenExecute(step(c, () -> {
                    ShipEntity s = c.ship();
                    double to = other.distance(s.getX(), s.getY(), s.getZ()) - other.air();
                    check(helper, s.level() == deep && to > 0 && to < 60, "It stops outside the planet's air: " + to);
                    check(helper, Interiors.is(p.level()), "Its pilot is still inside");
                    check(helper, !Autopilot.press(p, true) && !s.auto(), "There already");
                    was[0] = s.position();
                }))
                .thenExecuteAfter(60, step(c, () -> {
                    check(helper, c.ship().position().distanceTo(was[0]) < 12, "And it waits there: " + c.ship().position().distanceTo(was[0]));
                    c.fly(x, other.y(), z);
                    check(helper, Autopilot.press(p, true) && c.ship().auto(), "On again, from inside");
                    check(helper, Autopilot.press(p, false) && !c.ship().auto(), "And off");
                    check(helper, Autopilot.press(p, true), "And on");
                }))
                .thenExecuteAfter(20, step(c, () -> c.ship().hurt(p.damageSources().generic(), 1)))
                .thenExecuteAfter(3, step(c, () -> {
                    check(helper, !c.ship().auto(), "A hit ends it");
                    check(helper, !Autopilot.press(p, true), "And it doesn't start again so soon");
                    Interiors.forTestsUse(p, dev.primordia.core.voyage.ship.Rooms.Piece.HELM);
                }))
                .thenWaitUntil(() -> check(helper, c.seated() && p.level() == deep, "Waiting to be at the helm again"))
                .thenExecute(step(c, () -> check(helper, Jumps.jump(p, "home"), "And home")))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated at home"))
                .thenExecute(c::cleanUp)
                .thenSucceed();
    }

    @GameTest(template = "floor", batch = "deep_inside", timeoutTicks = 60000)
    public static void aShipHangsStillWhileItsPilotIsInside(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server);
        Star star = Galaxies.forTestsEmptyStar(p);
        double[] at = Deep.layout(p.server, star).above(Deep.layout(p.server, star).bodies().get(0), SystemLayout.up(0, 0, 150));
        ShipEntity[] ship = {null};
        Vec3[] left = {null};
        step(c, () -> {
            c.after.add(() -> Galaxies.forTestsForget(p.server, List.of(c.town.id(), p.getUUID()), star.address()));
            c.hold(deep, at[0], at[2]);
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, at[0], at[2]), "Waiting for the place to load"))
                .thenExecute(step(c, () -> check(helper, Jumps.carry(p, c.ship(), deep, new Vec3(at[0], at[1], at[2]), 0, 0, 0).isPresent(), "Out there")))
                .thenWaitUntil(() -> check(helper, c.seated() && p.level() == deep, "Waiting to be seated there"))
                .thenExecute(step(c, () -> {
                    ship[0] = c.ship();
                    check(helper, Interiors.enter(p, ship[0]) && p.level() != deep, "The pilot goes inside");
                    left[0] = ship[0].position();
                }))
                .thenIdle(100)
                .thenExecute(step(c, () -> {
                    check(helper, ship[0].isAlive() && ship[0].getHealth() == ship[0].getMaxHealth() && ship[0].position().distanceTo(left[0]) < 8, "It hangs there: " + left[0] + " " + ship[0].position() + " " + ship[0].getRemovalReason());
                    check(helper, Interiors.leave(p, false) && p.level() == deep && !p.isPassenger() && p.distanceTo(ship[0]) < 12, "The door leads out beside it: " + p.position());
                    check(helper, Interiors.enter(p, ship[0]), "And in again");
                    Interiors.forTestsUse(p, dev.primordia.core.voyage.ship.Rooms.Piece.HELM);
                }))
                .thenWaitUntil(() -> check(helper, c.seated() && p.level() == deep, "Waiting to be at the helm again"))
                .thenExecute(step(c, () -> check(helper, Jumps.jump(p, "home"), "And home")))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated at home"))
                .thenExecute(c::cleanUp)
                .thenSucceed();
    }

    /**
     * A warp asks for the hop's drive and energy (or hull to pay what the tank can't), spools by the drive's power, and stops
     * if the pilot gets up while it spools; a black hole asks for its key.
     */
    @GameTest(template = "floor", batch = "deep_warp", timeoutTicks = 60000)
    public static void aShipWarpsToAnotherStarAndThroughABlackHole(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server);
        var galaxy = Galaxies.galaxy(p.server);
        Star home = galaxy.home(), near = galaxy.role(Star.Role.NEAR);
        Star hole = galaxy.stars().stream().filter(s -> s.kind() == Star.Kind.BLACK_HOLE).findFirst().orElseThrow(), pair = galaxy.star(hole.link()).orElseThrow();
        double[] out = Deep.layout(p.server, near).arrival(home.x() - near.x(), home.y() - near.y());
        SystemLayout.Body rim = Deep.layout(p.server, hole).sun(), far = Deep.layout(p.server, pair).sun();
        double[] beyond = {far.x() - far.air() - 45, far.z()};
        List<String> deeds = new ArrayList<>();
        step(c, () -> {
            listen(c, DeedEvent.class, e -> { if (e.getEntity() == p && e.getDeed().equals(DeedEvent.BLACK_HOLE)) deeds.add(e.getSubject()); });
            c.after.add(() -> Galaxies.forTestsForget(p.server, List.of(), pair.address()));
            c.hold(deep, out[0], out[2]);
            c.hold(deep, rim.x() + rim.air() + 30, rim.z());
            c.hold(deep, beyond[0], beyond[1]);
            check(helper, !Warps.choose(p, "#" + near.address()), "Not from the ground");
            c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5);
            check(helper, !Warps.choose(p, "#" + near.address()), "Not with a drive that never leaves its star");
            c.refit(ShipPart.DEEP_DRIVE, 0);
            c.ship().setHealth(c.ship().getMaxHealth() * 0.15f);
            check(helper, !Warps.choose(p, "#" + near.address()) && !Warps.choose(p, "#9999"), "Not with an empty tank and a hull too weak to pay, nor to nowhere");
            c.ship().setHealth(c.ship().getMaxHealth());
            c.refit(ShipPart.DEEP_DRIVE, 3);
            check(helper, Warps.choose(p, "#" + near.address()) && !Warps.choose(p, "#" + near.address()), "The warp begins, once");
            int spool = dev.primordia.core.voyage.ship.StarTravel.spoolTicks(1, 0);
            check(helper, Warps.forTestsWait(p) == spool, "Eight seconds with the drive at full power: " + Warps.forTestsWait(p));
            c.ship().hurt(p.damageSources().generic(), 1);
            check(helper, Warps.forTestsWait(p) == spool, "A hit before any charge sets nothing back: " + Warps.forTestsWait(p));
            check(helper, p.level() == helper.getLevel() && Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().fuel() == 3, "Nothing has been spent yet");
            p.stopRiding();
            Warps.forTestsHurry(p);
            check(helper, p.level() == helper.getLevel() && Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().fuel() == 3, "Getting up stops it, for nothing");
            p.startRiding(c.ship(), true);
            c.ship().kill();
            check(helper, Warps.choose(p, "#" + near.address()) && Warps.forTestsWait(p) == spool * 2, "Crippled it takes twice as long, and still gets there: " + Warps.forTestsWait(p));
            p.stopRiding();
            Warps.forTestsHurry(p);
            c.ship().setHealth(c.ship().getMaxHealth());
            c.ship().fit();
            p.startRiding(c.ship(), true);
            int drive = dev.primordia.core.voyage.ship.PowerSystem.DRIVE.ordinal();
            check(helper, ShipTools.shiftPower(p, drive, true) && ShipTools.shiftPower(p, drive, true) && !ShipTools.shiftPower(p, drive, true), "Two pips past full, and no more");
            // Their town ended its last stage in a union, so an ally's ship comes along.
            var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server);
            var ally = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(p.server, c.town).stream().filter(id -> !dev.primordia.neoforge.civ.rival.FreeCities.is(p.server, id)).findFirst().orElseThrow();
            cities.put(cities.standing(ally, c.town.id(), 0).withTreaty(true));
            dev.primordia.neoforge.civ.Spire.forTestsEnded(p.server, c.town.id(), dev.primordia.core.civ.Ending.UNION);
            c.after.add(() -> dev.primordia.neoforge.civ.Spire.Data.get(p.server).forget(c.town.id()));
            check(helper, Warps.choose(p, "#" + near.address()) && Warps.forTestsWait(p) == dev.primordia.core.voyage.ship.StarTravel.spoolTicks(1, 2), "And again, in five seconds: " + Warps.forTestsWait(p));
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, out[0], out[2]) && Crew.ready(deep, rim.x() + rim.air() + 30, rim.z()) && Crew.ready(deep, beyond[0], beyond[1]), "Waiting for the way to load"))
                .thenWaitUntil(() -> check(helper, p.level() == deep && c.seated(), "Waiting for the warp"))
                .thenExecute(step(c, () -> {
                    check(helper, Math.hypot(p.getX() - out[0], p.getZ() - out[2]) < 8 && Deep.systemOf(p).orElseThrow().equals(near), "Out at the edge of the neighbour's system");
                    var power = c.ship().power();
                    check(helper, power.drive() == c.ship().powerWanted().drive() + 2, "Its power is shared as it was: " + power);
                    check(helper, dev.primordia.neoforge.civ.Spire.Data.get(p.server).gifts(c.town.id()).flown(p.getUUID()) == 1
                            && deep.getEntitiesOfClass(dev.primordia.neoforge.voyage.EmpireShips.AllyShip.class, p.getBoundingBox().inflate(48)).size() == 1, "An ally's ship came along");
                    check(helper, Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().fuel() == 1, "It cost what a hop does");
                    check(helper, Galaxies.known(p).get(near.address()) == dev.primordia.core.galaxy.Charting.State.CHARTED, "And the star is charted");
                    // On to a black hole, the way a test can: carried to its rim.
                    check(helper, Jumps.carry(p, c.ship(), deep, new Vec3(rim.x() + rim.air() + 30, 0, rim.z()), 0, 0, 0).isPresent(), "To the black hole");
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated there"))
                .thenExecute(step(c, () -> c.fly(rim.x() + rim.air() - 3, 0, rim.z())))
                .thenExecuteAfter(5, step(c, () -> {
                    check(helper, Deep.systemOf(p).orElseThrow().equals(hole) && deeds.isEmpty(), "Without the key it lets nobody through");
                    Warps.forTestsKey(p, true);
                }))
                .thenWaitUntil(() -> check(helper, Deep.systemOf(p).filter(pair::equals).isPresent() && c.seated(), "Waiting to be thrown to its pair"))
                .thenExecute(step(c, () -> {
                    check(helper, deeds.equals(List.of(Integer.toString(pair.address()))), "Once, and heard of: " + deeds);
                    check(helper, far.distance(p.getX(), p.getY(), p.getZ()) > far.air(), "Clear of the other hole, so it doesn't throw them back");
                    check(helper, Warps.choose(p, "home"), "Home from there, whatever the range and the fuel");
                    Warps.forTestsHurry(p);
                    check(helper, Deep.systemOf(p).orElseThrow().equals(home), "At the home star");
                }))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /**
     * Star travel's own rules: a hop the tank can't pay comes off the hull, a hit halfway through the spool sets it back by
     * half, the reactor refills the tank after a quiet spell, and a star past reach is a route of hops.
     */
    @GameTest(template = "floor", batch = "deep_travel", timeoutTicks = 60000)
    public static void starTravelSpoolsPaysAndPlots(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server);
        var galaxy = Galaxies.galaxy(p.server);
        Star home = galaxy.home(), near = galaxy.role(Star.Role.NEAR);
        double[] out = Deep.layout(p.server, near).arrival(home.x() - near.x(), home.y() - near.y());
        int spool = dev.primordia.core.voyage.ship.StarTravel.spoolTicks(1, 0);
        float[] hull = new float[1];
        int[] tank = new int[1];
        step(c, () -> {
            c.hold(deep, out[0], out[2]);
            c.fly(c.pad.getX() + 0.5, 215, c.pad.getZ() + 0.5);
            c.refit(ShipPart.DEEP_DRIVE, 0);
            hull[0] = c.ship().getMaxHealth();
            check(helper, Warps.choose(p, "#" + near.address()), "An empty tank still warps while the hull can pay");
        }).run();
        helper.startSequence()
                .thenExecuteAfter(spool / 2, step(c, () -> {
                    int before = Warps.forTestsWait(p);
                    c.ship().hurt(p.damageSources().generic(), 1);
                    hull[0] = c.ship().getHealth();
                    int after = Warps.forTestsWait(p);
                    check(helper, Math.abs(after - (spool - (spool - before) / 2)) <= 1, "A hit halfway loses half the charge: " + before + " to " + after);
                    Warps.forTestsHurry(p);
                }))
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, out[0], out[2]) && p.level() == deep && c.seated(), "Waiting for the warp"))
                .thenExecute(step(c, () -> {
                    int cost = DriveRange.cost(home.distance(near));
                    float want = hull[0] - (float) (cost * dev.primordia.core.voyage.ship.StarTravel.HULL_A_UNIT * c.ship().getMaxHealth());
                    check(helper, Math.abs(c.ship().getHealth() - want) < 0.01, "The hull paid " + cost + " units: " + c.ship().getHealth() + ", not " + want);
                    tank[0] = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().hundredths();
                    check(helper, tank[0] < 10, "And the tank is still all but empty: " + tank[0]);
                    c.ship().forTestsQuiet();
                }))
                .thenExecuteAfter(45, step(c, () -> {
                    int now = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().hundredths();
                    check(helper, now >= tank[0] + dev.primordia.core.voyage.ship.StarTravel.recharge(c.ship().stats().powerMade(), false), "After a quiet spell the reactor fills the tank: " + tank[0] + " to " + now);
                    // A star past reach, through stars the team knows.
                    Star from = Warps.here(p);
                    double reach = Jumps.reach(p);
                    Optional<Star> far = galaxy.stars().stream().filter(s -> Galaxies.known(p).getOrDefault(s.address(), dev.primordia.core.galaxy.Charting.State.UNKNOWN)
                            != dev.primordia.core.galaxy.Charting.State.UNKNOWN && s.distance(from) > reach && Warps.plot(p, from, s).filter(r -> r.hops() > 1).isPresent()).findFirst();
                    check(helper, far.isPresent(), "There is a star past reach with a route");
                    c.refit(ShipPart.DEEP_DRIVE, 3);
                    check(helper, Warps.choose(p, "#" + far.get().address()) && !Warps.forTestsRoute(p).isEmpty() || Warps.plot(p, from, far.get()).orElseThrow().hops() == 1,
                            "Picking it plots the route and starts the first hop");
                    check(helper, Warps.forTestsWait(p) > 0, "The first hop spools");
                    p.stopRiding();
                    Warps.forTestsHurry(p);
                    check(helper, Warps.forTestsRoute(p).isEmpty(), "Getting up ends the route, for nothing");
                    // The heart of the galaxy: shut to this drive, by the server's own rules, and open to a Rift drive.
                    Star centre = galaxy.role(Star.Role.CENTRE);
                    Star beside = galaxy.stars().stream().filter(s -> s.address() != centre.address()).min(java.util.Comparator.comparingDouble(centre::distance)).orElseThrow();
                    var core = galaxy.coreSpace();
                    check(helper, core.reach(beside, centre, reach, Jumps.drive(p)) < 0 && core.reach(beside, centre, reach, 4) > 0, "The Kiln's star needs a level 4 drive");
                    var kiln = dev.primordia.neoforge.voyage.Planets.get("primordia:kiln").orElseThrow();
                    check(helper, Jumps.tripRefusal(p, "primordia:kiln", kiln, 99).equals(Optional.of(dev.primordia.core.voyage.PlanetRules.JumpRefusal.KILN_SHUT)), "The Kiln is shut to a Deep drive");
                    c.refit(ShipPart.RIFT_DRIVE, 4);
                    check(helper, Jumps.tripRefusal(p, "primordia:kiln", kiln, 99).isEmpty(), "And open to a Rift drive");
                }))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /** A friend with the right flies the owner's ship, the owner aboard: down onto a planet, up again, and by a warp to another star. */
    @GameTest(template = "floor", batch = "deep_friend", timeoutTicks = 60000)
    public static void aFriendLandsAndWarpsTheOwnersShip(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer owner = c.p, p = TestPlayers.mock(helper);
        ServerLevel deep = Deep.level(p.server), end = p.server.getLevel(Level.END);
        var galaxy = Galaxies.galaxy(p.server);
        Star home = galaxy.home(), near = galaxy.role(Star.Role.NEAR);
        SystemLayout l = Deep.layout(p.server, home);
        SystemLayout.Body other = l.body("primordia:the_end").orElseThrow();
        double beside = other.x() + other.air() + 30, inside = other.x() + other.air() - 2;
        double[] above = l.above(other, SystemLayout.up(0, 0, 150)), out = Deep.layout(p.server, near).arrival(home.x() - near.x(), home.y() - near.y());
        var d = Voyage.Data.get(p.server);
        java.util.function.BooleanSupplier flying = () -> p.getVehicle() instanceof ShipEntity s && s == c.ship() && s.getControllingPassenger() == p && owner.getVehicle() == s;
        step(c, () -> {
            c.after.add(() -> {
                p.stopRiding();
                Teams.leave(p);
                Voyage.forTestsForget(p.server, null, List.of(p.getUUID()));
                Galaxies.forTestsForget(p.server, List.of(p.getUUID()), near.address());
            });
            Teams.offer(owner, p);
            Teams.offer(p, owner);
            Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
            NestBlock.hatch(p);
            p.teleportTo(owner.getX(), owner.getY(), owner.getZ());
            Hangars.setCrew(owner, CrewRights.MINE.withFly(CrewRights.Access.TEAM));
            c.refit(ShipPart.DEEP_DRIVE, 3);
            owner.stopRiding();
            check(helper, p.startRiding(c.ship(), true) && owner.startRiding(c.ship(), true) && flying.getAsBoolean(), "The friend at the helm, the owner behind");
            for (double[] at : new double[][]{{beside, other.z()}, {inside, other.z()}, {above[0], above[2]}, {out[0], out[2]}}) c.hold(deep, at[0], at[1]);
            c.hold(end, 0, 0);
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, Crew.ready(deep, beside, other.z()) && Crew.ready(deep, inside, other.z()) && Crew.ready(deep, above[0], above[2])
                        && Crew.ready(deep, out[0], out[2]) && Crew.ready(end, 0, 0), "Waiting for the way to load"))
                .thenExecute(step(c, () -> check(helper, Jumps.carry(p, c.ship(), deep, new Vec3(beside, other.y(), other.z()), 0, 0, 0).isPresent(), "To the planet's side")))
                .thenWaitUntil(() -> check(helper, p.level() == deep && flying.getAsBoolean(), "Waiting to be seated there"))
                .thenExecute(step(c, () -> c.fly(inside, other.y(), other.z())))
                .thenWaitUntil(() -> check(helper, p.level() == end && flying.getAsBoolean(), "Waiting for the landing"))
                .thenExecute(step(c, () -> {
                    d.beacon(owner.getUUID(), "minecraft:the_end").ifPresent(b -> c.after.add(() -> end.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState())));
                    d.beacon(p.getUUID(), "minecraft:the_end").ifPresent(b -> c.after.add(() -> end.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState())));
                    c.fly(0, DeepRules.LEAVE + 1, 0);
                }))
                .thenWaitUntil(() -> check(helper, p.level() == deep && flying.getAsBoolean(), "Waiting to be up again"))
                .thenExecute(step(c, () -> {
                    check(helper, Warps.choose(p, "#" + near.address()), "On the owner's drive and energy");
                    Warps.forTestsHurry(p);
                }))
                .thenWaitUntil(() -> check(helper, Deep.systemOf(p).filter(near::equals).isPresent() && flying.getAsBoolean(), "Waiting for the warp"))
                .thenExecute(step(c, () -> {
                    check(helper, d.ship(owner.getUUID()).orElseThrow().fuel() == 1 && d.ship(p.getUUID()).isEmpty(), "Paid by the owner's ship, and the friend still has none");
                    check(helper, Galaxies.known(p).get(near.address()) == dev.primordia.core.galaxy.Charting.State.CHARTED
                            && Galaxies.known(owner).get(near.address()) == dev.primordia.core.galaxy.Charting.State.CHARTED, "Charted for both");
                    check(helper, Jumps.jump(p, "home") && p.level() == helper.getLevel(), "And home, to the owner's pad");
                }))
                .thenWaitUntil(() -> check(helper, flying.getAsBoolean(), "Waiting to be seated at home"))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /** Whoever drifts out of the Deep or is left with no ship comes back: to their ship while there is one, and home when there isn't. */
    @GameTest(template = "floor", batch = "deep_lost", timeoutTicks = 60000)
    public static void nobodyIsLostInTheDeep(GameTestHelper helper) {
        Crew c = new Crew(helper);
        ServerPlayer p = c.p;
        ServerLevel deep = Deep.level(p.server);
        SystemLayout l = Deep.layout(p.server, Galaxies.galaxy(p.server).home());
        double[] at = l.above(l.body(SystemLayout.HOME).orElseThrow(), new double[]{0, 0, 1});
        step(c, () -> {
            c.hold(deep, at[0], at[2]);
            check(helper, Jumps.carry(p, c.ship(), deep, new Vec3(at[0], at[1], at[2]), 0, 0, 0).isPresent(), "Out in the Deep");
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated"))
                .thenExecuteAfter(2, step(c, () -> {
                    // A mock player counts as creative, so the meter itself is left to VoyageTests.
                    check(helper, Planets.sheltered(p), "The ship keeps its air");
                    p.stopRiding();
                    p.teleportTo(at[0] + 40, at[1], at[2]);
                    check(helper, !Planets.sheltered(p) && Planets.cover(p, Deep.around(p)) < 1, "Outside, away from the ship, there is no air");
                    // The Galley's tea: half as fast out here, and over once back aboard.
                    Galleys.forTestsEat(p, Meal.TEA);
                    Galleys.forTestsSecond(p);
                    check(helper, Galleys.eaten(p).equals(java.util.List.of(Meal.TEA)) && Galleys.pace(p, Deep.around(p)) == Meal.PACE, "Honey Tea helps against no air: " + Galleys.pace(p, Deep.around(p)));
                    Deep.forTestsSeconds(p, 70);
                    check(helper, p.getVehicle() == null && p.distanceTo(c.ship()) > 30, "With the ship in reach nobody fetches them");
                    p.teleportTo(at[0], 430, at[2]);
                    Deep.forTestsSeconds(p, 1);
                    check(helper, p.distanceTo(c.ship()) < 6, "Out of the top, and back at the ship");
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated again"))
                .thenExecuteAfter(2, step(c, () -> {
                    Galleys.forTestsSecond(p);
                    check(helper, Galleys.eaten(p).isEmpty(), "Back aboard the meal is over");
                    // A pilot whose game doesn't hold them back can't fly to the next star.
                    c.fly(at[0] + SystemLayout.CELL, at[1], at[2]);
                }))
                .thenExecuteAfter(1, step(c, () -> {
                    check(helper, Math.abs(c.ship().getX() - at[0]) < 100 && c.seated(), "Put back at the star they were at: " + c.ship().position());
                    c.ship().bay().setItem(0, new ItemStack(Items.DIAMOND, 3));
                    p.stopRiding();
                    Planets.sendHome(p);
                    // As when its chunk was put away: the pad asks the Deep, not the loaded ships.
                    check(helper, Deep.fetch(p, helper.getLevel(), c.pad), "The Deep remembers where the ship is");
                }))
                .thenWaitUntil(() -> check(helper, c.ship().level() == helper.getLevel(), "Waiting for the ship at the pad"))
                .thenExecute(step(c, () -> {
                    check(helper, c.ship().bay().getItem(0).is(Items.DIAMOND), "With its cargo");
                    check(helper, !Deep.fetch(p, helper.getLevel(), c.pad), "And it isn't in the Deep any more");
                    check(helper, Jumps.carry(p, c.ship(), deep, new Vec3(at[0], at[1], at[2]), 0, 0, 0).isPresent(), "Out again");
                    p.teleportTo(deep, at[0], at[1], at[2], 0, 0);
                    Jumps.seatSoon(p, c.ship().getUUID(), deep, 0);
                }))
                .thenWaitUntil(() -> check(helper, c.seated(), "Waiting to be seated once more"))
                .thenExecuteAfter(2, step(c, () -> {
                    c.ship().bay().setItem(0, new ItemStack(Items.DIAMOND, 3));
                    c.ship().kill();
                    check(helper, c.ship().isAlive() && c.ship().crippled() && c.seated() && c.ship().bay().getItem(0).getCount() == 3, "Beaten in the Deep, the ship is crippled and keeps everyone and everything");
                    // Its body is lost all the same.
                    p.stopRiding();
                    c.ship().bay().clearContent();
                    c.ship().discard();
                    p.teleportTo(at[0], at[1], at[2]);
                    Deep.forTestsSeconds(p, 30);
                    check(helper, p.level() == deep, "A while to look for a way back");
                    Deep.forTestsSeconds(p, 31);
                }))
                .thenWaitUntil(() -> check(helper, p.level() == helper.getLevel(), "Waiting to be home"))
                .thenExecute(step(c, () -> check(helper, p.blockPosition().closerThan(c.pad, 5), "By the pad: " + p.blockPosition())))
                .thenExecute(c::cleanUp).thenSucceed();
    }

    /** Ships of two teams at one star are shown to each other; one at another star isn't. */
    @GameTest(template = "floor", batch = "deep_two_teams", timeoutTicks = 60000)
    public static void twoTeamsSeeEachOthersShips(GameTestHelper helper) {
        Crew a = new Crew(helper);
        ServerPlayer p = a.p;
        ServerLevel deep = Deep.level(p.server);
        var data = Voyage.Data.get(p.server);
        Voyage.Site padA = data.pad(a.town.id()).orElseThrow();
        SystemLayout l = Deep.layout(p.server, Galaxies.galaxy(p.server).home());
        double[] at = l.above(l.body(SystemLayout.HOME).orElseThrow(), new double[]{0, 0, 1});
        a.hold(deep, at[0], at[2]);
        a.hold(deep, at[0] + 300, at[2]);
        Jumps.carry(p, a.ship(), deep, new Vec3(at[0], at[1], at[2]), 0, 0, 0);
        // The second team settles on the same test floor and the same pad, so the first gets its pad back in the books afterwards.
        helper.getLevel().removeBlock(padA.pos(), false);
        Crew b = new Crew(helper);
        data.setPad(a.town.id(), padA);
        Runnable clean = () -> { b.cleanUp(); a.cleanUp(); };
        double[] over = Deep.layout(p.server, Galaxies.galaxy(p.server).role(Star.Role.NEAR)).arrival(1, 0);
        b.hold(deep, over[0], over[2]);
        Jumps.carry(b.p, b.ship(), deep, new Vec3(at[0] + 300, at[1], at[2]), 0, 0, 0);
        helper.startSequence()
                .thenWaitUntil(() -> check(helper, a.seated() && b.seated(), "Waiting for both to be seated"))
                .thenExecute(() -> {
                    int[] seen = Deep.forTestsOthers(p), back = Deep.forTestsOthers(b.p);
                    check(helper, seen.length == 4 && Math.abs(seen[0] - b.ship().getX()) < 2 && Math.abs(seen[2] - b.ship().getZ()) < 2, "The first sees the second's ship");
                    check(helper, back.length == 4 && Math.abs(back[0] - a.ship().getX()) < 2, "And the second the first's");
                    check(helper, seen[3] == 0 && back[3] == 0, "As strangers");
                    check(helper, Voyage.forTestsBoardRefusal(b.p, a.ship()).isPresent(), "Who can't board each other's");
                    Jumps.carry(b.p, b.ship(), deep, new Vec3(over[0], over[1], over[2]), 0, 0, 0);
                })
                .thenWaitUntil(() -> check(helper, b.seated(), "Waiting for the second at the next star"))
                .thenExecute(() -> check(helper, Deep.forTestsOthers(p).length == 0 && Deep.forTestsOthers(b.p).length == 0, "Out of each other's sight there"))
                .thenExecute(clean).thenSucceed();
    }

    /** A star's belt has real blocks in it, the same each time, and the rest of the Deep has none. */
    @GameTest(template = "floor", batch = "deep_belt", timeoutTicks = 6000)
    public static void aBeltIsMadeOfRealBlocks(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        SystemLayout l = Galaxies.galaxy(server).stars().stream().map(s -> Deep.layout(server, s)).filter(s -> s.belt().isPresent()).findFirst().orElseThrow();
        SystemLayout.Belt belt = l.belt().orElseThrow();
        int found = 0;
        for (int i = 0; i < 400 && found < 3; i++) {
            double turn = i * 2 * Math.PI / 400;
            int cx = (int) Math.floor(l.sun().x() + Math.cos(turn) * belt.radius()) >> 4, cz = (int) Math.floor(l.sun().z() + Math.sin(turn) * belt.radius()) >> 4;
            var lump = Asteroids.in(l, cx, cz);
            if (lump.isEmpty()) continue;
            found++;
            BlockPos middle = new BlockPos(lump.get().x(), lump.get().y(), lump.get().z());
            check(helper, !deep.getBlockState(middle).isAir(), "Rock in the middle of a lump at " + middle);
            check(helper, deep.getBlockState(middle.above(14)).isAir(), "And nothing over it");
        }
        check(helper, found == 3, "A belt has lumps: " + found);
        check(helper, deep.getBlockState(BlockPos.containing(l.sun().x(), 0, l.sun().z())).isAir(), "The sun is no block");
        helper.succeed();
    }
}
