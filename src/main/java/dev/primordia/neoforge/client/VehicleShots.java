package dev.primordia.neoforge.client;

import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.client.moment.ActMoment;
import dev.primordia.core.civ.rival.CityFront;
import dev.primordia.core.civ.rival.RivalShow;
import dev.primordia.core.civ.rival.RivalShow.What;
import dev.primordia.neoforge.civ.rival.RivalShows;
import dev.primordia.neoforge.civ.rival.CityFronts;
import dev.primordia.neoforge.client.moment.CityMoment;
import dev.primordia.neoforge.client.moment.VoyageMoment;
import dev.primordia.neoforge.voyage.VoyageMoments;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.RaidBeats;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleStarter;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.PreachSongs;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.civ.war.SiegeLadders;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.rhythm.Songs;
import dev.primordia.neoforge.tribe.RivalMusic;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Two parts of {@code -Pshots=release}: the ready-made vehicles, driven and stood on, and a rival city that is played to
 * and then besieged. Every step is one entry of a list; one that fails is logged and the rest go on.
 */
final class VehicleShots {
    private VehicleShots() {}

    private static final Logger LOG = LogUtils.getLogger();

    /** What to do, how many ticks to wait after it and the picture to take then, if any, what to do on each of those ticks, and what to wait for first. */
    private record Step(int ticks, @Nullable String shot, Runnable act, @Nullable Runnable each, @Nullable BooleanSupplier until) {}

    /** One part: its steps and how far it has got. */
    private static final class Scene {
        final List<Step> steps = new ArrayList<>();
        int at = -1, left, waited;

        void step(int ticks, @Nullable String shot, Runnable act) {
            steps.add(new Step(ticks, shot, act, null, null));
        }

        void held(int ticks, @Nullable String shot, Runnable act, Runnable each) {
            steps.add(new Step(ticks, shot, act, each, null));
        }

        void await(BooleanSupplier until) {
            await(until, MOST_WAIT);
        }

        void await(BooleanSupplier until, int most) {
            steps.add(new Step(1, null, () -> { }, null, () -> until.getAsBoolean() || waited >= most));
        }

        /** One client tick. Returns whether it is over. */
        boolean tick(Minecraft mc) {
            mc.getToasts().clear();
            if (at >= 0) {
                Step s = steps.get(at);
                if (s.until != null && !s.until.getAsBoolean() && ++waited < MOST_WAIT) return false;
                if (s.each != null) s.each.run();
                if (--left > 0) return false;
                waited = 0;
                if (s.shot != null) {
                    DevShots.shot(mc, s.shot);
                    LOG.info("Shots: {} at {} on {}", s.shot, mc.player.position(), mc.screen);
                }
            }
            if (++at >= steps.size()) return true;
            Step s = steps.get(at);
            left = s.ticks;
            try {
                s.act.run();
            } catch (RuntimeException e) {
                LOG.error("Shots: step {} ({}) failed", at, s.shot, e);
            }
            return false;
        }
    }

    private static final int MOST_WAIT = 4_000;

    private static void server(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        if (server != null) server.execute(() -> {
            try {
                act.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LOG.error("Shots: the server's part failed", e);
            }
        });
    }

    // ---- the ready-made vehicles -----------------------------------------------------------------------------------

    /** The middle of the ground they stand on, in the air away from everything else. */
    private static final BlockPos YARD = new BlockPos(-1600, 141, 1200);
    private static final List<VehicleStarter> ROW = List.of(VehicleStarter.CART_STARTER, VehicleStarter.WAGON_STARTER, VehicleStarter.CREW_WAGON,
            VehicleStarter.TAP_WAGON, VehicleStarter.RAM_WAGON, VehicleStarter.BANNER_CART);
    private static final Map<VehicleStarter, UUID> PARKED = new ConcurrentHashMap<>();
    private static volatile boolean yard;
    @Nullable private static Scene vehicles, city, seats, pad;

    static boolean vehicles(Minecraft mc) {
        if (vehicles == null) vehicles = yardScene(mc);
        return vehicles.tick(mc);
    }

