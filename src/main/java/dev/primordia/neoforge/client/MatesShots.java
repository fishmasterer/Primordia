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
        if (mc.screen instanceof ShipmatesScreen s) {
            page(mc, s, tick - 160, "");
            if (tick == 600) window(mc, 640, 480);
            page(mc, s, tick - 620, "-small");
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
        if (tick == 1160) mc.stop();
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
