package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.voyage.Berths;
import dev.primordia.neoforge.voyage.Galleys;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code -Pshots=mates}: the screen of the creatures that crew a ship, page by page, also in the smallest window. */
final class MatesShots {
    private MatesShots() {}

    private static final String[] NAMES = {"Bramble", "Pip", "Gnarl", "Fen", "Quill", "Ash", "Burr", "Moss", "Tansy", "Reed"};
    private static ShipEntity ship;
    private static int plot;
    /** The ship its crew lives on, while the others are looked at. */
    private static ShipEntity home;
    private static final List<UUID> CREW = new ArrayList<>();

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        UUID me = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<ServerPlayer>> on = what -> server.execute(() -> {
            try {
                what.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException | AssertionError e) {
                LogUtils.getLogger().error("Shots: shipmates", e);
            }
        });
        if (tick == 30) window(mc, 1708, 960);
        if (tick == 40) on.accept(MatesShots::build);
        if (tick == 140) on.accept(p -> Interiors.forTestsUse(p, Rooms.Piece.NEST));
        if (tick == 145) window(mc, 640, 480);
        if (tick == 151) DevShots.shot(mc, "ship-box-small");
        if (tick == 152) window(mc, 1708, 960);
        if (tick == 158) DevShots.shot(mc, "ship-box");
        if (tick == 159) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.MateAct("crew", new UUID(0, 0), "", 0));
        if (mc.screen instanceof ShipmatesScreen s) {
            page(mc, s, tick - 170, "");
            if (tick == 610) window(mc, 640, 480);
            page(mc, s, tick - 630, "-small");
        }
        // The stove: the cooking screen in both sizes, with one dish that the hold has nothing for.
        if (tick == 1080) {
            mc.setScreen(null);
            window(mc, 1708, 960);
            on.accept(p -> {
                var bay = ship.bay();
                bay.setItem(1, new ItemStack(Items.COOKED_BEEF, 8));
                bay.setItem(2, new ItemStack(Items.POTATO, 8));
                bay.setItem(3, new ItemStack(Items.MELON_SLICE, 8));
                bay.setItem(4, new ItemStack(Items.SNOWBALL, 8));
                bay.setItem(5, new ItemStack(Items.HONEY_BOTTLE, 2));
                bay.setItem(6, new ItemStack(Items.SWEET_BERRIES, 8));
                bay.setItem(7, new ItemStack(Items.GLOW_BERRIES, 8));
                bay.setItem(8, new ItemStack(Items.CARROT, 8));
                Interiors.forTestsUse(p, Rooms.Piece.STOVE);
            });
        }
        if (tick == 1120) DevShots.shot(mc, "galley-cook");
        if (tick == 1125) window(mc, 640, 480);
        if (tick == 1150) DevShots.shot(mc, "galley-cook-small");
        // The Chart table, and the Lab's bench with four creatures aboard, before and during a study.
        if (tick == 1160) {
            mc.setScreen(null);
            window(mc, 1708, 960);
            on.accept(MatesShots::tables);
        }
        if (tick == 1200) on.accept(p -> Interiors.forTestsUse(p, Rooms.Piece.CHART_TABLE));
        if (tick == 1290) DevShots.shot(mc, "chart-table");
        if (tick == 1300 && mc.screen instanceof LitScreen s) s.step(1);
        if (tick == 1340) DevShots.shot(mc, "chart-table-next");
        if (tick == 1345) window(mc, 640, 480);
        if (tick == 1370) DevShots.shot(mc, "chart-table-small");
        if (tick == 1380) {
            mc.setScreen(null);
            window(mc, 1708, 960);
            on.accept(p -> Interiors.forTestsUse(p, Rooms.Piece.STUDY_BENCH));
        }
        if (tick == 1440) DevShots.shot(mc, "lab-study");
        if (tick == 1445) on.accept(p -> dev.primordia.neoforge.voyage.Labs.forTestsAsk(p, studied));
        if (tick == 1700) DevShots.shot(mc, "lab-studying");
        if (tick == 1705) window(mc, 640, 480);
        if (tick == 1730) DevShots.shot(mc, "lab-study-small");
        // The Greenhouse: the room with something in all three beds, then its screen with one bed free.
        if (tick == 1740) {
            mc.setScreen(null);
            window(mc, 1708, 960);
            on.accept(MatesShots::greenhouse);
        }
        if (tick == 1800) on.accept(p -> Interiors.forTestsUse(p, Rooms.Piece.PLANTER));
        if (tick == 1860) DevShots.shot(mc, "greenhouse");
        if (tick == 1870 && mc.screen instanceof LitScreen s) s.step(1);
        if (tick == 1890) DevShots.shot(mc, "greenhouse-next");
        if (tick == 1895) window(mc, 640, 480);
        if (tick == 1920) DevShots.shot(mc, "greenhouse-small");
        if (tick == 1925) {
            mc.setScreen(null);
            window(mc, 1708, 960);
        }
        if (tick == 1960) DevShots.shot(mc, "greenhouse-room");
        // Signs of life: the Galley after a meal, and the bunks at night with the shipmates asleep.
        if (tick == 1970) on.accept(MatesShots::evening);
        if (tick == 2060) DevShots.shot(mc, "lived-galley");
        if (tick == 2065) on.accept(MatesShots::night);
        if (tick == 2300) DevShots.shot(mc, "lived-night");
        // The hold's own screen: all of it, a word typed, and in a small window.
        if (tick == 2310) on.accept(p -> {
            int i = 10;
            for (var item : List.of(Items.IRON_INGOT, Items.IRON_INGOT, Items.IRON_INGOT, Items.COAL, Items.COAL, Items.REDSTONE, Items.COBBLESTONE, Items.OAK_LOG, Items.GLASS, Items.STRING, Items.ENDER_PEARL, Items.IRON_PICKAXE))
                ship.bay().setItem(i++, new ItemStack(item, new ItemStack(item).getMaxStackSize() - i % 5 * (item == Items.IRON_PICKAXE ? 0 : 1)));
            p.getInventory().setItem(12, new ItemStack(Items.TORCH, 38));
            p.getInventory().setItem(3, new ItemStack(Items.OAK_PLANKS, 17));
            Interiors.forTestsUse(p, Rooms.Piece.BAY);
        });
        if (tick == 2370) DevShots.shot(mc, "hold");
        if (tick == 2375 && mc.screen instanceof HoldScreen s) s.forShots("iron");
        if (tick == 2390) DevShots.shot(mc, "hold-search");
        if (tick == 2395 && mc.screen instanceof HoldScreen s) s.forShots("");
        if (tick == 2396) window(mc, 640, 480);
        if (tick == 2420) DevShots.shot(mc, "hold-small");
        if (tick == 2430) mc.stop();
    }

    private static volatile String studied = "";

    /** Another ship, with a Chart room and a Lab, prices seen at two posts and wild creatures of another world aboard. */
    private static void tables(ServerPlayer p) {
        Interiors.leave(p, false);
        ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 30), ShipLayout.decode(TABLES).orElseThrow().withName("Curio"));
        int n = 0;
        for (var realm : dev.primordia.neoforge.voyage.EmpireRealms.realms(p.server).values())
            if (n++ < 2) dev.primordia.neoforge.voyage.Empires.screen(p, dev.primordia.core.galaxy.EmpireLand.STAR + realm.home());
        var hush = dev.primordia.neoforge.voyage.Planets.get("primordia:hush").orElseThrow();
        for (var g : dev.primordia.neoforge.voyage.PlanetLife.species(p.serverLevel(), hush).stream().limit(4).toList()) {
            CreatureEntity k = Primordia.CREATURE.get().create(p.serverLevel());
            k.setGenome(g);
            k.setPos(p.position());
            k.setGivenName(g.name());
            dev.primordia.neoforge.voyage.Specimens.forTestsStow(ship, k, "primordia:hush");
            if (studied.isEmpty()) studied = g.id().toString();
        }
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
    }

    /** The same ship with a Greenhouse for its Lab: poppies ripe in one bed, a cherry half grown in another, one free. */
    private static void greenhouse(ServerPlayer p) {
        Interiors.leave(p, false);
        ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 30), ShipLayout.decode(TABLES.replace("galley=213;lab=214", "greenhouse=213;galley=214")).orElseThrow().withName("Verdant"));
        int i = 0;
        for (var plant : List.of(Items.SUNFLOWER, Items.POPPY, Items.CHERRY_SAPLING, Items.POTATO, Items.SWEET_BERRIES, Items.TORCHFLOWER, Items.MELON_SLICE)) ship.bay().setItem(i++, new ItemStack(plant, 3));
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        dev.primordia.neoforge.voyage.Beds.forTestsFill(p, "minecraft:poppy", "", "minecraft:cherry_sapling");
    }

    private static final String TABLES = "m1|Curio|-,-|ward_shield|heavy_gear=101,301,206;tool_mount=204;nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;"
            + "great_reactor=211;wing=9124,512;great_hold=112,312;quarters=212;galley=213;lab=214;chart_room=215;bunk_room=216;pen=114;bay_door=314;hardpoint=116,316;bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144";

    /** Back to the crew's ship: stew is cooked, and the viewer steps back from the stove. */
    private static void evening(ServerPlayer p) {
        Interiors.leave(p, false);
        ship = home;
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        before(p, Rooms.Piece.STOVE, 1.2, 0);
        Galleys.forTestsCook(p, dev.primordia.core.voyage.Meal.STEW);
        before(p, Rooms.Piece.LARDER, 2.2, 28);
    }

    /** By the bunks after dark. The shipmates walk there first. */
    private static void night(ServerPlayer p) {
        p.server.overworld().setDayTime(18000);
        before(p, Rooms.Piece.BUNK, 3, 25);
    }

    /** Stands so far before the first piece of a kind, looking at it and so far down. */
    private static void before(ServerPlayer p, Rooms.Piece piece, double far, float down) {
        var at = net.minecraft.core.BlockPos.betweenClosedStream(Interiors.forTestsBounds(plot)).filter(b -> Interiors.pieceAt(p.server, b) == piece).findFirst().orElseThrow().immutable();
        var out = p.level().getBlockState(at).getValue(Interiors.PanelBlock.FACING);
        p.teleportTo(p.serverLevel(), at.getX() + 0.5 + out.getStepX() * far, at.getY(), at.getZ() + 0.5 + out.getStepZ() * far, out.getOpposite().toYRot(), down);
    }

    private static void window(Minecraft mc, int wide, int high) {
        mc.getWindow().setWindowed(wide, high);
        mc.options.guiScale().set(2);
        mc.resizeDisplay();
    }

    /** Every page in turn, 40 ticks each. */
    private static void page(Minecraft mc, ShipmatesScreen s, int t, String size) {
        CrewWork.Job[] all = CrewWork.Job.values();
        if (t < 0 || t >= 40 * (all.length + 4)) return;
        int n = t / 40;
        if (t % 40 == 0) {
            if (n == 0) s.show(null);
            else if (n <= all.length) s.show(all[n - 1]);
            else if (n <= all.length + 2) {
                s.show(n == all.length + 1 ? CrewWork.Job.COOK : CrewWork.Job.LOOKOUT);
                s.choose(0);
            }
            else s.show(null);
        }
        if (t % 40 == 32) DevShots.shot(mc, "crew-" + (n == 0 ? "all" : n <= all.length ? all[n - 1].id() : n == all.length + 1 ? "choose-cook" : n == all.length + 2 ? "choose-lookout" : "again") + size);
    }

    private static void build(ServerPlayer p) {
        p.server.overworld().setDayTime(6000);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE); // the world is used again, and a spectator changes nothing
        ShipLayout l = ShipLayout.decode("m1|Haven|-,-|ward_shield|heavy_gear=101,301,206;tool_mount=204;nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;"
                + "great_reactor=211;wing=9124,512;great_hold=112,312;quarters=212;galley=213;sick_bay=214;bunk_room=215,216;pen=114;bay_door=314;hardpoint=116,316;bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144").orElseThrow();
        ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 6), l.withName("Curlew"));
        home = ship;
        ship.bay().setItem(0, new ItemStack(Items.BREAD, 40));
        var bodies = List.copyOf(Presets.ALL.values());
        List<UUID> all = new ArrayList<>();
        for (int i = 0; i < NAMES.length; i++) {
            CreatureEntity k = Primordia.CREATURE.get().create(p.serverLevel());
            k.setGenome(bodies.get(i % bodies.size()).apply(UUID.randomUUID()));
            k.moveTo(p.getX(), p.getY(), p.getZ());
            k.tame(p);
            k.setGivenName(NAMES[i]);
            all.add(k.getUUID());
            CreatureStorage.store(p, k, true);
        }
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        plot = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().plot();
        for (UUID id : all) if (Berths.forTestsAdd(p, id).isEmpty()) CREW.add(id);
        String[] jobs = {"cook", "medic", "engineer", "lookout", "gunner", "loader"};
        for (int i = 0; i < CREW.size(); i++) Berths.forTestsJob(p.server, plot, CREW.get(i), "");
        for (int i = 0; i < CREW.size(); i++) Berths.forTestsJob(p.server, plot, CREW.get(i), jobs[i % jobs.length]);
        for (var m : Berths.mates(p.server, plot)) LogUtils.getLogger().info("Shots: {} is {} with {}", m.name(), m.job(), m.pips());
    }
}