    private static void yard(ServerPlayer p) {
        ServerLevel level = p.server.overworld();
        level.setDayTime(5000);
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-45, -1, -50), YARD.offset(45, -1, 34))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        // A basin for the boats: walls and a floor first, so no water runs out.
        for (int pass = 0; pass < 2; pass++) for (int x = -22; x <= 22; x++) for (int z = 35; z <= 65; z++) for (int y = -5; y <= -1; y++) {
            boolean rim = Math.abs(x) == 22 || z == 35 || z == 65 || y == -5;
            if (rim == (pass == 0)) level.setBlock(YARD.offset(x, y, z), (rim ? Blocks.SANDSTONE : Blocks.WATER).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int i = 0; i < ROW.size(); i++) park(p, ROW.get(i), -27 + i * 11, -12);
        park(p, VehicleStarter.BALLOON, -9, -42);
        park(p, VehicleStarter.PLANE, 9, -42);
        park(p, VehicleStarter.SKIFF_STARTER, -9, 50);
        park(p, VehicleStarter.BARGE_STARTER, 9, 50);
        yard = true;
    }

    /** One of them as it is now: its chunk may have been put away and read again since it was made, and then it is another object. */
    private static VehicleEntity parked(ServerPlayer p, VehicleStarter kind) {
        if (p.server.overworld().getEntity(PARKED.get(kind)) instanceof VehicleEntity v) return v;
        throw new IllegalStateException("No " + kind + " in the world");
    }

    private static void park(ServerPlayer p, VehicleStarter kind, int dx, int dz) {
        VehicleEntity v = Vehicles.spawn(p.server.overworld(), YARD.offset(dx, 0, dz), VehicleDesign.framed(kind.layout(Vehicles.speciesLooks(p))), null, 0);
        if (v != null) PARKED.put(kind, v.getUUID());
        LOG.info("Shots: {} {}", kind, v == null ? "not made" : "is " + v.getBbWidth() + " wide at " + v.position());
    }

    private static Consumer<ServerPlayer> look(double x, double y, double z, double tx, double ty, double tz) {
        return p -> CivShotsWorld.view(p, YARD.getX() + 0.5 + x, YARD.getY() + y, YARD.getZ() + 0.5 + z, YARD.getX() + 0.5 + tx, YARD.getY() + ty, YARD.getZ() + 0.5 + tz);
    }

    /** Lets go of the air over a vehicle, so the player comes down on it. */
    private static void drop(ServerPlayer p, VehicleEntity v) {
        double top = v.hull().stream().mapToDouble(b -> b[4]).max().orElse(3);
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), v.getX(), v.getY() + top + 0.6, v.getZ(), 0, 25);
    }

    /** Where the player is from the middle of a vehicle, as their own game has it. */
    private static void where(Minecraft mc, String when, VehicleStarter kind) {
        VehicleEntity seen = null;
        for (var e : mc.level.entitiesForRendering()) if (e instanceof VehicleEntity v && v.getUUID().equals(PARKED.get(kind))) seen = v;
        if (seen != null)
            LOG.info("Shots: {}: {} at {}, turned {}, the player {} from it, on ground {}", when, kind, seen.position(), seen.getYRot(), mc.player.position().subtract(seen.position()), mc.player.onGround());
        else LOG.warn("Shots: {}: no {}", when, kind);
    }

    /** The rough ground of {@code VehicleGameTests.rough}, over the yard. */
    private static int bumps(int x, int z) {
        double in = Math.min(1, Math.max(0, z - 5) / 8.0);
        return (int) Math.round(in * (2.2 * Math.sin((z - 5) / 7.5) + 1.2 * Math.sin(z / 3.1 + x / 4.0) + 0.8 * Math.sin(x / 2.7 + z / 9.0)));
    }

    private static Scene yardScene(Minecraft mc) {
        Scene s = new Scene();
        var keys = mc.options;
        s.step(5, null, () -> server(mc, p -> {
            CivShotsWorld.view(p, YARD.getX(), YARD.getY() + 10, YARD.getZ() + 14, YARD.getX(), YARD.getY(), YARD.getZ() - 12);
            p.teleportTo(p.server.overworld(), YARD.getX(), YARD.getY() + 10, YARD.getZ() + 14, 180, 20);
            yard(p);
        }));
        s.await(() -> yard && !mc.level.getBlockState(YARD.below()).isAir());
        s.step(80, "vehicles-01-row", () -> { keys.hideGui = true; server(mc, look(0, 8, 14, 0, 1, -12)); });
        s.step(30, "vehicles-02-cart-wagon", () -> server(mc, look(-21, 4, 0, -21.5, 1.5, -12)));
        s.step(30, "vehicles-03-coach-tap", () -> server(mc, look(1, 4, 0, 0.5, 1.5, -12)));
        s.step(30, "vehicles-04-war-parade", () -> server(mc, look(23, 4, 0, 22.5, 1.5, -12)));
        s.step(30, "vehicles-05-airship-biplane", () -> server(mc, look(2, 5, -25, 0, 2, -42)));
        s.step(50, "vehicles-06-boats", () -> server(mc, look(0, 6, 33, 0, 0.5, 51)));
        // Driven: ahead, round a bend, and as the driver sees it.
        s.step(30, "vehicles-07-aboard", () -> {
            keys.hideGui = false;
            keys.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, p -> {
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                p.teleportTo(YARD.getX() - 16, YARD.getY(), YARD.getZ() - 3);
                p.startRiding(parked(p, VehicleStarter.WAGON_STARTER), true);
            });
        });
        s.held(50, "vehicles-08-driving", () -> where(mc, "before the drive", VehicleStarter.WAGON_STARTER), () -> keys.keyUp.setDown(true));
        s.held(30, "vehicles-09-turning", () -> where(mc, "after 50 ticks ahead", VehicleStarter.WAGON_STARTER), () -> keys.keyLeft.setDown(true));
        s.step(15, "vehicles-10-drivers-eyes", () -> {
            where(mc, "after 30 ticks of turning", VehicleStarter.WAGON_STARTER);
            keys.keyLeft.setDown(false);
            keys.setCameraType(CameraType.FIRST_PERSON);
        });
        // Stood on while it goes: straight, then turning. Nobody drives it, so it is pushed.
        s.step(30, null, () -> {
            keys.keyUp.setDown(false);
            server(mc, ServerPlayer::stopRiding);
        });
        s.step(40, "vehicles-11-standing", () -> {
            keys.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, p -> drop(p, parked(p, VehicleStarter.CREW_WAGON)));
        });
        s.held(40, "vehicles-12-carried", () -> where(mc, "standing", VehicleStarter.CREW_WAGON), () -> server(mc, p -> push(parked(p, VehicleStarter.CREW_WAGON), 0)));
        s.held(30, "vehicles-13-carried-round", () -> where(mc, "after 40 ticks carried", VehicleStarter.CREW_WAGON), () -> server(mc, p -> push(parked(p, VehicleStarter.CREW_WAGON), 2)));
        s.step(20, "vehicles-14-standing-eyes", () -> {
            where(mc, "after 30 ticks carried round", VehicleStarter.CREW_WAGON);
            keys.setCameraType(CameraType.FIRST_PERSON);
        });
        // Got up on from the ground, with a jump.
        s.step(25, null, () -> {
            keys.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, p -> p.teleportTo(p.serverLevel(), YARD.getX() - 26.5, YARD.getY(), YARD.getZ() - 5, 180, 10));
        });
        s.held(35, "vehicles-15-jumped-up", () -> where(mc, "before the jump", VehicleStarter.CART_STARTER), () -> {
            keys.keyUp.setDown(true);
            keys.keyJump.setDown(true);
        });
        s.step(20, null, () -> {
            where(mc, "after the jump", VehicleStarter.CART_STARTER);
            keys.keyUp.setDown(false);
            keys.keyJump.setDown(false);
        });
        // Over rough ground: a picture every other tick, for a film, from outside and then from the seat.
        int[] film = {0};
        s.step(60, null, () -> server(mc, p -> {
            ServerLevel level = p.server.overworld();
            for (int x = -7; x <= 7; x++) for (int z = -6; z < 64; z++) for (int y = -3; y < 9; y++)
                level.setBlock(YARD.offset(70 + x, y, z - 50), (y < bumps(x, z) ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            VehicleEntity v = parked(p, VehicleStarter.CREW_WAGON);
            v.teleportTo(YARD.getX() + 70.5, YARD.getY(), YARD.getZ() - 50);
            v.setYRot(0);
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.teleportTo(p.serverLevel(), YARD.getX() + 70.5, YARD.getY(), YARD.getZ() - 50, 0, 15);
            p.startRiding(v, true);
        }));
        for (boolean inside : new boolean[]{false, true}) s.held(inside ? 80 : 200, null, () -> keys.setCameraType(inside ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK), () -> {
            keys.keyUp.setDown(true);
            if (film[0]++ % 2 == 0) DevShots.shot(mc, String.format("vehicles-rough-%03d", film[0] / 2));
        });
        s.step(20, null, () -> {
            where(mc, "after the rough ground", VehicleStarter.CREW_WAGON);
            keys.keyUp.setDown(false);
            keys.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, ServerPlayer::stopRiding);
        });
        s.step(30, "vehicles-16-on-the-barge", () -> server(mc, p -> drop(p, parked(p, VehicleStarter.BARGE_STARTER))));
        s.step(5, null, () -> {
            where(mc, "on the steamer", VehicleStarter.BARGE_STARTER);
            server(mc, p -> PARKED.keySet().forEach(k -> parked(p, k).discard()));
        });
        return s;
    }

    // ---- who sits aboard -------------------------------------------------------------------------------------------

    static boolean seats(Minecraft mc) {
        if (seats == null) seats = seatScene(mc);
        return seats.tick(mc);
    }

    /** New vehicles, then a cart and a skiff from before parts, each with as many bodies aboard as it has seats. */
    private static void crews(ServerPlayer p) {
        ServerLevel level = p.server.overworld();
        level.setDayTime(5000);
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-45, -1, -30), YARD.offset(45, -1, 30))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        var looks = Vehicles.speciesLooks(p);
        List<VehicleDesign> all = new ArrayList<>();
        for (VehicleStarter kind : List.of(VehicleStarter.CART_STARTER, VehicleStarter.WAGON_STARTER, VehicleStarter.CREW_WAGON)) all.add(VehicleDesign.framed(kind.layout(looks)));
        all.add(VehicleDesign.starter(looks).withName("Old cart"));
        all.add(VehicleDesign.of("Old skiff", dev.primordia.core.civ.vehicle.VehiclePart.SKIFF, List.of(), looks));
        UUID town = Towns.ledBy(p).orElseThrow().id();
        var bodies = dev.primordia.neoforge.entity.Presets.ALL.keySet().stream().sorted().toList();
        int next = 0;
        for (int i = 0; i < all.size(); i++) {
            VehicleEntity v = Vehicles.spawn(level, YARD.offset(-22 + i * 11, 0, 0), all.get(i), town, 0);
            dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server).addVehicle(town, v.getUUID(), all.get(i).name());
            if (i == 0) PARKED.put(VehicleStarter.CART_STARTER, v.getUUID());
            for (int k = 0; k < v.stats().seats(); k++) {
                var c = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                String body = bodies.get(next++ % bodies.size());
                c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get(body).apply(UUID.randomUUID()));
                c.moveTo(v.position());
                c.setNoAi(true);
                level.addFreshEntity(c);
                LOG.info("Shots: {} aboard the {}: {}", body, all.get(i).name(), c.startRiding(v, true));
            }
        }
        yard = true;
    }

    private static Scene seatScene(Minecraft mc) {
        Scene s = new Scene();
        var keys = mc.options;
        s.step(100, null, () -> server(mc, p -> p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), "primordia test stage civilization")));
        s.step(20, null, () -> server(mc, p -> {
            p.teleportTo(p.server.overworld(), YARD.getX(), YARD.getY() + 6, YARD.getZ() + 14, 180, 20);
            crews(p);
        }));
        s.await(() -> yard && !mc.level.getBlockState(YARD.below()).isAir());
        s.step(100, "seats-1-row", () -> { mc.setScreen(null); keys.hideGui = true; server(mc, look(0, 6, 16, 0, 1, 0)); });
        for (int i = 0; i < 5; i++) {
            int x = -22 + i * 11;
            s.step(30, "seats-2-side-" + i, () -> server(mc, look(x + 5, 2.2, 1.5, x, 1.2, 0)));
            s.step(30, "seats-3-front-" + i, () -> server(mc, look(x + 2.5, 2.2, 5.5, x, 1.2, 0)));
        }
        s.step(40, "seats-4-player", () -> {
            keys.setCameraType(CameraType.THIRD_PERSON_FRONT);
            server(mc, p -> {
                VehicleEntity v = parked(p, VehicleStarter.CART_STARTER);
                List.copyOf(v.getPassengers()).forEach(net.minecraft.world.entity.Entity::discard);
                p.getAbilities().flying = false;
                p.onUpdateAbilities();
                p.startRiding(v, true);
            });
        });
        s.held(30, "seats-5-player-drives", () -> keys.setCameraType(CameraType.THIRD_PERSON_BACK), () -> keys.keyUp.setDown(true));
        s.step(20, "seats-6-drivers-eyes", () -> { keys.keyUp.setDown(false); keys.setCameraType(CameraType.FIRST_PERSON); });
        s.step(40, "seats-7-your-vehicles", () -> {
            keys.hideGui = false;
            server(mc, p -> { p.stopRiding(); PacketDistributor.sendToPlayer(p, Vehicles.view(p, YARD)); });
        });
        return s;
    }

    // ---- the Workshop's pad ----------------------------------------------------------------------------------------

    static boolean pad(Minecraft mc) {
        if (pad == null) pad = padScene(mc);
        return pad.tick(mc);
    }

    private static final List<VehicleStarter> GOING_UP = List.of(VehicleStarter.RAM_WAGON, VehicleStarter.RAM_WAGON, VehicleStarter.RAM_WAGON, VehicleStarter.RAM_WAGON);

    /** Four Workshops in a row, facing the camera, each with a vehicle a stage further on; and one apart with a vehicle done. */
    private static void pads(ServerPlayer p) {
        ServerLevel level = p.server.overworld();
        level.setDayTime(5000);
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-45, -1, -30), YARD.offset(45, -1, 30))) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        UUID town = Towns.ledBy(p).orElseThrow().id();
        // Without the building a Workshop opens nothing.
        dev.primordia.neoforge.civ.TownSavedData.get(p.server).addBuilding(town, new TownBuilding.Placed(TownBuilding.WORKSHOP, dev.primordia.core.civ.CityPlan.plots(2).get(0), UUID.randomUUID(), true));
        Vehicles.refusal(p).ifPresent(no -> LOG.error("Shots: the Workshop opens nothing: {}", no));
        var looks = Vehicles.speciesLooks(p);
        for (int i = 0; i < 4; i++) {
            BlockPos at = workshop(i);
            workshop(level, at);
            var tag = new net.minecraft.nbt.CompoundTag();
            tag.putString("Building", VehicleDesign.framed(GOING_UP.get(i).layout(looks)).encode());
            tag.putUUID("Town", town);
            tag.putBoolean("Pad", true);
            tag.putInt("Stage", i + 1);
            tag.putLong("DoneAt", level.getGameTime() + 400);
            level.getBlockEntity(at).loadWithComponents(tag, level.registryAccess());
            level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), Block.UPDATE_CLIENTS);
        }
        workshop(level, workshop(4));
        VehicleDesign wagon = VehicleDesign.framed(VehicleStarter.WAGON_STARTER.layout(looks)).withName("Mud Hopper");
        VehicleEntity v = Vehicles.spawn(level, workshop(4).south(6), wagon, town, 0);
        dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server).addVehicle(town, v.getUUID(), wagon.name());
        VehicleEntity away = Vehicles.spawn(level, YARD.offset(20, 0, 24), VehicleDesign.framed(VehicleStarter.CART_STARTER.layout(looks)).withName("Far Cart"), town, 0);
        dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server).addVehicle(town, away.getUUID(), "Far Cart");
        var data = dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server);
        VehicleDesign barge = VehicleDesign.framed(VehicleStarter.CREW_WAGON.layout(looks)).withName("Long Haul"), ram = VehicleDesign.framed(VehicleStarter.RAM_WAGON.layout(looks)).withName("Ironjaw");
        data.keep(p.getUUID(), dev.primordia.neoforge.civ.vehicle.VehicleSavedData.entry(barge, "Dev", p.getUUID(), 3));
        data.share(town, dev.primordia.neoforge.civ.vehicle.VehicleSavedData.entry(ram, "Dev", p.getUUID(), 4));
        data.lose(town, new dev.primordia.neoforge.civ.vehicle.LostVehicle(UUID.randomUUID(), java.util.Optional.empty(), ram.encode(), new dev.primordia.neoforge.civ.vehicle.VehiclePlate(2, 0, 3210, 12, 2),
                net.minecraft.core.GlobalPos.of(level.dimension(), YARD), "", 5, List.of("32 Iron Ingot")));
        level.tickRateManager().setFrozen(true); // each stays at its stage
        yard = true;
    }

    private static BlockPos workshop(int i) {
        return i < 4 ? YARD.offset(-18 + i * 12, 0, -12) : YARD.offset(-32, 0, -12);
    }

    private static void workshop(ServerLevel level, BlockPos at) {
        level.setBlock(at, Vehicles.WORKSHOP.get().defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, net.minecraft.core.Direction.SOUTH), Block.UPDATE_ALL);
    }

    private static Scene padScene(Minecraft mc) {
        Scene s = new Scene();
        var keys = mc.options;
        s.step(100, null, () -> {
            yard = false;
            server(mc, p -> p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), "primordia test stage civilization"));
        });
        s.step(20, null, () -> server(mc, p -> {
            p.teleportTo(p.server.overworld(), YARD.getX(), YARD.getY() + 6, YARD.getZ() + 14, 180, 20);
            pads(p);
        }));
        s.await(() -> yard && !mc.level.getBlockState(YARD.below()).isAir());
        s.step(60, "pad-1-stages", () -> { mc.setScreen(null); keys.hideGui = true; server(mc, look(0, 7, 14, 0, 1, -6)); });
        for (int i = 0; i < 4; i++) {
            int x = -18 + i * 12;
            s.step(25, "pad-2-stage-" + (i + 1), () -> server(mc, look(x + 6, 3.5, 3.5, x, 1.2, -7)));
        }
        s.step(25, "pad-3-parked", () -> server(mc, look(-26, 3.5, 3.5, -32, 1.2, -7)));
        s.step(25, "pad-4-preview", () -> {
            keys.hideGui = false;
            server(mc, p -> {
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Vehicles.WORKSHOP_ITEM.get()));
                look(3, 1, 17, 1.2, 0, 14.5).accept(p); // near enough to reach the ground looked at
            });
        });
        BlockPos shut = YARD.offset(0, 0, 18);
        s.step(20, null, () -> server(mc, p -> {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            p.serverLevel().setBlock(shut, Vehicles.WORKSHOP.get().defaultBlockState().setValue(dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock.FACING, net.minecraft.core.Direction.NORTH), Block.UPDATE_ALL);
            for (int dy = 0; dy < 2; dy++) p.serverLevel().setBlock(YARD.offset(3, dy, 12), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
            p.serverLevel().setBlock(YARD.offset(-2, 0, 14), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
            look(10, 6, 2, 0, 0, 13).accept(p);
        }));
        s.step(25, "pad-5-preview-blocked", () -> PadPreview.show(shut));
        s.step(60, "pad-6-yard", () -> server(mc, p -> {
            p.serverLevel().removeBlock(shut, false);
            look(-32, 1, -14, -32, 1, -12).accept(p);
            Vehicles.openWorkshop(p, workshop(4));
        }));
        s.step(30, "pad-7-yard-designs", () -> yard(mc, y -> y.devShow("DESIGNS", 0)));
        s.step(30, "pad-8-yard-lost", () -> yard(mc, y -> y.devShow("LOST", 0)));
        s.step(30, "pad-9-yard-starters", () -> yard(mc, y -> y.devShow("STARTERS", 5)));
        s.step(30, "pad-23-first-frames", () -> yard(mc, YardScreen::devFirst));
        s.step(30, "pad-24-first-fit", () -> editor(mc, e -> e.devFirst(dev.primordia.core.civ.vehicle.FirstVehicle.Frame.WAR, 1)));
        s.step(30, "pad-25-first-build", () -> editor(mc, e -> e.devFirst(dev.primordia.core.civ.vehicle.FirstVehicle.Frame.STAGE, 3)));
        s.step(30, "pad-10-editor", () -> {
            editor(mc, VehicleEditorScreen::leave);
            yard(mc, y -> y.devShow("VEHICLES", 0));
            yard(mc, YardScreen::devChange);
        });
        s.step(30, "pad-11-editor-pin", () -> editor(mc, e -> {
            ShipLayout l = VehicleStarter.WAGON_STARTER.layout(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT);
            e.devParts(l.withModules(l.modules().stream().filter(p -> !p.id().startsWith("v_bench")).toList()), "frame", "");
        }));
        s.step(30, "pad-12-editor-carry", () -> editor(mc, e -> e.devParts(VehicleStarter.WAGON_STARTER.layout(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT), "move", "v_wheel")));
        s.step(30, "pad-13-editor-picked", () -> editor(mc, e -> {
            e.padLetGo();
            e.devMore(0, true, "");
        }));
        s.step(30, "pad-14-editor-search", () -> editor(mc, e -> e.devMore(-1, false, "lamp")));
        s.step(30, "pad-15-editor-paint", () -> editor(mc, e -> {
            e.devMore(-1, false, "");
            e.openPaint(0);
        }));
        s.step(30, "pad-16-editor-small", () -> {
            editor(mc, e -> e.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
            mc.options.guiScale().set(3); // 427 by 240
            mc.resizeDisplay();
        });
        s.step(30, "pad-17-yard-small", () -> server(mc, p -> Vehicles.openWorkshop(p, workshop(4))));
        s.step(40, "pad-18-editor-half", () -> {
            mc.getWindow().setWindowed(640, 720); // a player's half of a split screen
            mc.options.guiScale().set(0);
            mc.resizeDisplay();
        });
        s.step(30, "pad-19-yard-half", () -> {
            editor(mc, VehicleEditorScreen::onClose);
            editor(mc, VehicleEditorScreen::onClose);
        });
        s.step(50, "pad-20-trial", () -> {
            mc.setScreen(null);
            mc.getWindow().setWindowed(1280, 720);
            mc.options.guiScale().set(0);
            mc.resizeDisplay();
            keys.setCameraType(CameraType.THIRD_PERSON_BACK);
            server(mc, p -> {
                p.server.overworld().tickRateManager().setFrozen(false);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
                p.server.overworld().getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(YARD).inflate(60)).forEach(net.minecraft.world.entity.Entity::discard);
                Vehicles.action(p, workshop(4), dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Action.TRY, VehicleDesign.framed(VehicleStarter.WAGON_STARTER.layout(Vehicles.speciesLooks(p))).encode(), null);
            });
        });
        s.step(40, "pad-21-wreck", () -> {
            keys.setCameraType(CameraType.FIRST_PERSON);
            server(mc, p -> {
                p.stopRiding();
                ServerLevel level = p.server.overworld();
                UUID town = Towns.ledBy(p).orElseThrow().id();
                VehicleDesign d = VehicleDesign.framed(VehicleStarter.WAGON_STARTER.layout(Vehicles.speciesLooks(p))).withName("Old Reliable");
                VehicleEntity v = Vehicles.spawn(level, YARD.offset(0, 0, 12), d, town, 30);
                dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(p.server).addVehicle(town, v.getUUID(), d.name());
                v.hold().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 40));
                v.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COMPASS));
                look(5, 2, 17, 0, 0.8, 12).accept(p);
            });
        });
        s.step(40, "pad-22-wreck-atlas", () -> server(mc, p -> dev.primordia.neoforge.civ.rival.Atlas.open(p)));
        s.step(20, null, () -> {
            mc.setScreen(null);
            server(mc, p -> { for (int i = 0; i < 5; i++) p.server.overworld().removeBlock(workshop(i), false); });
        });
        return s;
    }

    private static void yard(Minecraft mc, Consumer<YardScreen> does) {
        if (mc.screen instanceof YardScreen y) does.accept(y);
    }

    private static void editor(Minecraft mc, Consumer<VehicleEditorScreen> does) {
        if (mc.screen instanceof VehicleEditorScreen e) does.accept(e);
    }

    private static void push(VehicleEntity v, float turn) {
        v.setYRot(v.getYRot() + turn);
        Vec3 ahead = Vec3.directionFromRotation(0, v.getYRot()).scale(0.2);
        v.setDeltaMovement(ahead.x, v.getDeltaMovement().y, ahead.z);
    }

    // ---- a rival city ----------------------------------------------------------------------------------------------

    private static final int RING = RivalCityLayout.wallRing(CitySize.TOWN);
    private static volatile boolean built;
    private static int raised;
    @Nullable private static volatile BlockPos banner;

    static boolean city(Minecraft mc) {
        if (city == null) city = cityScene(mc);
        return city.tick(mc);
    }

    /** The first city round the player's town, grown to one with a wall. */
    private static RivalCity rival(ServerPlayer p) {
        return CivShotsWorld.city(p, 0).orElseThrow();
    }

    /** A few chunks of its ground a pass, until it stands. */
    private static void raise(ServerPlayer p) {
        if (built || Towns.ledBy(p).isEmpty()) return;
        RivalCity c = rival(p);
        var data = RivalCityData.get(p.server);
        if (c.size().ordinal() < CitySize.TOWN.ordinal()) {
            c = c.grown(2, 24, List.of(TownBuilding.HOUSE, TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP, TownBuilding.PLAYHOUSE), c.stock()).mustered();
            data.put(c);
        }
        if (c.placed() && RivalCityWorld.builtSize(data.shown(c.id())).filter(b -> b.ordinal() >= CitySize.TOWN.ordinal()).isPresent()) {
            LOG.info("Shots: {} ({}) stands at {} {} {}", c.name(), c.trait(), c.x(), c.y(), c.z());
            built = true;
            return;
        }
        int left = 8;
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++)
            if (left > 0 && p.server.overworld().setChunkForced((c.x() >> 4) + x, (c.z() >> 4) + z, true)) left--;
    }

    /** Looks from an offset of the city's middle, over the ground there, to another over the city's own ground. */
    private static void from(ServerPlayer p, double dx, double up, double dz, double tx, double tup, double tz) {
        RivalCity c = rival(p);
        double y = ground(p, c, dx, dz) + up, ty = c.y() + tup; // not the ground there, which can be a roof
        if (p.serverLevel() != p.server.overworld()) p.teleportTo(p.server.overworld(), c.x(), y, c.z(), 0, 0);
        CivShotsWorld.view(p, c.x() + 0.5 + dx, y, c.z() + 0.5 + dz, c.x() + 0.5 + tx, ty, c.z() + 0.5 + tz);
    }

    private static int ground(ServerPlayer p, RivalCity c, double dx, double dz) {
        return p.server.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.x() + (int) dx, c.z() + (int) dz);
    }

    private static void ladder(ServerPlayer p) {
        RivalCity c = rival(p);
        ServerLevel level = p.serverLevel();
        for (int x = 8; x < RING; x++) for (int z = -RING - 5; z <= -RING + 1; z++) {
            BlockPos at = new BlockPos(c.x() + x, ground(p, c, x, -RING - 7) + 1, c.z() + z);
            if (level.getBlockState(at).isAir() || !level.getBlockState(at.north()).isAir() || !SiegeLadders.forTestsRaise(p, at, Direction.NORTH)) continue;
            LOG.info("Shots: a ladder is up {} east of the gate, at {}", x, at.north());
            from(p, x + 5, 3, z - 9, x, 3, z);
            return;
        }
        LOG.warn("Shots: no place on the wall took a ladder");
    }

    /** Everyone who still holds the walls goes down. */
    private static void beat(ServerPlayer p) {
        RivalCity c = rival(p);
        for (var e : Sieges.forTestsDefenders(p.serverLevel(), c.id())) {
            e.invulnerableTime = 0;
            e.hurt(p.serverLevel().damageSources().playerAttack(p), 100_000);
        }
    }

    /** The city won in each of the three ways, lost, and won with others at once, a picture at each beat of it (docs/city-moments.md). */
    private static void won(Minecraft mc, Scene s) {
        record Way(HeldKind kind, String name, double... at) {}
        s.step(5, null, () -> {
            mc.setScreen(null);
            CityMoment.forShotsWhole = true;
        });
        for (Way w : List.of(new Way(HeldKind.OCCUPIED, "force", 0.9, 3.2, 5.3, 7), new Way(HeldKind.KINDRED, "influence", 1.5, 2.9, 4.4, 6.3), new Way(HeldKind.PARTNER, "trade", 1.6, 2.65, 5.3, 7))) {
            s.step(100, null, () -> server(mc, p -> {
                free(p);
                from(p, 3, 1, 9, 0, 2, 0);
            }));
            s.step(1, null, () -> server(mc, p -> LOG.info("Shots: won by {}: {}", w.name, RivalCities.join(p.server, rival(p).id(), Towns.ledBy(p).orElseThrow().id(), w.kind, 80))));
            for (int i = 0; i < w.at.length; i++) {
                double at = w.at[i];
                s.await(() -> CityMoment.playing() >= at, 600);
                s.step(1, "won-" + w.name + "-" + (i + 1), () -> { });
            }
            s.await(() -> !CityMoment.on(), 600);
            s.step(30, "won-" + w.name + "-after", () -> { });
        }
        s.step(40, null, () -> server(mc, p -> from(p, 4, 1, 14, 0, 4, 0)));
        s.step(1, null, () -> server(mc, p -> RivalCities.leave(p.server, rival(p).id(), Towns.ledBy(p).orElseThrow().id(), 0, "shots", rival(p).id(), Bar.FORCE)));
        for (int i = 1; i <= 4; i++) s.step(i == 1 ? 12 : 25, "lost-" + i, () -> { });
        // Two at once, from outside both: the light goes out over the land, and one card says it.
        s.step(140, null, () -> server(mc, p -> {
            free(p);
            from(p, 0, 30, -RING - 90, 0, 2, 0);
        }));
        s.step(30, "won-several", () -> server(mc, p -> {
            var town = Towns.ledBy(p).orElseThrow().id();
            for (int i = 0; i < 2; i++) CivShotsWorld.city(p, i).ifPresent(c -> LOG.info("Shots: won with others: {}", RivalCities.join(p.server, c.id(), town, HeldKind.KINDRED, 80)));
        }));
        s.step(100, null, () -> server(mc, p -> {
            free(p);
            CityMoment.forShotsWhole = false;
        }));
        // A star won, each way, where it was decided and from above (docs/space-moments.md).
        s.step(5, null, () -> VoyageMoment.forShotsWhole = true);
        for (var way : List.of(LightRing.Light.TRADE, LightRing.Light.FORCE, LightRing.Light.INFLUENCE)) {
            s.step(100, null, () -> server(mc, p -> from(p, 0, 1, -RING - 40, 0, 2, 0)));
            s.step(1, null, () -> server(mc, p -> VoyageMoments.forShotsStar(p, way)));
            for (double at : new double[]{1.2, 3.1, 6}) {
                s.await(() -> VoyageMoment.playing() >= at, 600);
                s.step(1, "star-" + way.name().toLowerCase(java.util.Locale.ROOT) + "-" + (int) at, () -> { });
            }
            s.await(() -> !VoyageMoment.on(), 600);
        }
        for (boolean burnt : new boolean[]{false, true}) {
            s.step(100, null, () -> server(mc, p -> from(p, 0, 1, -RING - 40, 0, 2, 0)));
            s.step(1, null, () -> server(mc, p -> VoyageMoments.forShotsKiln(p, burnt)));
            for (double at : new double[]{2.6, 5, 7, 10.4, 13}) {
                s.await(() -> VoyageMoment.playing() >= at, 600);
                s.step(1, "kiln-" + (burnt ? "second-" : "first-") + (int) at, () -> { });
            }
            s.await(() -> !VoyageMoment.on(), 600);
        }
        for (int n : new int[]{3, 5}) {
            s.step(100, null, () -> server(mc, p -> from(p, 0, 1, -RING - 40, 0, 2, 0)));
            s.step(1, null, () -> server(mc, p -> VoyageMoments.forShotsWoken(p, n)));
            for (double at : n == 5 ? new double[]{1.6, 3.2, 4.4, 8.5} : new double[]{8.7}) {
                s.await(() -> VoyageMoment.playing() >= at, 600);
                s.step(1, "woken-" + n + "-" + (int) at, () -> { });
            }
            s.await(() -> !VoyageMoment.on(), 600);
        }
        s.step(5, null, () -> VoyageMoment.forShotsWhole = false);
        // A Gloam raid, over play. Its lamps go dark only on a planet: here are the ring, the eyes, the beam and the fall.
        s.step(100, null, () -> server(mc, p -> from(p, 6, 5, -RING - 60, 0, 6, -RING - 40)));
        for (var phase : List.of(RaidBeats.Phase.COMES, RaidBeats.Phase.PULLS, RaidBeats.Phase.WON)) {
            s.step(1, null, () -> server(mc, p -> VoyageMoments.forShotsRaid(p, p.blockPosition().offset(-6, -5, 20), phase)));
            for (int i = 1; i <= 2; i++) s.step(phase == RaidBeats.Phase.PULLS ? 45 : 24, "raid-" + phase.name().toLowerCase(java.util.Locale.ROOT) + "-" + i, () -> { });
        }
    }

    /** Every grand act that falls on a city, from before its great gate: in the middle of its strike, and its sign (docs/grand-acts.md). */
    private static void acts(Minecraft mc, Scene s) {
        s.step(20, null, () -> server(mc, p -> from(p, -14, 5, 72, 0, 9, 0)));
        for (GrandAct act : List.of(GrandAct.STONEFALL, GrandAct.DARK_SKY, GrandAct.GOLDEN_WEEK, GrandAct.BROKEN_GATES, GrandAct.GOOD_WORD, GrandAct.DEAD_CALM, GrandAct.FAT_PURSE)) {
            if (act == GrandAct.GOOD_WORD || act == GrandAct.FAT_PURSE) s.step(20, null, () -> server(mc, p -> { // these two are at a gate: from out before it, a little to one side
                var g = rival(p).ground().gates(rival(p).size()).get(0);
                int out = act == GrandAct.GOOD_WORD ? 12 : 26;
                from(p, g.dx() + g.outX() * out + g.outZ() * 5, 5, g.dz() + g.outZ() * out + g.outX() * 5, g.dx() + g.outX() * (out - 20), 3, g.dz() + g.outZ() * (out - 20));
            }));
            if (act == GrandAct.DEAD_CALM) s.step(20, null, () -> server(mc, p -> from(p, -14, 5, 72, 0, 9, 0)));
            s.step(1, null, () -> server(mc, p -> GrandActs.forTestsShow(p.server, rival(p), act)));
            s.await(() -> ActMoment.playing(act) >= (act == GrandAct.DARK_SKY ? 4.7 : act == GrandAct.BROKEN_GATES ? 1.3 : 2.6), 200);
            s.step(1, "act-" + act.id, () -> { });
            s.await(() -> ActMoment.playing(act) < 0, 400);
        }
    }

    /** The end of the stage in each way at the Hall, a picture at each beat, and the screen where the three stand side by side. */
    private static void ended(Minecraft mc, Scene s) {
        for (String way : List.of("every_city", "last_march", "great_chorus", "grand_bargain", "union")) {
            s.step(60, null, () -> server(mc, p -> dev.primordia.neoforge.civ.Endings.forShots(p, Towns.ledBy(p).orElseThrow(), way)));
            int[] n = {0};
            for (double at : new double[]{2, 5.2, 7.6, 10, 13}) {
                int i = ++n[0];
                s.await(() -> dev.primordia.neoforge.client.moment.EndingMoment.playing() >= at, 600);
                s.step(1, "ending-" + way + "-" + i, () -> { });
            }
            s.await(() -> !dev.primordia.neoforge.client.moment.EndingMoment.on(), 600);
        }
        s.step(40, null, () -> server(mc, p -> dev.primordia.neoforge.civ.EndingChoice.forShots(p, Towns.ledBy(p).orElseThrow())));
        s.step(40, "ending-choice", () -> { });
        s.step(5, null, () -> mc.setScreen(null));
    }

    /** Looks at what is shown at a place from {@code far} out and {@code side} beside it, or from nearer, higher or the other side when a hill or a house is in the way. */
    private static void clear(ServerPlayer p, Vec3 at, int outX, int outZ, double far, double side, double up) {
        Vec3 to = at.add(3 * outX, up, 3 * outZ);
        // Twice: a gate in a wood has no clear view from anywhere (0.47.0 and 0.48.0: treetops in every picture of one), so the tour fells the wood round it and looks again.
        for (int go = 0; go < 2; go++) {
            for (double high : new double[]{4, 7, 11, 16}) for (double near : new double[]{1, 0.8, 0.6, 0.45}) for (int hand = 1; hand >= -1; hand -= 2) {
                double f = far * near, s = side * hand;
                Vec3 from = at.add(f * outX + s * outZ, high, f * outZ - s * outX), eye = from.add(0, p.getEyeHeight(), 0);
                if (!p.serverLevel().noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(from)) || !sees(p, eye, to) || !sees(p, eye, to.add(4 * outZ, 0, -4 * outX)) || !sees(p, eye, to.add(-4 * outZ, 0, 4 * outX))) continue;
                CivShotsWorld.view(p, from.x, from.y, from.z, to.x, to.y, to.z);
                return;
            }
            if (go == 0) LOG.info("Shots: felled {} blocks of trees round {} for a view", fell(p.serverLevel(), at, (int) Math.abs(far) + 10), at);
        }
        LOG.warn("Shots: nothing has a clear view of {}", at);
        double y = p.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(to.x), (int) Math.floor(to.z)) + 14;
        CivShotsWorld.view(p, to.x + 6 * outX, Math.max(y, to.y + 14), to.z + 6 * outZ, to.x, to.y, to.z);
    }

    /** Takes the trees away round a place, in the tour's own world, and says how many blocks went. A city's own beams stay: a trunk is a log with leaves over it. */
    private static int fell(net.minecraft.server.level.ServerLevel level, Vec3 at, int round) {
        int n = 0;
        BlockPos mid = BlockPos.containing(at);
        // From the top down, so a trunk is judged while its crown still stands over it.
        for (int y = 36; y >= -3; y--) for (int x = -round; x <= round; x++) for (int z = -round; z <= round; z++) {
            BlockPos b = mid.offset(x, y, z);
            var state = level.getBlockState(b);
            if (!state.is(net.minecraft.tags.BlockTags.LOGS)) continue;
            boolean trunk = false;
            for (int up = 1; up <= 14 && !trunk; up++) trunk = level.getBlockState(b.above(up)).is(net.minecraft.tags.BlockTags.LEAVES);
            if (!trunk) continue;
            for (BlockPos c = b; level.getBlockState(c).is(net.minecraft.tags.BlockTags.LOGS); c = c.below()) {
                level.setBlock(c, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                n++;
            }
        }
        for (BlockPos b : BlockPos.betweenClosed(mid.offset(-round, -3, -round), mid.offset(round, 36, round))) {
            if (!level.getBlockState(b).is(net.minecraft.tags.BlockTags.LEAVES)) continue;
            level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            n++;
        }
        return n;
    }

    private static boolean sees(ServerPlayer p, Vec3 eye, Vec3 to) {
        return p.serverLevel().clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }

    /** What stands before the gate of each kind of rival, by day, and those that are out by night. */
    private static void fronts(Minecraft mc, Scene s) {
        for (CityFront.Kind k : CityFront.Kind.values()) {
            s.step(1, null, () -> server(mc, p -> {
                free(p);
                CityFronts.forShots(k);
                for (var g : CityFronts.before(p, rival(p)).stream().toList()) {
                    var to = g.gate().getCenter();
                    clear(p, to, g.outX(), g.outZ(), 21, 7, 1.5);
                }
            }));
            s.step(110, "front-" + k.name().toLowerCase(java.util.Locale.ROOT), () -> { });
            if (k != CityFront.Kind.RAIDER && k != CityFront.Kind.HERMIT) continue;
            s.step(1, null, () -> mc.player.connection.sendCommand("time set 15000"));
            s.step(60, "front-" + k.name().toLowerCase(java.util.Locale.ROOT) + "-night", () -> { });
            s.step(1, null, () -> mc.player.connection.sendCommand("time set 3000"));
        }
        s.step(1, null, () -> CityFronts.forShots(null));
        // What another rival does at this city.
        record Seen(String name, What what, Bar way, int amount, double... at) {}
        UUID id = new UUID(0, 7);
        for (Seen w : List.of(new Seen("warned", What.CHOSEN, Bar.FORCE, 0, 4), new Seen("camp", What.LEADING, Bar.FORCE, 4, 4), new Seen("stalls", What.LEADING, Bar.TRADE, 4, 4), new Seen("choir", What.LEADING, Bar.SWAY, 4, 4),
                new Seen("last-push", What.LAST_PUSH, Bar.SWAY, 4, 5), new Seen("beaten", What.BEATEN, Bar.FORCE, 0, 4), new Seen("nemesis", What.NEMESIS, Bar.FORCE, 0, RivalShow.SNAPS + 0.3, RivalShow.ROARS + 0.6),
                new Seen("shored-force", What.SHORED, Bar.FORCE, 2, 4), new Seen("gives-in", What.GIVES_IN, Bar.SWAY, 0, 4), new Seen("scouts", What.EYES, Bar.FORCE, 0, 4))) {
            s.step(1, null, () -> server(mc, p -> CivShotsWorld.city(p, 1).ifPresent(by -> {
                RivalShows.end(id);
                RivalShows.show(p.server, id, w.what, w.way, by.id(), rival(p).id(), w.amount);
                RivalShows.forTestsTold(p.server, id).ifPresent(m -> {
                    var to = m.at().getCenter();
                    double far = w.what == What.EYES ? -24 : 17, side = w.what == What.EYES ? 0 : -6;
                    clear(p, to, m.outX(), m.outZ(), far, side, 1);
                });
            })));
            double was = 0;
            for (int i = 0; i < w.at.length; i++) {
                s.step((int) ((w.at[i] - was) * 20), "rival-" + w.name + (i == 0 ? "" : "-" + (i + 1)), () -> { });
                was = w.at[i];
            }
        }
        s.step(1, null, () -> RivalShows.end(id));
    }

    /** The first two cities answer to nobody again. */
    private static void free(ServerPlayer p) {
        for (int i = 0; i < 2; i++) CivShotsWorld.city(p, i).ifPresent(c -> RivalCities.leave(p.server, c.id(), Towns.ledBy(p).orElseThrow().id(), 0, "shots"));
    }

    private static Scene cityScene(Minecraft mc) {
        Scene s = new Scene();
        s.step(60, null, () -> {
            mc.player.connection.sendCommand("time set 3000");
            server(mc, p -> {
                if (p.serverLevel() != p.server.overworld()) p.teleportTo(p.server.overworld(), 0, 160, 0, 0, 0);
                p.server.setDifficulty(Difficulty.NORMAL, true);
            });
        });
        s.step(80, null, () -> server(mc, p -> {
            if (Towns.ledBy(p).isEmpty()) p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), "primordia test stage civilization");
        }));
        s.await(() -> {
            if (raised++ % 40 == 0) server(mc, VehicleShots::raise);
            return built;
        });
        s.step(5, null, () -> { if (!built) LOG.warn("Shots: the city never stood; the pictures of it are of nothing"); });
        s.step(100, "city-01-from-the-north", () -> server(mc, p -> from(p, 14, 16, -RING - 34, 0, 2, -RING)));
        // A set played to its crowd, from an airship with a horn parked by the gate.
        s.step(60, "city-02-aboard-the-horn", () -> server(mc, p -> {
            RivalCity c = rival(p);
            RivalMusic.setLessonsDone(p, true);
            BlockPos at = new BlockPos(c.x() + 14, ground(p, c, 14, -RING - 12), c.z() - RING - 12);
            VehicleEntity v = Vehicles.spawn(p.serverLevel(), at, VehicleDesign.framed(VehicleStarter.BALLOON.layout(Vehicles.speciesLooks(p))), Towns.ledBy(p).orElseThrow().id(), 0);
            PARKED.put(VehicleStarter.BALLOON, v.getUUID());
            p.teleportTo(at.getX(), at.getY() + 1, at.getZ() - 3);
            p.startRiding(v, true);
        }));
        s.step(50, "city-03-set-starts", () -> server(mc, p -> LOG.info("Shots: the set started: {}", PreachSongs.start(p))));
        s.step(80, "city-04-set-call", () -> { });
        s.step(80, "city-05-set-answer", () -> { });
        s.step(160, "city-06-set-later", () -> { });
        s.step(20, null, () -> server(mc, p -> {
            Songs.of(p.getUUID()).ifPresent(x -> Songs.stop(p, x)); // as getting off does, so its panel goes too
            p.stopRiding();
            parked(p, VehicleStarter.BALLOON).discard();
        }));
        // The siege camp, as it is built.
        s.step(50, "siege-01-frames", () -> server(mc, p -> {
            RivalCity c = rival(p);
            BlockPos at = new BlockPos(c.x(), ground(p, c, 0, -RING - 26), c.z() - RING - 26);
            p.serverLevel().setBlockAndUpdate(at, Sieges.WAR_BANNER.get().defaultBlockState());
            banner = at;
            from(p, 9, 5, -RING - 38, 0, 1, -RING - 26);
            LOG.info("Shots: a siege is declared: {}", Sieges.declare(p, at, true));
            for (CampWork w : List.of(CampWork.LADDERS, CampWork.RAM, CampWork.CATAPULT)) LOG.info("Shots: {} ordered: {}", w, SiegeCamp.forTestsOrder(p, at, w));
        }));
        s.step(50, "siege-02-frames-half", () -> server(mc, p -> SiegeCamp.forTestsWork(p.server, rival(p).id(), CampWork.LADDERS.ticks() - 200)));
        s.step(20, "siege-03-camp-screen", () -> server(mc, p -> PacketDistributor.sendToPlayer(p, SiegeCamp.forTestsView(p, banner))));
        s.step(50, "siege-04-camp-ready", () -> {
            mc.setScreen(null);
            server(mc, p -> SiegeCamp.forTestsWork(p.server, rival(p).id(), CampWork.TOWER.ticks()));
        });
        s.step(60, "siege-05-assault", () -> server(mc, p -> {
            LOG.info("Shots: the assault is sounded: {}", Storm.forTestsSound(p, banner));
            from(p, 3, 4, -RING - 16, 0, 3, -RING);
        }));
        s.step(50, "siege-06-gate-cracked", () -> server(mc, p -> {
            RivalCity c = rival(p);
            BlockPos bars = new BlockPos(c.x(), c.y(), c.z() - RING);
            var siege = Sieges.on(p.server, c.id()).orElseThrow();
            for (int i = 0; i < 20 && siege.gate(dev.primordia.core.civ.war.SiegeRules.Gate.NORTH) < 0.6; i++) Sieges.catapultHit(p.serverLevel(), c.id(), bars);
            LOG.info("Shots: the north gate has lost {}", siege.gate(dev.primordia.core.civ.war.SiegeRules.Gate.NORTH));
            from(p, 1, 1, -RING - 8, 0, 2, -RING);
        }));
        s.step(40, "siege-07-ladder", () -> server(mc, VehicleShots::ladder));
        s.step(100, "siege-08-square", () -> server(mc, p -> from(p, 7, 3, 9, 0, 1, 0)));
        s.step(60, "siege-09-running", () -> server(mc, p -> Storm.forTestsBreak(p.serverLevel(), rival(p).id(), 8)));
        s.step(260, null, () -> { });
        s.step(300, "siege-10-hall", () -> server(mc, VehicleShots::beat));
        s.step(20, null, () -> server(mc, p -> {
            Sieges.forTestsForget(p.server, rival(p).id());
            p.server.setDifficulty(Difficulty.PEACEFUL, true);
        }));
        fronts(mc, s);
        won(mc, s);
        acts(mc, s);
        ended(mc, s);
        return s;
    }
}
